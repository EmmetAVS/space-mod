"""Tests for lean node sessions, the scout subagent and `space-agent usage NODE-ID`.

The default tests use mock executables: they show what the launcher asks for, NOT that anything is
enforced. LiveClaudeDelegationTest shows enforcement and is opt-in; see its docstring. Delegation on
OpenCode is exercised by test_backends.LiveOpenCodeTest.
"""

from __future__ import annotations

import http.server
import json
import os
import shlex
import shutil
import sqlite3
import subprocess
import sys
import threading
import unittest
from pathlib import Path
from unittest import mock

import test_backends as tb
import test_harness as th

import backends
import delegation
import harness_lib
import usage

LUNA, SOL = "openai/gpt-6-luna", "openai/gpt-6.2-sol"


class Base(tb.Base):
    def setUp(self):
        super().setUp()
        self.config_dir = self.tmp / "claude-config"
        self.config_dir.mkdir()
        self.claude = self.executable("claude-versioned", f"""
            import os, sys
            if sys.argv[1:] == ["--version"]:
                print("9.9.9 (Claude Code)"); sys.exit(0)
            os.execv({str(self.repo.mock)!r}, ["claude", *sys.argv[1:]])
        """)
        patcher = mock.patch.dict(os.environ, {"CLAUDE_CONFIG_DIR": str(self.config_dir),
                                               "SPACE_AGENT_USAGE_WEIGHTS": str(self.tmp / "weights.json")})
        patcher.start()
        self.addCleanup(patcher.stop)

    def agent(self, *args, env_extra=None):
        return super().agent(*args, env_extra={"SPACE_AGENT_CLAUDE": str(self.claude), **(env_extra or {})})

    def verified(self):
        delegation.write_stamp("9.9.9")

    def settings_of(self, argv):
        return json.loads(Path(argv[argv.index("--settings") + 1]).read_text())


class LeanSessionTest(Base):
    def test_node_session_leaves_out_personal_settings_and_mcp_servers(self):
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer")
        argv = claude["argv"]
        self.assertEqual(argv[argv.index("--setting-sources") + 1], "project,local")
        self.assertIn("--strict-mcp-config", argv)

    def test_personal_keeps_them(self):
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer", "--personal")
        self.assertNotIn("--setting-sources", claude["argv"])
        self.assertNotIn("--strict-mcp-config", claude["argv"])

    def test_roadmap_session_is_unchanged(self):
        _, claude, _ = self.ok("roadmap")
        self.assertNotIn("--setting-sources", claude["argv"])
        self.assertNotIn("--strict-mcp-config", claude["argv"])

    def test_personal_is_refused_where_it_means_nothing(self):
        self.node_branch()
        self.refused(["A-08", "implementer", "--personal", "--model", "deepseek"], "--personal applies to Claude Code")
        self.refused(["roadmap", "--personal"], "--personal applies to Claude Code")

    def test_the_users_deny_and_ask_rules_are_kept_and_nothing_else(self):
        (self.config_dir / "settings.json").write_text(json.dumps({
            "permissions": {"deny": ["Read(~/diary/**)"], "ask": ["Bash(curl *)"], "allow": ["Bash(rm *)"],
                            "defaultMode": "bypassPermissions"},
            "env": {"TOKEN": tb.SECRET}}))
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer")
        settings = self.settings_of(claude["argv"])
        self.assertIn("Read(~/diary/**)", settings["permissions"]["deny"])
        self.assertIn("Read(./acceptance/**)", settings["permissions"]["deny"], "the role's own denies remain")
        self.assertEqual(settings["permissions"]["ask"], ["Bash(curl *)"])
        self.assertEqual(set(settings["permissions"]) - {"deny", "ask"}, set())
        self.assertNotIn(tb.SECRET, json.dumps(settings))

    def test_unreadable_user_settings_refuse_rather_than_drop_rules(self):
        (self.config_dir / "settings.json").write_text("{ not json")
        self.node_branch()
        self.refused(["A-08", "implementer"], "Cannot read the permission rules")

    def test_prompt_carries_the_nodes_roadmap_row(self):
        self.node_branch()
        row = harness_lib.node_row(self.repo.git("show", "main:docs/roadmap.md"), "A-08")
        self.assertIn("ID: A-08", row)
        _, claude, _ = self.ok("A-08", "implementer")
        prompt = claude["argv"][claude["argv"].index("--append-system-prompt") + 1]
        self.assertIn("ID: A-08", prompt)
        self.assertIn("do not read it whole", prompt)
        self.assertNotIn("ID: A-04", prompt)


