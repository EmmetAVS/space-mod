"""Execution backends for space-agent: model resolution and how each backend is launched.

The launcher (space-agent) owns eligibility, worktrees, status transitions and requester decisions.
This module owns only what differs between Claude Code and OpenCode.

OpenCode has no sandbox of its own, so it is always run under macOS sandbox-exec with a Seatbelt
profile generated from the same role profile (on main) that Claude Code gets. Three properties the
design depends on, observed on OpenCode 2.5.1:

- Project config (opencode.json, .opencode/ in the worktree) is merged so that it can override
  permission rules passed in OPENCODE_CONFIG_CONTENT. It is therefore disabled.
- OpenCode uses a shared background service by default, which would see neither this environment
  nor this sandbox. The launcher uses --standalone or an explicit loopback server it starts inside
  the same sandbox. Copilot needs that server kept alive after account discovery.
- Its file permission rules do not apply to what the shell tool does. The Seatbelt profile does.

Every opencode process, preflight included, runs inside the sandbox. There is no unsandboxed path.
Usage: tools/harness/README.md, "Models and backends".
"""

from __future__ import annotations

import base64
import hashlib
import json
import os
import platform
import re
import secrets
import select
import shutil
import sqlite3
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from contextlib import contextmanager
from dataclasses import dataclass, field, replace
from pathlib import Path

from harness_lib import HarnessError, git

HERE = Path(__file__).resolve().parent
BACKENDS = ("claude", "opencode")
OPENCODE_ROLES = ("planner", "implementer", "verifier", "roadmap")
ROADMAP_FILES = ("docs/roadmap.md", "docs/architecture.md", "docs/vision.md")
ROADMAP_DIRS = ("docs/decisions",)
OPENCODE_MAJOR = 2
SANDBOX_EXEC = "/usr/bin/sandbox-exec"
# Provider prefixes that are obviously OpenCode IDs, to catch a forgotten --backend opencode.
OPENCODE_PREFIXES = ("opencode", "opencode-go", "ollama", "lmstudio", "openai", "google", "github-copilot")
LOCAL_PROVIDERS = ("ollama", "lmstudio")
# Added to a local model's permissions unless models.local.json sets codeMode: true. Code Mode (the
# `execute` tool) sends smaller models into runaway tool calls. Denying it alone would make OpenCode
# offer the tools it normally keeps behind Code Mode as direct tool calls, so those are denied too.
CODE_MODE_OFF = ("execute", "automation*", "classify", "generate_*", "opencode_*")


# ----------------------------------------------------------------- model resolution

@dataclass(frozen=True)
class Choice:
    backend: str
    model: str                  # what the backend is given: a Claude model name, or provider/model[#variant]
    alias: str | None
    effort: str | None
    provider: dict = field(default_factory=dict)  # OpenCode provider config from models.local.json
    local: bool = False         # served on this machine or an endpoint from models.local.json
    tuning: dict = field(default_factory=dict)    # context, output, codeMode from models.local.json
    allow_api_key: bool = False  # opted in to borrowing a hosted provider's saved API key
    allow_copilot_login: bool = False

    @property
    def label(self) -> str:
        return self.alias or self.model

    @property
    def api_key_env(self) -> str | None:
        return self.provider.get("apiKeyEnv")


def registry(*, include_local: bool = True) -> dict:
    data = json.loads((HERE / "models.json").read_text())
    entries = {k: v for k, v in data.items() if not k.startswith("_") and k != "workers"}
    for name, model in (local_config().get("aliases", {}) if include_local else {}).items():
        if isinstance(model, dict) or name not in entries or not entries[name].get("local"):
            if name in entries:
                raise HarnessError(f"{local_config_path()}: cannot replace built-in model alias '{name}'.")
            entries[name] = {"backend": "opencode", **(model if isinstance(model, dict) else {"id": model})}
    return entries


def workers() -> dict:
    data = json.loads((HERE / "models.json").read_text()).get("workers", {})
    return {k: v for k, v in (data | local_config().get("workers", {})).items() if not k.startswith("_")}


def local_config_path() -> Path:
    return Path(os.environ.get("SPACE_AGENT_LOCAL_MODELS", "~/.config/space-mod/models.local.json")).expanduser()


def local_config() -> dict:
    path = local_config_path()
    if not path.exists():
        return {}
    try:
        data = json.loads(path.read_text())
    except (json.JSONDecodeError, UnicodeDecodeError):
        raise HarnessError(f"{path} is not valid JSON.") from None  # never echo its contents
    if not isinstance(data, dict) or not all(isinstance(data.get(k, {}), dict)
                                            for k in ("aliases", "providers", "models", "workers")):
        raise HarnessError(f"{path}: expected optional aliases, providers, models and workers objects.")
    for name, model in data.get("aliases", {}).items():
        entry = model if isinstance(model, dict) else {"id": model}
        if (set(entry) - {"id", "efforts"} or not isinstance(entry.get("id"), str)
                or not re.fullmatch(r"[^/\s*?#]+/[^#\s]+(?:#[^#\s]+)?", entry["id"])
                or not isinstance(entry.get("efforts", {}), dict)
                or not all(isinstance(v, str) and re.fullmatch(r"[^#\s]+", v)
                           for v in entry.get("efforts", {}).values())):
            raise HarnessError(f"{path}: invalid model alias '{name}'.")
    if not all(isinstance(v, str) and v for v in data.get("workers", {}).values()):
        raise HarnessError(f"{path}: workers must map provider IDs to model names.")
    for name, m in data.get("models", {}).items():
        if "/" not in name or name.startswith("opencode/") or "#" in name:
            raise HarnessError(f"{path}: models.{name}: keys are local provider/model IDs, e.g. ollama/qwen2.5:14b.")
        if not isinstance(m, dict) or set(m) - {"context", "output", "codeMode"}:
            raise HarnessError(f"{path}: models.{name} may contain only context, output and codeMode.")
        if not isinstance(m.get("codeMode", False), bool):
            raise HarnessError(f"{path}: models.{name}.codeMode must be true or false.")
        if "context" in m or "output" in m:
            context, output = m.get("context"), m.get("output")
            if not (type(context) is int and type(output) is int and 0 < output < context):
                raise HarnessError(f"{path}: models.{name}: give context and output together, as whole numbers of "
                                   "tokens with output smaller than context, e.g. 32768 and 8192.")
    for name, p in data.get("providers", {}).items():
        if not isinstance(p, dict):
            raise HarnessError(f"{path}: provider {name} must be an object.")
        if name == "github-copilot":
            if set(p) != {"allowCopilotLogin"} or type(p["allowCopilotLogin"]) is not bool:
                raise HarnessError(f"{path}: github-copilot accepts only a boolean allowCopilotLogin.")
            continue
        if "allowApiKey" in p:
            if set(p) != {"allowApiKey"} or type(p["allowApiKey"]) is not bool:
                raise HarnessError(f"{path}: provider {name}: allowApiKey must be true or false and cannot "
                                   "be combined with custom endpoint settings.")
            if name in (*LOCAL_PROVIDERS, "opencode"):
                raise HarnessError(f"{path}: provider {name} does not support allowApiKey.")
            continue
        unknown = set(p) - {"baseURL", "apiKeyEnv", "models"}
        if unknown:  # in particular a literal apiKey, which would end up in generated files
            raise HarnessError(f"{path}: provider {name} has unsupported keys {', '.join(sorted(unknown))}. "
                               "Allowed: baseURL, apiKeyEnv (the NAME of an environment variable), models; "
                               "or allowApiKey on its own for a hosted provider.")
        url = urllib.parse.urlsplit(str(p.get("baseURL", "")))
        if url.scheme not in ("http", "https") or not url.hostname:
            raise HarnessError(f"{path}: provider {name} needs an http(s) baseURL.")
        if url.username or url.password or url.query:
            raise HarnessError(f"{path}: provider {name}: keep credentials out of baseURL; use apiKeyEnv.")
        key = p.get("apiKeyEnv")
        if key is not None and not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", str(key)):
            raise HarnessError(f"{path}: provider {name}: apiKeyEnv must be the name of an environment variable.")
    return data


