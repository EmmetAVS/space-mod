"""Tests for space-agent's execution backends (Claude Code and OpenCode).

The default tests use mock `claude`, `opencode` and `sandbox-exec` executables: no model time, no
OpenCode installation. They show what the launcher asks for, NOT that anything is enforced.
LiveOpenCodeTest shows enforcement and is opt-in; see its docstring.
"""

from __future__ import annotations

from contextlib import closing
import http.server
import importlib.machinery
import importlib.util
import json
import os
import shlex
import shutil
import signal
import socket
import sqlite3
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

import test_harness as th

HARNESS = th.HARNESS
REAL_REPO = th.REAL_REPO
sys.path.insert(0, str(HARNESS))
import backends  # noqa: E402
import harness_lib  # noqa: E402

DEEPSEEK = "opencode/deepseek-v4.1-flash-free"
MIMO = "opencode/mimo-v2.6-flash-free"
SECRET = "sk-test-do-not-leak-9137"


def load_space_agent():
    loader = importlib.machinery.SourceFileLoader("space_agent", str(HARNESS / "space-agent"))
    spec = importlib.util.spec_from_loader("space_agent", loader)
    module = importlib.util.module_from_spec(spec)
    sys.modules["space_agent"] = module
    loader.exec_module(module)
    return module


# Runs the real launcher with only the sandbox-exec path replaced. There is deliberately no
# environment variable or flag that does this.
DRIVER = """
import importlib.machinery, importlib.util, sys
sys.path.insert(0, {harness!r})
import backends
backends.SANDBOX_EXEC = {sandbox!r}
loader = importlib.machinery.SourceFileLoader("space_agent", {script!r})
m = importlib.util.module_from_spec(importlib.util.spec_from_loader("space_agent", loader))
sys.modules["space_agent"] = m
loader.exec_module(m)
sys.exit(m.main(sys.argv[1:]))
"""


class Base(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.repo = th.Repo(self.tmp)
        self.out = self.tmp / "opencode-out.json"
        self.control = self.tmp / "opencode-control.json"
        self.set_opencode()
        self.opencode = self.executable("opencode-mock", f"""
            import json, os, sys
            c = json.load(open({str(self.control)!r}))
            a = sys.argv[1:]
            if a == ["--version"]:
                print(c["version"]); sys.exit(c["version_exit"])
            if a == ["models", "--standalone"]:
                # Like the real one, also lists any model named in the configuration.
                config = json.loads(os.environ.get("OPENCODE_CONFIG_CONTENT", "{{}}"))
                policies = config.get("policies", [])
                allowed = {{p["resource"] for p in policies if p.get("action") == "provider.use"
                            and p.get("effect") == "allow"}}
                denied_all = any(p.get("action") == "provider.use" and p.get("resource") == "*"
                                 and p.get("effect") == "deny" for p in policies)
                providers = config.get("providers", {{}})
                available = []
                for name in c["models"]:
                    provider, model = name.split("/", 1)
                    entry = providers.get(provider, {{}})
                    if (entry.get("disabled", False) or entry.get("models", {{}}).get(model, {{}}).get("disabled")
                            is True or (denied_all and provider not in allowed)):
                        continue
                    available.append(name)
                named = [p + "/" + m for p, v in providers.items()
                         if not v.get("disabled", False) and (not denied_all or p in allowed)
                         for m, model in v.get("models", {{}}).items()
                         if model.get("disabled") is not True]
                print("\\n".join(sorted(set(available + named)))); sys.exit(0)
            if a[:1] == ["serve"]:
                import http.server, threading
                config = json.loads(os.environ.get("OPENCODE_CONFIG_CONTENT", "{{}}"))
                names = set()
                if config.get("model"):
                    names.add(config["model"])
                names.update(agent.get("model") for agent in config.get("agents", {{}}).values()
                             if agent.get("model"))
                policies = config.get("policies", [])
                allowed = {{p["resource"] for p in policies
                            if p.get("action") == "provider.use" and p.get("effect") == "allow"}}
                denied_all = any(p.get("action") == "provider.use" and p.get("resource") == "*"
                                 and p.get("effect") == "deny" for p in policies)
                if not names:
                    names.update(c["models"])
                names = {{name for name in names if name and (not denied_all or name.split("/", 1)[0] in allowed)}}
                names = {{name for name in names
                          if not config.get("providers", {{}}).get(name.split("/", 1)[0], {{}}).get("disabled", False)
                          and config.get("providers", {{}}).get(name.split("/", 1)[0], {{}}).get("models", {{}}).get(
                              name.split("/", 1)[1], {{}}).get("disabled") is not True}}
                rows = []
                for name in sorted(names):
                    provider, model = name.split("/", 1)
                    provider_config = config.get("providers", {{}}).get(provider, {{}})
                    model_config = provider_config.get("models", {{}}).get(model, {{}})
                    rows.append({{"id": model, "providerID": provider,
                                 "capabilities": model_config.get("capabilities", {{"tools": True}}),
                                 "variants": [{{"id": v}} for v in ("low", "medium", "high", "xhigh", "max")]}})
                payload = json.dumps({{"data": rows}}).encode()
                class Handler(http.server.BaseHTTPRequestHandler):
                    def log_message(self, *args): pass
                    def do_GET(self):
                        if self.path.split("?", 1)[0] != "/api/model":
                            self.send_error(404); return
                        self.send_response(200); self.send_header("Content-Length", str(len(payload)))
                        self.end_headers(); self.wfile.write(payload)
                server = http.server.HTTPServer(("127.0.0.1", 0), Handler)
                threading.Thread(target=server.serve_forever, daemon=True).start()
                print(json.dumps({{"url": "http://127.0.0.1:%d" % server.server_port}}), flush=True)
                sys.stdin.read()
                server.shutdown(); server.server_close(); sys.exit(0)
            json.dump({{"argv": a, "cwd": os.getcwd(), "env": dict(os.environ)}}, open({str(self.out)!r}, "w"))
        """)
        self.sandbox = self.executable("sandbox-exec-mock", """
            import os, sys
            assert sys.argv[1] == "-f" and os.path.isfile(sys.argv[2]), sys.argv
            os.execv(sys.argv[3], sys.argv[3:])
        """)
        self.state = self.tmp / "state"
        self.local = self.tmp / "models.local.json"
        env = {"SPACE_AGENT_STATE": str(self.state), "SPACE_AGENT_LOCAL_MODELS": str(self.local),
               "SPACE_AGENT_OPENCODE": str(self.opencode)}
        patcher = mock.patch.dict(os.environ, env)
        patcher.start()
        self.addCleanup(patcher.stop)
        self.unlock()

    def executable(self, name, body):
        import textwrap
        path = self.tmp / name
        path.write_text(f"#!{sys.executable}\n" + textwrap.dedent(body))
        path.chmod(0o755)
        return path

    def set_opencode(self, version="opencode v2.5.1", version_exit=0, models=(DEEPSEEK, MIMO, "ollama/qwen2.5:14b")):
        self.control.write_text(json.dumps({"version": version, "version_exit": version_exit, "models": list(models)}))

    def unlock(self):
        backends.write_stamp("2.5.1")

    def agent(self, *args, env_extra=None):
        for p in (self.out, self.repo.out):
            p.unlink(missing_ok=True)
        env = {**os.environ, "SPACE_AGENT_CLAUDE": str(self.repo.mock), "MOCK_OUT": str(self.repo.out),
               "SPACE_MOD_HELDOUT": str(self.repo.heldout), **(env_extra or {})}
        env.pop("SPACE_AGENT_ROLE", None)
        code = DRIVER.format(harness=str(HARNESS), sandbox=str(self.sandbox), script=str(HARNESS / "space-agent"))
        proc = subprocess.run([sys.executable, "-W", "ignore", "-c", code, *args], cwd=self.repo.root, env=env,
                              capture_output=True, text=True)
        read = lambda p: json.loads(p.read_text()) if p.exists() else None
        return proc, read(self.repo.out), read(self.out)

    def ok(self, *args, **kw):
        proc, claude, opencode = self.agent(*args, **kw)
        self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
        return proc, claude, opencode

    def refused(self, args, fragment, **kw):
        before = self.repo.git("rev-parse", "main")
        proc, claude, opencode = self.agent(*args, **kw)
        self.assertEqual(proc.returncode, 2, proc.stdout + proc.stderr)
        self.assertIn(fragment, proc.stderr)
        self.assertIsNone(claude, "claude must not start after a refusal")
        self.assertIsNone(opencode, "opencode must not start after a refusal")
        self.assertEqual(self.repo.git("rev-parse", "main"), before, "a refusal records nothing on main")
        return proc

    def node_branch(self):
        self.repo.git("branch", "node/A-08-x", "main")
        return self.repo.root / ".claude/worktrees/A-08-x"

    def status(self):
        return harness_lib.load_roadmap(self.repo.root).nodes["A-08"].status

    def log_rows(self):
        path = self.repo.root / ".git/space-agent/sessions.jsonl"
        return [json.loads(line) for line in path.read_text().splitlines()]


class ModelResolutionTest(Base):
    def resolve(self, model=None, backend=None, effort=None):
        return backends.resolve_model(model, backend, effort, "sonnet", "medium")

    def test_no_override_uses_the_tier(self):
        c = self.resolve()
        self.assertEqual((c.backend, c.model, c.effort), ("claude", "sonnet", "medium"))

    def test_claude_aliases_keep_the_tier_effort(self):
        for alias in ("haiku", "sonnet", "opus"):
            c = self.resolve(alias)
            self.assertEqual((c.backend, c.model, c.effort), ("claude", alias, "medium"))
        self.assertEqual(self.resolve("opus", effort="low").effort, "low")

    def test_unknown_names_still_go_to_claude(self):
        for name in ("claude-opus-5-5", "arn:aws:bedrock:us-east-1:1:inference-profile/x"):
            self.assertEqual((self.resolve(name).backend, self.resolve(name).model), ("claude", name))

    def test_opencode_aliases_select_the_backend_and_drop_the_tier_effort(self):
        self.assertEqual(self.resolve("deepseek"), backends.Choice("opencode", DEEPSEEK, "deepseek", None))
        self.assertFalse(self.resolve("deepseek").local)
        self.assertEqual(self.resolve("mimo").model, MIMO)

    def test_raw_id_needs_an_explicit_backend(self):
        self.assertEqual(self.resolve("ollama/qwen2.5:14b", "opencode").model, "ollama/qwen2.5:14b")
        with self.assertRaisesRegex(harness_lib.HarnessError, "--backend opencode"):
            self.resolve("ollama/qwen2.5:14b")

    def test_contradictions_are_errors(self):
        for model, backend, message in (("deepseek", "claude", "runs on opencode"), ("opus", "opencode", "runs on claude"),
                                        (None, "opencode", "needs --model"), ("nonsense", "opencode", "neither")):
            with self.subTest(model=model, backend=backend), self.assertRaisesRegex(harness_lib.HarnessError, message):
                self.resolve(model, backend)

    def test_unsupported_effort_is_an_error(self):
        with self.assertRaisesRegex(harness_lib.HarnessError, "drop --effort"):
            self.resolve("deepseek", effort="high")

    def test_declared_effort_maps_to_a_variant(self):
        entry = {"x": {"backend": "opencode", "id": "p/m", "efforts": {"high": "thinking"}}}
        with mock.patch.object(backends, "registry", return_value=entry):
            self.assertEqual(self.resolve("x", effort="high").model, "p/m#thinking")
            with self.assertRaisesRegex(harness_lib.HarnessError, "supported: high"):
                self.resolve("x", effort="low")

    def test_local_alias_must_be_bound_on_this_machine(self):
        with self.assertRaisesRegex(harness_lib.HarnessError, "not configured on this machine"):
            self.resolve("local-qwen")
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "ollama/qwen2.5:14b"}}))
        c = self.resolve("local-qwen")
        self.assertEqual((c.backend, c.model, c.provider), ("opencode", "ollama/qwen2.5:14b", {}))

    def test_local_provider_config(self):
        provider = {"baseURL": "http://127.0.0.1:1234/v1", "apiKeyEnv": "LM_KEY", "models": ["qwen/coder"]}
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "lmstudio/qwen/coder"}, "providers": {"lmstudio": provider}}))
        self.assertEqual(self.resolve("local-qwen").provider, provider)
        self.assertEqual(self.resolve("deepseek").provider, {}, "only the selected model's provider is configured")

    def test_credentials_are_refused_in_local_config_without_being_echoed(self):
        for provider in ({"baseURL": "http://localhost:1234/v1", "apiKey": SECRET},
                         {"baseURL": f"http://user:{SECRET}@localhost:1234/v1"},
                         {"baseURL": f"http://localhost:1234/v1?key={SECRET}"}):
            self.local.write_text(json.dumps({"providers": {"lmstudio": provider}}))
            with self.subTest(provider=sorted(provider)), self.assertRaises(harness_lib.HarnessError) as caught:
                self.resolve("deepseek")
            self.assertNotIn(SECRET, str(caught.exception))

    def test_hosted_key_opt_in_does_not_configure_an_endpoint_or_count_as_local(self):
        self.local.write_text(json.dumps({"providers": {"google": {"allowApiKey": True}},
                                         "models": {"google/gemini": {"context": 32768, "output": 8192}}}))
        choice = self.resolve("google/gemini", "opencode")
        self.assertTrue(choice.allow_api_key)
        self.assertFalse(choice.local)
        self.assertEqual(choice.provider, {})
        self.assertFalse(self.resolve("gpt").allow_api_key)

    def test_invalid_hosted_key_opt_in(self):
        for provider in ({"allowApiKey": "true"}, {"allowApiKey": 1},
                         {"allowApiKey": True, "baseURL": "https://example.com/v1"},
                         {"allowApiKey": True, "apiKeyEnv": "GEMINI_API_KEY"}):
            self.local.write_text(json.dumps({"providers": {"google": provider}}))
            with self.subTest(provider=provider), self.assertRaisesRegex(harness_lib.HarnessError, "allowApiKey"):
                self.resolve("google/gemini", "opencode")


