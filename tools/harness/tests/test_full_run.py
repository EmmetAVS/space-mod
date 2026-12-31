"""Tests for full-run and the evidence accept needs from it.

A stand-in for Gradle takes the place of the real one: it writes the JUnit reports and the information file that
the real build and full-run.init.gradle would, and its behaviour is set per task in a JSON file. No suite is run.
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import tempfile
import textwrap
import time
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_harness import HARNESS, REAL_REPO, Repo, roadmap_text  # noqa: E402
import full_run  # noqa: E402
import harness_lib  # noqa: E402
import invariants  # noqa: E402

MOCK_GRADLE = textwrap.dedent("""\
    #!/usr/bin/env python3
    import json, os, sys, time
    from pathlib import Path
    args = sys.argv[1:]
    plan = json.loads(Path(os.environ["MOCK_PLAN"]).read_text())
    props = dict(a[2:].split("=", 1) for a in args if a.startswith("-P"))
    with open(os.environ["MOCK_CALLS"], "a") as f:
        f.write(json.dumps({"args": args, "at": time.time()}) + "\\n")
    if "fullRun.list" in props:
        for t in args:
            for cls, test in plan.get("tests", {}).get(t, [[t.split(":")[-1], "a()"]]) if t in plan["testTasks"] else []:
                out = Path(props["fullRun.list"]) / t.split(":")[-1]
                out.mkdir(exist_ok=True)
                (out / ("TEST-%s-%s.xml" % (cls, test))).write_text(
                    '<testsuite><testcase classname="%s" name="%s"><skipped/></testcase></testsuite>' % (cls, test))
        sys.exit(plan.get("list", 0))
    task = props.get("fullRun.task")
    if not task:
        missing = [p for p in plan.get("needs", []) if not Path(p).exists()]
        print("> Task :mod:jar", missing); sys.exit(1 if missing else plan.get("prepare", 0))
    known = plan["testTasks"]
    results = Path("acceptance/build/test-results") / task.split(":")[-1]
    Path(props["fullRun.info"]).write_text(json.dumps(
        {"testTasks": known, **({"results": str(results.resolve())} if task in known else {})}))
    if "--dry-run" in args:
        sys.exit(1 if plan.get("unknown") in args else 0)
    do = plan.get(props["fullRun.info"].split("/")[-1].rsplit("-", 1)[0], {})
    time.sleep(do.get("sleep", 0))
    if do.get("edit"):
        Path(do["edit"]).write_text("changed during the run")
    print("> Task " + task + do.get("state", ""))
    if task in known and not do.get("state"):
        results.mkdir(parents=True, exist_ok=True)
        (results / "TEST-a.xml").write_text('<testsuite tests="%d" failures="%d" errors="0" skipped="%d"/>'
                                            % (do.get("cases", 5), do.get("failed", 0), do.get("skipped", 0)))
    with open(os.environ["MOCK_CALLS"], "a") as f:
        f.write(json.dumps({"done": task, "at": time.time()}) + "\\n")
    sys.exit(1 if do.get("failed") else do.get("exit", 0))