def resolve_model(model: str | None, backend: str | None, effort: str | None,
                  tier_model: str, tier_effort: str | None) -> Choice:
    """Turn --model/--backend/--effort and the tier's defaults into one exact choice. Never substitutes."""
    from_tier = model is None
    if from_tier:
        model = tier_model
    name, entry = model, registry(include_local=False).get(model)
    if entry is None and backend != "claude":
        try:
            entry = registry().get(model)
        except HarnessError:
            if backend == "opencode" or name.split("/", 1)[0] in OPENCODE_PREFIXES:
                raise
    if from_tier and backend == "opencode" and (entry or {}).get("backend") != "opencode":
        raise HarnessError("--backend opencode needs --model (an alias or provider/model) or an OpenCode tier.")
    if from_tier and entry and entry["backend"] == "opencode":
        effort = effort or tier_effort
    if entry is None:
        if backend == "opencode":
            if not re.fullmatch(r"[^/\s*?#]+/[^#\s]+(?:#[^#\s]+)?", name):
                raise HarnessError(f"'{name}' is neither a model alias nor a provider/model ID. See: space-agent models")
            return _opencode(name, None, effort, {})
        if backend is None and name.split("/", 1)[0] in OPENCODE_PREFIXES and "/" in name:
            raise HarnessError(f"'{name}' looks like an OpenCode model ID. Say so explicitly: --backend opencode --model {name}")
        return Choice("claude", name, None, effort or tier_effort)  # as before the registry existed
    if backend and backend != entry["backend"]:
        raise HarnessError(f"Model '{name}' runs on {entry['backend']}, not {backend}. Drop --backend, or pick another model.")
    if entry["backend"] == "claude":
        return Choice("claude", entry["id"], name, effort or tier_effort)
    if entry.get("local"):
        bound = local_config().get("aliases", {}).get(name)
        if not bound:
            raise HarnessError(f"'{name}' is not configured on this machine. Bind it in {local_config_path()}, e.g. "
                               f'{{"aliases": {{"{name}": "ollama/qwen2.5:14b"}}}} '
                               "(tools/harness/README.md, 'Local models').")
        return _opencode(bound, name, effort, entry.get("efforts", {}), local=True)
    return _opencode(entry["id"], name, effort, entry.get("efforts", {}))


def _opencode(model_id: str, alias: str | None, effort: str | None, efforts: dict, local: bool = False) -> Choice:
    base, _, variant = model_id.partition("#")
    if effort:
        if effort not in efforts and not base.startswith("github-copilot/"):
            raise HarnessError(f"{alias or model_id} has no '{effort}' effort setting"
                               + (f" (supported: {', '.join(efforts)})." if efforts else "; drop --effort."))
        if variant:
            raise HarnessError("Specify a model variant or --effort, not both.")
        model_id = f"{base}#{efforts.get(effort, effort)}"
    provider_id = model_id.split("/", 1)[0]
    config = local_config()
    tuning = config.get("models", {}).get(base)
    provider = config.get("providers", {}).get(provider_id, {})
    if provider_id == "github-copilot":
        if local or tuning is not None:
            raise HarnessError("Use the native GitHub Copilot endpoint and its model configuration.")
        if base == "github-copilot/auto" and effort:
            raise HarnessError("Copilot Auto selects a model. Use a native #tier, not --effort.")
        return Choice("opencode", model_id, alias, effort, allow_copilot_login=provider.get("allowCopilotLogin", False))
    if "allowApiKey" in provider:
        if local and provider["allowApiKey"]:
            raise HarnessError(f"Local alias '{alias}' cannot use a hosted API-key opt-in for '{provider_id}'.")
        if provider["allowApiKey"]:
            return Choice("opencode", model_id, alias, effort, tuning=tuning or {}, allow_api_key=True)
        provider = {}
    local = provider_id != "opencode" and (local or bool(provider) or tuning is not None or provider_id in LOCAL_PROVIDERS)
    return Choice("opencode", model_id, alias, effort, provider, local, tuning or {})


# --------------------------------------------------------------------- Claude Code

# A node session without the user's own skills, plugins and MCP servers, which would otherwise be sent with
# every request. --personal keeps them.
LEAN_FLAGS = ("--setting-sources", "project,local", "--strict-mcp-config")


def claude_command(settings_path: Path, choice: Choice, prompt: str, session_name: str,
                   resume: str | None, color: str, extra: tuple[str, ...] = ()) -> list[str]:
    cmd = [os.environ.get("SPACE_AGENT_CLAUDE", "claude"), "--settings", str(settings_path), "--model", choice.model]
    cmd += ["--effort", choice.effort] if choice.effort else []
    cmd += extra
    cmd += ["--append-system-prompt", prompt]
    cmd += ["--resume", resume] if resume else ["--name", session_name]
    # No flag or setting sets the colour; a slash command as the initial prompt runs without a model turn.
    cmd.append(f"/color {color}")
    return cmd