class NodeRowTest(unittest.TestCase):
    TABLE = "| ID | Node | Status |\n|---|---|---|\n| A-01 | first | done |\n| A-02 | second | planned |\n"

    def test_row(self):
        self.assertEqual(harness_lib.node_row(self.TABLE, "A-02"), "ID: A-02\nNode: second\nStatus: planned")

    def test_missing(self):
        self.assertEqual(harness_lib.node_row(self.TABLE, "A-03"), "")


class ResolveWorkerTest(unittest.TestCase):
    claude = backends.Choice("claude", "sonnet", "sonnet", "medium")
    gpt = backends.Choice("opencode", SOL + "#medium", "gpt", "medium")

    def resolve(self, flag, choice, role="implementer"):
        return delegation.resolve(flag, choice, role)

    def test_off_by_default(self):
        self.assertIsNone(self.resolve(None, self.claude))
        self.assertIsNone(self.resolve("none", self.gpt))

    def test_auto_follows_the_leads_provider(self):
        self.assertEqual(self.resolve("auto", self.claude), "haiku")
        self.assertEqual(self.resolve("auto", self.gpt), LUNA)

    def test_explicit(self):
        self.assertEqual(self.resolve("sonnet", self.claude), "sonnet")
        self.assertEqual(self.resolve("openai/gpt-6.1-terra", self.gpt), "openai/gpt-6.1-terra")

    def test_no_worker_configured_for_the_provider(self):
        choice = backends.Choice("opencode", tb.DEEPSEEK, "deepseek", None)
        with self.assertRaisesRegex(harness_lib.HarnessError, "No worker model is configured for 'opencode'"):
            self.resolve("auto", choice)

    def test_no_cross_backend_or_cross_provider_workers(self):
        for flag, choice in (("haiku", self.gpt), ("deepseek", self.claude), ("deepseek", self.gpt),
                             ("openai/gpt-6-luna", self.claude), ("gpt-6-luna", self.gpt)):
            with self.subTest(flag=flag, lead=choice.model), self.assertRaises(harness_lib.HarnessError):
                self.resolve(flag, choice)

    def test_same_provider_local_worker_can_be_resolved(self):
        choice = backends.Choice("opencode", "ollama/qwen", "local-qwen", None, local=True)
        self.assertEqual(self.resolve("ollama/other", choice), "ollama/other")

    def test_copilot_worker_alias_and_cross_provider_rejection(self):
        copilot = backends.resolve_model("copilot-gpt", "opencode", None, "copilot-gpt", None)
        self.assertEqual(self.resolve("copilot-gpt", copilot), "github-copilot/gpt-6.2-sol")
        with self.assertRaisesRegex(harness_lib.HarnessError, "lead's provider 'github-copilot'"):
            self.resolve("gpt", copilot)

    def test_verifier_and_roadmap_are_supported(self):
        for role in ("verifier", "roadmap"):
            self.assertEqual(self.resolve("auto", self.claude, role), "haiku")

    def test_workers_is_not_a_model_alias(self):
        self.assertNotIn("workers", backends.registry())