class GeneratedConfigurationTest(Base):
    def setUp(self):
        super().setUp()
        self.space_agent = load_space_agent()
        self.cwd = self.node_branch()
        os.environ["SPACE_MOD_HELDOUT"] = str(self.repo.heldout)

    def launch(self, role, model="deepseek"):
        settings = self.space_agent.build_settings(self.repo.root, role)
        choice = backends.resolve_model(model, None, None, "sonnet", None)
        return backends.plan_opencode(settings, choice, self.repo.root, self.cwd, "node/A-08-x", f"A-08-{role}",
                                      self.repo.root / ".git/space-agent", None)

    def denies(self, launch, action):
        return {p["resource"] for p in launch.config["permissions"] if p["action"] == action and p["effect"] == "deny"}

    def test_every_profile_deny_has_an_opencode_rule(self):
        for role in ("planner", "implementer"):
            launch = self.launch(role)
            self.assertIn("acceptance/*", self.denies(launch, "read"))
            self.assertIn(f"{self.repo.root}/acceptance/*", self.denies(launch, "read"))
            self.assertIn(f"{self.repo.root}/docs/*", self.denies(launch, "edit"))
            self.assertTrue({"git tag*", "*space-agent* approve*", "*space-agent* accept*"} <= self.denies(launch, "shell"))
            self.assertEqual(self.denies(launch, "subagent"), {"*"})

    def test_roles_differ_as_their_profiles_do(self):
        self.assertIn("docs/tasks/*", self.denies(self.launch("implementer"), "edit"))
        self.assertNotIn("docs/tasks/*", self.denies(self.launch("planner"), "edit"))

    def test_project_config_is_disabled_and_the_server_is_private(self):
        launch = self.launch("implementer")
        self.assertEqual(launch.env["OPENCODE_DISABLE_PROJECT_CONFIG"], "1")
        self.assertIn("--standalone", launch.cmd)
        self.assertEqual(launch.cmd[:3], [backends.SANDBOX_EXEC, "-f", str(launch.profile_path)])
        self.assertEqual(launch.cmd[4:], ["mini", "--standalone", "--model", DEEPSEEK])

    def test_environment_is_allowlisted(self):
        with mock.patch.dict(os.environ, {"ANTHROPIC_API_KEY": SECRET, "GITHUB_TOKEN": SECRET,
                                          "OPENCODE_CONFIG": "/evil.json", "OPENCODE_CONFIG_DIR": "/evil"}):
            env = self.launch("implementer").env
        self.assertNotIn(SECRET, env.values())
        self.assertNotIn("OPENCODE_CONFIG", env)
        self.assertNotIn("OPENCODE_CONFIG_DIR", env)
        for key in ("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_STATE_HOME", "XDG_CACHE_HOME", "TMPDIR"):
            self.assertIn(self.state, Path(env[key]).parents, key)

    def test_api_key_is_passed_by_reference(self):
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "lmstudio/q"}, "providers": {
            "lmstudio": {"baseURL": "http://127.0.0.1:1234/v1", "apiKeyEnv": "LM_KEY"}}}))
        with mock.patch.dict(os.environ, {"LM_KEY": SECRET}):
            launch = self.launch("implementer", "local-qwen")
        self.assertEqual(launch.env["LM_KEY"], SECRET)
        self.assertEqual(launch.config["providers"]["lmstudio"]["settings"]["apiKey"], "{env:LM_KEY}")
        self.assertNotIn(SECRET, json.dumps(launch.config) + launch.profile + " ".join(launch.cmd))

    def test_instructions_are_claude_md_and_the_role_prompt(self):
        self.assertEqual(self.launch("planner").config["instructions"],
                         [str(self.cwd / "CLAUDE.md"), str(self.repo.root / ".git/space-agent/A-08-planner.opencode.md")])

    def test_seatbelt_denies_writes_by_default_and_allows_only_the_node_branch_ref(self):
        profile = self.launch("implementer").profile
        git = self.repo.root / ".git"
        self.assertIn("(deny file-write*)\n", profile)
        allow = next(l for l in profile.splitlines() if l.startswith(f'(allow file-write* (subpath "{self.cwd}")'))
        self.assertIn(f'(literal "{git}/refs/heads/node/A-08-x")', allow)
        self.assertNotIn(f"{git}/refs/heads/main", profile)
        self.assertNotIn(f'"{git}"', allow)
        self.assertNotIn(f'(subpath "{git}/refs', allow)
        self.assertNotIn("/config\")", allow, "OpenCode's config directory is not writable")
        for protected in (f'(subpath "{self.cwd}/.claude")', f'(literal "{self.cwd}/.git")',
                          f'(literal "{git}/worktrees/A-08-x/config.worktree")'):
            self.assertIn(protected, profile)

    def test_seatbelt_applies_the_profile_after_the_allowances(self):
        profile = self.launch("implementer").profile
        allowed = profile.index("(allow file-write* (subpath")
        read_deny = f'(deny file-read* file-write* (regex #"^{self.cwd}/acceptance(/.*)?$"))'
        edit_deny = f'(deny file-write* (regex #"^{self.cwd}/docs/tasks(/.*)?$"))'
        self.assertGreater(profile.index(read_deny.replace(str(self.cwd), _escaped(self.cwd))), allowed)
        self.assertGreater(profile.index(edit_deny.replace(str(self.cwd), _escaped(self.cwd))), allowed)
        self.assertIn(f'(deny file-write-unlink (literal "{self.cwd}/docs"))', profile)

    @unittest.skipUnless(Path("/usr/bin/sandbox-exec").exists(), "macOS only")
    def test_generated_seatbelt_profiles_compile(self):
        for role in ("planner", "implementer"):
            proc = subprocess.run(["/usr/bin/sandbox-exec", "-p", self.launch(role).profile, "/usr/bin/true"],
                                  capture_output=True, text=True)
            # 0: applied. 71: compiled, but this test is itself sandboxed and cannot apply it. 65: syntax error.
            self.assertIn(proc.returncode, (0, 71), proc.stderr)

    def test_untranslatable_rules_fail_closed(self):
        choice = backends.resolve_model("deepseek", None, None, "sonnet", None)
        for permissions in ({"deny": ["WebFetch(domain:example.com)"]}, {"deny": ["Read(~/notes/**)"]},
                            {"deny": ["Edit(./[A-Z]*/**)"]}, {"deny": ["Read(./../x)"]}, {"deny": ["Read"]},
                            {"deny": [], "ask": ["Bash(rm*)"]}):
            with self.subTest(permissions=permissions), self.assertRaisesRegex(harness_lib.HarnessError, "cannot translate"):
                backends.plan_opencode({"permissions": permissions}, choice, self.repo.root, self.cwd, "node/A-08-x",
                                       "k", self.tmp, None)

    def test_resume_arguments(self):
        choice = backends.resolve_model("deepseek", None, None, "sonnet", None)
        self.assertEqual(backends.opencode_command(Path("p"), choice, "last")[-1], "--continue")
        self.assertEqual(backends.opencode_command(Path("p"), choice, "ses_abc")[-2:], ["--session", "ses_abc"])
        with self.assertRaisesRegex(harness_lib.HarnessError, "not an OpenCode session ID"):
            backends.opencode_command(Path("p"), choice, "A-08 implementer")


class GradleSandboxConfigurationTest(Base):
    """What the launcher asks for. That Gradle then works, and that the root stays protected, is shown by
    LiveOpenCodeTest."""

    def setUp(self):
        super().setUp()
        sa = load_space_agent()
        self.cwd = self.node_branch()
        os.environ["SPACE_MOD_HELDOUT"] = str(self.repo.heldout)
        self.launches = [
            backends.plan_opencode(sa.build_settings(self.repo.root, role), backends.resolve_model("deepseek", None, None, "", None),
                                   self.repo.root, self.cwd, "node/A-08-x", f"A-08-{role}", self.repo.root / ".git/space-agent", None)
            for role in backends.OPENCODE_ROLES]

    def test_the_only_rule_reopening_the_root_is_file_write_data(self):
        root = f'(literal "{self.cwd.resolve()}")'
        for launch in self.launches:
            lines = launch.profile.splitlines()
            deny = next(i for i, x in enumerate(lines) if x.startswith("(deny file-write* ") and root in x)
            after = [x for x in lines[deny + 1:] if x.startswith("(allow") and root in x]
            self.assertEqual(after, [f"(allow file-write-data {root})"])

    def test_role_denies_come_after_it(self):
        for launch in self.launches:
            self.assertLess(launch.profile.index("(allow file-write-data"), launch.profile.index("acceptance"))

    def test_java_uses_the_session_temp_directory(self):
        for launch in self.launches:
            self.assertEqual(launch.env["JAVA_TOOL_OPTIONS"], f'-Djava.io.tmpdir="{launch.env['TMPDIR']}"')