# ------------------------------------------------- OpenCode: rules from the profile

def deny_rules(settings: dict) -> list[tuple[str, str]]:
    """(kind, pattern) for each deny rule. Anything this module cannot enforce is an error, not a gap."""
    permissions = settings.get("permissions", {})
    extra = set(permissions) - {"deny", "additionalDirectories"}
    if extra:
        raise HarnessError(f"The role's settings on main use permissions.{', permissions.'.join(sorted(extra))}, which "
                           "the OpenCode backend cannot translate. Use the Claude backend for this role.")
    rules = []
    for rule in permissions.get("deny", []):
        m = re.fullmatch(r"(Read|Edit|Bash)\((.+)\)", rule)
        kind, pattern = m.groups() if m else (None, rule)
        ok = m and '"' not in pattern and "\n" not in pattern
        if ok and kind != "Bash":
            ok = pattern.startswith(("./", "//")) and not re.search(r"[\[\]{}?]|(^|/)\.\.(/|$)", pattern)
        if not ok:
            raise HarnessError(f"The role's profile on main has a deny rule the OpenCode backend cannot translate: "
                               f"{rule}. Use the Claude backend for this role.")
        rules.append((kind, pattern))
    return rules


def _absolute(pattern: str, cwd: Path) -> str:
    base = f"{cwd}/{pattern[2:]}" if pattern.startswith("./") else pattern[1:]
    # Seatbelt sees real paths (/private/var/..., not /var/...): resolve the part before any wildcard.
    fixed, star, rest = base.partition("*")
    head, slash, tail = fixed.rpartition("/")
    return f"{Path(head or '/').resolve()}{slash}{tail}{star}{rest}".replace("//", "/")


def _regex(glob: str) -> str:
    subtree = glob.endswith("/**")
    body = glob[:-3] if subtree else glob
    out = "".join(".*" if p == "**" else "[^/]*" if p == "*" else re.escape(p) for p in re.split(r"(\*\*|\*)", body))
    return f'#"^{out}{"(/.*)?" if subtree else ""}$"'


def opencode_config(settings: dict, choice: Choice, cwd: Path, prompt_path: Path,
                    allowed_edits: tuple[Path, ...] = (), heldout: tuple[Path, Path] | None = None) -> dict:
    """The whole OpenCode configuration of a session. Passed in the environment; contains no secrets."""
    perms = []
    if allowed_edits:
        perms.append({"action": "edit", "resource": "*", "effect": "deny"})
        for path in allowed_edits:
            resources = [str(path)]
            if path.is_relative_to(cwd):
                resources.append(str(path.relative_to(cwd)))
            for resource in resources:
                perms.extend({"action": "edit", "resource": r, "effect": "allow"}
                             for r in (resource, f"{resource}/*"))
    for kind, pattern in deny_rules(settings):
        if kind == "Bash":
            perms.append({"action": "shell", "resource": pattern, "effect": "deny"})
            continue
        action = kind.lower()
        resources = [_absolute(pattern, cwd).replace("**", "*")]
        if pattern.startswith("./"):  # OpenCode names files inside the project by relative path
            resources.append(pattern[2:].replace("**", "*"))
        perms += [{"action": action, "resource": r, "effect": "deny"} for r in resources]
    if heldout:
        store, own = heldout
        perms += [{"action": "read", "resource": f"{store}/*", "effect": "deny"},
                  {"action": "read", "resource": f"{own}/*", "effect": "allow"}]
    perms.append({"action": "subagent", "resource": "*", "effect": "deny"})
    if choice.local and not choice.tuning.get("codeMode", False):
        perms += [{"action": a, "resource": "*", "effect": "deny"} for a in CODE_MODE_OFF]
    provider_id = choice.model.split("/", 1)[0]
    config = {"model": choice.model, "permissions": perms,
              "agents": {name: {"model": choice.model} for name in ("title", "summary", "compaction")},
              "policies": [
                  {"action": "provider.use", "resource": "*", "effect": "deny"},
                  {"action": "provider.use", "resource": provider_id, "effect": "allow"},
                  *({"action": action, "resource": "*", "effect": "deny"}
                    for action in ("integration.connect", "plugin.use", "mcp.use", "skill.use", "websearch.use",
                                   "experimental.server.pair")),
                  *({"action": "tool.use", "resource": f"{p['action']}:{p['resource']}", "effect": "deny"}
                    for p in perms if p["effect"] == "deny"
                    and p["action"] not in ("edit", "subagent")
                    and not (heldout and p["resource"] == f"{heldout[0]}/*")),
              ],
              "instructions": [str(cwd / "CLAUDE.md"), str(prompt_path)]}
    if choice.provider:
        provider_id, model_id = choice.model.split("#")[0].split("/", 1)
        key = choice.api_key_env
        config["providers"] = {provider_id: {
            "package": "@opencode/ai/providers/openai-compatible", "name": provider_id,
            "settings": {"baseURL": choice.provider["baseURL"], "apiKey": f"{{env:{key}}}" if key else "not-needed"},
            "models": {m: {"capabilities": {"tools": True}} for m in [*choice.provider.get("models", []), model_id]}}}
    if "context" in choice.tuning:
        # For a provider OpenCode discovers itself (Ollama), this partial entry merges with the discovered one.
        provider_id, model_id = choice.model.split("#")[0].split("/", 1)
        models = config.setdefault("providers", {}).setdefault(provider_id, {}).setdefault("models", {})
        models.setdefault(model_id, {})["limit"] = {k: choice.tuning[k] for k in ("context", "output")}
    return config


# ------------------------------------------------------- OpenCode: Seatbelt profile

# Under $HOME, never readable by an OpenCode session: credentials, other agents' state, and the
# user's own OpenCode installation (whose background service would run commands unsandboxed).
PRIVATE_HOME = (".ssh", ".aws", ".azure", ".gnupg", ".okta", ".kube", ".docker", ".netrc", ".npmrc", ".vault-token",
                ".terraformrc", ".terraform.d", ".config/gcloud", ".config/gh", ".git-credentials",
                ".claude", ".claude.json", ".codex", ".opencode", ".config/opencode", ".local/share/opencode",
                ".local/state/opencode", "Library/Keychains")


def session_root(repo: Path, key: str) -> Path:
    digest = hashlib.sha256(str(repo.resolve()).encode()).hexdigest()[:12]
    return state_root() / "opencode" / f"{digest}-{key}"


def state_root() -> Path:
    return Path(os.environ.get("SPACE_AGENT_STATE", "~/.local/state/space-mod")).expanduser().resolve()