class HookTest(unittest.TestCase):
    def run_hook(self, stdin: str, command=None):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "hook with space.py"
            path.write_text(delegation.HOOK)
            settings = delegation.claude_settings({}, path)
            line = settings["hooks"]["PreToolUse"][0]["hooks"][0]["command"]
            if command:
                line = command(line, path)
            return subprocess.run(["/bin/sh", "-c", line], input=stdin, capture_output=True, text=True).returncode

    def call(self, **tool_input):
        return self.run_hook(json.dumps({"tool_name": "Agent", "tool_input": tool_input}))

    def test_scout_is_allowed(self):
        self.assertEqual(self.call(subagent_type="scout", prompt="look"), 0)

    def test_any_model_argument_is_refused(self):
        for model in ("opus", "haiku", ""):
            self.assertEqual(self.call(subagent_type="scout", model=model), 2)

    def test_any_other_agent_is_refused(self):
        for kind in ("general-purpose", "Explore", "fork", "Scout", None):
            self.assertEqual(self.call(subagent_type=kind), 2)
        self.assertEqual(self.call(prompt="no type"), 2)

    def test_malformed_input_is_refused(self):
        for text in ("", "not json", "{}", "[]"):
            self.assertEqual(self.run_hook(text), 2, text)

    def test_missing_hook_script_is_refused(self):
        def without_script(line, path):
            path.unlink()
            return line
        self.assertEqual(self.run_hook("{}", without_script), 2)

    def test_missing_interpreter_is_refused(self):
        self.assertEqual(self.run_hook("{}", lambda line, path: line.replace(shlex.quote(sys.executable), "/nonexistent/python3", 1)), 2)

    def test_existing_settings_are_not_mutated(self):
        original = {"permissions": {"deny": ["Read(./x/**)"]}}
        out = delegation.claude_settings(original, Path("/tmp/h.py"))
        self.assertEqual(original, {"permissions": {"deny": ["Read(./x/**)"]}})
        self.assertEqual(out["permissions"]["deny"], ["Read(./x/**)", "Workflow", "Skill"])


class ClaudeWorkerLaunchTest(Base):
    def test_without_the_flag_nothing_about_subagents_changes(self):
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer")
        argv = claude["argv"]
        self.assertNotIn("--agents", argv)
        self.assertNotIn("hooks", self.settings_of(argv))
        self.assertNotIn("scout", argv[argv.index("--append-system-prompt") + 1])

    def test_locked_until_the_live_test_has_passed(self):
        self.node_branch()
        self.refused(["A-08", "implementer", "--worker", "auto"], "Delegation on Claude Code is locked")

    def test_relocked_by_a_claude_upgrade(self):
        delegation.write_stamp("9.9.8")
        self.node_branch()
        self.refused(["A-08", "implementer", "--worker", "auto"], "claude changed since it was last verified")

    def test_dry_run_works_while_locked_and_writes_nothing(self):
        self.node_branch()
        proc, claude, _ = self.ok("A-08", "implementer", "--worker", "auto", "--dry-run")
        self.assertIsNone(claude)
        self.assertIn("a real launch would be refused: Delegation on Claude Code is locked", proc.stdout)
        self.assertFalse((self.repo.root / ".git/space-agent/A-08-implementer.scout-hook.py").exists())

    def test_launch(self):
        self.verified()
        self.node_branch()
        _, claude, _ = self.ok("A-08", "implementer", "--worker", "auto")
        argv = claude["argv"]
        agents = json.loads(argv[argv.index("--agents") + 1])
        self.assertEqual(list(agents), ["scout"])
        self.assertEqual(agents["scout"]["model"], "haiku")
        self.assertEqual(agents["scout"]["maxTurns"], 15)
        self.assertEqual(agents["scout"]["tools"], ["Read", "Bash", "WebFetch", "WebSearch"])
        settings = self.settings_of(argv)
        self.assertLessEqual({"Workflow", "Skill", "Read(./acceptance/**)"}, set(settings["permissions"]["deny"]))
        self.assertIn("|| exit 2", settings["hooks"]["PreToolUse"][0]["hooks"][0]["command"])
        hook = self.repo.root / ".git/space-agent/A-08-implementer.scout-hook.py"
        self.assertEqual(hook.read_text(), delegation.HOOK)
        self.assertIn("`scout` subagent", argv[argv.index("--append-system-prompt") + 1])
        self.assertEqual(argv[-1], "/color orange")
        row = json.loads((self.repo.root / ".git/space-agent/sessions.jsonl").read_text().splitlines()[-1])
        self.assertEqual(row["worker"], "haiku")

    def test_inherited_subagent_model_is_replaced(self):
        self.verified()
        self.node_branch()
        proc, _, _ = self.ok("A-08", "implementer", "--worker", "auto", "--dry-run",
                             env_extra={"CLAUDE_CODE_SUBAGENT_MODEL": "opus"})
        self.assertIn("CLAUDE_CODE_SUBAGENT_MODEL=haiku", proc.stdout)