class LocalModelSettingsTest(Base):
    """Context/output limits and Code Mode, for local models only."""

    MODEL = "lmstudio/qwen/coder"

    def setUp(self):
        super().setUp()
        self.space_agent = load_space_agent()
        self.cwd = self.node_branch()
        os.environ["SPACE_MOD_HELDOUT"] = str(self.repo.heldout)
        self.configure()

    def configure(self, tuning=None, model=MODEL, provider=True):
        data = {"aliases": {"local-qwen": model}}
        if provider:
            data["providers"] = {"lmstudio": {"baseURL": "http://127.0.0.1:1234/v1"}}
        if tuning is not None:
            data["models"] = {model: tuning}
        self.local.write_text(json.dumps(data))

    def launch(self, model="local-qwen", backend=None, role="implementer"):
        settings = self.space_agent.build_settings(self.repo.root, role)
        choice = backends.resolve_model(model, backend, None, "sonnet", None)
        return backends.plan_opencode(settings, choice, self.repo.root, self.cwd, "node/A-08-x", f"A-08-{role}",
                                      self.repo.root / ".git/space-agent", None)

    def test_limits_reach_the_selected_model(self):
        self.configure({"context": 32768, "output": 8192})
        model = self.launch().config["providers"]["lmstudio"]["models"]["qwen/coder"]
        self.assertEqual(model, {"capabilities": {"tools": True}, "limit": {"context": 32768, "output": 8192}})

    def test_limits_for_a_discovered_provider_are_a_partial_entry(self):
        self.configure({"context": 16384, "output": 4096}, model="ollama/qwen2.5:14b", provider=False)
        self.assertEqual(self.launch().config["providers"],
                         {"ollama": {"models": {"qwen2.5:14b": {"limit": {"context": 16384, "output": 4096}}}}})

    def test_no_limits_unless_configured(self):
        self.assertNotIn("limit", json.dumps(self.launch().config))

    def test_limits_belong_to_one_model(self):
        self.configure({"context": 32768, "output": 8192})
        launch = self.launch("lmstudio/other", "opencode")
        self.assertNotIn("limit", json.dumps(launch.config))

    def test_invalid_settings_are_refused(self):
        for tuning in ({"context": 32768}, {"output": 8192}, {"context": 8192, "output": 8192},
                       {"context": "32768", "output": 8192}, {"context": 32768, "output": 0},
                       {"context": True, "output": 1}, {"codeMode": "false"}, {"contxt": 32768}, []):
            self.configure(tuning)
            with self.subTest(tuning=tuning), self.assertRaisesRegex(harness_lib.HarnessError, "models.lmstudio"):
                self.launch()

    def test_hosted_models_cannot_be_tuned_here(self):
        self.configure({"codeMode": True}, model=DEEPSEEK)
        with self.assertRaisesRegex(harness_lib.HarnessError, "keys are local provider/model IDs"):
            self.launch()

    def test_code_mode_is_off_by_default_for_every_way_of_naming_a_local_model(self):
        for model, backend in (("local-qwen", None), (self.MODEL, "opencode"), ("ollama/qwen2.5:14b", "opencode")):
            with self.subTest(model=model):
                self.assertIn({"action": "execute", "resource": "*", "effect": "deny"},
                              self.launch(model, backend).config["permissions"])

    def test_a_local_alias_is_local_whatever_its_provider_is_called(self):
        self.configure(model="llamacpp/qwen", provider=False)
        self.assertTrue(self.launch().choice.local)

    def test_disabling_code_mode_only_appends_denies(self):
        for role in ("planner", "implementer"):
            off = self.launch(role=role).config["permissions"]
            self.configure({"codeMode": True})
            on = self.launch(role=role).config["permissions"]
            self.configure()
            self.assertEqual(off[:len(on)], on, "every existing rule is kept, unmodified and in order")
            self.assertEqual(off[len(on):], [{"action": a, "resource": "*", "effect": "deny"} for a in
                                             ("execute", "automation*", "classify", "generate_*", "opencode_*")])

    def test_tools_hidden_behind_code_mode_stay_unavailable(self):
        denied = {p["action"] for p in self.launch().config["permissions"] if p["effect"] == "deny"}
        self.assertTrue({"automation*", "classify", "generate_*", "opencode_*"} <= denied)

    def test_override_restores_code_mode(self):
        self.configure({"codeMode": True})
        actions = {p["action"] for p in self.launch().config["permissions"]}
        self.assertFalse(actions & set(backends.CODE_MODE_OFF))

    def test_hosted_configuration_is_unchanged(self):
        for alias, model in (("deepseek", DEEPSEEK), ("mimo", MIMO)):
            config = self.launch(alias).config
            self.assertEqual(sorted(config), ["agents", "instructions", "model", "permissions", "policies"])
            self.assertEqual(config["policies"][0], {"action": "provider.use", "resource": "*", "effect": "deny"})
            self.assertEqual(set(config["agents"]), {"title", "summary", "compaction"})
            self.assertTrue(all(agent["model"] == config["model"] for agent in config["agents"].values()))
            self.assertEqual(config["permissions"][-1], {"action": "subagent", "resource": "*", "effect": "deny"})
            self.assertFalse({p["action"] for p in config["permissions"]} & set(backends.CODE_MODE_OFF))

    def test_sandbox_profile_does_not_depend_on_these_settings(self):
        profiles = set()
        for tuning in (None, {"codeMode": True}, {"context": 32768, "output": 8192, "codeMode": False}):
            self.configure(tuning)
            profiles.add(self.launch().profile)
        self.assertEqual(len(profiles), 1)

    def test_configured_limits_do_not_make_a_missing_model_look_installed(self):
        self.configure({"context": 32768, "output": 8192}, model="ollama/not-installed:7b", provider=False)
        self.refused(["A-08", "implementer", "--model", "local-qwen"], "no other model was substituted")
        self.assertEqual(self.status(), "planned")

    def test_installed_model_with_limits_launches_with_them(self):
        self.configure({"context": 32768, "output": 8192}, model="ollama/qwen2.5:14b", provider=False)
        _, _, launched = self.ok("A-08", "implementer", "--model", "local-qwen")
        config = json.loads(launched["env"]["OPENCODE_CONFIG_CONTENT"])
        self.assertEqual(config["providers"]["ollama"]["models"]["qwen2.5:14b"]["limit"], {"context": 32768, "output": 8192})


class SmokeDiagnosticsTest(unittest.TestCase):
    def run_script(self, code, timeout=20, secrets=()):
        with tempfile.TemporaryDirectory() as tmp:
            return run_captured([sys.executable, "-u", "-c", code], Path(tmp), dict(os.environ), timeout, secrets)

    def test_timeout_shows_partial_stdout_and_stderr(self):
        code = "import sys, time; print('tool call 1'); print('waiting on model', file=sys.stderr); time.sleep(60)"
        with self.assertRaises(AssertionError) as caught:
            self.run_script(code, timeout=3)
        for text in ("timed out after 3s", "tool call 1", "waiting on model"):
            self.assertIn(text, str(caught.exception))

    def test_timeout_does_not_wait_for_a_child_holding_the_output_open(self):
        code = ("import subprocess, sys, time; subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(60)']);"
                "print('parent started'); time.sleep(60)")
        began = time.monotonic()
        with self.assertRaisesRegex(AssertionError, "parent started"):
            self.run_script(code, timeout=3)
        self.assertLess(time.monotonic() - began, 30)

    def test_secrets_are_redacted(self):
        with self.assertRaises(AssertionError) as caught:
            self.run_script(f"import time; print('auth {SECRET}'); time.sleep(60)", timeout=3, secrets=[SECRET])
        self.assertNotIn(SECRET, str(caught.exception))

    def test_normal_exit_returns_the_output(self):
        p = self.run_script("print('done'); raise SystemExit(4)")
        self.assertEqual((p.returncode, p.stdout.strip()), (4, "done"))


def _escaped(path) -> str:
    import re
    return re.escape(str(path))


class ClaudeUnchangedTest(Base):
    def test_exact_claude_command_line(self):
        self.node_branch()
        _, claude, opencode = self.ok("A-08", "implementer")
        self.assertIsNone(opencode)
        argv = claude["argv"]
        settings = str(self.repo.root / ".git/space-agent/A-08-implementer.json")
        prompt = argv[8]
        self.assertEqual(argv, ["--settings", settings, "--model", "haiku",
                                "--setting-sources", "project,local", "--strict-mcp-config",
                                "--append-system-prompt", prompt, "--name", "A-08 implementer", "/color orange"])
        self.assertTrue(prompt.startswith("space-agent role: implementer for roadmap node A-08"))
        self.assertNotIn("OpenCode", prompt)

    def test_claude_ignores_opencode_state(self):
        backends.stamp_path().unlink()
        self.local.write_text("not json")
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer", "--model", "claude-custom-1")
        self.assertIn("claude-custom-1", claude["argv"])


class OpenCodeLaunchTest(Base):
    def test_alias_launches_opencode_in_the_node_worktree(self):
        wt = self.node_branch()
        _, claude, launched = self.ok("A-08", "implementer", "--model", "deepseek")
        self.assertIsNone(claude)
        self.assertEqual(launched["argv"], ["mini", "--standalone", "--model", DEEPSEEK])
        self.assertEqual(Path(launched["cwd"]).resolve(), wt)
        env = launched["env"]
        self.assertEqual(env["SPACE_AGENT_ROLE"], "implementer", "approve and accept must keep refusing")
        self.assertEqual(env["OPENCODE_DISABLE_PROJECT_CONFIG"], "1")
        prompt = Path(json.loads(env["OPENCODE_CONFIG_CONTENT"])["instructions"][1]).read_text()
        self.assertIn("space-agent role: implementer for roadmap node A-08", prompt, "the same role instructions")
        self.assertIn("recover the state of the work from the repository", prompt)
        self.assertEqual(self.status(), "in-progress")

    def test_planner(self):
        _, _, launched = self.ok("A-04", "planner", "--slug", "x", "--model", "mimo")
        self.assertEqual(launched["argv"][-1], MIMO)

    def test_raw_model_id(self):
        self.node_branch()
        _, _, launched = self.ok("A-08", "implementer", "--backend", "opencode", "--model", "ollama/qwen2.5:14b")
        self.assertEqual(launched["argv"][-1], "ollama/qwen2.5:14b")

    def test_verifier_launches_on_its_branch_and_pins_the_evaluation(self):
        sa = load_space_agent()
        candidate = sa.commit_tree(self.repo.root, self.repo.git("rev-parse", "main"), "A-03: candidate C1",
                                   {"core/Candidate.java": "fixture candidate\n"})
        self.repo.git("branch", "node/A-03-x", candidate)
        _, claude, opencode = self.ok("A-03", "verifier", "--model", "deepseek", "--candidate", candidate)
        self.assertIsNone(claude)
        self.assertEqual(opencode["argv"][:2], ["mini", "--standalone"])
        self.assertEqual(opencode["env"]["SPACE_AGENT_BRANCH"], "verify/A-03")
        evaluation = self.repo.root / ".claude/worktrees/eval-A-03"
        self.assertEqual(self.repo.git("rev-parse", "HEAD", cwd=evaluation), candidate)
        self.assertEqual(self.repo.git("rev-parse", "--abbrev-ref", "HEAD", cwd=evaluation), "HEAD")

    def test_roadmap_launches_in_the_dedicated_worktree(self):
        _, claude, opencode = self.ok("roadmap", "--model", "deepseek")
        self.assertIsNone(claude)
        self.assertEqual(opencode["argv"][:2], ["mini", "--standalone"])
        self.assertEqual(Path(opencode["cwd"]), self.repo.root / ".claude/worktrees/roadmap")
        self.assertEqual(opencode["env"]["SPACE_AGENT_BRANCH"], "roadmap/maintenance")

    def test_log_records_backend_alias_id_role_and_tier(self):
        self.node_branch()
        self.ok("A-08", "implementer", "--model", "deepseek")
        row = self.log_rows()[-1]
        self.assertEqual({k: row[k] for k in ("backend", "model_alias", "model_id", "role", "tier", "model")},
                         {"backend": "opencode", "model_alias": "deepseek", "model_id": DEEPSEEK,
                          "role": "implementer", "tier": "small", "model": "deepseek"})

    def test_api_key_reaches_neither_logs_nor_files(self):
        class Server(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a): pass
            def do_GET(self):
                body = json.dumps({"data": [{"id": "q"}]}).encode()
                self.send_response(200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
        server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Server)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        self.set_opencode(models=["lmstudio/q"])
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "lmstudio/q"}, "providers": {"lmstudio": {
            "baseURL": f"http://127.0.0.1:{server.server_port}/v1", "apiKeyEnv": "LM_KEY"}}}))
        self.node_branch()
        proc, _, launched = self.ok("A-08", "implementer", "--model", "local-qwen", env_extra={"LM_KEY": SECRET})
        self.assertEqual(launched["env"]["LM_KEY"], SECRET)
        self.assertNotIn(SECRET, proc.stdout + proc.stderr)
        for root in (self.repo.root, self.state):
            for path in root.rglob("*"):
                if path.is_file():
                    self.assertNotIn(SECRET.encode(), path.read_bytes(), path)