def role_edits(role: str | None, cwd: Path, node_id: str | None,
               eval_path: Path | None) -> tuple[tuple[Path, ...], tuple[Path, ...]]:
    """(Files, directories) writable by each restricted role."""
    if role == "roadmap":
        return tuple(cwd / p for p in ROADMAP_FILES), tuple(cwd / p for p in ROADMAP_DIRS)
    if role == "verifier":
        if not node_id or not re.fullmatch(r"[A-Z0-9]+(?:-[A-Z0-9]+)+", node_id) or eval_path is None:
            raise HarnessError("A verifier sandbox needs a node and an evaluation worktree.")
        return (), (cwd / "acceptance", cwd / "docs/verification" / node_id, eval_path / "acceptance",
                    *(eval_path / p for p in (".gradle", "build", "core/build", "mod/build")))
    return (), (cwd,)


def seatbelt_profile(settings: dict, repo: Path, cwd: Path, branch: str, root: Path, *,
                     role: str | None = None, node_id: str | None = None, eval_path: Path | None = None,
                     heldout: tuple[Path, Path] | None = None) -> str:
    """Writes are denied except to what the role needs; then the role's denies are applied on top.
    In Seatbelt the last matching rule wins, so order matters."""
    cwd, root = cwd.resolve(), root.resolve()
    common = Path(git(repo, "rev-parse", "--path-format=absolute", "--git-common-dir")).resolve()
    gitdir = common / "worktrees" / cwd.name
    ref, log = common / "refs/heads" / branch, common / "logs/refs/heads" / branch
    for p in (cwd, root, common, ref, *(p for p in (eval_path,) if p)):
        if any(c in str(p) for c in ('"', "\n", "\\")):
            raise HarnessError(f"Cannot write a sandbox profile for the path {p!s}.")
    sub = lambda p: f'(subpath "{p}")'
    lit = lambda p: f'(literal "{p}")'
    lines = ["(version 1)", "(allow default)",
             "(deny lsopen)", "(deny appleevent-send)",
             "(deny network-outbound (remote unix-socket))",
             '(allow network-outbound (remote unix-socket (path-literal "/private/var/run/mDNSResponder")))',
             "(deny file-write*)",
             '(allow file-write* (regex #"^/dev/(null|zero|tty.*|ptmx|fd/.*|dtracehelper)$"))']
    files, dirs = role_edits(role, cwd, node_id, eval_path)
    writable = [*(sub(p) for p in dirs), *(lit(p) for p in files),
                *(sub(root / d) for d in ("data", "state", "cache", "tmp")),
                sub(common / "objects"), sub(gitdir)]
    # Native edit tools may replace files atomically. Their temporary siblings are still subject
    # to the launcher’s committed-path validation before publication.
    if role == "roadmap":
        writable += [f"(regex {_regex(str(p) + '.tmp*')})" for p in files]
    if role == "verifier":
        tagdir = common / "refs/tags/acceptance" / node_id
        writable += [f"(regex {_regex(str(tagdir) + '/v*')})"]
    if role == "roadmap":
        integrations = (common / "refs/heads/integrate", common / "logs/refs/heads/integrate")
        writable += [f"(regex {_regex(str(p) + '/*')})" for p in integrations]
    writable += [lit(f"{p}{suffix}") for p in (ref, log) for suffix in ("", ".lock")]
    lines.append("(allow file-write* " + " ".join(writable) + ")")
    parents = sorted({p for f in (ref, log) for p in f.parents if common in p.parents})
    if role == "verifier":
        parents += [tagdir, tagdir.parent, tagdir.parent.parent, cwd / "docs/verification"]
    if role == "roadmap":
        parents.extend(integrations)
    lines.append("(allow file-write-create " + " ".join(lit(p) for p in parents) + ")")
    # Inside the writable areas: files that configure what a later, unsandboxed program would execute.
    protected = [lit(cwd), lit(cwd / ".git"), sub(cwd / ".claude"), sub(cwd / ".opencode"),
                 lit(cwd / "opencode.json"), lit(cwd / "opencode.jsonc"), lit(cwd / ".mcp.json"),
                 lit(gitdir / "config.worktree"), lit(gitdir / "commondir"), lit(gitdir / "gitdir"),
                 sub(common / "objects/info")]
    lines.append("(deny file-write* " + " ".join(protected) + ")")
    if role == "verifier":
        lines.append(f'(deny file-write-unlink (regex #"{re.escape(str(tagdir))}/v[0-9]+$"))')
        # A packed tag has no loose file to protect from unlinking. Refuse
        # both a replacement loose ref and its lock for every existing version.
        prefix = f"refs/tags/acceptance/{node_id}/"
        frozen_tags = git(repo, "for-each-ref", "--format=%(refname)", prefix).splitlines()
        for tag in frozen_tags:
            if re.fullmatch(re.escape(prefix) + r"v[0-9]+", tag):
                lines.append(f"(deny file-write* {lit(common / tag)} {lit(common / (tag + '.lock'))})")
    if role == "roadmap":
        refs, _ = integrations
        lines.append(f'(deny file-write-unlink (regex #"{re.escape(str(refs))}/[^/]+(?<!\\.lock)$"))')
    # Gradle refuses a project directory that fails access(W_OK), which Seatbelt answers as file-write-data.
    # On a directory that grants nothing more: unlinking, renaming, chmod etc. of the root stay denied.
    lines.append(f"(allow file-write-data {lit(cwd)})")
    if eval_path:
        lines.append(f"(allow file-write-data {lit(eval_path)})")
    home = Path.home().resolve()
    import opencode_auth
    private = [home / p for p in PRIVATE_HOME] + list(opencode_auth.store_dirs())  # the latter may be moved by XDG_*
    lines.append("(deny file-read* file-write* " + " ".join(sub(p) for p in dict.fromkeys(private)) + ")")
    # Other sessions' directories may hold a login lent to them.
    state = state_root()
    lines.append(f'(deny file-read-data {sub(state / "opencode")} {sub(state / "opencode-refresh")})')
    lines.append(f"(allow file-read-data {sub(root)})")
    if role in ("verifier", "roadmap"):
        lines.append(f"(deny file-read-data {sub(repo.resolve() / '.claude/worktrees')})")
        lines.append("(allow file-read-data " + " ".join(sub(p) for p in (cwd, eval_path) if p) + ")")
    if heldout:
        store, own = heldout
        lines.extend((f"(deny file-read-data {sub(store)})", f"(allow file-read-data {sub(own)})"))
        hex_id = "[0-9a-f]" * 16  # Seatbelt's regex dialect does not support {16}
        snapshot = re.escape(str(own)) + "/" + hex_id
        partial = re.escape(str(own)) + r"/\." + hex_id + r"\.partial"
        lines += [
            f'(allow file-write* (regex #"^{partial}(/.*)?$"))',
            f'(allow file-write-create {lit(store)} {lit(own)} (regex #"^{snapshot}$"))',
            f'(allow file-write-mode (regex #"^{snapshot}$"))',
        ]
        # Existing snapshots cannot be reopened, even by a verifier that knows their path.
        if own.is_dir():
            for frozen in own.iterdir():
                if re.fullmatch(r"[0-9a-f]{16}", frozen.name):
                    lines.append(f"(deny file-write* {sub(frozen)})")
    for kind, pattern in deny_rules(settings):
        if kind == "Bash":
            continue
        absolute = _absolute(pattern, cwd)
        ops = "file-read* file-write*" if kind == "Read" else "file-write*"
        lines.append(f"(deny {ops} (regex {_regex(absolute)}))")
        if kind == "Read":
            # Match the narrower operation explicitly, including below the role's
            # own worktree allowances above.
            lines.append(f"(deny file-read-data (regex {_regex(absolute)}))")
        # A denied path must not be reachable by renaming one of its parents out of the way.
        fixed = Path(absolute.split("*", 1)[0].rstrip("/"))
        ancestors = [p for p in fixed.parents if cwd in p.parents]
        if ancestors:
            lines.append("(deny file-write-unlink " + " ".join(lit(p) for p in ancestors) + ")")
    return "\n".join(lines) + "\n"


