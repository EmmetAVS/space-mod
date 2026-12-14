"""Tests for space-agent, check-invariants and heldout.

Each test builds a throw-away git repository and uses a mock `claude`
executable that records how it was started, so no model usage is consumed.
Run: python3 -m unittest discover -s tools/harness/tests
"""

from __future__ import annotations

import json
import os
import shutil
import stat
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path

HARNESS = Path(__file__).resolve().parents[1]
REAL_REPO = HARNESS.parents[1]
sys.path.insert(0, str(HARNESS))
import invariants  # noqa: E402

# id, type, coarse, deps, status
NODES = [
    ("A-01", "impl", "no", [], "done"),
    ("A-02", "impl", "no", ["A-01"], "planning"),
    ("A-03", "impl", "no", ["A-01"], "in-progress"),
    ("A-04", "impl", "no", ["A-01"], "not-started"),
    ("A-05", "impl", "no", ["A-04"], "not-started"),
    ("A-07", "design", "no", ["A-01"], "planning"),
    ("RMAP-1", "roadmap", "no", ["A-01"], "not-started"),
    ("A-06", "impl", "yes", ["RMAP-1"], "not-started"),
    ("GATE-1", "gate", "no", ["A-03"], "not-started"),
]

MOCK_CLAUDE = textwrap.dedent("""\
    #!/usr/bin/env python3
    import json, os, sys
    with open(os.environ["MOCK_OUT"], "w") as f:
        json.dump({"argv": sys.argv[1:], "cwd": os.getcwd(),
                   "env": {k: v for k, v in os.environ.items() if k.startswith("SPACE_AGENT_")}}, f)
""")


def roadmap_text(nodes=NODES, extra_edges=(), artifacts=None) -> str:
    artifacts = artifacts or {}
    mid = lambda n: n.replace("-", "_")
    rows = "\n".join(
        f"| {i} | Node {i} | {t} | {c} | {', '.join(d) or '—'} | {s} | done when | {artifacts.get(i, '')} |"
        for i, t, c, d, s in nodes)
    graph = "\n".join(f'    {mid(i)}["{i}"]' for i, *_ in nodes)
    edges = "\n".join(f"    {mid(d)} --> {mid(i)}" for i, _, _, deps, _ in nodes for d in deps)
    edges += "".join(f"\n    {mid(a)} --> {mid(b)}" for a, b in extra_edges)
    coarse = ",".join(mid(i) for i, _, c, _, _ in nodes if c == "yes")
    return (f"# Roadmap\n\n```mermaid\nflowchart TD\n{graph}\n{edges}\n"
            + (f"    class {coarse} coarse\n" if coarse else "") + "```\n\n"
            "| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |\n"
            "| --- | --- | --- | --- | --- | --- | --- | --- |\n" + rows + "\n")


class Repo:
    """A temporary space-mod-like repository with a mock claude."""

    def __init__(self, tmp: Path, roadmap: str | None = None, profiles: bool = True):
        self.tmp = tmp
        self.root = tmp / "repo"
        self.root.mkdir()
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.email", "t@example.com")
        self.git("config", "user.name", "t")
        self.write("docs/roadmap.md", roadmap or roadmap_text())
        self.write("acceptance/Hidden.java", "class Hidden {}\n")
        self.write("core/Core.java", "class Core {}\n")
        if profiles:
            shutil.copytree(REAL_REPO / ".claude/profiles", self.root / ".claude/profiles")
            shutil.copy(REAL_REPO / ".claude/settings.json", self.root / ".claude/settings.json")
        self.write(".gitignore", ".claude/worktrees/\n")
        self.commit("init")
        self.mock = tmp / "claude-mock"
        self.mock.write_text(MOCK_CLAUDE)
        self.mock.chmod(0o755)
        self.out = tmp / "mock-out.json"
        self.heldout = tmp / "heldout"

    def git(self, *args, cwd=None) -> str:
        return subprocess.run(["git", *args], cwd=cwd or self.root, check=True,
                              capture_output=True, text=True).stdout.strip()

    def write(self, rel: str, text: str, base: Path | None = None) -> None:
        p = (base or self.root) / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    def commit(self, msg: str, cwd=None) -> str:
        self.git("add", "-A", cwd=cwd)
        self.git("commit", "-q", "-m", msg, cwd=cwd)
        return self.git("rev-parse", "HEAD", cwd=cwd)

    def agent(self, *args, cwd=None):
        if self.out.exists():
            self.out.unlink()
        env = {**os.environ, "SPACE_AGENT_CLAUDE": str(self.mock), "MOCK_OUT": str(self.out),
               "SPACE_MOD_HELDOUT": str(self.heldout)}
        proc = subprocess.run([sys.executable, str(HARNESS / "space-agent"), *args], cwd=cwd or self.root,
                              env=env, capture_output=True, text=True)
        launched = json.loads(self.out.read_text()) if self.out.exists() else None
        return proc, launched


class LauncherTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.repo = Repo(Path(self._tmp.name).resolve())

    def tearDown(self):
        self._tmp.cleanup()

    def assertRefused(self, args, fragment, cwd=None):
        proc, launched = self.repo.agent(*args, cwd=cwd)
        self.assertEqual(proc.returncode, 2, proc.stdout + proc.stderr)
        self.assertIn(fragment, proc.stderr)
        self.assertIsNone(launched, "claude must not start after a refusal")
        return proc

    # --- authorization -------------------------------------------------------
    def test_unknown_node(self):
        self.assertRefused(["Z-99", "planner"], "not in docs/roadmap.md")

    def test_coarse_node(self):
        self.assertRefused(["A-06", "planner", "--slug", "x"], "coarse")

    def test_unmet_dependencies(self):
        self.assertRefused(["A-05", "planner", "--slug", "x"], "dependencies that are not done: A-04 (not-started)")

    def test_unclaimed_node(self):
        self.assertRefused(["A-04", "planner", "--slug", "x"], "Claim it first")

    def test_done_node(self):
        self.assertRefused(["A-01", "planner"], "'done'")

    def test_status_must_match_role(self):
        self.assertRefused(["A-02", "implementer"], "needs in-progress or blocked")

    def test_gate_has_no_node_roles(self):
        self.assertRefused(["GATE-1", "planner"], "space-agent roadmap")

    def test_design_node_has_no_verifier(self):
        self.assertRefused(["A-07", "verifier"], "has no verifier role")

    def test_bad_role(self):
        self.assertRefused(["A-02", "reviewer"], "got role 'reviewer'")

    def test_profiles_must_be_committed(self):
        tmp = Path(self._tmp.name) / "noprof"
        tmp.mkdir()
        repo = Repo(tmp, profiles=False)
        proc, launched = repo.agent("A-02", "planner", "--slug", "x")
        self.assertEqual(proc.returncode, 2)
        self.assertIn("not committed on main", proc.stderr)
        self.assertIsNone(launched)

    # --- branch and worktree -------------------------------------------------
    def test_planner_needs_slug_for_new_branch(self):
        self.assertRefused(["A-02", "planner"], "--slug")

    def test_invalid_slug(self):
        self.assertRefused(["A-02", "planner", "--slug", "Bad_Slug"], "Invalid slug")

    def test_dry_run_changes_nothing(self):
        proc, launched = self.repo.agent("A-02", "planner", "--slug", "frames", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("would run: git", proc.stdout)
        self.assertIn("--name 'A-02 planner'", proc.stdout)
        self.assertIsNone(launched)
        self.assertEqual(self.repo.git("branch", "--list", "node/*"), "")
        self.assertFalse((self.repo.root / ".claude/worktrees").exists())
        self.assertFalse((self.repo.root / ".git/space-agent").exists())

    def test_planner_creates_sparse_worktree_and_starts_inside_it(self):
        proc, launched = self.repo.agent("A-02", "planner", "--slug", "frames")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        wt = self.repo.root / ".claude/worktrees/A-02-frames"
        self.assertEqual(Path(launched["cwd"]).resolve(), wt.resolve())
        self.assertEqual(self.repo.git("rev-parse", "--abbrev-ref", "HEAD", cwd=wt), "node/A-02-frames")
        self.assertTrue((wt / "core/Core.java").exists())
        self.assertFalse((wt / "acceptance").exists(), "acceptance/ must not be checked out in node worktrees")
        self.assertTrue((self.repo.root / "acceptance/Hidden.java").exists(), "main checkout stays complete")
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--model") + 1], "sonnet")
        self.assertEqual(argv[argv.index("--effort") + 1], "high")
        self.assertEqual(argv[argv.index("--name") + 1], "A-02 planner")
        self.assertNotIn("--resume", argv)
        self.assertEqual(launched["env"]["SPACE_AGENT_ROLE"], "planner")
        self.assertEqual(launched["env"]["SPACE_AGENT_NODE"], "A-02")
        settings = json.loads(Path(argv[argv.index("--settings") + 1]).read_text())
        self.assertFalse(settings["autoMemoryEnabled"])
        deny = settings["permissions"]["deny"]
        self.assertIn(f"Read(/{self.repo.root}/acceptance/**)", deny)
        self.assertIn(f"Read(/{self.repo.heldout.resolve()}/**)", deny)
        self.assertFalse(any("${" in rule for rule in deny), "placeholders must be substituted")
        self.assertTrue(settings["sandbox"]["enabled"], "project sandbox settings from main are included")
        self.assertFalse(settings["sandbox"]["allowUnsandboxedCommands"])

    def test_reuse_preserves_committed_and_uncommitted_work(self):
        self.repo.agent("A-02", "planner", "--slug", "frames")
        wt = self.repo.root / ".claude/worktrees/A-02-frames"
        self.repo.write("core/Planned.java", "committed\n", base=wt)
        self.repo.commit("A-02: draft", cwd=wt)
        self.repo.write("core/Wip.java", "uncommitted\n", base=wt)
        proc, launched = self.repo.agent("A-02", "planner")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("Reusing worktree", proc.stdout)
        self.assertEqual(Path(launched["cwd"]).resolve(), wt.resolve())
        self.assertEqual((wt / "core/Wip.java").read_text(), "uncommitted\n")
        self.assertEqual(self.repo.git("log", "-1", "--format=%s", cwd=wt), "A-02: draft")
        self.assertIn("core/Wip.java", self.repo.git("status", "--porcelain", "--untracked-files=all", cwd=wt))

    def test_launch_from_inside_a_worktree(self):
        self.repo.agent("A-02", "planner", "--slug", "frames")
        wt = self.repo.root / ".claude/worktrees/A-02-frames"
        proc, launched = self.repo.agent("A-02", "planner", cwd=wt / "core")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(Path(launched["cwd"]).resolve(), wt.resolve())

    def test_implementer_requires_branch(self):
        self.assertRefused(["A-03", "implementer"], "The planner creates it")

    def test_implementer_gets_worktree_for_existing_branch(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        proc, launched = self.repo.agent("A-03", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        wt = self.repo.root / ".claude/worktrees/A-03-thing"
        self.assertEqual(Path(launched["cwd"]).resolve(), wt.resolve())
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--effort") + 1], "medium")
        deny = json.loads(Path(argv[argv.index("--settings") + 1]).read_text())["permissions"]["deny"]
        self.assertIn("Edit(./docs/tasks/**)", deny)

    def test_ambiguous_branches(self):
        self.repo.git("branch", "node/A-03-one", "main")
        self.repo.git("branch", "node/A-03-two", "main")
        self.assertRefused(["A-03", "implementer"], "several branches")
        proc, launched = self.repo.agent("A-03", "implementer", "--branch", "node/A-03-two")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertTrue(launched["cwd"].endswith("A-03-two"))

    def test_similar_ids_are_not_confused(self):
        self.repo.git("branch", "node/A-030-other", "main")
        self.repo.git("branch", "node/A-03-thing", "main")
        proc, _ = self.repo.agent("A-03", "implementer", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("A-03-thing", proc.stdout)

    def test_branch_checked_out_elsewhere_is_not_moved(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        elsewhere = Path(self._tmp.name) / "elsewhere"
        self.repo.git("worktree", "add", "-q", str(elsewhere), "node/A-03-thing")
        self.assertRefused(["A-03", "implementer"], "does not move work")
        self.assertTrue(elsewhere.exists())

    def test_foreign_directory_at_worktree_path(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        stray = self.repo.root / ".claude/worktrees/A-03-thing"
        stray.mkdir(parents=True)
        (stray / "notes.txt").write_text("keep me")
        self.assertRefused(["A-03", "implementer"], "will not overwrite")
        self.assertEqual((stray / "notes.txt").read_text(), "keep me")

    def test_slug_only_for_planner(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        self.assertRefused(["A-03", "implementer", "--slug", "x"], "only used by the planner")

    def test_verifier_runs_in_main_checkout(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        proc, launched = self.repo.agent("A-03", "verifier")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(Path(launched["cwd"]).resolve(), self.repo.root.resolve())
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--effort") + 1], "high")
        settings = json.loads(Path(argv[argv.index("--settings") + 1]).read_text())
        self.assertIn(f"Read(/{self.repo.root}/**/docs/exec-plans/**)", settings["permissions"]["deny"])
        self.assertEqual(settings["sandbox"]["filesystem"]["allowWrite"], [str(self.repo.heldout.resolve())])
        ev = self.repo.root / ".claude/worktrees/verify-A-03"
        self.assertEqual(self.repo.git("worktree", "list").count("node/A-03-thing"), 0, "no node worktree")
        self.assertEqual(self.repo.git("rev-parse", "--abbrev-ref", "HEAD", cwd=ev), "HEAD", "detached")
        self.assertTrue((ev / "core/Core.java").exists())

    def test_verifier_evaluation_worktree_omits_plans_and_dev_tests(self):
        r = self.repo
        r.write("docs/exec-plans/active/A-03.md", "plan\n")
        r.write("core/src/test/DevTest.java", "dev\n")
        r.commit("plan and dev tests")
        r.git("branch", "node/A-03-thing", "main")
        proc, _ = r.agent("A-03", "verifier")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        ev = r.root / ".claude/worktrees/verify-A-03"
        self.assertFalse((ev / "docs/exec-plans").exists())
        self.assertFalse((ev / "core/src/test").exists())
        self.assertTrue((ev / "acceptance/Hidden.java").exists(), "the verifier needs the suite")
        r.git("checkout", "-q", "--detach", "main", cwd=ev)  # switching candidates keeps the omissions
        self.assertFalse((ev / "docs/exec-plans").exists())
        proc, _ = r.agent("A-03", "verifier")
        self.assertIn("Reusing evaluation worktree", proc.stdout)

    def test_verifier_refuses_attached_evaluation_worktree(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        self.repo.git("worktree", "add", "-q", "-b", "stray", str(self.repo.root / ".claude/worktrees/verify-A-03"), "main")
        self.assertRefused(["A-03", "verifier"], "must be detached")

    def test_verifier_and_roadmap_need_main_checked_out(self):
        self.repo.git("branch", "node/A-03-thing", "main")
        self.repo.git("switch", "-q", "-c", "other")
        self.assertRefused(["A-03", "verifier"], "not main")
        self.assertRefused(["roadmap"], "not main")

    def test_roadmap_session(self):
        proc, launched = self.repo.agent("roadmap")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(Path(launched["cwd"]).resolve(), self.repo.root.resolve())
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--effort") + 1], "medium")
        self.assertEqual(argv[argv.index("--name") + 1], "roadmap")
        self.assertRefused(["roadmap", "planner"], "Usage: space-agent roadmap")

    def test_resume_and_overrides(self):
        proc, launched = self.repo.agent("roadmap", "--resume", "abc-123", "--model", "opus", "--effort", "low")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--resume") + 1], "abc-123")
        self.assertNotIn("--name", argv)
        self.assertEqual(argv[argv.index("--model") + 1], "opus")
        self.assertEqual(argv[argv.index("--effort") + 1], "low")
        self.assertIn("--settings", argv, "permissions apply to resumed sessions too")

    def test_invalid_effort_rejected(self):
        proc, launched = self.repo.agent("roadmap", "--effort", "extreme")
        self.assertNotEqual(proc.returncode, 0)
        self.assertIsNone(launched)


class InvariantsTest(unittest.TestCase):
    """M0-M5 and roadmap checks against a temporary repository."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        artifacts = {"A-03": "[task](tasks/A-03-x.md), [ExecPlan](exec-plans/active/A-03-x.md)"}
        self.repo = Repo(Path(self._tmp.name).resolve(), roadmap=roadmap_text(artifacts=artifacts))
        r = self.repo
        r.write("docs/tasks/A-03-x.md", "# A-03\n\nVerification level: V1\n\n## Contract documents\n\n"
                "- `docs/api.md`\n\n## Requirements\n\nTolerance 1e-6.\n")
        r.write("docs/api.md", "# API\n")
        self.contract = r.commit("A-03 spec approved")
        r.git("branch", "node/A-03-x", "main")
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/exec-plans/active/A-03-x.md", f"# Plan\n\nContract revision: {self.contract}\n")
        self.head = r.commit("A-03: plan")
        r.git("switch", "-q", "main")

    def tearDown(self):
        self._tmp.cleanup()

    def statuses(self, stage):
        out = {}
        for r in invariants.check_node(self.repo.root, "A-03", stage, None):
            out.setdefault(r.check, set()).add(r.status)
        return out

    def test_handoff_passes(self):
        s = self.statuses("handoff")
        self.assertEqual(s["M0"], {"PASS"})
        self.assertEqual(s["M1"], {"PASS"})
        self.assertEqual(s["M2"], {"PASS"})
        self.assertEqual(s["S1"], {"REVIEW"}, "semantic checks are never reported as passed")

    def test_m1_branch_edited_contract_document(self):
        r = self.repo
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/api.md", "# API changed on the branch\n")
        r.commit("A-03: edit api")
        r.git("switch", "-q", "main")
        res = [x for x in invariants.check_node(r.root, "A-03", "handoff", None) if x.check == "M1"][0]
        self.assertEqual(res.status, "FAIL")
        self.assertIn("docs/api.md", res.detail)
        self.assertIn("change request", res.fix)

    def test_m2_stale_revision_lists_unpropagated_change(self):
        r = self.repo
        r.write("docs/tasks/A-03-x.md", r.root.joinpath("docs/tasks/A-03-x.md").read_text()
                .replace("1e-6", "1e-7") + "\n## Change history\n\n| CR-1 | tighter |\n")
        new = r.commit("A-03: CR-1 approved")
        res = [x for x in invariants.check_node(r.root, "A-03", "handoff", None) if x.check == "M2"][0]
        self.assertEqual(res.status, "FAIL")
        self.assertIn("A-03: CR-1 approved", res.detail)
        self.assertIn(new, res.fix)

    def test_m0_missing_level(self):
        r = self.repo
        r.write("docs/tasks/A-03-x.md", "# A-03\n\nNo level.\n")
        r.commit("drop level")
        res = [x for x in invariants.check_node(r.root, "A-03", "handoff", None) if x.check == "M0"][0]
        self.assertEqual(res.status, "FAIL")

    def _records(self, candidate, verdict="pass", final="yes", contract=None, consistency="Status: closed"):
        r = self.repo
        contract = contract or self.contract
        r.write("docs/verification/A-03/suite.md", f"Suite revision: acceptance/A-03/v1\nContract revision: {contract}\n")
        r.write("docs/verification/A-03/R001.md", f"Verdict: fail\nFinal evaluation: no\nCandidate: {candidate}\n")
        r.write("docs/verification/A-03/R002.md", f"Verdict: {verdict}\nFinal evaluation: {final}\n"
                f"Candidate: {candidate}\nContract revision: {contract}\n")
        r.write("docs/verification/A-03/consistency.md", f"## Acceptance check\n\n- Finding 1. {consistency}\n")
        r.commit("A-03: verification records")

    def _final_candidate(self):
        """Merge main into the branch and mark a candidate, as the implementer would."""
        r = self.repo
        r.git("switch", "-q", "node/A-03-x")
        r.git("merge", "-q", "main", "-m", "merge main")
        r.git("commit", "-q", "--allow-empty", "-m", "A-03: candidate C2")
        head = r.git("rev-parse", "HEAD")
        r.git("switch", "-q", "main")
        return head

    def test_acceptance_passes_when_records_are_current(self):
        head = self._final_candidate()
        self._records(head)  # committed to main after the evaluation: main is now ahead by docs only
        s = self.statuses("acceptance")
        for check in ("M0", "M1", "M2", "M3", "M4", "M5"):
            self.assertEqual(s[check], {"PASS"}, check)
        self.assertEqual(s["S3"], {"REVIEW"})

    def test_m4_code_landing_on_main_after_evaluation_invalidates_it(self):
        head = self._final_candidate()
        self._records(head)
        self.repo.write("core/Other.java", "class Other {}\n")
        self.repo.commit("another node lands code")
        res = [x for x in invariants.check_node(self.repo.root, "A-03", "acceptance", None) if x.check == "M4"][0]
        self.assertEqual(res.status, "FAIL")
        self.assertIn("core/Other.java", res.detail)

    def test_m4_report_for_older_candidate(self):
        head = self._final_candidate()
        self._records(self.head)
        res = [x for x in invariants.check_node(self.repo.root, "A-03", "acceptance", None) if x.check == "M4"][0]
        self.assertEqual(res.status, "FAIL")
        self.assertIn("is not the head", res.detail)

    def test_m3_stale_suite(self):
        r = self.repo
        self._records(self.head, contract="0" * 40)
        s = self.statuses("acceptance")
        self.assertIn("FAIL", s["M3"])

    def test_m4_non_pass_verdict(self):
        self._records(self.head, verdict="incomplete")
        res = [x for x in invariants.check_node(self.repo.root, "A-03", "acceptance", None) if x.check == "M4"][0]
        self.assertEqual(res.status, "FAIL")
        self.assertIn("only 'pass' counts", res.detail)

    def test_m5_open_items(self):
        r = self.repo
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/exec-plans/active/A-03-x.md",
                f"# Plan\n\nContract revision: {self.contract}\n\n- CR-1 (proposed): relax tolerance\n")
        r.commit("A-03: CR-1")
        r.git("switch", "-q", "main")
        self._records(self.head, consistency="Status: open")
        res = [x for x in invariants.check_node(r.root, "A-03", "acceptance", None)
               if x.check == "M5" and x.status == "FAIL"][0]
        self.assertIn("CR-1 (proposed)", res.detail)
        self.assertIn("consistency.md", res.detail)

    def test_roadmap_checks(self):
        self.assertTrue(all(r.status == "PASS" for r in invariants.check_roadmap(self.repo.root)))

    def test_roadmap_detects_graph_drift_and_cycles(self):
        r = self.repo
        nodes = [n if n[0] != "A-01" else ("A-01", "impl", "no", ["A-02"], "done") for n in NODES]
        r.write("docs/roadmap.md", roadmap_text(nodes=nodes, extra_edges=[("A-04", "A-07")]))
        r.commit("broken roadmap")
        res = {x.check: x for x in invariants.check_roadmap(r.root)}
        self.assertEqual(res["R2"].status, "FAIL")
        self.assertEqual(res["R3"].status, "FAIL")
        self.assertIn("A-01", res["R3"].detail)
        self.assertIn("edge only in graph: A-04 --> A-07", res["R2"].detail)

    def test_cli_exit_codes(self):
        run = lambda *a: subprocess.run([sys.executable, str(HARNESS / "check-invariants"), *a],
                                        cwd=self.repo.root, capture_output=True, text=True)
        self.assertEqual(run("roadmap").returncode, 0)
        self.assertEqual(run("A-03", "--stage", "handoff").returncode, 0)
        self.assertEqual(run("A-03", "--stage", "acceptance").returncode, 1)
        self.assertEqual(run("A-03").returncode, 2)
        self.assertEqual(run("Z-9", "--stage", "handoff").returncode, 2)


class HeldoutTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.src = self.tmp / "cases"
        (self.src / "sub").mkdir(parents=True)
        (self.src / "a.csv").write_text("1,2\n")
        (self.src / "sub/b.csv").write_text("3,4\n")
        self.env = {**os.environ, "SPACE_MOD_HELDOUT": str(self.tmp / "root")}

    def tearDown(self):
        for p in (self.tmp / "root").rglob("*"):
            p.chmod(0o700)
        self._tmp.cleanup()

    def run_tool(self, *args):
        return subprocess.run([sys.executable, str(HARNESS / "heldout"), *args], env=self.env,
                              capture_output=True, text=True)

    def snapshot(self):
        proc = self.run_tool("snapshot", "A-03", str(self.src))
        self.assertEqual(proc.returncode, 0, proc.stderr)
        return proc.stdout.split()[1]

    def test_snapshot_is_content_addressed_read_only_and_idempotent(self):
        sid = self.snapshot()
        dest = self.tmp / "root/A-03" / sid
        self.assertTrue((dest / "sub/b.csv").exists())
        self.assertFalse((dest / "a.csv").stat().st_mode & stat.S_IWUSR, "files are read-only")
        self.assertEqual(self.snapshot(), sid, "same content gives the same snapshot")
        self.assertEqual(self.run_tool("verify", "A-03", sid).returncode, 0)
        (self.src / "a.csv").write_text("changed\n")
        self.assertNotEqual(self.snapshot(), sid, "new content gives a new snapshot; the old one is kept")
        self.assertEqual(self.run_tool("verify", "A-03", sid).returncode, 0)

    def test_tampering_is_detected(self):
        sid = self.snapshot()
        f = self.tmp / "root/A-03" / sid / "a.csv"
        f.chmod(0o600)
        f.write_text("tampered\n")
        proc = self.run_tool("verify", "A-03", sid)
        self.assertEqual(proc.returncode, 1)
        self.assertIn("has been modified", proc.stderr)


if __name__ == "__main__":
    unittest.main()