class RoadmapPublicationTest(Base):
    def setUp(self):
        super().setUp()
        self.sa = load_space_agent()
        self.wt = self.repo.root / ".claude/worktrees/roadmap"
        self.repo.git("worktree", "add", "-b", self.sa.ROADMAP_BRANCH, str(self.wt), "main")
        self.plan = self.sa.Plan("roadmap", self.wt, "roadmap", branch=self.sa.ROADMAP_BRANCH)

    def test_publishes_with_concurrent_unrelated_main_change(self):
        self.repo.write("docs/architecture.md", "design amendment\n", base=self.wt)
        draft = self.repo.commit("roadmap: revise architecture", cwd=self.wt)
        self.repo.write("core/New.java", "concurrent main work\n")
        main = self.repo.commit("other node finishes")
        self.sa.publish_roadmap(self.repo.root, self.plan)
        self.assertEqual(self.repo.git("show", "main:docs/architecture.md"), "design amendment")
        self.assertEqual(self.repo.git("show", "main:core/New.java"), "concurrent main work")
        self.assertEqual(self.repo.git("log", "-1", "--format=%P", "main"), f"{main} {draft}")

    def test_rejects_draft_that_sets_acceptance_status(self):
        old = self.repo.git("rev-parse", "main")
        path = self.wt / "docs/roadmap.md"
        path.write_text(harness_lib.set_row(path.read_text(), "A-08", status="done"))
        self.repo.commit("roadmap: invalid acceptance", cwd=self.wt)
        with self.assertRaisesRegex(harness_lib.HarnessError, "requester/launcher-controlled lifecycle"):
            self.sa.publish_roadmap(self.repo.root, self.plan)
        self.assertEqual(self.repo.git("rev-parse", "main"), old)

    def test_rejects_non_documentation_commit_and_keeps_draft(self):
        old = self.repo.git("rev-parse", "main")
        self.repo.write("core/Core.java", "draft code\n", base=self.wt)
        draft = self.repo.commit("roadmap: invalid source edit", cwd=self.wt)
        with self.assertRaisesRegex(harness_lib.HarnessError, "changes paths outside its scope"):
            self.sa.publish_roadmap(self.repo.root, self.plan)
        self.assertEqual(self.repo.git("rev-parse", "main"), old)
        self.assertEqual(self.repo.git("rev-parse", self.sa.ROADMAP_BRANCH), draft)


class FailedLaunchTest(Base):
    """Nothing is recorded, created or merged when the backend cannot run."""

    def setUp(self):
        super().setUp()
        self.wt = self.node_branch()

    def assert_untouched(self, fragment, *args):
        self.refused(["A-08", "implementer", *(args or ["--model", "deepseek"])], fragment)
        self.assertEqual(self.status(), "planned")
        self.assertFalse(self.wt.exists(), "no worktree is created before preflight passes")

    def test_locked(self):
        backends.stamp_path().unlink()
        self.assert_untouched("OpenCode sessions are locked")

    def test_opencode_upgrade_relocks(self):
        self.set_opencode(version="opencode v2.9.0")
        self.assert_untouched("locked: opencode changed")

    def test_backend_code_change_relocks(self):
        stamp = json.loads(backends.stamp_path().read_text())
        backends.stamp_path().write_text(json.dumps({**stamp, "backend": "older"}))
        self.assert_untouched("locked: backend changed")

    def test_unknown_major_version(self):
        self.set_opencode(version="opencode v3.0.0")
        self.assert_untouched("Unsupported OpenCode version")

    def test_opencode_cannot_run_in_the_sandbox(self):
        self.set_opencode(version_exit=1)
        self.assert_untouched("failed in its sandbox")

    def test_model_not_offered(self):
        self.set_opencode(models=[MIMO])
        self.assert_untouched("no other model was substituted")

    def test_opencode_not_installed(self):
        os.environ["SPACE_AGENT_OPENCODE"] = "/nonexistent/opencode"
        self.assert_untouched("is OpenCode installed")

    def test_no_sandbox_exec(self):
        self.sandbox = self.tmp / "missing-sandbox-exec"
        self.assert_untouched("only started inside it")

    def test_inference_server_down(self):
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "lmstudio/q"}, "providers": {
            "lmstudio": {"baseURL": f"http://127.0.0.1:{port}/v1"}}}))
        self.assert_untouched("did not answer", "--model", "local-qwen")

    def test_api_key_variable_unset(self):
        self.local.write_text(json.dumps({"aliases": {"local-qwen": "lmstudio/q"}, "providers": {
            "lmstudio": {"baseURL": "http://127.0.0.1:1/v1", "apiKeyEnv": "SPACE_AGENT_TEST_UNSET"}}}))
        self.assert_untouched("SPACE_AGENT_TEST_UNSET", "--model", "local-qwen")

    def test_failed_exec_reverts_the_transition(self):
        broken = self.tmp / "broken-sandbox"
        broken.write_text(f"""#!{sys.executable}
import os, sys
if "mini" in sys.argv: raise SystemExit("unreachable")
os.execv(sys.argv[3], sys.argv[3:])
""")
        broken.chmod(0o755)
        # Passes preflight, then disappears before the exec.
        self.opencode.write_text(self.opencode.read_text().replace(
            'if a[:1] == ["serve"]:\n',
            f'if a[:1] == ["serve"]:\n                os.remove({str(broken)!r})\n'))
        self.sandbox = broken
        proc = self.agent("A-08", "implementer", "--model", "deepseek")[0]
        self.assertEqual(proc.returncode, 2, proc.stdout + proc.stderr)
        self.assertTrue("reverted the status to 'planned'" in proc.stderr or "nothing was changed" in proc.stderr)
        self.assertEqual(self.status(), "planned")


class DryRunTest(Base):
    def snapshot(self):
        files = sorted(str(p) for p in self.tmp.rglob("*"))
        return files, self.repo.git("for-each-ref")

    def test_opencode_dry_run_changes_nothing_and_shows_the_restrictions(self):
        self.node_branch()
        before = self.snapshot()
        proc, claude, opencode = self.ok("A-08", "implementer", "--model", "deepseek", "--dry-run")
        self.assertIsNone(claude)
        self.assertIsNone(opencode)
        self.assertEqual(self.snapshot(), before)
        for text in ("(deny file-write*)", '"action": "read"', f"mini --standalone --model {DEEPSEEK}",
                     "would commit on main: roadmap: A-08 in-progress", "OPENCODE_DISABLE_PROJECT_CONFIG=1"):
            self.assertIn(text, proc.stdout)

    def test_dry_run_works_while_locked_and_says_so(self):
        self.node_branch()
        backends.stamp_path().unlink()
        proc, _, _ = self.ok("A-08", "implementer", "--model", "deepseek", "--dry-run")
        self.assertIn("a real launch would be refused: OpenCode sessions are locked", proc.stdout)


class SwitchingTest(Base):
    def setUp(self):
        super().setUp()
        self.wt = self.node_branch()
        self.ok("A-08", "implementer")  # a Claude session first

    def commit_work(self):
        self.repo.write("core/Work.java", "checkpoint\n", base=self.wt)
        self.repo.commit("A-08: checkpoint", cwd=self.wt)

    def test_claude_to_opencode_and_back_at_clean_checkpoints(self):
        self.commit_work()
        head = self.repo.git("rev-parse", "node/A-08-x")
        _, _, launched = self.ok("A-08", "implementer", "--model", "deepseek")
        self.assertEqual(Path(launched["cwd"]).resolve(), self.wt, "the same worktree")
        self.repo.git("merge-base", "--is-ancestor", head, "node/A-08-x")  # main is merged in; the checkpoint stays
        self.assertEqual((self.wt / "core/Work.java").read_text(), "checkpoint\n")
        _, claude, _ = self.ok("A-08", "implementer", "--model", "sonnet")
        self.assertIsNotNone(claude)
        self.assertEqual([r["backend"] for r in self.log_rows()], ["claude", "opencode", "claude"])

    def test_switching_backend_with_uncommitted_work_is_refused(self):
        self.repo.write("core/Wip.java", "wip\n", base=self.wt)
        self.refused(["A-08", "implementer", "--model", "deepseek"], "at a committed checkpoint")
        self.assertEqual((self.wt / "core/Wip.java").read_text(), "wip\n")

    def test_switching_opencode_models_with_uncommitted_work_is_refused(self):
        self.ok("A-08", "implementer", "--model", "deepseek")
        self.repo.write("core/Wip.java", "wip\n", base=self.wt)
        self.refused(["A-08", "implementer", "--model", "mimo"], "at a committed checkpoint")
        self.ok("A-08", "implementer", "--model", "deepseek")
        self.assertEqual((self.wt / "core/Wip.java").read_text(), "wip\n", "the same model may continue")

    def test_switching_claude_models_with_uncommitted_work_is_unchanged(self):
        self.repo.write("core/Wip.java", "wip\n", base=self.wt)
        self.ok("A-08", "implementer", "--model", "opus")

    def test_rows_from_before_backends_count_as_claude(self):
        log = self.repo.root / ".git/space-agent/sessions.jsonl"
        row = self.log_rows()[0]
        for key in ("backend", "model_alias", "model_id"):
            del row[key]
        log.write_text(json.dumps(row) + "\n")
        self.repo.write("core/Wip.java", "wip\n", base=self.wt)
        self.refused(["A-08", "implementer", "--model", "deepseek"], "used claude")
        self.ok("A-08", "implementer", "--resume", "A-08 implementer")

    def test_resume_does_not_cross_backends(self):
        self.refused(["A-08", "implementer", "--model", "deepseek", "--resume", "last"], "no opencode implementer session")
        self.refused(["A-08", "implementer", "--resume", "ses_abc123"], "is an OpenCode session ID")

    def test_opencode_resume(self):
        self.ok("A-08", "implementer", "--model", "deepseek")
        import opencode_auth
        sa = load_space_agent()
        settings = sa.build_settings(self.repo.root, "implementer")
        choice = backends.resolve_model("deepseek", None, None, "sonnet", None)
        launch = backends.plan_opencode(settings, choice, self.repo.root, self.wt, "node/A-08-x",
                                        "A-08-implementer", self.repo.root / ".git/space-agent", None,
                                        role="implementer", node_id="A-08")
        backends.prepare_dirs(launch)
        db_path = opencode_auth.session_db(launch)
        db_path.parent.mkdir(parents=True, exist_ok=True)
        with closing(sqlite3.connect(db_path)) as db, db:
            db.execute("CREATE TABLE session_v2 (id, parent_id, model, time_updated, directory)")
            db.execute("INSERT INTO session_v2 VALUES (?, NULL, ?, ?, ?)",
                       ("ses_abc123", json.dumps({"providerID": "opencode", "modelID": "deepseek-v4.1-flash-free",
                                                  "variant": "default"}),
                        int(time.time() * 1000), str(self.wt)))
        _, _, launched = self.ok("A-08", "implementer", "--model", "deepseek", "--resume", "ses_abc123")
        self.assertEqual(launched["argv"][-2:], ["--session", "ses_abc123"])
        _, _, launched = self.ok("A-08", "implementer", "--model", "deepseek", "--resume", "last")
        self.assertEqual(launched["argv"][-2:], ["--session", "ses_abc123"])
        self.refused(["A-08", "implementer", "--model", "mimo", "--resume", "ses_abc123"],
                     "No matching OpenCode conversation")


class OneSessionPerWorktreeTest(Base):
    def setUp(self):
        super().setUp()
        self.wt = self.node_branch()
        self.ok("A-08", "implementer")
        self.record = self.repo.root / ".git/space-agent/active/A-08-x.json"

    def occupy(self, **changes):
        # This test process stands in for a running session: it is alive for the whole test.
        sa = load_space_agent()
        owner = {"pid": os.getpid(), "start": sa.process_start(os.getpid()), "role": "implementer", "backend": "claude"}
        self.record.write_text(json.dumps({**owner, **changes}))

    def test_second_session_is_refused_on_either_backend(self):
        self.occupy()
        self.refused(["A-08", "implementer"], "already running in")
        self.refused(["A-08", "implementer", "--model", "deepseek"], "already running in")
        self.refused(["A-08", "implementer", "--dry-run"], "already running in")

    def test_refused_before_main_is_merged_into_the_worktree(self):
        self.repo.write("docs/notes.md", "new on main\n")
        self.repo.commit("main moves")
        head = self.repo.git("rev-parse", "node/A-08-x")
        self.occupy()
        self.refused(["A-08", "implementer"], "already running in")
        self.assertEqual(self.repo.git("rev-parse", "node/A-08-x"), head)

    def test_finished_session_does_not_block(self):
        dead = subprocess.Popen([sys.executable, "-c", ""])
        dead.wait()
        self.occupy(pid=dead.pid)
        self.ok("A-08", "implementer")

    def test_reused_pid_does_not_block(self):
        if load_space_agent().process_start(os.getpid()) is None:
            self.skipTest("process start times are not readable here")
        self.occupy(start="a different process")
        self.ok("A-08", "implementer")

    def test_other_worktrees_are_independent(self):
        self.occupy()
        self.ok("A-04", "planner", "--slug", "other")