# ------------------------------------------------------------- OpenCode: launching

KEEP_ENV = ("PATH", "HOME", "USER", "LOGNAME", "SHELL", "TERM", "COLORTERM", "TERM_PROGRAM", "LANG", "TZ", "JAVA_HOME")


def opencode_env(config: dict, choice: Choice, cwd: Path, root: Path) -> dict[str, str]:
    """An allowlisted environment: the launching shell's API keys and tokens are not passed on."""
    env = {k: v for k, v in os.environ.items() if k in KEEP_ENV or k.startswith("LC_")}
    key = choice.api_key_env
    if key and key in os.environ:
        env[key] = os.environ[key]
    env.update({f"XDG_{d.upper()}_HOME": str(root / d) for d in ("config", "data", "state", "cache")})
    env.update({"TMPDIR": str(root / "tmp"), "GRADLE_USER_HOME": str(cwd / ".gradle-home"),
                "JAVA_TOOL_OPTIONS": f'-Djava.io.tmpdir="{root / 'tmp'}"',  # Java on macOS ignores TMPDIR
                "OPENCODE_DISABLE_PROJECT_CONFIG": "1", "OPENCODE_DISABLE_CLAUDE_CODE": "1",
                "OPENCODE_DISABLE_AUTOUPDATE": "1",
                "OPENCODE_CONFIG_CONTENT": json.dumps(config, separators=(",", ":"))})
    if choice.allow_api_key or choice.allow_copilot_login:
        env["OPENCODE_LOG_LEVEL"] = "none"
    return env


def opencode_binary() -> str:
    return os.environ.get("SPACE_AGENT_OPENCODE", "opencode")


def opencode_command(profile_path: Path, choice: Choice, resume: str | None) -> list[str]:
    cmd = [SANDBOX_EXEC, "-f", str(profile_path), shutil.which(opencode_binary()) or opencode_binary(),
           "mini", "--standalone", "--model", choice.model]
    if resume == "last":
        cmd.append("--continue")
    elif resume:
        if not resume.startswith("ses_"):
            raise HarnessError(f"'{resume}' is not an OpenCode session ID. Resume with --resume ses_... or --resume last. "
                               "Claude sessions resume only on Claude.")
        cmd += ["--session", resume]
    return cmd


RECOVERY = ("\n\nYou have no memory of earlier sessions on this node, which may have used another model. Before acting, "
            "recover the state of the work from the repository: the approved task spec, the ExecPlan, git log on this "
            "branch, git status, and any verification report named above. You are running under OpenCode in an OS "
            "sandbox: a permission error is a role restriction, so report it instead of working around it.")


def recovery(role: str) -> str:
    if role == "roadmap":
        return "\n\nRecover from the roadmap, planning documents and git log. Report any sandbox error."
    if role == "verifier":
        return ("\n\nRecover from the approved contract, freeze record, verification reports and git log on the "
                "verifier branch. Report any sandbox error.")
    return RECOVERY


@dataclass
class OpenCodeLaunch:
    choice: Choice
    cmd: list[str]
    env: dict[str, str]
    root: Path
    profile: str
    profile_path: Path
    config: dict
    prompt_path: Path
    worker: str | None = None  # model of the scout subagent; None means no subagents at all
    cwd: Path | None = None


def plan_opencode(settings: dict, choice: Choice, repo: Path, cwd: Path, branch: str, key: str,
                  state_dir: Path, resume: str | None, worker: str | None = None, *,
                  role: str | None = None, node_id: str | None = None, eval_path: Path | None = None) -> OpenCodeLaunch:
    root = session_root(repo, key)
    prompt_path = state_dir / f"{key}.opencode.md"
    profile_path = state_dir / f"{key}.sb"
    cwd = cwd.resolve()
    eval_path = eval_path.resolve() if eval_path else None
    files, dirs = role_edits(role, cwd, node_id, eval_path)
    heldout = None
    if role == "verifier":
        store = Path(os.environ.get("SPACE_MOD_HELDOUT", "~/.local/share/space-mod/heldout")).expanduser().resolve()
        if any(c in str(store) for c in ('"', "\n", "\\")):
            raise HarnessError("Invalid held-out store path.")
        heldout = store, store / node_id
        if heldout[1].is_symlink():
            raise HarnessError("The verifier's held-out directory must not be a symbolic link.")
    restricted_edits = files + dirs if role in ("roadmap", "verifier") else ()
    config = opencode_config(settings, choice, cwd, prompt_path, restricted_edits, heldout)
    if worker:
        import delegation
        delegation.opencode_apply(config, worker, role or "implementer")
    env = opencode_env(config, choice, cwd, root)
    if role == "verifier":
        env["GRADLE_USER_HOME"] = str(root / "cache/gradle")
        env["SPACE_MOD_HELDOUT"] = str(heldout[0])
    return OpenCodeLaunch(choice, opencode_command(profile_path, choice, resume), env, root,
                          seatbelt_profile(settings, repo, cwd, branch, root, role=role, node_id=node_id,
                                           eval_path=eval_path, heldout=heldout),
                          profile_path, config, prompt_path, worker, cwd)