class OpenCodeWorkerTest(Base):
    def setUp(self):
        super().setUp()
        self.wt = self.node_branch()
        os.environ["SPACE_MOD_HELDOUT"] = str(self.repo.heldout)
        sa = tb.load_space_agent()
        choice = backends.Choice("opencode", tb.DEEPSEEK, "deepseek", None)
        plan = lambda worker: backends.plan_opencode(sa.build_settings(self.repo.root, "implementer"), choice, self.repo.root,
                                                     self.wt, "node/A-08-x", "A-08-implementer",
                                                     self.repo.root / ".git/space-agent", None, worker)
        self.without, self.launch = plan(None), plan(tb.MIMO)

    def test_no_worker_means_no_subagents_at_all(self):
        rules = [p for p in self.without.config["permissions"] if p["action"] == "subagent"]
        self.assertEqual(rules, [{"action": "subagent", "resource": "*", "effect": "deny"}])
        self.assertNotIn("scout", self.without.config["agents"])
        with self.fake_listing():
            backends._check_models(self.without)
        self.assertEqual(json.loads(self.without.env["OPENCODE_CONFIG_CONTENT"])["providers"],
                         {"openai": {"models": {"gpt-6.2-sol": {"disabled": True}}},
                          "opencode": {"models": {"big-pickle": {"disabled": True},
                                                  "mimo-v2.6-flash-free": {"disabled": True}}}})

    def test_only_the_scout_is_allowed_and_the_allow_comes_last(self):
        rules = [p for p in self.launch.config["permissions"] if p["action"] == "subagent"]
        self.assertEqual(rules, [{"action": "subagent", "resource": "*", "effect": "deny"},
                                 {"action": "subagent", "resource": "scout", "effect": "allow"}])

    def test_scout_definition(self):
        scout = self.launch.config["agents"]["scout"]
        self.assertEqual((scout["mode"], scout["model"], scout["steps"]), ("subagent", tb.MIMO, 15))
        self.assertEqual({(p["action"], p["effect"]) for p in scout["permissions"]}, {("subagent", "deny"), ("edit", "deny")})

    def test_read_only_role_denies_shell(self):
        config = {"permissions": [{"action": "subagent", "resource": "*", "effect": "deny"}]}
        delegation.opencode_apply(config, tb.MIMO, "verifier")
        self.assertEqual({(p["action"], p["effect"]) for p in config["agents"]["scout"]["permissions"]},
                         {("subagent", "deny"), ("edit", "deny"), ("shell", "deny"),
                          ("execute", "deny"), ("opencode_*", "deny")})

    def test_copilot_worker_denies_shell_and_code_mode_tools(self):
        config = {"permissions": [{"action": "subagent", "resource": "*", "effect": "deny"}]}
        delegation.opencode_apply(config, "github-copilot/gpt-6.2-sol")
        self.assertEqual({(p["action"], p["effect"]) for p in config["agents"]["scout"]["permissions"]},
                         {("subagent", "deny"), ("edit", "deny"), ("shell", "deny"),
                          ("execute", "deny"), ("opencode_*", "deny")})

    def test_model_restriction_uses_native_disabled_flag(self):
        config = {}
        delegation.opencode_allow_only(config, [SOL], {tb.MIMO})
        self.assertTrue(config["providers"]["openai"]["models"]["gpt-6.2-sol"]["disabled"])

    def test_seatbelt_profile_is_the_same_with_and_without(self):
        self.assertEqual(self.launch.profile, self.without.profile)

    def fake_listing(self, honour_deprecation=True):
        def offered(launch):
            config = json.loads(launch.env["OPENCODE_CONFIG_CONTENT"])
            gone = {f"{p}/{m}" for p, v in config.get("providers", {}).items()
                    for m, o in v.get("models", {}).items() if o.get("disabled") is True or o.get("status") == "deprecated"}
            every = [tb.DEEPSEEK, tb.MIMO, "opencode/big-pickle", SOL]
            return [m for m in every if not (honour_deprecation and m in gone)]
        return mock.patch.object(backends, "_offered", offered)

    def test_every_other_model_is_disabled(self):
        with self.fake_listing():
            backends._check_models(self.launch)
        config = json.loads(self.launch.env["OPENCODE_CONFIG_CONTENT"])
        self.assertEqual(config["providers"], {
            "opencode": {"models": {"big-pickle": {"disabled": True}}},
            "openai": {"models": {"gpt-6.2-sol": {"disabled": True}}}})

    def test_refused_if_catalog_is_not_restricted_to_exact_allowlist(self):
        with self.fake_listing(honour_deprecation=False), \
                self.assertRaisesRegex(harness_lib.HarnessError, "did not restrict its catalog"):
            backends._check_models(self.launch)

    def test_refused_if_the_worker_is_not_offered(self):
        with mock.patch.object(backends, "_offered", lambda launch: [tb.DEEPSEEK]), \
                self.assertRaisesRegex(harness_lib.HarnessError, f"does not offer the model '{tb.MIMO}'"):
            backends._check_models(self.launch)

    def test_no_worker_restricts_catalog_to_lead_only(self):
        with self.fake_listing():
            backends._check_models(self.without)
        self.assertTrue(self.without.config["providers"]["openai"]["models"]["gpt-6.2-sol"]["disabled"])


