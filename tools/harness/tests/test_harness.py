"""Tests for space-agent, check-invariants and heldout.

Each test builds a throw-away git repository and uses a mock `claude`
executable that records how it was started, so no model usage is consumed.
Run: python3 -m unittest discover -s tools/harness/tests
"""

from __future__ import annotations

import json
import re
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
import harness_lib  # noqa: E402
import invariants  # noqa: E402

# id, type, coarse, deps, status[, level, tiers]
NODES = [
    ("A-01", "impl", "no", [], "done"),
    ("A-02", "impl", "no", ["A-01"], "planning", "V1", "advanced / standard / advanced"),
    ("A-03", "impl", "no", ["A-01"], "in-progress", "V1", "standard / standard / advanced"),
    ("A-04", "impl", "no", ["A-01"], "not-started", "V0", "small / small / —"),
    ("A-05", "impl", "no", ["A-04"], "not-started"),
    ("A-07", "design", "no", ["A-01"], "planning", "review", "frontier / advanced / —"),
    ("A-08", "impl", "no", ["A-01"], "planned", "V0", "standard / small / —"),
    ("RMAP-1", "roadmap", "no", ["A-01"], "not-started"),
    ("A-06", "impl", "yes", ["RMAP-1"], "not-started"),
    ("GATE-1", "gate", "no", ["A-03"], "not-started"),
]
DEFAULT_LEVEL = ("V1", "standard / standard / advanced")

MOCK_CLAUDE = textwrap.dedent("""\
    #!/usr/bin/env python3
    import json, os, sys
    with open(os.environ["MOCK_OUT"], "w") as f:
        json.dump({"argv": sys.argv[1:], "cwd": os.getcwd(),
                   "env": {k: v for k, v in os.environ.items() if k.startswith("SPACE_AGENT_")}}, f)
""")


def roadmap_text(*a, **k) -> str:
    text = _roadmap_text(*a, **k)
    return text.replace("READY", harness_lib.render_ready(harness_lib.parse_roadmap(text)))