def prepare_dirs(launch: OpenCodeLaunch) -> None:
    # config/ is read-only in the sandbox (a session must not plant plugins or agents for the next
    # one), and OpenCode expects its own directory in it to exist already.
    if launch.root.is_symlink():
        raise HarnessError("OpenCode session state must not be a symbolic link.")
    launch.root.mkdir(parents=True, exist_ok=True, mode=0o700)
    launch.root.chmod(0o700)
    for d in ("config/opencode", "data", "state", "cache", "tmp"):
        (launch.root / d).mkdir(parents=True, exist_ok=True)
    launch.profile_path.parent.mkdir(parents=True, exist_ok=True)
    launch.profile_path.write_text(launch.profile)


def _sandboxed(launch: OpenCodeLaunch, *args: str) -> str:
    cmd = [*launch.cmd[:4], *args]
    try:
        proc = subprocess.run(cmd, cwd=launch.root / "tmp", env=launch.env, capture_output=True, text=True,
                              timeout=90, stdin=subprocess.DEVNULL)
    except (OSError, subprocess.TimeoutExpired) as e:
        raise HarnessError(f"OpenCode did not run in its sandbox ({type(e).__name__}); nothing was changed.") from None
    if proc.returncode != 0:
        import opencode_auth
        message = f"'opencode {' '.join(args)}' failed in its sandbox (exit {proc.returncode}); nothing was changed."
        if opencode_auth.required(launch.choice):
            # OpenCode or its provider may have included the stored credential in these diagnostics.
            raise HarnessError(message)
        detail = (proc.stderr or proc.stdout).strip()
        secret = os.environ.get(launch.choice.api_key_env or "")
        if secret:
            detail = detail.replace(secret, "***")
        raise HarnessError(f"{message}\n{detail[:800]}")
    return proc.stdout


def _copilot_inventory(cards: dict[str, dict]) -> bool:
    """Identify v2.5.1's native account inventory instead of its startup models.dev fallback.

    Only the account refresh can synthesize Auto. Accounts without an Auto pool
    still receive Copilot's one-price cards with zero cache-write price and an
    API-reported input limit. The bundled fallback has tiered/cache-write prices.
    """
    copilot = [m for ref, m in cards.items() if ref.startswith("github-copilot/")]
    return "github-copilot/auto" in cards or bool(copilot) and all(
        len(m.get("cost", [])) == 1
        and m["cost"][0].get("cache", {}).get("write") == 0
        and type(m.get("limit", {}).get("input")) is int for m in copilot)


@contextmanager
def private_server(launch: OpenCodeLaunch, cwd: Path, extra_env: dict | None = None):
    """Run OpenCode's own loopback server in the role sandbox for the lifetime of this context."""
    password = secrets.token_urlsafe(24)
    auth = base64.b64encode(f"opencode:{password}".encode()).decode()
    args = [*launch.cmd[:4], "serve", "--stdio", "--hostname", "127.0.0.1", "--port", "0"]
    env = {**launch.env, **(extra_env or {}), "OPENCODE_SERVER_PASSWORD": password}
    query = urllib.parse.urlencode({"location[directory]": str(cwd)})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        server = subprocess.Popen(args, cwd=cwd, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                  stderr=subprocess.DEVNULL)
    except OSError:
        raise HarnessError("Could not start the private sandboxed OpenCode server.") from None
    with server:
        try:
            try:
                if not select.select([server.stdout], [], [], 15)[0]:
                    raise ValueError("missing ready line")
                url = json.loads(server.stdout.readline())["url"]
                if not re.fullmatch(r"http://127\.0\.0\.1:\d+/?", url):
                    raise ValueError("not a private server")
            except (OSError, ValueError, TypeError, KeyError):
                raise HarnessError("No private OpenCode server became ready inside the sandbox.") from None

            def snapshot() -> dict[str, dict]:
                request = urllib.request.Request(f"{url.rstrip('/')}/api/model?{query}",
                                                 headers={"Authorization": f"Basic {auth}"})
                try:
                    with opener.open(request, timeout=3) as response:
                        return {f"{m['providerID']}/{m['id']}": m for m in json.load(response)["data"]}
                except (OSError, ValueError, TypeError, KeyError):
                    raise HarnessError("Could not read models from the private OpenCode server.") from None

            yield url, env, snapshot
        finally:
            server.stdin.close()  # OpenCode's private-server lease
            try:
                server.wait(timeout=5)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()


def wait_catalog(snapshot, wanted: set[str], *, copilot_live: bool = False,
                 seen: set[str] | None = None) -> dict[str, dict]:
    deadline = time.monotonic() + 12
    cards = {}
    while time.monotonic() < deadline:
        cards = snapshot()
        if seen is not None:
            seen.update(cards)
        if copilot_live and _copilot_inventory(cards):
            return cards
        if not copilot_live and wanted <= cards.keys() and cards:
            return cards
        time.sleep(0.15)
    if copilot_live:
        raise HarnessError("OpenCode could not establish a live Copilot model inventory for this login.")
    return cards


def _catalog(launch: OpenCodeLaunch, wanted: set[str], *, copilot_live: bool = False,
             seen: set[str] | None = None) -> dict[str, dict]:
    """Ask OpenCode for structured model metadata without inference."""
    cwd = launch.cwd if launch.cwd and launch.cwd.is_dir() else launch.root / "tmp"
    with private_server(launch, cwd) as (_, _, snapshot):
        return wait_catalog(snapshot, wanted, copilot_live=copilot_live, seen=seen)


@contextmanager
def copilot_session(launch: OpenCodeLaunch, cwd: Path, cmd: list[str], extra_env: dict | None = None):
    """Keep the account inventory and interactive client on the same private runtime."""
    with private_server(launch, cwd, extra_env) as (url, env, snapshot):
        keep = {m.split("#")[0] for m in (launch.choice.model, launch.worker) if m}
        cards = wait_catalog(snapshot, keep, copilot_live=True)
        if set(cards) != keep:
            raise HarnessError("The private OpenCode server did not preserve the selected Copilot model scope.")
        check_capabilities(launch, cards)
        yield [arg for arg in cmd if arg != "--standalone"] + ["--server", url], env