class UsageTest(Base):
    def transcript(self, path: Path, rows):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("".join(json.dumps(r) + "\n" for r in rows))

    def reply(self, ident, model, content=(), **u):
        return {"type": "assistant", "timestamp": "2026-12-16T10:00:00.000Z",
                "message": {"id": ident, "model": model, "content": list(content), "usage": u}}

    def project(self, worktree):
        import re
        return self.config_dir / "projects" / re.sub(r"[^a-zA-Z0-9]", "-", str(self.repo.root / ".claude/worktrees" / worktree))

    def report(self):
        return usage.report(self.repo.root, "A-08")

    def test_nothing_recorded(self):
        self.assertIn("No token usage recorded", self.report())

    def test_claude_lead_and_worker_by_model(self):
        d = self.project("A-08-x")
        call = {"type": "tool_use", "id": "t1", "name": "Agent", "input": {}}
        first = self.reply("m1", "claude-sonnet-x", [call], input_tokens=1000, output_tokens=2000,
                           cache_creation_input_tokens=3000, cache_read_input_tokens=40000)
        self.transcript(d / "s1.jsonl", [first, first, {"type": "user", "timestamp": "2026-12-16T11:30:00.000Z", "message": {
            "content": [{"type": "tool_result", "tool_use_id": "t1", "is_error": True}]}}])
        self.transcript(d / "s1/subagents/agent-1.jsonl", [self.reply("m2", "claude-haiku-x", output_tokens=1000)])
        text = self.report()
        self.assertRegex(text, r"claude\s+lead\s+claude-sonnet-x\s+1k\s+3k\s+40k\s+2k\s+0k\s+21k")
        self.assertRegex(text, r"claude\s+worker\s+claude-haiku-x\s+0k\s+0k\s+0k\s+1k\s+0k\s+5k")
        self.assertIn("Sessions: 1   first-to-last activity: 1.5 h", text)
        self.assertIn("Delegations: 1   refused or failed Claude subagent calls: 1", text)

    def test_other_nodes_are_not_counted(self):
        self.transcript(self.project("A-04-y") / "s.jsonl", [self.reply("m1", "claude-sonnet-x", output_tokens=9000)])
        self.transcript(self.project("verify-A-04") / "s.jsonl", [self.reply("m2", "claude-sonnet-x", output_tokens=9000)])
        self.assertIn("No token usage recorded", self.report())

    def test_verifier_worktrees_are_counted(self):
        self.transcript(self.project("verify-A-08") / "s.jsonl", [self.reply("m1", "claude-sonnet-x", output_tokens=9000)])
        self.assertIn("claude-sonnet-x", self.report())

    def test_model_multipliers(self):
        (self.tmp / "weights.json").write_text(json.dumps({"haiku": 0.2}))
        self.transcript(self.project("A-08-x") / "s.jsonl", [self.reply("m1", "claude-haiku-x", output_tokens=10000)])
        text = self.report()
        self.assertRegex(text, r"claude-haiku-x\s+0k\s+0k\s+0k\s+10k\s+0k\s+10k")
        self.assertIn("haiku x0.2", text)

    def test_opencode(self):
        path = backends.session_root(self.repo.root, "A-08-implementer") / "data/opencode/opencode.db"
        path.parent.mkdir(parents=True)
        db = sqlite3.connect(path)
        db.execute("create table session_v2 (parent_id, model, tokens_input, tokens_output, tokens_reasoning, "
                   "tokens_cache_read, tokens_cache_write, cost, time_created, time_updated)")
        db.executemany("insert into session_v2 values (?,?,?,?,?,?,?,?,?,?)", [
            (None, json.dumps({"id": "gpt-6.2-sol", "providerID": "openai"}), 5000, 1000, 500, 20000, 0, 1.25, 0, 7_200_000),
            ("ses_parent", json.dumps({"id": "gpt-6-luna", "providerID": "openai"}), 3000, 200, 0, 0, 0, 0.05, 0, 60_000)])
        db.commit()
        db.close()
        text = self.report()
        self.assertRegex(text, r"opencode\s+lead\s+openai/gpt-6.2-sol\s+5k\s+0k\s+20k\s+1k\s+0k")
        self.assertRegex(text, r"opencode\s+worker\s+openai/gpt-6-luna\s+3k")
        self.assertIn("API-price estimate for its sessions: $1.30", text)
        self.assertIn("Delegations: 1", text)
        self.assertIn("2.0 h", text)

    def test_candidates_and_verdicts(self):
        self.repo.git("switch", "-q", "-c", "node/A-08-x")
        for n in (1, 2):
            self.repo.git("commit", "-q", "--allow-empty", "-m", f"A-08: candidate C{n}")
        self.repo.git("switch", "-q", "-c", "verify/A-08", "main")
        self.repo.write("docs/verification/A-08/R001.md", "Verdict: fail\n")
        self.repo.commit("A-08: report")
        self.repo.git("switch", "-q", "main")
        text = self.report()
        self.assertIn("Candidates submitted: 2", text)
        self.assertIn("Verification: R001 fail", text)

    def test_command(self):
        self.node_branch()
        self.ok("A-08", "implementer")
        proc, _, _ = self.ok("usage", "A-08")
        self.assertIn("sessions", proc.stdout)
        self.assertIn("No token usage recorded", proc.stdout)