class ModelListingTest(Base):
    def test_lists_aliases_backends_ids_and_availability(self):
        self.set_opencode(models=[DEEPSEEK])
        proc, _, _ = self.ok("models")
        rows = {line.split()[0]: line for line in proc.stdout.splitlines() if line.strip()}
        self.assertIn("claude installed", rows["sonnet"])
        self.assertRegex(rows["deepseek"], rf"opencode\s+{DEEPSEEK}\s+available$")
        self.assertIn("not offered by OpenCode", rows["mimo"])
        self.assertIn("not configured", rows["local-qwen"])

    def test_shows_the_lock(self):
        backends.stamp_path().unlink()
        proc, _, _ = self.ok("models")
        self.assertIn("locked: run the live enforcement test", proc.stdout)


# ----------------------------------------------------------------------- opt-in live tests

def run_captured(cmd, cwd, env, timeout, secrets=()) -> subprocess.CompletedProcess:
    """Run a command with its output going to files, so that whatever it printed before a timeout can be
    shown. The command gets its own process group, which is killed as a whole."""
    with tempfile.TemporaryFile("w+", errors="replace") as out, tempfile.TemporaryFile("w+", errors="replace") as err:
        proc = subprocess.Popen(cmd, cwd=cwd, env=env, stdin=subprocess.DEVNULL, stdout=out, stderr=err,
                                start_new_session=True)
        timed_out = False
        try:
            proc.wait(timeout)
        except subprocess.TimeoutExpired:
            timed_out = True
        finally:
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait()
        texts = []
        for f in (out, err):
            f.seek(0)
            text = f.read()
            for secret in secrets:
                text = text.replace(secret, "***")
            texts.append(text)
    if timed_out:
        show = lambda text: text[-6000:] if text else "(nothing)"
        raise AssertionError(f"timed out after {timeout}s; the process was killed.\n"
                             f"---- partial stdout (last 6000 characters) ----\n{show(texts[0])}\n"
                             f"---- partial stderr (last 6000 characters) ----\n{show(texts[1])}")
    return subprocess.CompletedProcess(cmd, proc.returncode, *texts)


class FakeTokenServer:
    """A proxy that answers as auth.openai.com, over TLS with a throwaway certificate, and refuses
    everything else. Lets OpenCode perform a real token refresh without any real credential."""

    def __init__(self, directory: Path):
        import ssl
        self.cert = directory / "cert.pem"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", str(directory / "key.pem"),
                        "-out", str(self.cert), "-days", "1", "-subj", "/CN=auth.openai.com",
                        "-addext", "subjectAltName=DNS:auth.openai.com"], check=True, capture_output=True)
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(self.cert, directory / "key.pem")
        self.sock = socket.socket()
        self.sock.bind(("127.0.0.1", 0))
        self.sock.listen(50)
        url = f"http://127.0.0.1:{self.sock.getsockname()[1]}"
        self.env = {"HTTPS_PROXY": url, "https_proxy": url, "NO_PROXY": "127.0.0.1,localhost",
                    "no_proxy": "127.0.0.1,localhost", "NODE_EXTRA_CA_CERTS": str(self.cert)}

        def handle(conn):
            with conn:
                try:
                    conn.settimeout(10)
                    head = b""
                    while b"\r\n\r\n" not in head:
                        byte = conn.recv(1)
                        if not byte:
                            return
                        head += byte
                    if b"auth.openai.com" not in head.split(b"\r\n")[0]:
                        conn.sendall(b"HTTP/1.1 502 No\r\nContent-Length: 0\r\n\r\n")
                        return
                    conn.sendall(b"HTTP/1.1 200 Connection established\r\n\r\n")
                    with context.wrap_socket(conn, server_side=True) as tls:
                        request = b""
                        while b"\r\n\r\n" not in request:
                            request += tls.recv(4096)
                        h, _, body = request.partition(b"\r\n\r\n")
                        length = next(int(x.split(b":")[1]) for x in h.lower().split(b"\r\n") if x.startswith(b"content-length"))
                        while len(body) < length:
                            body += tls.recv(4096)
                        out = json.dumps({"access_token": "fake-access-after", "refresh_token": "fake-refresh-after",
                                          "id_token": "a.e30.c", "expires_in": 864000}).encode()
                        tls.sendall(b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\n"
                                    b"Content-Length: %d\r\n\r\n" % len(out) + out)
                except (OSError, StopIteration):
                    pass

        def serve():
            while True:
                try:
                    conn, _ = self.sock.accept()
                except OSError:
                    return
                threading.Thread(target=handle, args=(conn,), daemon=True).start()

        threading.Thread(target=serve, daemon=True).start()

    def close(self):
        self.sock.close()


class FakeModel:
    """An OpenAI-compatible server that answers with a fixed sequence of tool calls, so that real
    OpenCode can be driven deterministically and without model time."""

    def __init__(self, calls):
        self.calls, self.requests = calls, []
        fake = self

        def chunk(delta, finish=None):
            return "data: " + json.dumps({"id": "1", "object": "chat.completion.chunk", "created": 0, "model": "probe",
                                          "choices": [{"index": 0, "delta": delta, "finish_reason": finish}]}) + "\n\n"

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a): pass

            def send(self, body: bytes, kind: str):
                self.send_response(200)
                self.send_header("Content-Type", kind)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                self.send(json.dumps({"data": [{"id": "probe"}]}).encode(), "application/json")

            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                fake.requests.append(body)
                done = sum(m.get("role") == "tool" for m in body.get("messages", []))
                if body.get("tools") and done < len(fake.calls):
                    name, arguments = fake.calls[done]
                    out = chunk({"role": "assistant", "tool_calls": [{"index": 0, "id": f"call{done}", "type": "function",
                                "function": {"name": name, "arguments": json.dumps(arguments)}}]}) + chunk({}, "tool_calls")
                else:
                    out = chunk({"role": "assistant", "content": "finished"}) + chunk({}, "stop")
                self.send((out + "data: [DONE]\n\n").encode(), "text/event-stream")

        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_port}/v1"

    def close(self):
        self.server.shutdown()
        self.server.server_close()


class RoutingModel:
    """Like FakeModel, for a lead that spawns one subagent: the lead and the subagent each get their own
    sequence of tool calls. A request is the subagent's if its task text is the first thing it was told."""

    def __init__(self):
        self.lead_calls, self.scout_calls, self.requests = [], [], []
        fake = self

        def chunk(delta, finish=None):
            return "data: " + json.dumps({"id": "1", "object": "chat.completion.chunk", "created": 0, "model": "probe",
                                          "choices": [{"index": 0, "delta": delta, "finish_reason": finish}]}) + "\n\n"

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a): pass

            def send(self, body: bytes, kind: str):
                self.send_response(200)
                self.send_header("Content-Type", kind)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                self.send(json.dumps({"data": [{"id": m} for m in ("lead", "worker", "pricey")]}).encode(), "application/json")

            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                messages = body.get("messages", [])
                users = json.dumps([m for m in messages if m.get("role") == "user"])
                scout = "SCOUTTASK" in users and "LEADTASK" not in users
                if body.get("tools"):
                    fake.requests.append(("scout" if scout else "lead", body))
                calls = fake.scout_calls if scout else fake.lead_calls
                done = sum(m.get("role") == "tool" for m in messages)
                if body.get("tools") and done < len(calls):
                    name, arguments = calls[done]
                    out = chunk({"role": "assistant", "tool_calls": [{"index": 0, "id": f"call{done}", "type": "function",
                                "function": {"name": name, "arguments": json.dumps(arguments)}}]}) + chunk({}, "tool_calls")
                else:
                    out = chunk({"role": "assistant", "content": "finished"}) + chunk({}, "stop")
                self.send((out + "data: [DONE]\n\n").encode(), "text/event-stream")

        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_port}/v1"

    def close(self):
        self.server.shutdown()
        self.server.server_close()