def check_capabilities(launch: OpenCodeLaunch, cards: dict[str, dict] | None = None) -> list[str]:
    refs = [m for m in (launch.choice.model, launch.worker) if m]
    bases = {m.split("#")[0] for m in refs}
    if cards is None:
        cards = _catalog(launch, bases)
        if set(cards) != bases:
            raise HarnessError("OpenCode's effective catalog does not match the selected models.")
    if not bases <= cards.keys():
        raise HarnessError(f"The active account does not offer {', '.join(sorted(bases - cards.keys()))}. "
                           "See: space-agent models github-copilot")
    for ref in refs:
        name, _, variant = ref.partition("#")
        model = cards[name]
        if model.get("capabilities", {}).get("tools") is not True:
            raise HarnessError(f"OpenCode does not report tool calling for '{name}'.")
        if variant and variant not in {v.get("id") for v in model.get("variants", ())}:
            raise HarnessError(f"OpenCode does not offer variant '{variant}' for '{name}'. No other effort was selected.")
    return sorted(cards)


def _offered(launch: OpenCodeLaunch) -> list[str]:
    """The model IDs OpenCode offers by itself. A model named in the config is listed whether or not it
    exists, so limits for a discovered provider are left out of the question."""
    return _sandboxed(launch, "models", "--standalone").split()


def check_static(choice: Choice) -> list[str]:
    """Problems that can be found without running anything."""
    problems = []
    if not Path(SANDBOX_EXEC).exists():
        problems.append(f"{SANDBOX_EXEC} is not available; OpenCode sessions are only started inside it (macOS).")
    if shutil.which(opencode_binary()) is None:
        problems.append(f"cannot find {opencode_binary()!r}; is OpenCode installed?")
    key = choice.api_key_env
    if key and not os.environ.get(key):
        problems.append(f"the environment variable {key} (apiKeyEnv for {choice.label}) is not set.")
    if choice.model.startswith("github-copilot/") and not choice.allow_copilot_login:
        problems.append(f"GitHub Copilot requires explicit providers.github-copilot.allowCopilotLogin in {local_config_path()}.")
    return problems


def preflight(launch: OpenCodeLaunch) -> None:
    """Everything that must hold before the launcher changes git state or records a transition."""
    problems = check_static(launch.choice)
    if problems:
        raise HarnessError("\n".join(problems))
    prepare_dirs(launch)
    version = opencode_version(_sandboxed(launch, "--version"))
    problem = stamp_problem(version)
    if problem:
        raise HarnessError(problem)
    if launch.choice.provider:
        check_endpoint(launch.choice)
        if launch.worker:
            check_endpoint(replace(launch.choice, model=launch.worker, alias=None))
    _offered_with_login(launch, verify_models)


def verify_models(launch: OpenCodeLaunch) -> list[str]:
    if launch.choice.model.startswith("github-copilot/"):
        import delegation
        seen = set(_offered(launch))
        cards = _catalog(launch, set(), copilot_live=True, seen=seen)
        check_capabilities(launch, cards)
        keep = {m.split("#")[0] for m in (launch.choice.model, launch.worker) if m}
        delegation.opencode_allow_only(launch.config, sorted(seen), keep)
        launch.env["OPENCODE_CONFIG_CONTENT"] = json.dumps(launch.config, separators=(",", ":"))
    else:
        _check_models(launch)
    return check_capabilities(launch)


def bind_resume(launch: OpenCodeLaunch, resume: str | None) -> None:
    """Avoid mini's create-if-missing and its generic --continue, which may select another model."""
    if not resume:
        return
    import opencode_auth
    try:
        db = sqlite3.connect(f"{opencode_auth.session_db(launch).as_uri()}?mode=ro", uri=True)
        try:
            rows = db.execute(
                "SELECT id, model FROM session_v2 WHERE parent_id IS NULL AND directory = ? "
                "AND (? = 'last' OR id = ?) ORDER BY time_updated DESC",
                (str(launch.cwd), resume, resume)).fetchall()
        finally:
            db.close()
    except sqlite3.Error:
        rows = []
    for session, value in rows:
        try:
            saved = json.loads(value)
            model = f"{saved['providerID']}/{saved.get('id') or saved['modelID']}"
            if saved.get("variant") not in (None, "default"):
                model += f"#{saved['variant']}"
        except (TypeError, AttributeError, ValueError, KeyError):
            continue
        if launch.choice.model == model:
            launch.cmd[:] = opencode_command(launch.profile_path, launch.choice, session)
            return
    raise HarnessError("No matching OpenCode conversation for this workspace and exact model. "
                       "Start a fresh session to change models or recover from Git.")


def _check_models(launch: OpenCodeLaunch) -> list[str]:
    """Check the exact lead and worker, then restrict the catalog before any inference."""
    if "context" in launch.choice.tuning and not launch.choice.provider:
        bare = {k: v for k, v in launch.config.items() if k != "providers"}
        offered = _offered(replace(launch, env={**launch.env, "OPENCODE_CONFIG_CONTENT": json.dumps(bare)}))
    else:
        offered = _offered(launch)
    keep = {m.split("#")[0] for m in (launch.choice.model, launch.worker) if m}
    for wanted in keep:
        if wanted not in offered:
            raise HarnessError(f"OpenCode does not offer the model '{wanted}'. Nothing was started and no other model "
                               "was substituted. See: space-agent models")
    import delegation
    delegation.opencode_allow_only(launch.config, offered, keep)
    launch.env["OPENCODE_CONFIG_CONTENT"] = json.dumps(launch.config, separators=(",", ":"))
    if set(_offered(launch)) != keep:
        raise HarnessError("OpenCode did not restrict its catalog to the selected lead and worker. Nothing was started.")
    return offered


def _offered_with_login(launch: OpenCodeLaunch, ask=_offered) -> list[str]:
    """What the session will be offered. A hosted provider's models appear only with its login present,
    which is lent for the length of the question; the session gets it again when it actually starts."""
    import opencode_auth
    with opencode_auth.login_lock(launch):
        # Session roots are reused. A previous keeper may not have cleaned up yet.
        if opencode_auth.owner_path(launch).exists():
            try:
                owner = int(opencode_auth.owner_path(launch).read_text())
                os.kill(owner, 0)
            except ProcessLookupError:
                pass
            except (ValueError, OSError):
                raise HarnessError("Cannot establish the owner of a prior OpenCode credential.") from None
            else:
                raise HarnessError("Another OpenCode process still owns the credential for this workspace.")
            opencode_auth.take_back(launch)
        if not opencode_auth.required(launch.choice):
            return ask(launch)
        try:
            opencode_auth.owner_path(launch).write_text(str(os.getpid()))
            opencode_auth.lend(launch)
            return ask(launch)
        finally:
            opencode_auth.take_back(launch)