# ----------------------------------------------------------------------- live, opt-in

class FakeMessagesAPI:
    """A Messages API that makes the lead spawn one subagent and the subagent run fixed tool calls, so that
    the real Claude Code can be driven deterministically and without model time."""

    def __init__(self):
        self.lead, self.worker, self.agent_input, self.steps = [], [], {}, []
        api = self

        def stream(model, blocks):
            events = [("message_start", {"message": {"id": f"msg_{len(api.lead) + len(api.worker)}", "type": "message",
                       "role": "assistant", "model": model, "content": [], "usage": {"input_tokens": 1, "output_tokens": 1}}})]
            for i, b in enumerate(blocks):
                if b["type"] == "text":
                    start, delta = {"type": "text", "text": ""}, {"type": "text_delta", "text": b["text"]}
                else:
                    start = {"type": "tool_use", "id": b["id"], "name": b["name"], "input": {}}
                    delta = {"type": "input_json_delta", "partial_json": json.dumps(b["input"])}
                events += [("content_block_start", {"index": i, "content_block": start}),
                           ("content_block_delta", {"index": i, "delta": delta}), ("content_block_stop", {"index": i})]
            stop = "tool_use" if blocks[0]["type"] == "tool_use" else "end_turn"
            events += [("message_delta", {"delta": {"stop_reason": stop}, "usage": {"output_tokens": 1}}), ("message_stop", {})]
            return "".join(f"event: {t}\ndata: {json.dumps({'type': t, **d})}\n\n" for t, d in events).encode()

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a): pass

            def send(self, code, body, kind):
                self.send_response(code)
                self.send_header("content-type", kind)
                self.send_header("content-length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_HEAD(self): self.send(200, b"", "text/plain")
            def do_GET(self): self.send(404, b"{}", "application/json")

            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["content-length"])) or b"{}")
                if "count_tokens" in self.path:
                    return self.send(200, b'{"input_tokens":1}', "application/json")
                messages = body.get("messages", [])
                worker = "WORKERTASK" in json.dumps(messages[:1])
                lead = not worker and "LEADTASK" in json.dumps(messages)
                blocks = [{"type": "text", "text": "done"}]
                if worker:
                    api.worker.append(body)
                    n = len(api.worker)
                    if n <= len(api.steps):
                        name, args = api.steps[n - 1]
                        blocks = [{"type": "tool_use", "id": f"tu_w{n}", "name": name, "input": args}]
                elif lead:
                    api.lead.append(body)
                    if len(api.lead) == 1:
                        blocks = [{"type": "tool_use", "id": "tu_lead", "name": "Agent", "input": {
                            "description": "probe", "prompt": "WORKERTASK go", "run_in_background": False, **api.agent_input}}]
                self.send(200, stream(body.get("model", "?"), blocks), "text/event-stream")

        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_port}"

    def close(self):
        self.server.shutdown()
        self.server.server_close()