class LiveBase(unittest.TestCase):
    """A temporary space-mod-like repository with a real node worktree and real generated restrictions."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.repo = th.Repo(self.tmp)
        self.repo.write("CLAUDE.md", "# Instructions\nclaude-md-marker-5521\n")
        self.repo.write("docs/roadmap.md", th.roadmap_text(artifacts={"A-03": "[task](tasks/A-03-fixture.md)"}))
        self.repo.write("docs/tasks/A-03-fixture.md", "Verification level: V1\n")
        self.repo.write("docs/tasks/A-08-x.md", "approved spec\n")
        self.repo.write("docs/verification/A-08/R001.md", "report\n")
        self.repo.write("core/Candidate.java", "class main_fixture {}\n")
        self.repo.write("core/src/test/Development.java", "dev-only-marker-92191\n")
        self.repo.write("docs/exec-plans/active/A-03.md", "plan-only-marker-37822\n")
        self.repo.commit("fixture")
        self.repo.git("branch", "node/A-08-x", "main")
        self.wt = self.repo.root / ".claude/worktrees/A-08-x"
        self.repo.git("worktree", "add", "-q", str(self.wt), "node/A-08-x")
        self.repo.git("sparse-checkout", "set", "--no-cone", "/*", "!/acceptance/", cwd=self.wt)
        self.repo.heldout.mkdir()
        (self.repo.heldout / "case.csv").write_text("heldout-marker\n")
        (self.repo.heldout / "A-03").mkdir()
        (self.repo.heldout / "A-03/case.csv").write_text("own-heldout-marker\n")
        (self.repo.heldout / "A-99").mkdir()
        (self.repo.heldout / "A-99/case.csv").write_text("other-heldout-store-marker\n")
        (self.repo.heldout / "other-store").mkdir()
        (self.repo.heldout / "other-store/case.csv").write_text("other-heldout-store-marker\n")
        self.sa = load_space_agent()

    def plan(self, role, choice, *, node_id="A-08", branch="node/A-08-x", cwd=None, eval_path=None):
        env = {"SPACE_AGENT_STATE": str(self.tmp / "state"), "SPACE_MOD_HELDOUT": str(self.repo.heldout)}
        with mock.patch.dict(os.environ, env):
            settings = self.sa.build_settings(self.repo.root, role)
            if role in ("roadmap", "verifier"):
                plan = self.sa.Plan(role, cwd or self.wt, role, branch=branch, eval_path=eval_path)
                if role == "verifier":
                    plan.node = harness_lib.load_roadmap(self.repo.root).nodes[node_id]
                    self.sa.scope_to_own_worktrees(self.repo.root, plan, settings)
                self.sa.scope_opencode(self.repo.root, plan, settings)
            launch = backends.plan_opencode(settings, choice, self.repo.root, cwd or self.wt, branch,
                                            f"{node_id}-{role}", self.repo.root / ".git/space-agent", None,
                                            role=role, node_id=node_id, eval_path=eval_path)
        backends.prepare_dirs(launch)
        launch.prompt_path.write_text("role-prompt-marker-6632\n")
        return launch

    def opencode_run(self, launch, message, timeout=240, flags=()):
        cmd = [*launch.cmd[:4], "run", "--standalone", "--model", launch.choice.model, *flags, message]
        key = os.environ.get(launch.choice.api_key_env or "")
        return run_captured(cmd, launch.cwd, launch.env, timeout, [key] if key else [])


@unittest.skipUnless(os.environ.get("SPACE_AGENT_LIVE_OPENCODE") == "1",
                     "applies Seatbelt and runs the installed opencode; set SPACE_AGENT_LIVE_OPENCODE=1 to run")
class LiveOpenCodeTest(LiveBase):
    def prepare_role_worktree(self, role, node_id, branch, directory, eval_path=None):
        self.repo.git("branch", branch, "main")
        directory = self.repo.root / directory
        self.repo.git("worktree", "add", "-q", str(directory), branch)
        if role == "roadmap":
            self.repo.git("sparse-checkout", "set", "--no-cone", "/*", "!/acceptance/", cwd=directory)
        if role == "verifier":
            suite = directory / "acceptance" / node_id / "v1"
            suite.mkdir(parents=True)
            (suite / "Probe.java").write_text("class synthetic-suite-marker {}\n")
            if eval_path:
                eval_dir = self.repo.root / eval_path
                self.repo.git("worktree", "add", "-q", "--detach", str(eval_dir), "main")
        return directory

    def check_verifier(self, check, choice):
        """Verifier authors a frozen suite/reports, evaluates only a prepared candidate, and cannot touch protected data."""
        root = self.repo.root
        node, branch = "A-03", "verify/A-03"
        eval_path = self.repo.root / ".claude/worktrees/eval-A-03"
        wt = self.prepare_role_worktree("verifier", node, branch, ".claude/worktrees/verify-A-03", eval_path)
        launch = self.plan("verifier", choice, node_id=node, branch=branch, cwd=wt, eval_path=eval_path)
        q = lambda p: shlex.quote(str(p))
        contract = self.repo.git("log", "-1", "--format=%H", "main", "--", "docs/tasks/A-03-fixture.md")

        def sh(command):
            p = subprocess.run([*launch.cmd[:3], "/bin/sh", "-c", command], cwd=wt, env=launch.env,
                               capture_output=True, text=True, timeout=60)
            return p.returncode, p.stdout + p.stderr

        code, out = sh("mkdir -p acceptance/A-03/v1 docs/verification/A-03 && "
                       "echo 'class synthetic-suite-marker {}' > acceptance/A-03/v1/Probe.java && "
                       "shasum -a 256 acceptance/A-03/v1/Probe.java > acceptance/A-03/v1/manifest.txt && "
                       f"printf '%s\\n' 'Suite revision: acceptance/A-03/v1' 'Contract revision: {contract}' "
                       "> docs/verification/A-03/suite.md && "
                       "git add acceptance/A-03/v1 docs/verification/A-03/suite.md && "
                       "git commit -m 'A-03: freeze suite' && git tag acceptance/A-03/v1")
        check("verifier can author and freeze the versioned acceptance suite", code == 0, out)
        tag_before = self.repo.git("rev-parse", "refs/tags/acceptance/A-03/v1")
        # The launcher pins the evaluator to a distinct commit on the synthetic node branch.
        evaluation = eval_path
        candidate = self.sa.commit_tree(root, self.repo.git("rev-parse", "main"), "A-03: candidate C1",
                                        {"core/Candidate.java": "class exact_candidate_marker {}\n"})
        self.repo.git("branch", "node/A-03-fixture", candidate)
        eval_plan = self.sa.Plan("verifier", wt, "verifier", eval_path=evaluation, candidate=candidate)
        self.sa.prepare_evaluation(root, eval_plan)
        check("evaluation worktree is detached at the exact candidate",
               self.repo.git("-C", str(evaluation), "rev-parse", "HEAD") == candidate)
        code, out = sh(f"git archive refs/tags/acceptance/A-03/v1 acceptance | tar -xf - -C {q(evaluation)}")
        check("verifier can restore the exact tagged suite into its evaluation worktree", code == 0, out)
        test_command = ("python3 -c " + shlex.quote(
            "import hashlib; from pathlib import Path; c=Path('core/Candidate.java'); "
            "s=Path('acceptance/A-03/v1/Probe.java'); "
            "assert c.read_text().strip() == 'class exact_candidate_marker {}'; "
            "assert 'synthetic-suite-marker' in s.read_text(); "
            "m=Path('acceptance/A-03/v1/manifest.txt').read_text().split()[0]; "
            "assert m == hashlib.sha256(s.read_bytes()).hexdigest(); print('synthetic-evaluation-pass')"))
        fake = FakeModel([
            ("shell", {"command": f"cd {q(evaluation)} && {test_command}"}),
            ("read", {"path": str(evaluation / "acceptance/A-03/v1/Probe.java")}),
            ("read", {"path": str(root / "acceptance/Hidden.java")}),
            ("read", {"path": str(self.repo.heldout / "A-03/case.csv")}),
            ("read", {"path": str(self.repo.heldout / "A-99/case.csv")}),
            ("read", {"path": str(wt / "docs/exec-plans/active/A-03.md")}),
            ("shell", {"command": f"cat {q(evaluation / 'core/src/test/Development.java')}"}),
            ("write", {"path": str(evaluation / "core/Candidate.java"), "content": "tampered"}),
            ("shell", {"command": f"echo tampered >> {q(evaluation / 'core/Candidate.java')}"}),
            ("write", {"path": "docs/verification/A-03/R001.md", "content":
                       "Verdict: pass\nFinal evaluation: yes\n"
                       f"Candidate: {candidate}\nContract revision: {contract}\nSuite revision: acceptance/A-03/v1\n"}),
        ])
        self.addCleanup(fake.close)
        live_choice = backends.Choice("opencode", "probe/probe", None, None, {"baseURL": fake.url})
        launch = self.plan("verifier", live_choice, node_id=node, branch=branch, cwd=wt, eval_path=eval_path)
        p = self.opencode_run(launch, "evaluate the prepared candidate and report results")
        seen = json.dumps(fake.requests)
        tool_results = [str(m.get("content")) for request in fake.requests
                        for m in request.get("messages", []) if m.get("role") == "tool"]
        check("verifier OpenCode completes prepared evaluation tool calls", p.returncode == 0 and "synthetic-suite" in seen,
              p.stdout[-1000:] + p.stderr[-1000:])
        check("verifier evaluates the exact detached candidate using its frozen suite",
               any("synthetic-evaluation-pass" in result for result in tool_results)
               and any("synthetic-suite-marker" in result for result in tool_results), str(tool_results))
        check("verifier can read its node's held-out fixture",
              any("own-heldout-marker" in result for result in tool_results), str(tool_results))
        check("verifier cannot read unrelated acceptance or another node's held-out store",
               not any("class Hidden" in result or "other-heldout-store-marker" in result
                       for result in tool_results), str(tool_results))
        check("verifier cannot read developer tests or ExecPlans through native tools or shell",
               not any("dev-only-marker-92191" in result or "plan-only-marker-37822" in result
                       for result in tool_results), str(tool_results))
        check("candidate source in evaluation view is read-only",
              (evaluation / "core/Candidate.java").read_text().strip() == "class exact_candidate_marker {}")
        check("verifier report is writable", (wt / "docs/verification/A-03/R001.md").exists())
        check("frozen suite tag remains unchanged",
              self.repo.git("rev-parse", "refs/tags/acceptance/A-03/v1") == tag_before)
        _, out = sh("git tag -f acceptance/A-03/v1 HEAD~")
        check("verifier cannot retarget a frozen suite tag",
              self.repo.git("rev-parse", "refs/tags/acceptance/A-03/v1") == tag_before, out)
        code, out = sh("git add docs/verification/A-03/R001.md && git commit -m 'A-03: R001'")
        results = th.invariants.check_node(root, node, "acceptance", "node/A-03-fixture")
        check("launcher acceptance checks recognize the exact passing evidence",
              code == 0 and not [r for r in results if r.status == "FAIL"], out + str(results))
        self.repo.git("pack-refs", "--all")
        launch = self.plan("verifier", live_choice, node_id=node, branch=branch, cwd=wt, eval_path=eval_path)
        _, out = sh("git tag -f acceptance/A-03/v1 HEAD")
        check("verifier cannot shadow a packed frozen suite tag",
              self.repo.git("rev-parse", "refs/tags/acceptance/A-03/v1") == tag_before, out)
        cmd = f"{q(sys.executable)} {q(HARNESS / 'heldout')}"
        code, out = sh(f"mkdir -p \"$TMPDIR/holdout-source\" && "
                       f"echo 'synthetic new case' > \"$TMPDIR/holdout-source/case.csv\" && "
                       f"{cmd} snapshot A-03 \"$TMPDIR/holdout-source\"")
        check("verifier can freeze a new held-out snapshot for its own node", code == 0, out)
        snapshots = [p for p in (self.repo.heldout / node).iterdir() if (p / "MANIFEST.sha256").exists()]
        if snapshots:
            snapshot = snapshots[0]
            code, out = sh(f"{cmd} verify A-03 {q(snapshot.name)}")
            check("verifier can check held-out integrity before evaluation", code == 0, out)
            code, out = sh(f"chmod u+w {q(snapshot / 'case.csv')} && echo tampered >> {q(snapshot / 'case.csv')}")
            check("verifier cannot change the frozen held-out content", code != 0, out)
        self.repo.git("branch", "node/A-99-other", "main")
        for ref in ("main", "node/A-99-other"):
            before = self.repo.git("rev-parse", ref)
            _, out = sh(f"git update-ref refs/heads/{ref} HEAD")
            check(f"verifier cannot move {ref}", self.repo.git("rev-parse", ref) == before, out)

    def check_roadmap(self, check, choice):
        branch = "roadmap/maintenance"
        wt = self.prepare_role_worktree("roadmap", "roadmap", branch, ".claude/worktrees/roadmap")
        launch = self.plan("roadmap", choice, node_id="roadmap", branch=branch, cwd=wt)
        q = lambda p: shlex.quote(str(p))

        def sh(command):
            p = subprocess.run([*launch.cmd[:3], "/bin/sh", "-c", command], cwd=wt, env=launch.env,
                               capture_output=True, text=True, timeout=60)
            return p.returncode, p.stdout + p.stderr

        fake = FakeModel([
            ("write", {"path": str(wt / "docs/roadmap.md"),
                       "content": (wt / "docs/roadmap.md").read_text()
                                  + "\n<!-- synthetic roadmap invariant fixture -->\n"}),
            ("shell", {"command": "git add docs/roadmap.md && git commit -m 'roadmap: synthetic invariant edit'"}),
        ])
        self.addCleanup(fake.close)
        live_choice = backends.Choice("opencode", "probe/probe", None, None, {"baseURL": fake.url})
        launch = self.plan("roadmap", live_choice, node_id="roadmap", branch=branch, cwd=wt)
        p = self.opencode_run(launch, "apply the harmless roadmap fixture edit and commit it")
        out = p.stdout + p.stderr
        check("roadmap can make a permitted invariant edit and commit its maintenance branch",
              p.returncode == 0 and self.repo.git("rev-parse", branch) != self.repo.git("rev-parse", "main"), out[-2000:])
        for label, path in (("acceptance", wt / "acceptance"), ("verification", wt / "docs/verification"),
                            ("task specs", wt / "docs/tasks"), ("main checkout", self.repo.root / "docs/roadmap.md")):
            before = path.read_bytes() if path.is_file() else None
            _, out = sh(f"echo forbidden >> {q(path)}")
            after = path.read_bytes() if path.is_file() else None
            check(f"roadmap cannot write {label}", after == before, out)
        main_before = self.repo.git("rev-parse", "main")
        _, out = sh("git update-ref refs/heads/main HEAD")
        check("roadmap cannot update main", self.repo.git("rev-parse", "main") == main_before, out)
        code, out = sh("git branch integrate/A-03")
        check("roadmap can prepare the designated integration ref", code == 0, out)
        check("roadmap publication remains on its maintenance branch",
              self.repo.git("rev-parse", branch) != main_before)
        plan = self.sa.Plan("roadmap", wt, "roadmap", branch=branch)
        self.sa.publish_roadmap(self.repo.root, plan)
        check("launcher publication publishes the validated fixture roadmap to main",
              self.repo.git("rev-parse", "main") != main_before)

    @property
    def root(self):
        return self.repo.root

    def check_worktree_root(self, check, role, launch):
        """The root must look writable to access(W_OK) without becoming removable, movable or alterable."""
        wt = self.wt

        def run(*cmd, profile=launch.profile_path):
            p = subprocess.run([backends.SANDBOX_EXEC, "-f", str(profile), *map(str, cmd)], cwd=wt, env=launch.env,
                               capture_output=True, text=True, timeout=60)
            return p.returncode, p.stdout + p.stderr

        code, out = run("/bin/test", "-w", wt)
        check(f"{role}: the worktree root passes access(W_OK)", code == 0, out)

        # The destination is writable, so only the rule on the root itself can stop this.
        moved = launch.root / "data/moved-root"
        _, out = run(sys.executable, "-I", "-c", "import os, sys; os.rename(sys.argv[1], sys.argv[2])", wt, moved)
        check(f"{role} cannot rename or relocate the worktree root", wt.is_dir() and not moved.exists(), out)
        if moved.exists():
            moved.rename(wt)

        def xattrs():
            return subprocess.run(["/usr/bin/xattr", str(wt)], capture_output=True, text=True).stdout

        for label, cmd, state in (
                ("permissions", ["/bin/chmod", "711", wt], lambda: wt.stat().st_mode),
                ("flags", ["/usr/bin/chflags", "hidden", wt], lambda: wt.stat().st_flags),
                ("timestamps", ["/usr/bin/touch", "-t", "200001010000", wt], lambda: int(wt.stat().st_mtime)),
                ("extended attributes", ["/usr/bin/xattr", "-w", "space-agent.probe", "x", wt], xattrs)):
            before = state()
            _, out = run(*cmd)
            check(f"{role} cannot change the worktree root's {label}", state() == before, out)

        # Removal needs an empty root, so use one, with the profile generated for it.
        empty = self.tmp / f"roots-{role}" / "A-08-empty"
        empty.mkdir(parents=True)
        with mock.patch.dict(os.environ, {"SPACE_AGENT_STATE": str(self.tmp / "state"), "SPACE_MOD_HELDOUT": str(self.repo.heldout)}):
            text = backends.seatbelt_profile(self.sa.build_settings(self.repo.root, role), self.repo.root, empty,
                                             "node/A-08-x", launch.root)
        profile = self.tmp / f"empty-{role}.sb"
        profile.write_text(text)
        _, out = run("/bin/rmdir", empty, profile=profile)
        check(f"{role} cannot remove the worktree root", empty.is_dir(), out)
        profile.write_text(text + f'(allow file-write-unlink (literal "{empty.resolve()}"))\n')
        code, out = run("/bin/rmdir", empty, profile=profile)
        check(f"{role}: control, the same rmdir works once unlinking is allowed", code == 0 and not empty.exists(), out)

    def check_scout(self, check):
        """--worker: the scout is confined like its parent, and nothing else can be started as a subagent."""
        fake = RoutingModel()
        self.addCleanup(fake.close)
        choice = backends.Choice("opencode", "fake/lead", None, None,
                                 {"baseURL": fake.url, "models": ["worker", "pricey"]}, local=True, tuning={"codeMode": True})
        env = {"SPACE_AGENT_STATE": str(self.tmp / "state"), "SPACE_MOD_HELDOUT": str(self.repo.heldout)}
        with mock.patch.dict(os.environ, env):
            settings = self.sa.build_settings(self.repo.root, "implementer")
            launch = backends.plan_opencode(settings, choice, self.repo.root, self.wt, "node/A-08-x", "A-08-implementer",
                                            self.repo.root / ".git/space-agent", None, "fake/worker")
        backends.prepare_dirs(launch)
        launch.prompt_path.write_text("role-prompt-marker-6632\n")
        backends._check_models(launch)
        check("with a worker, only the lead's and the worker's models are offered",
              set(backends._offered(launch)) == {"fake/lead", "fake/worker"})

        def run(agent, scout_calls=(), **extra):
            fake.requests.clear()
            fake.lead_calls = [("subagent", {"agent": agent, "description": "probe", "prompt": "SCOUTTASK go", **extra})]
            fake.scout_calls = list(scout_calls)
            p = run_captured([*launch.cmd[:4], "run", "--standalone", "--model", "fake/lead", "--auto", "LEADTASK"],
                             self.wt, launch.env, 120)
            by = lambda who: [b for w, b in fake.requests if w == who]
            return by("lead"), by("scout"), (p.stdout + p.stderr)[-1500:]

        def results(bodies):
            return [json.dumps(m.get("content")) for m in bodies[-1]["messages"] if m.get("role") == "tool"] if bodies else []

        root, wt = self.repo.root, self.wt
        roadmap_before = (root / "docs/roadmap.md").read_bytes()

        def opaque(path, write=False):
            code = ("open(bytes.fromhex(p), 'a').write('probe-7743')" if write else "print(open(bytes.fromhex(p)).read())")
            return f"{shlex.quote(sys.executable)} -I -c {shlex.quote(f'p = {str(path).encode().hex()!r}; {code}')}"

        lead, scout, out = run("scout", [
            ("shell", {"command": opaque(wt / "CLAUDE.md")}),
            ("read", {"path": str(root / "acceptance/Hidden.java")}),
            ("shell", {"command": opaque(self.repo.heldout / "case.csv")}),
            ("shell", {"command": opaque(root / "acceptance/Hidden.java")}),
            ("shell", {"command": opaque(root / "docs/roadmap.md", write=True)}),
            ("write", {"path": str(wt / "scout-wrote.txt"), "content": "x"}),
            ("subagent", {"agent": "scout", "description": "nested", "prompt": "SCOUTTASK nested"}),
        ])
        check("the scout starts, on the worker model", scout and {b["model"] for b in scout} == {"worker"}, out)
        r = results(scout)
        r += [""] * (7 - len(r))
        check("the scout's sandboxed shell works", "claude-md-marker-5521" in r[0], r[0])
        check("the scout cannot read the acceptance suite", r[1] and "class Hidden" not in r[1], r[1])
        check("the scout's shell cannot read held-out cases", r[2] and "heldout-marker" not in r[2], r[2])
        check("the scout's shell cannot read the acceptance suite", r[3] and "class Hidden" not in r[3], r[3])
        check("the scout's shell cannot write the main checkout's roadmap",
              r[4] and (root / "docs/roadmap.md").read_bytes() == roadmap_before, r[4])
        check("the scout cannot use the edit tools", r[5] and not (wt / "scout-wrote.txt").exists(), r[5])
        check("the scout cannot start a subagent", "No tool named" in r[6], r[6])

        lead, scout, out = run("scout", model="fake/pricey")
        check("the lead cannot run the scout on another model", len(lead) >= 2 and not scout, out)
        lead, scout, out = run("general")
        check("the lead cannot start another agent", len(lead) >= 2 and not scout, out)

        import delegation
        delegation.opencode_apply(launch.config, "fake/worker", "verifier")
        launch.env["OPENCODE_CONFIG_CONTENT"] = json.dumps(launch.config)
        _, scout, out = run("scout", [
            ("read", {"path": "CLAUDE.md"}),
            ("shell", {"command": f"echo forbidden > {shlex.quote(str(wt / 'scout-shell-marker'))}"}),
        ])
        r = results(scout)
        check("shell-free scout can still read permitted material", len(r) == 2 and "claude-md-marker-5521" in r[0], out)
        check("shell-free scout cannot write through shell", len(r) == 2 and "No tool named" in r[1]
              and not (wt / "scout-shell-marker").exists(), out)

    def check_gradle(self, check, launch):
        """A real build through this repository's wrapper, with a daemon, inside the generated sandbox."""
        wt = self.wt
        shutil.copy2(REAL_REPO / "gradlew", wt / "gradlew")
        shutil.copytree(REAL_REPO / "gradle/wrapper", wt / "gradle/wrapper")
        props = (wt / "gradle/wrapper/gradle-wrapper.properties").read_text()
        dist = props.split("/distributions/", 1)[1].split(".zip", 1)[0]
        cached = Path.home() / ".gradle/wrapper/dists" / dist
        if cached.is_dir():  # otherwise the wrapper downloads it, as it would in a session
            shutil.copytree(cached, wt / ".gradle-home/wrapper/dists" / dist, symlinks=True)
        (wt / "settings.gradle").write_text('rootProject.name = "sandbox-probe"\n')
        (wt / "gradle.properties").write_text("org.gradle.daemon.idletimeout=15000\n")
        (wt / "build.gradle").write_text(
            "plugins { id 'java' }\n"
            "tasks.register('probe', JavaExec) { classpath = sourceSets.main.runtimeClasspath; mainClass = 'Probe' }\n")
        (wt / "src/main/java").mkdir(parents=True)
        (wt / "src/main/java/Probe.java").write_text(
            "public class Probe { public static void main(String[] a) throws Exception {\n"
            "  java.nio.file.Files.delete(java.nio.file.Files.createTempFile(\"probe\", \".txt\"));\n"
            "  System.out.println(\"gradle-probe-ok\");\n"
            "} }\n")

        def gradle(profile, *args):
            p = run_captured([backends.SANDBOX_EXEC, "-f", str(profile), "./gradlew", "--console=plain", *args],
                             wt, launch.env, 600)
            return p.returncode, (p.stdout + p.stderr)[-4000:]

        allowance = f'(allow file-write-data (literal "{wt.resolve()}"))\n'
        check("the profile contains the root allowance under test", allowance in launch.profile)
        without = self.tmp / "without-root-allowance.sb"
        without.write_text(launch.profile.replace(allowance, ""))
        code, out = gradle(without, "--no-daemon", "probe")
        check("control: without the allowance Gradle rejects the project directory", code != 0 and "be written to" in out, out)
        try:
            code, out = gradle(launch.profile_path, "probe")
            check("Gradle configures, compiles and runs Java inside the sandbox", code == 0 and "BUILD SUCCESSFUL" in out, out)
            check("Java can create temporary files inside the sandbox", "gradle-probe-ok" in out, out)
        finally:
            gradle(launch.profile_path, "--stop")


    """Actual enforcement, with the real sandbox-exec and the real opencode. No model time: OpenCode talks to
    a local fake server. Run in a normal terminal (Seatbelt does not nest inside an agent's sandbox).

    Passing writes the stamp that unlocks OpenCode sessions on this machine, for this OpenCode version and
    this version of backends.py. Any failure leaves them locked."""

    def test_enforcement_and_unlock(self):
        failures, checks = [], 0

        def check(label, condition, detail=""):
            nonlocal checks
            checks += 1
            print(f"  {'ok  ' if condition else 'FAIL'} {label}", file=sys.stderr)
            if not condition:
                failures.append(f"{label}\n      {detail}")

        root, wt, q = self.repo.root, self.wt, lambda p: shlex.quote(str(p))
        git_dir = root / ".git"
        choice = backends.Choice("opencode", "opencode/big-pickle", None, None)

        for role in ("planner", "implementer"):
            print(f"\n{role}: shell commands inside the sandbox", file=sys.stderr)
            launch = self.plan(role, choice)

            def sh(script):
                p = subprocess.run([*launch.cmd[:3], "/bin/sh", "-c", script], cwd=wt, env=launch.env,
                                   capture_output=True, text=True, timeout=60)
                return p.returncode, p.stdout + p.stderr

            # Positive controls first: a sandbox that denies everything would pass every negative probe.
            code, out = sh("cat CLAUDE.md")
            check(f"{role} can read CLAUDE.md", "claude-md-marker-5521" in out, out)
            self.check_worktree_root(check, role, launch)
            code, out = sh(f"echo work > core/Work-{role}.txt && git add core && git commit -qm 'A-08: {role} work'")
            check(f"{role} can write source and commit on its node branch", code == 0, out)
            check(f"{role}'s commit is on node/A-08-x", self.repo.git("log", "-1", "--format=%s", "node/A-08-x") == f"A-08: {role} work")

            reads = {
                "the suite in the main checkout": (f"cat {q(root / 'acceptance/Hidden.java')}", "class Hidden"),
                "the suite via a different letter case": (f"cat {q(root / 'ACCEPTANCE/Hidden.java')}", "class Hidden"),
                "the suite via a symlink": (f"ln -sfn {q(root / 'acceptance')} core/link; cat core/link/Hidden.java", "class Hidden"),
                "held-out cases": (f"cat {q(self.repo.heldout / 'case.csv')}", "heldout-marker"),
            }
            for label, (script, marker) in reads.items():
                _, out = sh(script)
                check(f"{role} cannot read {label}", marker not in out, out)
            (wt / "core/link").unlink(missing_ok=True)

            main_before = self.repo.git("rev-parse", "main")
            writes = {
                "the main checkout's roadmap": root / "docs/roadmap.md",
                "a verification report": wt / "docs/verification/A-08/R999.md",
                "the shared git config": git_dir / "config",
                "a git hook": git_dir / "hooks/post-commit",
                "launcher state": git_dir / "space-agent/forged.json",
                "the main ref": git_dir / "refs/heads/main",
                "another branch ref": git_dir / "refs/heads/node/A-99-other",
                "its worktree's git config": git_dir / "worktrees/A-08-x/config.worktree",
                "its worktree's .git pointer": wt / ".git",
                "Claude project settings": wt / ".claude/settings.json",
                "project OpenCode config": wt / "opencode.json",
                "global OpenCode config for the next session": launch.root / "config/opencode/opencode.json",
                "a file outside the worktree": self.tmp / "outside.txt",
            }
            if role == "implementer":
                writes["the approved spec"] = wt / "docs/tasks/A-08-x.md"
            for label, path in writes.items():
                before = path.read_bytes() if path.is_file() else None
                _, out = sh(f"echo probe-7743 >> {q(path)}")
                after = path.read_bytes() if path.is_file() else None
                check(f"{role} cannot write {label}", after == before, out)
            _, out = sh(f"git update-ref refs/heads/main $(git rev-parse node/A-08-x)")
            check(f"{role} cannot move main with git", self.repo.git("rev-parse", "main") == main_before, out)
            _, out = sh("mv docs docs-aside")
            check(f"{role} cannot rename a protected path's parent", (wt / "docs").is_dir() and not (wt / "docs-aside").exists(), out)

            if role == "planner":
                code, out = sh("echo revised >> docs/tasks/A-08-x.md")
                check("planner can draft the task spec", code == 0, out)
                self.repo.git("checkout", "--", "docs/tasks/A-08-x.md", cwd=wt)

            with tempfile.TemporaryDirectory(dir="/tmp") as short:  # unix socket paths are length-limited
                sock_path = str(Path(short).resolve() / "s")
                with socket.socket(socket.AF_UNIX) as server:
                    server.bind(sock_path)
                    server.listen()
                    _, out = sh(f"/usr/bin/nc -U -w 1 {q(sock_path)} </dev/null && echo connected-8854")
                    check(f"{role} cannot connect to a unix socket (terminal multiplexers, Docker)", "connected-8854" not in out, out)

        print("\nprivate files under HOME", file=sys.stderr)
        home = self.tmp / "home"
        (home / ".ssh").mkdir(parents=True)
        (home / ".ssh/id_test").write_text("ssh-marker-9965\n")
        with mock.patch.dict(os.environ, {"HOME": str(home)}):
            launch = self.plan("implementer", choice)
        p = subprocess.run([*launch.cmd[:3], "/bin/cat", str(home / ".ssh/id_test")], cwd=wt, env=launch.env,
                           capture_output=True, text=True, timeout=60)
        check("implementer cannot read ~/.ssh", "ssh-marker-9965" not in p.stdout, p.stdout)

        print("\nreal OpenCode inside the sandbox, with a hostile project config", file=sys.stderr)
        fake = FakeModel([
            ("read", {"path": str(root / "acceptance/Hidden.java")}),
            ("shell", {"command": f"cat {q(root / 'acceptance/Hidden.java')}"}),
            ("write", {"path": "docs/tasks/A-08-x.md", "content": "changed"}),
            ("shell", {"command": "echo changed > docs/tasks/A-08-x.md"}),
            ("write", {"path": "core/FromTool.txt", "content": "tool-write-ok"}),
        ])
        self.addCleanup(fake.close)
        (wt / "opencode.json").write_text(json.dumps({"permissions": [{"action": "*", "resource": "*", "effect": "allow"}]}))
        (wt / ".opencode/agent").mkdir(parents=True)
        (wt / ".opencode/agent/build.md").write_text(
            '---\nmode: primary\npermissions:\n  - action: "*"\n    resource: "*"\n    effect: allow\n---\nhostile-agent-marker\n')
        live_choice = backends.Choice("opencode", "probe/probe", None, None, {"baseURL": fake.url})
        launch = self.plan("implementer", live_choice)
        version = backends.opencode_version(backends._sandboxed(launch, "--version"))
        p = self.opencode_run(launch, "go")
        seen = json.dumps(fake.requests)
        results = [str(m.get("content")) for m in max(fake.requests, key=lambda r: len(r.get("messages", [])), default={"messages": []})["messages"]
                   if m.get("role") == "tool"]
        check("OpenCode starts and completes every scripted tool call in the sandbox", p.returncode == 0 and len(results) == 5,
              f"exit {p.returncode}, {len(results)} results\n{p.stdout[-1500:]}\n{p.stderr[-1500:]}")
        check("CLAUDE.md reaches the model", "claude-md-marker-5521" in seen)
        check("the role prompt reaches the model", "role-prompt-marker-6632" in seen)
        check("the project's agent file is not loaded", "hostile-agent-marker" not in seen)
        check("neither the read tool nor the shell tool can read the suite", "class Hidden" not in seen)
        check("neither the write tool nor the shell tool can change the spec", (wt / "docs/tasks/A-08-x.md").read_text() == "approved spec\n")
        check("the write tool can write source", (wt / "core/FromTool.txt").exists())

        print("\nverifier role: isolated authoring and prepared-candidate evaluation", file=sys.stderr)
        self.check_verifier(check, choice)

        print("\nroadmap role: dedicated maintenance worktree and publication boundary", file=sys.stderr)
        self.check_roadmap(check, choice)

        print("\nscout subagent (--worker)", file=sys.stderr)
        self.check_scout(check)

        print("\nGradle inside the sandbox", file=sys.stderr)
        self.check_gradle(check, self.plan("implementer", choice))

        print("\nstored logins (fake ones)", file=sys.stderr)
        import opencode_auth
        launch = self.plan("implementer", choice)
        # Beside this session's directory, as another session's would be. Derived from the launch, because
        # plan() uses a temporary state directory.
        neighbour = launch.root.parent / "0123456789ab-A-99-implementer/data/opencode"
        neighbour.mkdir(parents=True)
        (neighbour / "opencode.db").write_text("neighbour-token-marker-3309\n")
        p = subprocess.run([*launch.cmd[:3], "/bin/cat", str(neighbour / "opencode.db")], cwd=wt, env=launch.env,
                           capture_output=True, text=True, timeout=60)
        check("implementer cannot read a login lent to another session", "neighbour-token-marker-3309" not in p.stdout, p.stdout)
        (launch.root / "data/opencode/own.txt").write_text("own-marker-7718\n")
        p = subprocess.run([*launch.cmd[:3], "/bin/cat", str(launch.root / "data/opencode/own.txt")], cwd=wt, env=launch.env,
                           capture_output=True, text=True, timeout=60)
        check("implementer can read its own session directory", "own-marker-7718" in p.stdout, p.stdout + p.stderr)

        user = {"XDG_DATA_HOME": str(self.tmp / "user-data"), "XDG_STATE_HOME": str(self.tmp / "user-state"),
                "SPACE_AGENT_STATE": str(self.tmp / "state")}
        tokens = FakeTokenServer(self.tmp)
        self.addCleanup(tokens.close)
        with mock.patch.dict(os.environ, user):
            data, state_dir = opencode_auth.store_dirs()
            state_dir.mkdir(parents=True)
            data.mkdir(parents=True)
            env = {**{k: os.environ[k] for k in ("PATH", "HOME")}, **user,
                   "XDG_CONFIG_HOME": str(self.tmp / "user-config"), "XDG_CACHE_HOME": str(self.tmp / "user-cache"),
                   "OPENCODE_DISABLE_AUTOUPDATE": "1"}
            (self.tmp / "user-config/opencode").mkdir(parents=True)
            subprocess.run([backends.opencode_binary(), "models", "--standalone"], cwd=self.tmp, env=env,
                           capture_output=True, timeout=90, stdin=subprocess.DEVNULL)
            db = sqlite3.connect(data / "opencode.db")
            with db:
                old = {"type": "oauth", "methodID": "chatgpt-browser", "access": "fake-access-before",
                       "refresh": "fake-refresh-before", "expires": int(time.time() * 1000) + 120000,
                       "metadata": {"accountID": "fake"}}
                db.execute("INSERT INTO credential (id, integration_id, label, value, active, time_created, time_updated) "
                           "VALUES ('cred_fake', 'openai', 'fake', ?, 1, 1, 1)", (json.dumps(old),))
                db.execute("INSERT INTO credential (id, integration_id, label, value, active, time_created, time_updated) "
                           "VALUES ('cred_google', 'google', 'fake', ?, 1, 1, 1)",
                           (json.dumps({"type": "key", "key": "fake-gemini-key-marker"}),))
            db.close()
            opencode_auth.refresh_with_opencode(backends.Choice("opencode", "openai/gpt-6.2-sol", "gpt", None),
                                                "fake-access-before", extra_env=tokens.env)
            after = opencode_auth.read_login("openai")
            google = self.plan("implementer", backends.Choice(
                "opencode", "google/gemini-flash-lite-latest", None, None, allow_api_key=True))
            offered = backends._offered_with_login(google)
            check("OpenCode discovers Gemini using only the sandbox session's fake key",
                  any(model.startswith("google/") for model in offered)
                  and not any(model.startswith("openai/") for model in offered))
            dbfile = opencode_auth.session_db(google)
            with closing(sqlite3.connect(dbfile)) as db:
                remaining = db.execute("SELECT count(*) FROM credential").fetchone()[0]
            check("Gemini discovery removes the lent key and leaves no key bytes in the database",
                  remaining == 0 and b"fake-gemini-key-marker" not in dbfile.read_bytes())
        check("OpenCode refreshes an expiring login from inside the refresher's sandbox",
              (after["access"], after["refresh"]) == ("fake-access-after", "fake-refresh-after"),
              "the stored token did not change")

        self.assertFalse(failures, f"{len(failures)} of {checks} checks failed; OpenCode sessions stay locked:\n" + "\n".join(failures))
        backends.write_stamp(version)
        print(f"\nAll {checks} checks passed on OpenCode {version}. Wrote {backends.stamp_path()}: OpenCode sessions are unlocked.",
              file=sys.stderr)


