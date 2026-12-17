"""The optional read-only `scout` subagent, for both backends (space-agent --worker).

The subagent itself is each backend's native facility. What this module adds is the restrictions,
because neither backend's defaults are enough. Observed on Claude Code 2.1.351 and OpenCode 2.5.1:

- Both let the lead pass a `model` argument when it spawns a subagent, which overrides the model in
  the agent's definition (on Claude Code also CLAUDE_CODE_SUBAGENT_MODEL). Claude Code: a PreToolUse
  hook refuses the argument. OpenCode has no hooks: every model except the lead's and the worker's
  is marked deprecated, which makes OpenCode refuse to resolve it.
- A Claude Code hook that crashes does not block the call unless it exits with status 2.
- Claude Code subagents get the Agent tool by default; OpenCode's can write. Both are removed.

A subagent inherits its parent's deny rules and runs in its parent's process tree. That it is
actually confined is what the two live enforcement tests show.
"""

from __future__ import annotations

import hashlib
import json
import os
import platform
import re
import shlex
import shutil
import subprocess
import sys
from pathlib import Path

import backends
from harness_lib import HarnessError

NAME = "scout"
ROLES = ("planner", "implementer", "verifier", "roadmap")
READ_ONLY_ROLES = frozenset(("verifier", "roadmap"))
MAX_TURNS = 15

DESCRIPTION = ("Investigator on the configured worker model, with its own context. Use it when answering a question "
               "means reading a lot that you will not need afterwards.")
PROMPT = """You investigate one question for the agent that called you, who owns all decisions and all changes.

- Do not modify anything: no edits, no commits, no commands that write to the repository. Use the available search and read tools.
- Search before reading, and read the relevant parts of files rather than whole files.
- Stay within the question. If it cannot be answered in about ten tool calls, report what you have.
- Never state an API, signature or behavior you did not see in a file or a source. Say what you did not check.

Reply with at most 400 words, no code dumps:
1. Answer.
2. Evidence: file:line or URL for each claim.
3. Not checked or uncertain: anything the caller should verify."""

LEAD_NOTE = f""" You can delegate investigation to the `{NAME}` subagent, which runs on the configured worker model and cannot see this \
conversation. It is worth it when finding the answer takes much more reading than the answer itself: locating code, \
API or documentation research, feasibility checks, diagnosing a routine failure. It is not worth it for a file you \
already know you need, or a question of a few tool calls. Give it the question, the relevant paths, any contract \
requirement that bears on it and what to return. You decide the design and write the code; check any claim you will \
build on. If it fails or returns nothing, retry at most once with a narrower question, then do it yourself. Never pass \
it a model."""


# ------------------------------------------------------------------ choosing the worker

def resolve(flag: str | None, choice: backends.Choice, role: str) -> str | None:
    """Resolve the worker through the same registry as the lead, or None. Never substitutes."""
    if flag in (None, "none"):
        return None
    if role not in ROLES:
        raise HarnessError(f"--worker applies to the {' and '.join(ROLES)} roles; the {role} session does not delegate.")
    provider = "claude" if choice.backend == "claude" else choice.model.split("/", 1)[0]
    name = flag
    if flag == "auto":
        name = backends.workers().get(provider)
        if isinstance(name, dict):
            name = name.get("model", name.get("alias", name.get("id")))
        if not isinstance(name, str) or not name:
            raise HarnessError(f"No worker model is configured for '{provider}' (\"workers\" in tools/harness/models.json). "
                               "Name one with --worker MODEL, or drop --worker.")
    try:
        worker = backends.resolve_model(name, choice.backend, None, name, None)
    except HarnessError as exc:
        raise HarnessError(f"Invalid worker model '{name}': {exc}") from None
    model = worker.model
    if worker.backend != choice.backend:
        raise HarnessError(f"Worker '{name}' does not run on {choice.backend}. The worker uses the lead's backend and provider.")
    worker_provider = "claude" if worker.backend == "claude" else model.split("/", 1)[0]
    if worker_provider != provider:
        raise HarnessError(f"Worker '{model}' is not a model of the lead's provider '{provider}'. Delegation across "
                           "providers is not supported.")
    if worker.backend == "claude" and "/" in model:
        raise HarnessError(f"Worker '{model}' is not a Claude model.")
    if any(ref.split("#")[0] == "github-copilot/auto" for ref in (choice.model, model)):
        raise HarnessError("Copilot Auto cannot be used with --worker. Select fixed models for delegation.")
    return model


# ----------------------------------------------------------------------- Claude Code