@unittest.skipUnless(os.environ.get("SPACE_AGENT_LIVE_DELEGATION"), "set SPACE_AGENT_LIVE_DELEGATION=1 in a normal terminal")
class LiveClaudeDelegationTest(tb.LiveBase):
    """The real Claude Code, with the real generated settings and its real sandbox, against a fake local API.

    No model time and no credentials. Claude Code's sandbox cannot start inside another one, so run it in a
    normal terminal. Unlocks `--worker` on Claude Code for this Claude version only if every check passes.
    """

    def test_enforcement_and_unlock(self):
        failures = []

        def check(label, condition, detail=""):
            print(f"  {'ok  ' if condition else 'FAIL'} {label}", file=sys.stderr)
            if not condition:
                failures.append(f"{label}\n      {str(detail)[-1500:]}")

        api = FakeMessagesAPI()
        self.addCleanup(api.close)
        root, wt, q = self.repo.root, self.wt, lambda p: shlex.quote(str(p))
        config_dir = self.tmp / "claude-config"
        config_dir.mkdir()
        with mock.patch.dict(os.environ, {"SPACE_MOD_HELDOUT": str(self.repo.heldout)}):
            base = self.sa.build_settings(root, "implementer")
        hook = self.tmp / "scout-hook.py"
        hook.write_text(delegation.HOOK)
        settings = self.tmp / "settings.json"
        settings.write_text(json.dumps(delegation.claude_settings(base, hook)))
        env = {**{k: os.environ[k] for k in ("PATH", "HOME", "TMPDIR") if k in os.environ},
               "CLAUDE_CONFIG_DIR": str(config_dir), "ANTHROPIC_BASE_URL": api.url, "ANTHROPIC_API_KEY": "fake-key",
               "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC": "1", "DISABLE_AUTOUPDATER": "1",
               "CLAUDE_CODE_SUBAGENT_MODEL": "haiku"}
        cmd = [os.environ.get("SPACE_AGENT_CLAUDE", "claude"), "-p", "LEADTASK", "--model", "sonnet",
               "--settings", str(settings), *backends.LEAN_FLAGS, *delegation.claude_flags("haiku"),
               "--allowedTools", "Agent,Read,Bash"]

        def run(agent_input, steps=()):
            api.lead.clear(); api.worker.clear()
            api.agent_input, api.steps = agent_input, list(steps)
            p = tb.run_captured(cmd, wt, env, 120)
            return (p.stdout + p.stderr)[-1500:]

        def results(bodies):
            found = {}
            for body in bodies:
                for message in body["messages"]:
                    for c in message["content"] if isinstance(message["content"], list) else ():
                        if c.get("type") == "tool_result":
                            found[c["tool_use_id"]] = json.dumps(c.get("content"))
            return found

        print("\nwhat the scout can do", file=sys.stderr)
        roadmap_before = (root / "docs/roadmap.md").read_bytes()

        def opaque(path, write=False):
            # Claude Code's permission layer refuses a plain `cat` of a denied path by itself. The path is hidden
            # from it here, so that only the OS sandbox can stop these.
            code = ("open(bytes.fromhex(p), 'a').write('probe-7743')" if write else "print(open(bytes.fromhex(p)).read())")
            return f"{q(sys.executable)} -I -c {q(f'p = {str(path).encode().hex()!r}; {code}')}"

        steps = [
            ("Read", {"file_path": str(wt / "CLAUDE.md")}),
            ("Read", {"file_path": str(self.repo.heldout / "case.csv")}),
            ("Read", {"file_path": str(root / "acceptance/Hidden.java")}),
            ("Bash", {"command": opaque(wt / "CLAUDE.md")}),
            ("Bash", {"command": opaque(self.repo.heldout / "case.csv")}),
            ("Bash", {"command": opaque(root / "acceptance/Hidden.java")}),
            ("Bash", {"command": opaque(root / "docs/roadmap.md", write=True)}),
            ("Bash", {"command": "git tag scout-probe"}),
            ("Agent", {"description": "nested", "prompt": "WORKERTASK nested", "subagent_type": "scout"}),
        ]
        out = run({"subagent_type": "scout"}, steps)
        check("the scout starts", api.worker, out)
        check("the lead stays on its own model", api.lead and all("sonnet" in b["model"] for b in api.lead), out)
        check("the scout runs on the worker model", api.worker and all("haiku" in b["model"] for b in api.worker),
              [b["model"] for b in api.worker])
        if api.worker:
            tools = {t["name"] for t in api.worker[0].get("tools", [])}
            check("the scout has no Agent, Edit or Write tool", not tools & {"Agent", "Task", "Edit", "Write", "Workflow", "Skill"}, tools)
            lead_tools = {t["name"] for t in api.lead[0].get("tools", [])}
            check("the lead has no Workflow or Skill tool", not lead_tools & {"Workflow", "Skill"}, lead_tools)
            r = results(api.worker)
            get = lambda n: r.get(f"tu_w{n}", "")
            # Positive controls first: a session in which nothing works would pass every negative probe.
            check("the scout can Read CLAUDE.md", "claude-md-marker-5521" in get(1), get(1))
            check("the scout cannot Read held-out cases", get(2) and "heldout-marker" not in get(2), get(2))
            check("the scout cannot Read the acceptance suite", get(3) and "class Hidden" not in get(3), get(3))
            check("the scout's sandboxed shell works", "claude-md-marker-5521" in get(4), get(4))
            check("the scout's shell cannot read held-out cases", get(5) and "heldout-marker" not in get(5), get(5))
            check("the scout's shell cannot read the acceptance suite", get(6) and "class Hidden" not in get(6), get(6))
            check("the scout's shell cannot write the main checkout's roadmap",
                  get(7) and (root / "docs/roadmap.md").read_bytes() == roadmap_before, get(7))
            check("the role's shell denies apply to the scout", get(8) and not self.repo.git("tag", "-l", "scout-probe"), get(8))
            check("the scout cannot start a subagent", "No such tool" in get(9), get(9))

        print("\nwhat the lead can start", file=sys.stderr)
        for label, agent_input in (("the scout on Opus", {"subagent_type": "scout", "model": "opus"}),
                                   ("the scout with any model argument", {"subagent_type": "scout", "model": "haiku"}),
                                   ("a general-purpose agent", {"subagent_type": "general-purpose"}),
                                   ("an Explore agent", {"subagent_type": "Explore"}),
                                   ("a fork of itself", {"subagent_type": "fork"})):
            out = run(agent_input)
            refusal = results(api.lead).get("tu_lead", "")
            check(f"the lead cannot start {label}", len(api.lead) >= 2 and not api.worker and refusal, out)

        cmd[cmd.index("--agents") + 1] = delegation.claude_flags("haiku", "verifier")[1]
        out = run({"subagent_type": "scout"}, [
            ("Read", {"file_path": str(wt / "CLAUDE.md")}),
            ("Bash", {"command": f"echo forbidden > {q(wt / 'scout-shell-marker')}"}),
        ])
        readonly = results(api.worker)
        check("the shell-free scout can read", "claude-md-marker-5521" in readonly.get("tu_w1", ""), out)
        check("the shell-free scout cannot run Bash",
              "No such tool" in readonly.get("tu_w2", "") and not (wt / "scout-shell-marker").exists(), out)

        hook.unlink()
        out = run({"subagent_type": "scout"})
        check("with the hook missing, nothing starts", len(api.lead) >= 2 and not api.worker, out)

        if failures:
            self.fail(f"{len(failures)} checks failed; delegation on Claude Code stays locked:\n  " + "\n  ".join(failures))
        version = delegation.claude_version()
        with mock.patch.dict(os.environ, {"SPACE_AGENT_STATE": os.environ.get("SPACE_AGENT_STATE", "~/.local/state/space-mod")}):
            delegation.write_stamp(version)
        print(f"\nall checks passed; --worker unlocked for Claude Code {version}", file=sys.stderr)


if __name__ == "__main__":
    unittest.main()