def check_endpoint(choice: Choice) -> None:
    url = choice.provider["baseURL"].rstrip("/") + "/models"
    request = urllib.request.Request(url)
    if choice.api_key_env:
        request.add_header("Authorization", f"Bearer {os.environ.get(choice.api_key_env, '')}")
    model = choice.model.split("#")[0].split("/", 1)[1]
    try:
        with urllib.request.urlopen(request, timeout=5) as response:
            served = {m.get("id") for m in json.load(response).get("data", [])}
    except (OSError, ValueError, AttributeError) as e:
        status = f" (HTTP {e.code})" if isinstance(e, urllib.error.HTTPError) else ""
        raise HarnessError(f"The inference server for {choice.label} did not answer at {url}{status}. "
                           "Start it (LM Studio: Developer > Start Server) and try again.") from None
    if model not in served:
        raise HarnessError(f"The inference server at {url} does not serve '{model}'. It serves: "
                           f"{', '.join(sorted(str(s) for s in served)) or 'nothing'}.")


# --------------------------------------- unlock stamp, written by the live test only

def opencode_version(output: str) -> str:
    m = re.search(r"(\d+)\.(\d+)\.(\d+)", output)
    if not m or int(m.group(1)) != OPENCODE_MAJOR:
        raise HarnessError(f"Unsupported OpenCode version {output.strip()[:80]!r}: this backend was written against "
                           f"OpenCode {OPENCODE_MAJOR}.x and depends on its configuration precedence.")
    return m.group(0)


def stamp_path() -> Path:
    return state_root() / "opencode-enforcement.json"


def stamp_value(version: str) -> dict:
    files = [HERE / f for f in ("backends.py", "opencode_auth.py", "delegation.py", "space-agent",
                                "heldout", "invariants.py")]
    claude = HERE.parents[1] / ".claude"
    files += [claude / "settings.json", *(claude / "profiles" / f"{role}.json" for role in OPENCODE_ROLES)]
    return {"opencode": version, "macos": platform.mac_ver()[0],
            "backend": hashlib.sha256(b"".join(f.read_bytes() for f in files)).hexdigest()}


def stamp_problem(version: str | None = None) -> str | None:
    """Why OpenCode sessions are locked, or None. Without a version, the version is not compared."""
    how = ("Run the live enforcement test in a normal terminal (not inside an agent session):\n"
           "  SPACE_AGENT_LIVE_OPENCODE=1 python3 -m unittest discover -s tools/harness/tests -p 'test_backends.py' "
           "-k LiveOpenCode -v")
    try:
        recorded = json.loads(stamp_path().read_text())
    except (OSError, ValueError):
        return f"OpenCode sessions are locked: permission enforcement has not been verified on this machine. {how}"
    expected = stamp_value(version or recorded.get("opencode", ""))
    changed = sorted(k for k, v in expected.items() if recorded.get(k) != v)
    if changed:
        return f"OpenCode sessions are locked: {', '.join(changed)} changed since enforcement was last verified. {how}"
    return None


def write_stamp(version: str) -> None:
    stamp_path().parent.mkdir(parents=True, exist_ok=True)
    stamp_path().write_text(json.dumps(stamp_value(version), indent=2) + "\n")


# ------------------------------------------------------------------- model listing

def describe_models(repo: Path, provider: str | None = None) -> str:
    """The `space-agent models` table. OpenCode is asked what it offers, inside the sandbox."""
    lines = [f"{'alias':12} {'backend':9} {'model':44} status"]
    locked = " (locked: run the live enforcement test)" if stamp_problem() else ""
    if provider is not None:
        if not re.fullmatch(r"[a-zA-Z0-9_-]+", provider):
            raise HarnessError("Specify an OpenCode provider ID, such as github-copilot.")
        choice = resolve_model(f"{provider}/discovery", "opencode", None, "", None)
        problems = check_static(choice)
        if problems:
            raise HarnessError(problems[0])
        launch = discovery_launch(repo, choice)
        cards = _offered_with_login(launch, lambda connected: _catalog(connected, set(),
                                                                     copilot_live=provider == "github-copilot"))
        selected = []
        for name, card in sorted(cards.items()):
            if not name.startswith(f"{provider}/"):
                continue
            variants = ", ".join(v["id"] for v in card.get("variants", []))
            tools = "tools" if card.get("capabilities", {}).get("tools") else "no tools"
            selected.append(f"{name}  ({tools}" + (f"; variants: {variants}" if variants else "") + ")")
        return "\n".join(selected) if selected else f"OpenCode listed no models for {provider}."
    for alias, entry in registry().items():
        try:
            choice = resolve_model(alias, None, None, "", None)
        except HarnessError:
            lines.append(f"{alias:12} {entry['backend']:9} {'-':44} not configured in {local_config_path()}")
            continue
        if choice.backend == "claude":
            found = shutil.which(os.environ.get("SPACE_AGENT_CLAUDE", "claude"))
            status = "claude installed" if found else "claude not found"
        else:
            status = _availability(repo, choice) + locked
        lines.append(f"{alias:12} {choice.backend:9} {choice.model:44} {status}")
    lines += ["", "Provider catalog: space-agent models PROVIDER",
              "Raw IDs: --backend opencode --model provider/model[#variant]"]
    return "\n".join(lines)


def discovery_launch(repo: Path, choice: Choice) -> OpenCodeLaunch:
    key = "models-" + hashlib.sha256(choice.model.split("/", 1)[0].encode()).hexdigest()[:12]
    root = session_root(repo, key)
    launch = plan_opencode({}, choice, repo, root / "tmp", "none", key, root, None)
    launch.profile_path = root / "models.sb"
    launch.cmd = opencode_command(launch.profile_path, choice, None)
    prepare_dirs(launch)
    return launch


def _availability(repo: Path, choice: Choice) -> str:
    problems = check_static(choice)
    if problems:
        return problems[0]
    try:
        launch = discovery_launch(repo, choice)
        if choice.provider:
            check_endpoint(choice)
        offered = _offered_with_login(
            launch, (lambda connected: _catalog(connected, set(), copilot_live=True))
            if choice.model.startswith("github-copilot/") else _offered)
    except HarnessError as e:
        if "login" in str(e):
            return str(e)
        return "server not reachable or model not served" if "inference server" in str(e) else "could not ask OpenCode"
    return "available" if choice.model.split("#")[0] in offered else "not offered by OpenCode"


# --------------------------------------------- what kind of session ran here last

def backend_of(row: dict) -> str:
    return row.get("backend", "claude")  # rows from before backends existed