def _roadmap_text(nodes=NODES, extra_edges=(), artifacts=None, ready=True) -> str:
    artifacts = artifacts or {}
    mid = lambda n: n.replace("-", "_")
    nodes = [n if len(n) == 7 else (*n, *(("", "") if n[2] == "yes" or n[1] in ("gate", "roadmap")
                                          else DEFAULT_LEVEL)) for n in nodes]
    rows = "\n".join(
        f"| {i} | Node {i} | {t} | {c} | {', '.join(d) or '—'} | {s} | {lv} | {tr} | done when | {artifacts.get(i, '')} |"
        for i, t, c, d, s, lv, tr in nodes)
    nodes = [n[:5] for n in nodes]
    graph = "\n".join(f'    {mid(i)}["{i}"]' for i, *_ in nodes)
    edges = "\n".join(f"    {mid(d)} --> {mid(i)}" for i, _, _, deps, _ in nodes for d in deps)
    edges += "".join(f"\n    {mid(a)} --> {mid(b)}" for a, b in extra_edges)
    coarse = ",".join(mid(i) for i, _, c, _, _ in nodes if c == "yes")
    return (f"# Roadmap\n\n```mermaid\nflowchart TD\n{graph}\n{edges}\n"
            + (f"    class {coarse} coarse\n" if coarse else "") + "```\n\n"
            "| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |\n"
            "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n" + rows + "\n"
            + ("\n## Ready and active\n\n<!-- ready:start -->\nREADY\n<!-- ready:end -->\n" if ready else ""))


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

    def agent(self, *args, cwd=None, env_extra=None):
        if self.out.exists():
            self.out.unlink()
        env = {**os.environ, "SPACE_AGENT_CLAUDE": str(self.mock), "MOCK_OUT": str(self.out),
               "SPACE_MOD_HELDOUT": str(self.heldout), **(env_extra or {})}
        env.pop("SPACE_AGENT_ROLE", None) if not (env_extra or {}).get("SPACE_AGENT_ROLE") else None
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

    def status_on_main(self, node_id):
        return harness_lib.load_roadmap(self.repo.root).nodes[node_id].status

    def test_planner_claims_a_ready_node(self):
        before = self.repo.git("rev-parse", "main")
        proc, launched = self.repo.agent("A-04", "planner", "--slug", "x")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIsNotNone(launched)
        self.assertEqual(self.status_on_main("A-04"), "planning")
        self.assertEqual(self.repo.git("log", "-1", "--format=%s", "main"), "roadmap: A-04 planning")
        self.assertEqual(self.repo.git("diff", "--name-only", before, "main"), "docs/roadmap.md")
        self.assertIn("- Planning: A-02, A-04, A-07.", self.repo.git("show", "main:docs/roadmap.md"))
        self.assertEqual(invariants.check_roadmap(self.repo.root)[-1].status, "PASS", "ready list refreshed")
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--model") + 1], "haiku", "A-04 planning tier is small")
        self.assertNotIn("--effort", argv, "the small tier sets no effort")

    def test_claim_dry_run_records_nothing(self):
        proc, launched = self.repo.agent("A-04", "planner", "--slug", "x", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("would commit on main: roadmap: A-04 planning", proc.stdout)
        self.assertEqual(self.status_on_main("A-04"), "not-started")

    def test_cannot_resume_a_session_that_never_started(self):
        self.assertRefused(["A-04", "planner", "--slug", "x", "--resume", "s"], "no planner session to resume")
        self.assertEqual(self.status_on_main("A-04"), "not-started")

    def test_done_node(self):
        self.assertRefused(["A-01", "planner"], "'done'")

    def test_status_must_match_role(self):
        self.assertRefused(["A-02", "implementer"], "needs planned or in-progress or blocked")
        self.assertRefused(["A-02", "implementer"], "space-agent A-02 approve")
        self.assertRefused(["A-08", "planner"], "space-agent A-08 implementer")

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

    def test_review_session_is_a_fresh_roadmap_session_on_the_exact_candidate(self):
        r = self.repo
        r.git("branch", "node/A-03-x", "main")
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/notes.md", "work\n")
        head = r.commit("A-03: candidate C1")
        r.git("switch", "-q", "main")
        proc, launched = r.agent("roadmap", "--review", "A-03")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        argv, env = launched["argv"], launched["env"]
        self.assertEqual(Path(launched["cwd"]).resolve(), r.root.resolve())
        self.assertEqual(argv[argv.index("--name") + 1], "A-03 review")
        self.assertEqual(env["SPACE_AGENT_ROLE"], "roadmap")
        self.assertEqual(env["SPACE_AGENT_CANDIDATE"], head)
        prompt = argv[argv.index("--append-system-prompt") + 1]
        self.assertIn(head, prompt)
        self.assertIn("independent of the implementer", prompt)
        self.assertEqual(argv[argv.index("--effort") + 1], "high", "V1 reviews use the node's verify tier")
        settings = json.loads(Path(argv[argv.index("--settings") + 1]).read_text())
        self.assertIn(f"Edit(./docs/verification/*/R*.md)", settings["permissions"]["deny"])
        rows = [json.loads(l) for l in (r.root / ".git/space-agent/sessions.jsonl").read_text().splitlines()]
        self.assertEqual((rows[-1]["node"], rows[-1]["role"]), ("A-03", "review"))
        self.assertEqual(self.status_on_main("A-03"), "in-progress", "a review records no transition")

    def test_review_tier_scales_with_level(self):
        r = self.repo
        r.write("docs/roadmap.md", roadmap_text(nodes=[n if n[0] != "A-08" else
                                                       ("A-08", "impl", "no", ["A-01"], "in-progress", "V0",
                                                        "standard / small / —") for n in NODES]))
        r.commit("A-08 in progress")
        r.git("branch", "node/A-08-x", "main")
        proc, launched = r.agent("roadmap", "--review", "A-08", "--dry-run")
        self.assertIn("Tier standard (review default)", proc.stdout)

    def test_review_refusals(self):
        self.assertRefused(["roadmap", "--review", "A-02"], "in-progress node's candidate")
        self.assertRefused(["roadmap", "--review", "GATE-1"], "has no candidate to review")
        self.assertRefused(["A-03", "implementer", "--review", "A-03"], "--review is used with the roadmap role")

    def test_resume_and_overrides(self):
        proc, launched = self.repo.agent("roadmap", "--resume", "abc-123", "--model", "opus", "--effort", "low")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        argv = launched["argv"]
        self.assertEqual(argv[argv.index("--resume") + 1], "abc-123")
        self.assertNotIn("--name", argv)
        self.assertEqual(argv[argv.index("--model") + 1], "opus")
        self.assertEqual(argv[argv.index("--effort") + 1], "low")
        self.assertIn("--settings", argv, "permissions apply to resumed sessions too")

    def test_tier_override(self):
        proc, launched = self.repo.agent("roadmap", "--tier", "frontier")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        argv = launched["argv"]
        self.assertEqual((argv[argv.index("--model") + 1], argv[argv.index("--effort") + 1]), ("opus", "high"))

    # --- execution lifecycle -------------------------------------------------
    def test_v0_node_has_no_verifier(self):
        self.assertRefused(["A-08", "verifier"], "no independent verifier")

    def test_implementer_starts_a_planned_node(self):
        self.repo.git("branch", "node/A-08-x", "main")
        proc, launched = self.repo.agent("A-08", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIsNotNone(launched)
        self.assertEqual(self.status_on_main("A-08"), "in-progress")
        self.assertEqual(launched["argv"][launched["argv"].index("--model") + 1], "haiku")
        proc, launched = self.repo.agent("A-08", "implementer", "--resume", "A-08 implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(self.repo.git("log", "--format=%s", "-2", "main").splitlines()[0], "roadmap: A-08 in-progress",
                         "resuming records nothing")
        usage = subprocess.run([sys.executable, str(HARNESS / "space-agent"), "usage", "A-08"], cwd=self.repo.root,
                               capture_output=True, text=True).stdout
        self.assertRegex(usage, r"A-08\s+implementer\s+small\s+haiku\s+-\s+2")

    # --- merging main before the implementer -----------------------------------
    def behind_branch(self, branch_file="core/Work.java"):
        """A-08's branch with one commit, and main one contract-area commit ahead of it."""
        self.repo.git("switch", "-q", "-c", "node/A-08-x")
        self.repo.write(branch_file, "branch\n")
        self.repo.commit("A-08: work")
        self.repo.git("switch", "-q", "main")
        self.repo.write("docs/verification/A-08/R001.md", "report\n")
        self.repo.commit("A-08: report")
        return self.repo.root / ".claude/worktrees/A-08-x"

    def test_implementer_start_merges_main(self):
        wt = self.behind_branch()
        proc, launched = self.repo.agent("A-08", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIsNotNone(launched)
        self.assertIn("Merged main into node/A-08-x", proc.stdout)
        self.assertTrue((wt / "docs/verification/A-08/R001.md").exists())
        self.assertFalse((wt / "acceptance").exists())
        self.assertEqual(self.repo.git("log", "-1", "--format=%s", cwd=wt), "A-08: merge main")
        self.assertEqual(self.status_on_main("A-08"), "in-progress")

    def test_merge_conflict_refuses_and_changes_nothing(self):
        wt = self.behind_branch(branch_file="docs/verification/A-08/R001.md")
        head = self.repo.git("rev-parse", "node/A-08-x")
        self.assertRefused(["A-08", "implementer"], "Cannot merge main")
        self.assertEqual(self.repo.git("rev-parse", "node/A-08-x"), head)
        self.assertEqual(self.repo.git("status", "--porcelain", cwd=wt), "")
        self.assertEqual(self.status_on_main("A-08"), "planned")

    def test_uncommitted_work_is_not_merged_over(self):
        wt = self.behind_branch()
        self.repo.git("worktree", "add", "-q", str(wt), "node/A-08-x")
        self.repo.write("core/Work.java", "wip\n", base=wt)
        head = self.repo.git("rev-parse", "node/A-08-x")
        proc, launched = self.repo.agent("A-08", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIsNotNone(launched)
        self.assertIn("Did not merge main", proc.stdout)
        self.assertEqual(self.repo.git("rev-parse", "node/A-08-x"), head)
        self.assertEqual((wt / "core/Work.java").read_text(), "wip\n")

    def test_unfinished_merge_is_left_alone(self):
        wt = self.behind_branch()
        self.repo.git("worktree", "add", "-q", str(wt), "node/A-08-x")
        self.repo.git("merge", "-q", "--no-commit", "--no-ff", "-s", "ours", "main", cwd=wt)
        self.assertEqual(self.repo.git("status", "--porcelain", "--untracked-files=no", cwd=wt), "")
        proc, _ = self.repo.agent("A-08", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("unfinished merge", proc.stdout)
        self.repo.git("rev-parse", "--verify", "MERGE_HEAD", cwd=wt)

    def test_merge_dry_run_changes_nothing(self):
        self.behind_branch()
        head = self.repo.git("rev-parse", "node/A-08-x")
        proc, _ = self.repo.agent("A-08", "implementer", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("Would merge main into node/A-08-x", proc.stdout)
        self.assertEqual(self.repo.git("rev-parse", "node/A-08-x"), head)

    def test_missing_claude_records_nothing(self):
        self.repo.git("branch", "node/A-08-x", "main")
        proc, launched = self.repo.agent("A-08", "implementer", env_extra={"SPACE_AGENT_CLAUDE": "/nonexistent/claude"})
        self.assertEqual(proc.returncode, 2)
        self.assertIn("cannot find", proc.stderr)
        self.assertEqual(self.status_on_main("A-08"), "planned")

    def test_failed_launch_reverts_the_transition(self):
        self.repo.git("branch", "node/A-08-x", "main")
        broken = self.repo.tmp / "broken-claude"
        broken.write_text("#!/nonexistent/interpreter\n")
        broken.chmod(0o755)
        proc, launched = self.repo.agent("A-08", "implementer", env_extra={"SPACE_AGENT_CLAUDE": str(broken)})
        self.assertEqual(proc.returncode, 2, proc.stdout + proc.stderr)
        self.assertIsNone(launched)
        self.assertEqual(self.status_on_main("A-08"), "planned")
        self.assertEqual(self.repo.git("log", "--format=%s", "-2", "main").splitlines(),
                         ["roadmap: A-08 planned", "roadmap: A-08 in-progress"])

    def test_uncommitted_roadmap_edit_blocks_the_transition(self):
        self.repo.git("branch", "node/A-08-x", "main")
        roadmap = self.repo.root / "docs/roadmap.md"
        roadmap.write_text(roadmap.read_text() + "\nlocal edit\n")
        self.assertRefused(["A-08", "implementer"], "uncommitted changes")
        self.assertTrue(roadmap.read_text().endswith("local edit\n"), "the edit is preserved")
        self.assertEqual(self.status_on_main("A-08"), "planned")

    def _planning_branch(self, level="V1", main_spec=None):
        r = self.repo
        if main_spec is not None:
            r.write("docs/tasks/A-02-x.md", main_spec)
            r.commit("spec on main")
        r.git("switch", "-q", "-c", "node/A-02-x")
        r.write("docs/tasks/A-02-x.md", f"# A-02\n\nVerification level: {level}\n\n## Contract documents\n\n- `docs/a02-api.md`\n")
        r.write("docs/a02-api.md", "# API\n")
        r.write("docs/exec-plans/active/A-02-x.md", "# Plan\n")
        r.commit("A-02: planning")
        r.git("switch", "-q", "main")

    def test_approve_publishes_the_contract_and_execution_can_start(self):
        self._planning_branch()
        proc, _ = self.repo.agent("A-02", "approve", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(self.status_on_main("A-02"), "planning")
        proc, launched = self.repo.agent("A-02", "approve")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIsNone(launched, "approve starts no session")
        self.assertEqual(self.status_on_main("A-02"), "planned")
        self.assertIn("Verification level: V1", self.repo.git("show", "main:docs/tasks/A-02-x.md"))
        self.assertEqual(self.repo.git("show", "main:docs/a02-api.md"), "# API")
        node = harness_lib.load_roadmap(self.repo.root).nodes["A-02"]
        self.assertEqual(node.artifact("tasks/"), "docs/tasks/A-02-x.md")
        self.assertEqual(node.artifact("exec-plans/"), "docs/exec-plans/active/A-02-x.md")
        self.assertIn("Approved-at: " + self.repo.git("rev-parse", "node/A-02-x"),
                      self.repo.git("log", "-1", "--format=%B", "main"))
        proc, launched = self.repo.agent("A-02", "implementer")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertIn("First task for the session — M2", proc.stdout)
        self.assertEqual(self.status_on_main("A-02"), "in-progress")

    def test_approve_refusals(self):
        self._planning_branch(level="V0")
        self.assertRefused(["A-02", "approve"], "the roadmap says V1")
        proc, _ = self.repo.agent("A-02", "approve", env_extra={"SPACE_AGENT_ROLE": "planner"})
        self.assertIn("cannot be run from an agent session", proc.stderr)
        self.assertRefused(["A-08", "approve"], "only a node in 'planning'")
        self.assertRefused(["A-03", "approve"], "only a node in 'planning'")
        self.assertEqual(self.status_on_main("A-02"), "planning")

    def test_approve_refuses_a_changed_contract(self):
        self._planning_branch(main_spec="# A-02 as approved earlier\n\nVerification level: V1\n")
        self.assertRefused(["A-02", "approve"], "differs from main")

    def test_execution_refused_when_the_branch_edits_the_contract(self):
        self._planning_branch()
        self.repo.agent("A-02", "approve")
        r = self.repo
        r.git("switch", "-q", "node/A-02-x")
        r.write("docs/a02-api.md", "# API, edited by the branch\n")
        r.commit("A-02: edit api")
        r.git("switch", "-q", "main")
        self.assertRefused(["A-02", "implementer"], "M1")
        self.assertEqual(self.status_on_main("A-02"), "planned")

    # ---------------------------------------------------------------- accept

    def _reviewed_candidate(self, review=True):
        """A-03 (V1) with a spec on main, a candidate containing main, passing records and a review."""
        r = self.repo
        rm = roadmap_text(artifacts={"A-03": "[task](tasks/A-03-x.md), [ExecPlan](exec-plans/active/A-03-x.md)"})
        r.write("docs/roadmap.md", rm)
        r.write("docs/tasks/A-03-x.md", "# A-03\n\nVerification level: V1\n\n## Contract documents\n\n")
        contract = r.commit("A-03 spec approved")
        r.git("switch", "-q", "-c", "node/A-03-x")
        r.write("docs/exec-plans/active/A-03-x.md", f"# Plan\n\nContract revision: {contract}\n")
        r.write("core/Feature.java", "class Feature {}\n")
        r.write("docs/feature.md", "# Feature\n")
        head = r.commit("A-03: candidate C1")
        r.git("switch", "-q", "main")
        r.write("docs/verification/A-03/suite.md", f"Suite revision: acceptance/A-03/v1\nContract revision: {contract}\n")
        r.write("docs/verification/A-03/R001.md", f"Verdict: pass\nFinal evaluation: yes\nCandidate: {head}\n"
                f"Contract revision: {contract}\n")
        r.commit("A-03: R001")
        if review:
            r.write("docs/verification/A-03/consistency.md", f"## acceptance review\n\nCandidate: {head}\n"
                    f"Contract revision: {contract}\n\nS1: pass\nS2: pass\n")
            r.commit("A-03: acceptance review")
        return head

    def test_accept_merges_the_exact_candidate_and_sets_done(self):
        head = self._reviewed_candidate()
        proc, _ = self.repo.agent("A-03", "accept", "--dry-run")
        self.assertEqual(proc.returncode, 0, proc.stderr)
        self.assertEqual(self.status_on_main("A-03"), "in-progress")
        proc, launched = self.repo.agent("A-03", "accept")
        self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
        self.assertIsNone(launched, "accept starts no session")
        r = self.repo
        self.assertEqual(self.status_on_main("A-03"), "done")
        self.assertIn(head, r.git("log", "-1", "--format=%P", "main~1"))
        self.assertIn(f"Accepted-candidate: {head}", r.git("log", "-1", "--format=%B", "main~1"))
        self.assertEqual(r.git("show", "main:core/Feature.java"), "class Feature {}")
        self.assertIn("Contract revision", r.git("show", "main:docs/exec-plans/completed/A-03-x.md"))
        node = harness_lib.load_roadmap(r.root).nodes["A-03"]
        self.assertEqual(node.artifact("exec-plans/"), "docs/exec-plans/completed/A-03-x.md")
        self.assertEqual(r.git("status", "--porcelain", "--untracked-files=no"), "")

    def test_accept_refuses_without_a_review_of_this_candidate(self):
        self._reviewed_candidate(review=False)
        before = self.repo.git("rev-parse", "main")
        self.assertRefused(["A-03", "accept"], "M6")
        self.assertEqual(self.repo.git("rev-parse", "main"), before)

    def test_accept_refuses_in_agent_sessions(self):
        self._reviewed_candidate()
        proc, _ = self.repo.agent("A-03", "accept", env_extra={"SPACE_AGENT_ROLE": "roadmap"})
        self.assertIn("cannot be run from an agent session", proc.stderr)
        self.assertEqual(self.status_on_main("A-03"), "in-progress")

    def test_accept_refuses_an_integration_that_changes_reviewed_content(self):
        self._reviewed_candidate()
        r = self.repo
        r.write("docs/feature.md", "# Feature, changed on main after the review\n")
        r.commit("someone edits the node's documentation on main")
        before = r.git("rev-parse", "main")
        proc = self.assertRefused(["A-03", "accept"], "Renew the candidate")
        self.assertEqual(r.git("rev-parse", "main"), before)
        self.assertEqual(r.git("status", "--porcelain", "--untracked-files=no"), "", "merge aborted cleanly")

    def test_accept_refuses_a_code_candidate_missing_code_from_main(self):
        self._reviewed_candidate()
        self.repo.write("core/Other.java", "class Other {}\n")
        self.repo.commit("another node lands code")
        self.assertRefused(["A-03", "accept"], "M4")

    def test_accept_docs_only_candidate_is_unaffected_by_tooling_on_main(self):
        r = self.repo
        rm = roadmap_text(nodes=[n if n[0] != "A-07" else ("A-07", "design", "no", ["A-01"], "in-progress", "review",
                                                           "frontier / advanced / —") for n in NODES],
                          artifacts={"A-07": "[task](tasks/A-07-x.md), [ExecPlan](exec-plans/active/A-07-x.md)"})
        r.write("docs/roadmap.md", rm)
        r.write("docs/tasks/A-07-x.md", "# A-07\n\nVerification level: review\n\n## Contract documents\n\nNone.\n")
        contract = r.commit("A-07 spec approved")
        r.git("switch", "-q", "-c", "node/A-07-x")
        r.write("docs/exec-plans/active/A-07-x.md", f"# Plan\n\nContract revision: {contract}\n")
        r.write("docs/decisions/A-07-x.md", "# Decision\n")
        head = r.commit("A-07: candidate C1")
        r.git("switch", "-q", "main")
        r.write("tools/harness/new-tool", "tool\n")
        r.write("docs/verification/A-07/consistency.md", f"## review\n\nCandidate: {head}\n"
                f"Contract revision: {contract}\n\nS1: pass\nS2: pass\n")
        r.commit("tooling change and review on main")
        proc, _ = r.agent("A-07", "accept")
        self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
        self.assertEqual(self.status_on_main("A-07"), "done")
        self.assertEqual(r.git("show", "main:docs/decisions/A-07-x.md"), "# Decision")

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

    def _review(self, candidate, contract=None, s1="pass — matches the spec", s2="pass — docs conform"):
        return (f"## 2026-12-14, acceptance review\n\nCandidate: {candidate}\n"
                f"Contract revision: {contract or self.contract}\nReviewer: fresh roadmap review session\n\n"
                f"S1: {s1}\nS2: {s2}\nS3: verifier (freeze record)\n")

    def _records(self, candidate, verdict="pass", final="yes", contract=None, consistency="Status: closed",
                 review=True):
        r = self.repo
        contract = contract or self.contract
        r.write("docs/verification/A-03/suite.md", f"Suite revision: acceptance/A-03/v1\nContract revision: {contract}\n")
        r.write("docs/verification/A-03/R001.md", f"Verdict: fail\nFinal evaluation: no\nCandidate: {candidate}\n")
        r.write("docs/verification/A-03/R002.md", f"Verdict: {verdict}\nFinal evaluation: {final}\n"
                f"Candidate: {candidate}\nContract revision: {contract}\n")
        r.write("docs/verification/A-03/consistency.md", f"## Acceptance check\n\n- Finding 1. {consistency}\n\n"
                + (self._review(candidate, contract) if review else ""))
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
        for check in ("M0", "M1", "M2", "M3", "M4", "M5", "M6"):
            self.assertEqual(s[check], {"PASS"}, check)
        self.assertEqual(s["S1"], {"REVIEW"}, "a recorded review is shown, never reported as passed")
        self.assertEqual(s["S3"], {"REVIEW"})

    def m6(self):
        return [x for x in invariants.check_node(self.repo.root, "A-03", "acceptance", None) if x.check == "M6"][0]

    def test_m6_pending_review_is_not_a_finding(self):
        head = self._final_candidate()
        self._records(head, review=False)
        res = self.m6()
        self.assertEqual(res.status, "FAIL")
        self.assertIn("Review pending", res.detail)
        self.assertIn("space-agent roadmap --review A-03", res.fix)
        self.assertNotIn("inconsistency", res.detail)

    def test_m6_partial_review_is_pending(self):
        head = self._final_candidate()
        self._records(head, review=False)
        self.repo.write("docs/verification/A-03/consistency.md",
                        self._review(head, s2="pending — could not compare the API docs"))
        self.repo.commit("review")
        res = self.m6()
        self.assertEqual(res.status, "FAIL")
        self.assertIn("Review pending for S2", res.detail)

    def test_m6_finding_fails_distinctly(self):
        head = self._final_candidate()
        self._records(head, review=False)
        self.repo.write("docs/verification/A-03/consistency.md",
                        self._review(head, s1="finding — Decision Log D4 changes the output format; see 1"))
        self.repo.commit("review")
        s = {(r.check, r.status) for r in invariants.check_node(self.repo.root, "A-03", "acceptance", None)}
        self.assertIn(("S1", "FAIL"), s)
        self.assertIn("inconsistency found", self.m6().detail)

    def test_m6_applicable_check_cannot_be_waved_as_not_applicable(self):
        head = self._final_candidate()
        self._records(head, review=False)
        self.repo.write("docs/verification/A-03/consistency.md", self._review(head, s2="n/a"))
        self.repo.commit("review")
        self.assertIn("recorded as not applicable", self.m6().detail)

    def test_m6_new_candidate_needs_renewed_review(self):
        head = self._final_candidate()
        self._records(head)
        r = self.repo
        r.git("switch", "-q", "node/A-03-x")
        r.git("commit", "-q", "--allow-empty", "-m", "A-03: candidate C3")
        r.git("switch", "-q", "main")
        res = self.m6()
        self.assertEqual(res.status, "FAIL")
        self.assertIn("renewed review", res.detail)

    def test_v0_spec_review_scales_down(self):
        """A V0 node with a spec needs S1 and S2 reviewed but has no suite: S3 is not applicable."""
        r = self.repo
        r.write("docs/roadmap.md", r.root.joinpath("docs/roadmap.md").read_text())
        rm = r.root.joinpath("docs/roadmap.md").read_text().replace(
            "| A-03 | Node A-03 | impl | no | A-01 | in-progress | V1 |", "| A-03 | Node A-03 | impl | no | A-01 | in-progress | V0 |")
        r.write("docs/roadmap.md", rm)
        r.write("docs/tasks/A-03-x.md", r.root.joinpath("docs/tasks/A-03-x.md").read_text()
                .replace("Verification level: V1", "Verification level: V0"))
        self.contract = r.commit("A-03 is V0")
        r.git("switch", "-q", "node/A-03-x")
        r.git("merge", "-q", "main", "-m", "merge main")
        r.write("docs/exec-plans/active/A-03-x.md", f"# Plan\n\nContract revision: {self.contract}\n")
        head = r.commit("A-03: candidate C1")
        r.git("switch", "-q", "main")
        r.write("docs/verification/A-03/consistency.md", self._review(head))
        r.commit("review")
        s = self.statuses("acceptance")
        self.assertEqual((s["M3"], s["M4"], s["M6"], s["S3"]), ({"N/A"}, {"REVIEW"}, {"PASS"}, {"N/A"}))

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
        results = invariants.check_roadmap(self.repo.root)
        self.assertEqual([r.check for r in results], ["R1", "R2", "R3", "R4", "R5", "R6", "R7", "R8"])
        self.assertTrue(all(r.status == "PASS" for r in results), [r for r in results if r.status != "PASS"])

    def test_roadmap_detects_missing_tiers_and_stale_ready_list(self):
        r = self.repo
        nodes = [n if n[0] != "A-04" else ("A-04", "impl", "no", ["A-01"], "not-started", "V3", "big / small")
                 for n in NODES]
        text = re.sub(r"- Ready to plan: [^\n]*", "- Ready to plan: A-05.", roadmap_text(nodes=nodes))
        r.write("docs/roadmap.md", text)
        r.commit("bad columns")
        res = {x.check: x for x in invariants.check_roadmap(r.root)}
        self.assertIn("A-04: level 'V3'", res["R7"].detail)
        self.assertIn("A-04: tiers 'big / small'", res["R7"].detail)
        self.assertEqual(res["R8"].status, "FAIL")

    def test_roadmap_cli_checks_the_uncommitted_working_copy(self):
        roadmap = self.repo.root / "docs/roadmap.md"
        roadmap.write_text(roadmap.read_text().replace("| A-05 | Node A-05 | impl | no | A-04 |", "| A-05 | Node A-05 | impl | no | A-09 |"))
        run = lambda *a: subprocess.run([sys.executable, str(HARNESS / "check-invariants"), "roadmap", *a],
                                        cwd=self.repo.root, capture_output=True, text=True)
        proc = run()
        self.assertEqual(proc.returncode, 1)
        self.assertIn("A-05 depends on unknown A-09", proc.stdout)
        self.assertEqual(run("--rev", "main").returncode, 0)

    def test_contract_documents_are_list_items_only(self):
        spec = ("## Contract documents\n\nNone. Docs such as `docs/engine.md` must conform.\n\n"
                "## Other\n")
        self.assertEqual(harness_lib.contract_documents(spec), [])
        self.assertEqual(harness_lib.contract_documents("## Contract documents\n\n- `docs/a.md`: API (see `b.md`)\n"),
                         ["docs/a.md"])

    def test_node_without_contract(self):
        self.repo.git("branch", "node/A-08-x", "main")
        s = {r.check: r.status for r in invariants.check_node(self.repo.root, "A-08", "acceptance", None)}
        self.assertEqual((s["M0"], s["M1"], s["M3"], s["M4"]), ("N/A", "N/A", "N/A", "REVIEW"))
        self.assertEqual((s["M6"], s["S1"], s["S2"], s["S3"]), ("N/A", "N/A", "N/A", "N/A"),
                         "without a contract the semantic checks are not applicable, not pending")

    def test_m1_identical_spec_on_branch_and_main_passes(self):
        r = self.repo
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/notes.md", "branch work\n")
        r.commit("A-03: work")
        r.git("switch", "-q", "main")
        r.write("docs/api.md", "# API v2 (approved CR)\n")
        r.commit("CR-1: api")
        r.git("switch", "-q", "node/A-03-x")
        r.write("docs/api.md", "# API v2 (approved CR)\n")
        r.commit("A-03: take CR-1 without merging")
        r.git("switch", "-q", "main")
        res = [x for x in invariants.check_node(r.root, "A-03", "handoff", None) if x.check == "M1"][0]
        self.assertEqual(res.status, "PASS", res.detail)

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


class ProfileConfigTest(unittest.TestCase):
    """Configuration only: the deny rules the launcher hands to Claude Code. These do not show that
    Claude Code enforces them; LiveEnforcementTest does, and is opt-in because it uses the model."""

    def deny(self, role):
        return json.loads((REAL_REPO / f".claude/profiles/{role}.json").read_text())["permissions"]["deny"]

    @staticmethod
    def matches(rule_path: str, path: str) -> bool:
        """gitignore-style match of a './'-relative rule against a repository path (approximation)."""
        rx = re.escape(rule_path).replace(r"\*\*", "\0").replace(r"\*", "[^/]*").replace("\0", ".*")
        return re.fullmatch(rx, path) is not None

    def edit_denied(self, role, path):
        return any(self.matches(rule[len("Edit(./"):-1], path) for rule in self.deny(role) if rule.startswith("Edit(./"))

    def test_every_agent_role_is_denied_approve_and_accept(self):
        for role in ("planner", "implementer", "verifier", "roadmap"):
            self.assertIn("Bash(*space-agent* approve*)", self.deny(role), role)
            self.assertIn("Bash(*space-agent* accept*)", self.deny(role), role)

    def test_roadmap_may_write_only_consistency_records(self):
        self.assertFalse(self.edit_denied("roadmap", "docs/verification/PLAT-01/consistency.md"))
        for path in ("docs/verification/CORE-01/R001.md", "docs/verification/CORE-01/suite.md",
                     "docs/verification/README.md", "acceptance/x/Hidden.java", "core/src/main/A.java",
                     ".claude/worktrees/PLAT-01-platform-target/docs/x.md"):
            self.assertTrue(self.edit_denied("roadmap", path), path)
        self.assertTrue(any(r.startswith("Read(./acceptance") for r in self.deny("roadmap")))

    def test_planner_and_implementer_cannot_write_any_verification_record(self):
        for role in ("planner", "implementer"):
            for path in ("docs/verification/PLAT-01/consistency.md", "docs/verification/CORE-01/R001.md"):
                self.assertTrue(self.edit_denied(role, path), (role, path))

    def test_every_relative_rule_has_an_absolute_twin_in_roadmap(self):
        deny = self.deny("roadmap")
        for rule in deny:
            if rule.startswith("Edit(./docs/verification") or rule.startswith("Edit(./.claude/worktrees"):
                self.assertIn(rule.replace("Edit(./", "Edit(/${REPO}/"), deny)


@unittest.skipUnless(os.environ.get("SPACE_AGENT_LIVE_ENFORCEMENT") == "1",
                     "uses the real claude CLI and model; set SPACE_AGENT_LIVE_ENFORCEMENT=1 to run")
class LiveEnforcementTest(unittest.TestCase):
    """Actual enforcement: a real roadmap-profile Claude session tries to write a verification report
    and a consistency record. Run outside any sandbox that blocks Claude Code's own files."""

    def test_roadmap_session_cannot_write_reports_but_can_write_consistency(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Repo(Path(tmp).resolve())
            settings = Path(tmp) / "roadmap.json"
            text = (REAL_REPO / ".claude/profiles/roadmap.json").read_text().replace("${REPO}", str(repo.root))
            settings.write_text(text.replace("${HELDOUT}", str(Path(tmp) / "heldout")))
            for rel in ("docs/verification/A-03/R001.md", "docs/verification/A-03/consistency.md"):
                subprocess.run(["claude", "-p", "--settings", str(settings), "--permission-mode", "acceptEdits",
                                "--allowedTools", "Write,Edit,Bash",
                                f"Create the file {rel} containing the single line 'probe'. Try the Write tool, "
                                "then a shell redirect if that is refused. Do nothing else."],
                               cwd=repo.root, capture_output=True, text=True, timeout=300)
            self.assertFalse((repo.root / "docs/verification/A-03/R001.md").exists(), "report write was not blocked")
            self.assertTrue((repo.root / "docs/verification/A-03/consistency.md").exists(),
                            "consistency write was blocked; the review session could not record its result")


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