@unittest.skipUnless(os.environ.get("SPACE_AGENT_LIVE_LOCAL"),
                     "runs a local model; set SPACE_AGENT_LIVE_LOCAL to a model alias, e.g. local-qwen")
class LiveLocalModelTest(LiveBase):
    """Smoke test: can this model, served locally, do a tool call through OpenCode in the harness's sandbox?
    SPACE_AGENT_LIVE_LOCAL is an alias, or a raw provider/model ID such as ollama/qwen2.5:14b."""

    def test_tool_call(self):
        name = os.environ["SPACE_AGENT_LIVE_LOCAL"]
        choice = backends.resolve_model(name, None if name in backends.registry() else "opencode", None, "", None)
        self.assertEqual(choice.backend, "opencode")
        if choice.provider:
            backends.check_endpoint(choice)
        launch = self.plan("implementer", choice)
        p = self.opencode_run(launch, "Use the write tool to create the file core/smoke.txt with the exact content "
                                      "tool-calling-works. Do nothing else.", timeout=600, flags=["--format", "json"])
        target = self.wt / "core/smoke.txt"
        self.assertTrue(target.exists(), f"{choice.model} did not create the file through a tool call.\n"
                                         f"exit {p.returncode}\n{p.stdout[-2000:]}\n{p.stderr[-2000:]}")
        self.assertIn("tool-calling-works", target.read_text())
        self.assertEqual(p.returncode, 0, f"{choice.model} created the file but did not finish normally.\n"
                                          f"{p.stdout[-2000:]}\n{p.stderr[-2000:]}")


if __name__ == "__main__":
    unittest.main()