HOOK = f'''"""PreToolUse hook written by space-agent: the only subagent this session may start is {NAME}, on its own model."""
import json, sys
call = json.load(sys.stdin)["tool_input"]
if call.get("subagent_type") != "{NAME}":
    reason = "space-agent: the only subagent available in this session is {NAME}."
elif "model" in call:
    reason = "space-agent: the {NAME} model is fixed for this session. Call it again without a model argument."
else:
    sys.exit(0)
print(reason, file=sys.stderr)
sys.exit(2)
'''


def claude_settings(settings: dict, hook_path: Path) -> dict:
    """`settings` with the delegation restrictions added. Workflow and Skill can start agents by other routes."""
    command = f"{shlex.quote(sys.executable)} -I {shlex.quote(str(hook_path))} || exit 2"  # a broken hook must block
    out = json.loads(json.dumps(settings))
    deny = out.setdefault("permissions", {}).setdefault("deny", [])
    deny += [t for t in ("Workflow", "Skill") if t not in deny]
    out.setdefault("hooks", {}).setdefault("PreToolUse", []).append(
        {"matcher": "Agent|Task", "hooks": [{"type": "command", "command": command}]})
    return out


def claude_flags(model: str, role: str = "implementer") -> list[str]:
    agent = {"description": DESCRIPTION, "prompt": PROMPT, "model": model, "maxTurns": MAX_TURNS,
             "tools": ["Read", "WebFetch", "WebSearch"] if role in READ_ONLY_ROLES
             else ["Read", "Bash", "WebFetch", "WebSearch"]}
    return ["--agents", json.dumps({NAME: agent}, separators=(",", ":"))]


def stamp_path() -> Path:
    return backends.state_root() / "claude-delegation.json"


def claude_version() -> str:
    binary = os.environ.get("SPACE_AGENT_CLAUDE", "claude")
    try:
        out = subprocess.run([binary, "--version"], capture_output=True, text=True, timeout=30,
                             stdin=subprocess.DEVNULL).stdout
    except (OSError, subprocess.TimeoutExpired):
        out = ""
    m = re.search(r"\d+\.\d+\.\d+", out)
    if not m:
        raise HarnessError(f"Could not read the version of {shutil.which(binary) or binary}; is Claude Code installed?")
    return m.group(0)


def stamp_value(version: str) -> dict:
    return {"claude": version, "macos": platform.mac_ver()[0],
            "delegation": hashlib.sha256(Path(__file__).read_bytes()).hexdigest()}


def stamp_problem() -> str | None:
    """Why delegation on Claude Code is locked, or None."""
    how = ("Run the live enforcement test in a normal terminal (not inside an agent session; it uses no model time):\n"
           "  SPACE_AGENT_LIVE_DELEGATION=1 python3 -m unittest discover -s tools/harness/tests -p 'test_delegation.py' "
           "-k LiveClaude -v")
    try:
        recorded = json.loads(stamp_path().read_text())
    except (OSError, ValueError):
        return f"Delegation on Claude Code is locked: it has not been verified on this machine. {how}"
    expected = stamp_value(claude_version())
    changed = sorted(k for k, v in expected.items() if recorded.get(k) != v)
    if changed:
        return f"Delegation on Claude Code is locked: {', '.join(changed)} changed since it was last verified. {how}"
    return None


def write_stamp(version: str) -> None:
    stamp_path().parent.mkdir(parents=True, exist_ok=True)
    stamp_path().write_text(json.dumps(stamp_value(version), indent=2) + "\n")


# -------------------------------------------------------------------------- OpenCode

def opencode_apply(config: dict, worker: str, role: str = "implementer") -> None:
    """Allow only the scout; read-only roles also lose shell access."""
    config["permissions"].append({"action": "subagent", "resource": NAME, "effect": "allow"})
    denied = ["subagent", "edit"]
    if role in READ_ONLY_ROLES or worker.startswith("github-copilot/"):
        denied.extend(("shell", "execute", "opencode_*"))
    config.setdefault("agents", {})[NAME] = {
        "mode": "subagent", "model": worker, "description": DESCRIPTION, "system": PROMPT, "steps": MAX_TURNS,
        "permissions": [{"action": a, "resource": "*", "effect": "deny"} for a in denied]}


def opencode_allow_only(config: dict, offered: list[str], keep: set[str]) -> None:
    """Disable every offered model outside `keep`, so that no model argument can select it."""
    providers = config.setdefault("providers", {})
    for model in offered:
        if "/" in model and model not in keep:
            provider, name = model.split("/", 1)
            providers.setdefault(provider, {}).setdefault("models", {}).setdefault(name, {})["disabled"] = True