""")

STEPS = [
    {"id": "all", "task": ":acceptance:test", "lane": "cpu", "cases": 5, "covers": ["OLD-01.MANIFEST.sha256"]},
    {"id": "servers", "task": ":acceptance:oldTest", "lane": "server", "cases": 5,
     "init": ["acceptance/old/old.init.gradle"], "jars": {"old.jar": "acceptance/old/build-old.sh"}},
    {"id": "timed", "task": ":acceptance:oldPerformance", "lane": "alone", "init": ["acceptance/old/old.init.gradle"],
     "before": ["core/"]},
]


class FullRunCase(unittest.TestCase):
    """V-01 is in progress, with a candidate, a frozen suite and an evaluation worktree at the candidate."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        nodes = [("B-01", "impl", "no", [], "done", "V0", "standard / standard / —"),
                 ("V-01", "impl", "no", ["B-01"], "in-progress", "V1", "advanced / standard / advanced")]
        self.repo = r = Repo(self.tmp, roadmap=roadmap_text(nodes=nodes, artifacts={"V-01": "[task](tasks/V-01-x.md)"}))
        self.registry(STEPS)
        r.write(".gitignore", ".claude/worktrees/\nbuild/\n")
        r.write("acceptance/OLD-01.MANIFEST.sha256", "x\n")
        r.write("acceptance/old/old.init.gradle", "x\n")
        r.write("acceptance/old/build-old.sh", "mkdir -p build && touch build/old.jar && echo made && echo build/old.jar\n")
        r.write("docs/tasks/V-01-x.md", "# V-01\n\nVerification level: V1\n\n## Contract documents\n\nNone.\n")
        self.contract = r.commit("base")
        self.trees = r.root / ".claude/worktrees"
        r.git("worktree", "add", "-q", "-b", "node/V-01-x", str(self.trees / "V-01-x"), "main")
        self.author = self.trees / "verify-V-01"
        r.git("worktree", "add", "-q", "-b", "verify/V-01", str(self.author), "main")
        self.head = self.candidate(1, {"core/V01.java": "class V01 {}\n"})
        self.freeze(1, {"acceptance/src/V01Test.java": "cases\n"})
        self.ev = self.trees / "eval-V-01"
        r.git("worktree", "add", "-q", "--detach", str(self.ev), self.head)
        gradle = self.tmp / "gradle-mock"
        gradle.write_text(MOCK_GRADLE)
        gradle.chmod(0o755)
        self.calls_file = self.tmp / "calls.jsonl"
        self.plan(**{})
        self.env = {**os.environ, "SPACE_MOD_GRADLE": str(gradle), "MOCK_PLAN": str(self.tmp / "plan.json"),
                    "MOCK_CALLS": str(self.calls_file), "JAVA_HOME": "/jdk/21/Contents/Home",
                    "GRADLE_USER_HOME": str(self.tmp / "gh"), "TMPDIR": str(self.tmp)}

    # ---- helpers

    def registry(self, steps, exempt=None):
        self.repo.write("tools/harness/suites.json", json.dumps({"exempt": exempt or {}, "steps": steps}))

    def commit(self, cwd, files, msg):
        for rel, text in files.items():
            self.repo.write(rel, text, base=cwd)
        self.repo.git("add", "-A", cwd=cwd)
        self.repo.git("commit", "-q", "--allow-empty", "-m", msg, cwd=cwd)
        return self.repo.git("rev-parse", "HEAD", cwd=cwd)

    def candidate(self, n, files):
        return self.commit(self.trees / "V-01-x", files, f"V-01: candidate C{n}")

    def freeze(self, n, files):
        self.commit(self.author, {**files, "docs/verification/V-01/suite.md":
                                  f"Suite revision: acceptance/V-01/v{n}\nContract revision: {self.contract}\n"}, f"V-01: v{n}")
        self.repo.git("tag", f"acceptance/V-01/v{n}", "verify/V-01")

    def plan(self, **behaviour):
        self.behaviour = {"testTasks": [":acceptance:test", ":acceptance:oldTest"], **behaviour}
        (self.tmp / "plan.json").write_text(json.dumps(self.behaviour))

    def run_tool(self, *args, code=0):
        self.calls_file.write_text("")
        return self.tool("V-01", *args, code=code)

    def tool(self, *args, code=0):
        proc = subprocess.run([sys.executable, str(HARNESS / "full-run"), *args], cwd=self.author, env=self.env,
                              capture_output=True, text=True, timeout=60)
        self.assertEqual(proc.returncode, code, proc.stdout + proc.stderr)
        return proc.stdout + proc.stderr

    def calls(self):
        return [json.loads(l) for l in self.calls_file.read_text().splitlines()]

    def ran(self):
        return sorted(c["done"] for c in self.calls() if "done" in c)

    def records(self):
        return sorted((self.author / "docs/verification/V-01").glob("full-run-*.json"))

    def report(self, line, n=1):
        """Commit the final report with whatever record there is, and return check M3."""
        self.commit(self.author, {f"docs/verification/V-01/R{n:03}.md":
                                  f"Verdict: pass\nFinal evaluation: yes\nCandidate: {self.head}\nContract revision: "
                                  f"{self.contract}\nSuite revision: acceptance/V-01/v1\n{line}\n"}, f"V-01: R{n:03}")
        return self.m3()

    def m3(self):
        return next(r for r in invariants.check_node(self.repo.root, "V-01") if r.check == "M3")


class RunTest(FullRunCase):
    def test_full_run_is_recorded_and_accepted(self):
        out = self.run_tool()
        [path] = self.records()
        record = json.loads(path.read_text())
        self.assertEqual((record["result"], record["candidate"]), ("pass", self.head))
        steps = {s["id"]: s["attempts"][-1] for s in record["steps"]}
        self.assertEqual(steps["servers"]["cases"], 5)
        self.assertGreaterEqual(steps["servers"]["seconds"], 0)
        self.assertNotIn("cases", steps["timed"], "a task that is no JUnit task has no counts")
        self.assertIn("| `servers` | 5 | 0 | 0 | 0 |", out)
        self.assertEqual((self.ev / "acceptance/src/V01Test.java").read_text(), "cases\n", "the new suite was installed")
        result = self.report(f"Full run: {path.name}")
        self.assertEqual(result.status, "PASS", result.detail)

    def test_command_of_a_step(self):
        self.registry([STEPS[0], {**STEPS[1], "exclude": "old.Slow", "classes": 4},
                       {"id": "one", "task": ":acceptance:oldTest", "lane": "alone", "only": "old.Slow", "before": ["core/"]}])
        self.repo.commit("registry")
        self.run_tool()
        by_step = {next(a for a in c["args"] if a.startswith("-PfullRun.info=")).split("/")[-1]: c["args"]
                   for c in self.calls() if "args" in c and "--rerun" in c["args"]}
        args = by_step["servers-1.json"]
        self.assertEqual(args[args.index(":acceptance:oldTest") + 1], "--rerun")
        self.assertIn("-PfullRun.exclude=old.Slow", args)
        self.assertIn("-PfullRun.classes=4", args)
        self.assertIn(f"-Pold.jar={self.ev}/build/old.jar", args, "the last line the script printed")
        scripts = [args[i + 1] for i, a in enumerate(args) if a == "-I"]
        self.assertEqual(scripts, ["acceptance/old/old.init.gradle", str(HARNESS / "full-run.init.gradle")])
        self.assertEqual(by_step["one-1.json"][-3:], ["--rerun", "--tests", "old.Slow"])

    def test_lanes_overlap_and_timed_steps_run_alone(self):
        self.plan(all={"sleep": 1}, servers={"sleep": 1})
        self.run_tool()
        start = {c["args"][-2]: c["at"] for c in self.calls() if "args" in c and "--rerun" in c["args"]}
        done = {c["done"]: c["at"] for c in self.calls() if "done" in c}
        self.assertLess(start[":acceptance:oldTest"], done[":acceptance:test"])
        self.assertLess(start[":acceptance:test"], done[":acceptance:oldTest"])
        self.assertGreater(start[":acceptance:oldPerformance"], max(done[":acceptance:test"], done[":acceptance:oldTest"]))

    def test_failure_is_recorded_other_steps_run_and_only_it_runs_again(self):
        self.plan(servers={"failed": 2})
        self.assertIn("2 failed", self.run_tool(code=1))
        self.assertEqual(len(self.ran()), 3)
        first = self.records()[0]
        self.assertEqual(json.loads(first.read_text())["result"], "fail")
        self.assertIn("servers: 2 failed", self.report(f"Full run: {first.name}").detail)
        self.plan()
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest"], "passed steps are not repeated")
        record = json.loads(self.records()[1].read_text())
        self.assertEqual([a["failed"] for s in record["steps"] if s["id"] == "servers" for a in s["attempts"]], [2, 0],
                         "the failed attempt stays in the record")
        self.assertEqual(self.report(f"Full run: {self.records()[1].name}", 2).status, "PASS")
        self.run_tool("--fresh")
        self.assertEqual(len(self.ran()), 3)

    def test_what_did_not_really_run_fails(self):
        for behaviour, reason in (({"cases": 3}, "3 cases ran, expected at least 5"),
                                  ({"skipped": 1}, "1 cases skipped"),
                                  ({"state": " UP-TO-DATE"}, "did not run (UP-TO-DATE)"),
                                  ({"exit": 7}, "Gradle exited with 7")):
            with self.subTest(reason):
                self.plan(all=behaviour)
                self.assertIn(reason, self.run_tool(code=1))

    def test_a_stopped_run_stops_its_builds_and_can_be_continued(self):
        self.plan(servers={"sleep": 30})
        self.calls_file.write_text("")
        proc = subprocess.Popen([sys.executable, str(HARNESS / "full-run"), "V-01"], cwd=self.author, env=self.env,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        deadline = time.time() + 30
        while ":acceptance:test" not in self.ran() and time.time() < deadline:
            time.sleep(0.1)
        time.sleep(0.5)  # until its result is saved
        proc.terminate()
        out, _ = proc.communicate(timeout=15)  # ends although the server step had 30 s to go
        self.assertEqual(proc.returncode, 143, out)
        self.assertEqual((self.ran(), self.records()), ([":acceptance:test"], []))
        self.plan()
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldPerformance", ":acceptance:oldTest"])

    def test_a_change_to_the_worktree_during_the_run_voids_it(self):
        self.plan(all={"edit": "core/V01.java"})
        self.assertIn("not exactly the candidate", self.run_tool(code=2))
        self.assertEqual(self.records(), [])

    def test_a_candidate_that_does_not_build_stops_before_the_suites(self):
        self.plan(prepare=1)
        self.assertIn("does not build", self.run_tool(code=2))
        self.assertEqual(self.ran(), [])


class EnvironmentTest(unittest.TestCase):
    def test_java_options_that_are_missing_are_added(self):
        with tempfile.TemporaryDirectory() as tmp:
            ipv4, tmpdir = "-Djava.net.preferIPv4Stack=true", f"-Djava.io.tmpdir={tmp}/tmp"
            for given, expected in (("", f"{ipv4} {tmpdir}"), (ipv4, f"{ipv4} {tmpdir}"),
                                    ("-Xmx1g -Djava.io.tmpdir=/t", f"-Xmx1g -Djava.io.tmpdir=/t {ipv4}")):
                with unittest.mock.patch.dict(os.environ, {"JAVA_TOOL_OPTIONS": given, "JAVA_HOME": "/j",
                                                           "GRADLE_USER_HOME": "/g"}):
                    self.assertEqual(full_run.run_environment(Path(tmp))["JAVA_TOOL_OPTIONS"], expected)


class ListingTest(FullRunCase):
    def test_a_new_suite_must_be_listed_and_its_own_list_is_picked_up(self):
        self.freeze(2, {"acceptance/V-01.MANIFEST.sha256": "x\n", "acceptance/v01/v01.init.gradle": "x\n"})
        out = self.run_tool(code=2)
        self.assertIn("acceptance/V-01.MANIFEST.sha256 is in no step's 'covers'", out)
        self.assertIn("acceptance/v01/v01.init.gradle is used by no step", out)
        self.assertEqual(self.calls(), [])
        own = {"steps": [{"id": "v01Test", "task": ":acceptance:v01Test", "lane": "cpu", "cases": 5,
                          "init": ["acceptance/v01/v01.init.gradle"], "covers": ["V-01.MANIFEST.sha256"]}]}
        self.commit(self.author, {"docs/verification/V-01/suites.json": json.dumps(own)}, "V-01: steps")
        self.plan(testTasks=[":acceptance:test", ":acceptance:oldTest", ":acceptance:v01Test"])
        self.run_tool()
        self.assertIn(":acceptance:v01Test", self.ran())

    def test_a_suite_accepted_since_the_freeze_is_installed_too(self):
        self.repo.write("acceptance/NEW-01.MANIFEST.sha256", "x\n")
        self.repo.commit("another node's suite is accepted")
        self.assertIn("NEW-01.MANIFEST.sha256", self.run_tool(code=2))
        self.registry([{**STEPS[0], "covers": ["OLD-01.MANIFEST.sha256", "NEW-01.MANIFEST.sha256"]}, *STEPS[1:]])
        self.repo.commit("list it")
        self.run_tool()
        self.assertTrue((self.ev / "acceptance/NEW-01.MANIFEST.sha256").exists())

    def test_unlisted_or_unknown_gradle_tasks_are_found_before_anything_runs(self):
        self.plan(testTasks=[":acceptance:test", ":acceptance:oldTest", ":acceptance:extraTest"])
        self.assertIn("no step runs: :acceptance:extraTest", self.run_tool("--check", code=2))
        self.plan(unknown=":acceptance:oldPerformance")
        self.assertIn("cannot configure", self.run_tool("--check", code=2))
        self.plan()
        self.run_tool("--check")
        self.assertEqual(self.ran(), [])

    def test_wrong_listing(self):
        for steps, message in (([*STEPS, STEPS[0]], "listed twice"),
                               ([*STEPS, {"id": "x", "task": "t", "lane": "cpu"}], "needs a 'task'"),
                               ([*STEPS, {"id": "x", "task": ":a:t", "lane": "cpu", "case": 1}], "unknown fields: case"),
                               ([*STEPS, {"id": "x", "task": ":a:t", "lane": "cpu", "init": ["no.gradle"]}], "no.gradle")):
            with self.subTest(message):
                self.registry(steps)
                self.repo.commit("registry")
                self.assertIn(message, self.run_tool(code=2))

    def test_the_real_listing_matches_the_suites_on_main(self):
        """Every accepted suite in this repository is listed. Only file names are read."""
        tree = harness_lib.git(REAL_REPO, "rev-parse", "main^{tree}")
        listing = json.loads((HARNESS / "suites.json").read_text())
        show = full_run.show
        full_run.show = lambda repo, rev, path: json.dumps(listing) if path == full_run.REGISTRY else show(repo, rev, path)
        self.addCleanup(setattr, full_run, "show", show)
        steps = full_run.load_steps(REAL_REPO, tree)
        self.assertIn("persist01Test", [s["id"] for s in steps])


class RefusalTest(FullRunCase):
    def test_conflicting_or_superseded_candidate_is_not_run(self):
        self.repo.write("core/V01.java", "class V01 { int other; }\n")
        self.repo.commit("another node's code")
        self.assertIn("could not be accepted", self.run_tool(code=2))
        self.repo.git("merge", "-q", "-X", "ours", "main", cwd=self.trees / "V-01-x")
        self.head = self.candidate(2, {})
        self.assertIn(f"checkout --detach {self.head}", self.run_tool(code=2))
        self.assertEqual(self.calls(), [])

    def test_suite_changed_after_the_freeze(self):
        self.commit(self.author, {"acceptance/src/V01Test.java": "looser\n"}, "V-01: edit")
        self.assertIn("has changed since acceptance/V-01/v1", self.run_tool(code=2))

    def test_uncommitted_suite_work_in_the_evaluation_worktree_is_kept(self):
        probe = self.ev / "acceptance/src/Probe.java"
        probe.parent.mkdir(parents=True, exist_ok=True)
        probe.write_text("a verifier's probe\n")
        self.assertIn("acceptance/src/Probe.java", self.run_tool(code=2))
        self.assertEqual(probe.read_text(), "a verifier's probe\n")
        probe.write_text("cases\n")  # the same text is in a commit, so nothing is lost
        self.run_tool()
        self.assertFalse(probe.exists())


class SelectionTest(FullRunCase):
    """Before acceptance only the steps run that the node's change can affect; `full-run main` runs them all."""

    def setUp(self):
        super().setUp()
        # Like real suites, V-01's is not among the files that other steps read.
        self.repo.git("rm", "-q", "acceptance/src/V01Test.java", cwd=self.author)
        self.commit(self.author, {}, "V-01: v1")
        self.repo.git("tag", "-f", "acceptance/V-01/v1", "verify/V-01")

    def select(self, **before):
        """List the steps with these 'before' fields; None leaves it out."""
        steps = [{k: v for k, v in s.items() if k != "before"} for s in STEPS]
        self.registry([{**s, **({"before": before[s["id"]]} if before.get(s["id"]) else {})} for s in steps])
        self.repo.commit("registry")

    def accept_evidence(self):
        self.commit(self.author, {}, "V-01: record")
        return self.report(f"Full run: {max(self.records(), key=lambda p: p.stat().st_mtime_ns).name}")

    def test_only_steps_that_the_change_needs(self):
        self.select(all=["core/"], servers=["mod/region/"])
        out = self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:test"])
        self.assertIn("all: core/V01.java changes", out)
        self.assertIn("Left to `full-run main`: servers, timed", out)
        self.assertEqual(self.accept_evidence().status, "PASS")

    def test_a_step_that_is_left_out_does_not_pass_unnoticed(self):
        self.select(all=["core/"], servers=["core/"])
        self.run_tool()
        path = self.records()[-1]
        record = json.loads(path.read_text())
        record["steps"] = [s for s in record["steps"] if s["id"] == "all"]
        path.write_text(json.dumps(record))
        self.assertIn("servers did not run as now listed (core/V01.java changes)", self.accept_evidence().detail)

    def test_without_before_any_product_change_counts_but_not_for_timed_steps(self):
        self.select()
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest", ":acceptance:test"])

    def test_shared_build_files_need_every_untimed_step(self):
        self.select(all=["core/"], servers=["mod/region/"])
        self.head = self.candidate(2, {"gradle.properties": "x\n"})
        self.repo.git("checkout", "-q", "--detach", self.head, cwd=self.ev)
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest", ":acceptance:test"])

    def test_development_tests_and_documents_need_no_step(self):
        self.select(all=["core/"], servers=["mod/"])
        self.repo.git("rm", "-q", "core/V01.java", cwd=self.trees / "V-01-x")
        self.head = self.candidate(2, {"core/src/test/java/A.java": "x\n", "docs/a.md": "x\n"})
        self.repo.git("checkout", "-q", "--detach", self.head, cwd=self.ev)
        self.run_tool()
        self.assertEqual(self.ran(), [])
        self.assertEqual(self.accept_evidence().status, "PASS")

    def test_a_changed_suite_is_needed_also_a_timed_one(self):
        self.select(all=["mod/"], servers=["mod/"])
        self.freeze(2, {"acceptance/old/old.init.gradle": "corrected\n"})
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldPerformance", ":acceptance:oldTest"])

    def test_another_suites_sources_need_no_step_but_what_suites_share_needs_them(self):
        self.select(all=["mod/"], servers=["mod/"])
        self.freeze(2, {"acceptance/src/test/java/v01/V01Test.java": "mentions old\n"})
        self.run_tool()
        self.assertEqual(self.ran(), [])
        self.freeze(3, {"acceptance/OLD-01.MANIFEST.sha256": "changed\n"})
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:test"])
        self.freeze(4, {"acceptance/build.gradle.kts": "shared\n"})
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest", ":acceptance:test"])

    def test_main_runs_everything_and_a_failure_there_is_needed_until_it_passes(self):
        self.select(all=["core/"], servers=["mod/region/"])
        self.plan(servers={"failed": 1})
        out = self.tool("main", code=1)
        self.assertEqual(len(self.ran()), 3)
        self.assertIn("STILL FAILING, and needed for every acceptance: servers", out)
        self.assertEqual(self.repo.git("rev-parse", "--abbrev-ref", "HEAD"), "main")
        [name] = self.repo.git("ls-tree", "--name-only", "nightly").splitlines()
        self.assertEqual(json.loads(self.repo.git("show", f"nightly:{name}"))["result"], "fail")
        # The node did not cause it, but it cannot be accepted without the step ...
        self.assertIn("servers: it fails on main since", self.run_tool(code=1))
        self.assertIn("servers: 1 failed", self.accept_evidence().detail)
        # ... and a run on main that passes ends that. Only the failed step is repeated.
        self.plan()
        self.calls_file.write_text("")
        self.assertNotIn("STILL FAILING", self.tool("main"))
        self.assertEqual(self.ran(), [":acceptance:oldTest"])
        self.assertEqual(len(self.repo.git("ls-tree", "--name-only", "nightly").splitlines()), 2)
        self.assertEqual(full_run.failing_on_main(self.repo.root), {})

    def test_a_failure_on_main_ends_with_the_node_that_repairs_it(self):
        self.select(all=["core/"], servers=["mod/region/"])
        self.plan(servers={"failed": 1})
        self.tool("main", code=1)
        time.sleep(1.1)  # times are in whole seconds
        self.plan()
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest", ":acceptance:test"])
        self.assertEqual(self.accept_evidence().status, "PASS")
        self.assertEqual(list(full_run.failing_on_main(self.repo.root)), ["servers"], "not accepted yet")
        self.repo.git("merge", "-q", "verify/V-01")
        self.assertEqual(full_run.failing_on_main(self.repo.root), {})

    def test_the_run_on_main_and_a_node_share_passes(self):
        self.tool("main")
        self.head = self.candidate(2, {"docs/notes.md": "x\n"})
        self.repo.git("rm", "-q", "core/V01.java", cwd=self.trees / "V-01-x")
        self.head = self.candidate(3, {})
        self.repo.git("checkout", "-q", "--detach", self.head, cwd=self.ev)
        self.freeze(2, {"acceptance/old/build-old.sh": self.repo.git("show", "main:acceptance/old/build-old.sh") + "\n# x\n"})
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldPerformance", ":acceptance:oldTest"], "all does not read it")


class CombinedTest(FullRunCase):
    """main gains code, and a suite that needs it, after the candidate."""

    def setUp(self):
        super().setUp()
        self.repo.write("core/Other.java", "class Other {}\n")
        self.repo.write("acceptance/src/OtherTest.java", "needs Other\n")
        self.other = self.repo.commit("another node is accepted")
        self.plan(needs=["core/Other.java", "core/V01.java", "acceptance/src/OtherTest.java", "acceptance/src/V01Test.java"])

    def head_of(self, worktree):
        return self.repo.git("rev-parse", "HEAD", cwd=worktree)

    def evidence(self):
        self.commit(self.author, {}, "V-01: record")
        return self.report(f"Full run: {max(self.records(), key=lambda p: p.stat().st_mtime_ns).name}")

    def test_the_candidate_is_tested_together_with_main(self):
        self.assertIn("the two are tested together", self.run_tool())
        [path] = self.records()
        record = json.loads(path.read_text())
        self.assertEqual((record["candidate"], record["main"]), (self.head, self.other))
        self.assertEqual(self.head_of(self.ev), self.head, "the candidate is back afterwards")
        self.assertFalse((self.ev / "core/Other.java").exists())
        result = self.evidence()
        self.assertEqual(result.status, "PASS", result.detail)

    def test_also_with_the_frozen_suite_restored_and_after_merging_main_into_the_verifiers_branch(self):
        self.repo.git("merge", "-q", "--no-edit", "main", cwd=self.author)
        self.repo.git("restore", "--source=acceptance/V-01/v1", "--staged", "--worktree", "--", "acceptance", cwd=self.ev)
        self.run_tool()
        self.assertEqual(self.evidence().status, "PASS")

    def test_a_failed_or_stopped_run_puts_the_candidate_back_and_can_be_continued(self):
        self.plan(servers={"failed": 1})
        self.run_tool(code=1)
        self.assertEqual(self.head_of(self.ev), self.head)
        self.plan()
        self.run_tool()
        self.assertEqual(self.ran(), [":acceptance:oldTest"], "passed steps are kept")

    def test_uncommitted_suite_work_is_kept(self):
        self.repo.write("acceptance/src/Probe.java", "a probe\n", base=self.ev)
        self.assertIn("acceptance/src/Probe.java", self.run_tool(code=2))
        self.assertEqual((self.ev / "acceptance/src/Probe.java").read_text(), "a probe\n")
        self.assertEqual(self.head_of(self.ev), self.head)

    def test_a_record_of_the_candidate_alone_does_not_count(self):
        self.run_tool()
        [path] = self.records()
        record = json.loads(path.read_text())
        del record["product"]
        path.write_text(json.dumps(record))
        self.assertIn("did not test the candidate together with", self.evidence().detail)

    def test_the_run_on_main_after_acceptance_reuses_it(self):
        self.run_tool()
        self.assertEqual(self.evidence().status, "PASS")
        self.repo.git("merge", "-q", "--no-edit", "node/V-01-x")
        self.repo.git("merge", "-q", "--no-edit", "verify/V-01")
        self.calls_file.write_text("")
        self.tool("main")
        self.assertEqual(self.ran(), [], "main is now exactly what was tested")


class DoubledTest(FullRunCase):
    OWN = {"id": "v01Test", "task": ":acceptance:v01Test", "lane": "cpu", "cases": 5,
           "init": ["acceptance/v01/v01.init.gradle"], "covers": ["V-01.MANIFEST.sha256"]}
    TASKS = [":acceptance:test", ":acceptance:oldTest", ":acceptance:v01Test"]

    def suite(self, shared, **more):
        """V-01's suite with a step of its own, whose tests are also in the general step if `shared`."""
        self.freeze(2, {"acceptance/V-01.MANIFEST.sha256": "x\n", "acceptance/v01/v01.init.gradle": "x\n",
                        "docs/verification/V-01/suites.json": json.dumps({"steps": [self.OWN]})})
        own = [["v01.CostTest", "cost(int)"], ["v01.CostTest", "other()"]]
        self.plan(testTasks=self.TASKS, tests={":acceptance:v01Test": own,
                                              ":acceptance:test": [["old.ATest", "a()"], *(own if shared else [])]}, **more)

    def test_a_new_step_whose_tests_another_step_runs_is_refused_before_anything_runs(self):
        self.suite(shared=True)
        out = self.run_tool(code=2)
        self.assertIn("2 tests are in both all and v01Test", out)
        self.assertIn("belong in the suite's directory", out)
        self.assertEqual(self.ran(), [])
        self.plan(testTasks=self.TASKS)
        self.run_tool()
        self.assertIn(":acceptance:v01Test", self.ran())

    def test_an_exclusion_in_the_listing_settles_it(self):
        self.registry([{**STEPS[0], "exclude": "v01.*"}, *STEPS[1:]])
        self.repo.commit("registry")
        self.suite(shared=True)
        self.run_tool()

    def test_doubles_among_accepted_suites_are_noted_only(self):
        self.plan(tests={t: [["old.ATest", "a()"]] for t in self.TASKS})
        self.assertIn("NOTE: 1 tests run in both all and servers", self.tool("main"))

    def test_a_run_goes_on_if_the_tests_cannot_be_listed(self):
        self.suite(shared=False, list=1)
        self.assertIn("could not list the tests of all", self.run_tool())
        self.assertIn(":acceptance:v01Test", self.ran())

    def test_selection_matches_as_gradle_does(self):
        tests = {("a.CostTest", "x(int)"), ("a.CostTest$In", "y()"), ("a.b.Other", "z()"), ("ab.C", "z()")}
        for step, left in (({"exclude": "a.*"}, {"ab.C"}), ({"only": "a.CostTest"}, {"a.CostTest", "a.CostTest$In"}),
                           ({"only": "CostTest"}, {"a.CostTest", "a.CostTest$In"}), ({"only": "a.CostTest.x"}, {"a.CostTest"}),
                           ({}, {"a.CostTest", "a.CostTest$In", "a.b.Other", "ab.C"})):
            with self.subTest(step):
                self.assertEqual({c for c, _ in full_run.selected(step, tests)}, left)

    def test_slower_and_long_new_steps_are_noted_and_shown_at_acceptance(self):
        self.run_tool()
        self.commit(self.author, {}, "V-01: record")
        result = lambda seconds, **more: {"attempts": [{"started": "9999", "seconds": seconds}], **more}
        notes = full_run.cost_notes(self.repo.root, "verify/V-01", {"new": full_run.NEW, "short": full_run.NEW}, {
            "timed": result(2084), "servers": result(200), "all": result(9000, reused="x"), "new": result(1200), "short": result(60)})
        self.assertEqual(notes, ["timed took 35 min, 0 min the last time", "new is new and adds 20 min to every complete run"])
        [path] = self.records()
        path.write_text(json.dumps({**json.loads(path.read_text()), "notes": notes}))
        self.assertEqual(self.report(f"Full run: {path.name}").status, "PASS")
        proc, _ = self.repo.agent("V-01", "accept", "--dry-run")
        self.assertIn("note from the full run: timed took 35 min", proc.stdout + proc.stderr)


class ReuseTest(FullRunCase):
    """A step is run again only when something it depends on has changed."""

    def setUp(self):
        super().setUp()
        self.run_tool()
        self.commit(self.author, {}, "V-01: the first run's record")

    def again(self, code=0):
        """A full run whose record is committed; the tasks it ran."""
        self.run_tool(code=code)
        ran = self.ran()
        self.commit(self.author, {}, "V-01: record")
        return ran

    def latest(self):
        return max(self.records(), key=lambda p: p.stat().st_mtime_ns)

    def new_candidate(self, files):
        self.head = self.candidate(2, files)
        self.repo.git("checkout", "-q", "--detach", self.head, cwd=self.ev)

    def test_a_corrected_suite_repeats_only_the_steps_that_read_it(self):
        self.freeze(2, {"acceptance/old/old.init.gradle": "corrected\n"})
        self.assertEqual(self.again(), [":acceptance:oldPerformance", ":acceptance:oldTest"])
        record = json.loads(self.latest().read_text())
        self.assertEqual([s["id"] for s in record["steps"] if "reused" in s], ["all"])
        report = f"Full run: {self.latest().name}"
        self.commit(self.author, {"docs/verification/V-01/R001.md":
                                  f"Verdict: pass\nFinal evaluation: yes\nCandidate: {self.head}\nContract revision: "
                                  f"{self.contract}\nSuite revision: acceptance/V-01/v2\n{report}\n"}, "V-01: R001")
        self.assertEqual(self.m3().status, "PASS", self.m3().detail)

    def test_a_candidate_without_product_changes_repeats_nothing(self):
        self.new_candidate({"sessions/a.json": "{}\n", "docs/notes.md": "x\n"})
        self.assertEqual(self.again(), [])
        self.assertEqual(self.report(f"Full run: {self.latest().name}").status, "PASS")

    def test_any_product_change_repeats_everything(self):
        self.new_candidate({"core/V01.java": "class V01 { int x; }\n"})
        self.assertEqual(len(self.again()), 3)

    def test_a_shared_suite_file_repeats_everything(self):
        self.freeze(2, {"acceptance/build.gradle.kts": "shared\n"})
        self.assertEqual(len(self.again()), 3)

    def test_a_suite_directory_that_a_shared_file_names_counts_for_every_step(self):
        self.freeze(2, {"acceptance/build.gradle.kts": "srcDir(\"old/src\")\n"})
        self.again()
        self.freeze(3, {"acceptance/old/old.init.gradle": "corrected\n"})
        self.assertEqual(len(self.again()), 3)

    def test_a_directory_outside_the_build_counts_once_a_suite_names_it(self):
        self.freeze(2, {"acceptance/src/V01Test.java": "read(\"sessions/a.json\")\n"})
        self.again()
        self.new_candidate({"sessions/a.json": "{}\n"})
        self.assertEqual(len(self.again()), 3)

    def test_a_newer_failure_on_the_same_inputs_is_not_hidden(self):
        self.freeze(2, {"acceptance/old/old.init.gradle": "other\n"})
        self.plan(all={"failed": 1})
        self.run_tool("--fresh", code=1)
        self.commit(self.author, {}, "V-01: a failure")
        self.plan()
        self.new_candidate({"docs/notes.md": "x\n"})
        self.assertIn(":acceptance:test", self.again())

    def test_fresh_and_another_machine_reuse_nothing(self):
        self.new_candidate({"docs/notes.md": "x\n"})
        self.run_tool("--fresh")
        self.assertEqual(len(self.ran()), 3)
        self.new_candidate({"docs/notes.md": "y\n"})
        self.env["JAVA_HOME"] = "/jdk/22/Contents/Home"
        self.run_tool()
        self.assertEqual(len(self.ran()), 3)

    def test_accept_works_the_comparison_out_itself(self):
        self.new_candidate({"core/V01.java": "class V01 { int x; }\n"})
        self.again()
        path = self.latest()
        [source] = set(self.records()) - {path}
        record, first = json.loads(path.read_text()), json.loads(source.read_text())
        record["steps"][0] = {**first["steps"][0], "reused": f"docs/verification/V-01/{source.name}"}
        path.write_text(json.dumps(record))
        self.assertIn("does not count here", self.report(f"Full run: {path.name}").detail)


class EvidenceTest(FullRunCase):
    def test_accept_refuses_a_final_report_without_a_passing_full_run(self):
        self.run_tool()
        [path] = self.records()
        good = json.loads(path.read_text())
        self.assertIn("no 'Full run:' line", self.report("").detail)
        proc, _ = self.repo.agent("V-01", "accept")
        self.assertEqual(proc.returncode, 2)
        self.assertIn("full-run", proc.stderr)
        self.assertIn("names no full-run record", self.report("Full run: passed", 2).detail)
        self.assertIn("names no full-run record", self.report("Full run: ../../../main.json", 3).detail)

        def altered(change):
            record = json.loads(json.dumps(good))
            change(record)
            path.write_text(json.dumps(record))
            return self.report(f"Full run: {path.name}", 4).detail

        self.assertIn("is for candidate", altered(lambda r: r.update(candidate="0" * 40)))
        self.assertIn("ran other acceptance suites", altered(lambda r: r.update(suites="0" * 40)))
        self.assertIn("timed did not run", altered(lambda r: r["steps"].pop()))
        self.assertIn("timed did not run", altered(lambda r: r["steps"][2]["attempts"].clear()))
        self.assertIn("all: 1 failed", altered(lambda r: r["steps"][0]["attempts"][-1].update(failed=1)))
        self.assertIn("result 'fail'", altered(lambda r: r.update(result="fail")))
        self.assertIn("is not a full-run record", altered(lambda r: r.pop("steps")))
        self.assertEqual(altered(lambda r: None), "")

    def test_a_suite_accepted_after_the_run_needs_no_new_one(self):
        self.run_tool()
        self.assertEqual(self.report(f"Full run: {self.records()[0].name}").status, "PASS")
        self.repo.write("docs/notes.md", "unrelated\n")
        self.repo.commit("administrative")
        self.assertEqual(self.m3().status, "PASS")
        self.repo.write("acceptance/old/old.init.gradle", "a repaired suite\n")
        self.repo.commit("another node repairs a suite")
        self.assertEqual(self.m3().status, "PASS", "every suite runs on main apart from this")
        self.commit(self.author, {"acceptance/src/V01Test.java": "looser\n"}, "V-01: edit")
        self.assertIn("has changed since acceptance/V-01/v1", self.m3().detail)

    def test_a_record_must_name_a_commit_of_main(self):
        self.run_tool()
        [path] = self.records()
        record = json.loads(path.read_text())
        self.assertEqual(record["main"], self.contract)
        path.write_text(json.dumps({**record, "main": self.head}))
        self.assertIn("is no commit of main", self.report(f"Full run: {path.name}").detail)

    def test_an_exempt_node_is_accepted_without_one(self):
        self.registry(STEPS, exempt={"V-01": "repairs the suites"})
        self.repo.commit("exempt")
        result = self.report("")
        self.assertEqual(result.status, "PASS")
        self.assertIn("No full run is required of V-01: repairs the suites", result.detail)

    def test_only_core_17_is_exempt_here(self):
        self.assertEqual(list(json.loads((HARNESS / "suites.json").read_text())["exempt"]), ["CORE-17"])


class PromptTest(unittest.TestCase):
    def test_only_the_verifier_is_told_to_run_it(self):
        text = (HARNESS / "space-agent").read_text()
        roles = re.search(r"    role = \{(.*?)\}\[plan\.role\]", text, re.S).group(1)
        self.assertEqual(roles.count("full_run"), 1)
        self.assertIn("full_run", roles.split('"verifier":')[1])


if __name__ == "__main__":
    unittest.main()
