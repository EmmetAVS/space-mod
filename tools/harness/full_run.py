"""Run the acceptance suites that a node's acceptance needs, or every suite on main, and record the result.

    full-run NODE-ID [--check] [--fresh]    # before acceptance: the node's own suites and those its change can affect
    full-run main [--check] [--fresh]       # every suite, for the requester to start when the machine is free

The first is for the verifier's final evaluation (docs/verification/README.md §6). It evaluates the node branch's head in
.claude/worktrees/eval-<ID>, with acceptance/ as it will be on main once the node is accepted: main's suites
merged with those of verify/<ID>. The steps are listed in tools/harness/suites.json and, for suites added since,
in docs/verification/<ID>/suites.json. It refuses to start while a suite is not listed. Which steps a node needs is
worked out by required_steps(), and again by `accept`.

`full-run main` evaluates main's head in .claude/worktrees/nightly and commits its record to the branch `nightly`. A
step that fails there is needed for every acceptance until it passes again.

Run it again after an interruption or a failure: steps that passed on the same candidate, suites and command are
kept, and every attempt stays in the record. A step that passed in an earlier committed full run, of any node, is not
run again either while everything it depends on is the same: the product's files, the suite files it can read, its
command and the machine. The record names that run, and `accept` works the comparison out again. The record is written next to the node's reports; the final report
names it in a 'Full run:' line, and `accept` checks it (M3).

    --check   check the listing and that Gradle knows every task, then stop
    --fresh   run every step again, reusing nothing

Exit status: 0 every step passed, 1 a step failed or did not run, 2 refused or usage error.
"""

from __future__ import annotations

import argparse
import fcntl
import fnmatch
import functools
import hashlib
import json
import os
import platform
import re
import shlex
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
import xml.etree.ElementTree as ET
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from harness_lib import (MAIN, HarnessError, field_value, get_node, git, git_ok, load_roadmap, ls_dir,  # noqa: E402
                         main_checkout, node_branches, resolve, show, worktree_paths)

REGISTRY = "tools/harness/suites.json"
LANES = ("cpu", "server", "alone")  # cpu and server run beside each other, one step at a time in each; then alone
STEP_FIELDS = {"id", "task", "lane", "cases", "skipped", "init", "jars", "only", "exclude", "classes", "covers", "before"}
NEW = "new or listed differently"
NIGHTLY = "nightly"  # the branch with the records of `full-run main`, and the name of its worktree
RECORD_NAME = re.compile(r"full-run-[0-9a-f]{12}-\d+\.json")
UNBUILT = ("sessions/", "tools/session/", "prototypes/")  # in no build of the product; see step_inputs
STEP_TIMEOUT = 4 * 3600  # seconds; a hung step must not hold an unattended run for ever


# ------------------------------------------------------------------ what has to run

def merged_tree(repo: Path, ref: str, main: str = MAIN) -> str:
    """The tree of `main` after merging `ref`, as accept will leave it."""
    if ref == main:
        return git(repo, "rev-parse", f"{main}^{{tree}}")
    proc = subprocess.run(["git", "-C", str(repo), "merge-tree", "--write-tree", "--name-only", main, ref],
                          capture_output=True, text=True)
    if proc.returncode != 0:
        files = [l for l in proc.stdout.split("\n\n")[0].splitlines()[1:] if l]
        raise HarnessError(f"{ref} conflicts with {MAIN} in: {', '.join(files[:8]) or proc.stderr.strip()}. Merge "
                           f"{MAIN} into it, and freeze a new suite version if acceptance/ changes.")
    return proc.stdout.splitlines()[0]


def product(repo: Path, main: str, head: str) -> str:
    """What a full run of the candidate `head` tests: the candidate or, if `main` has other product code, the tree of the
    two merged. Suites accepted since the candidate need the code they came with, and the merge is what accept adds."""
    from invariants import administrative
    merged = merged_tree(repo, head, main)
    built = lambda tree: {p: b for p, b in _files(repo, tree).items() if not administrative(p) and not p.startswith(UNBUILT)}
    return head if built(merged) == built(head) else merged


def suites_id(repo: Path, tree: str) -> str:
    """Identifies the exact content of acceptance/ in `tree`."""
    return git(repo, "rev-parse", "--verify", "--quiet", f"{tree}:acceptance", check=False)


def _load(repo: Path, tree: str, path: str) -> dict | None:
    text = show(repo, tree, path)
    if text is None:
        return None
    try:
        data = json.loads(text)
        if not isinstance(data.get("steps", []), list):
            raise ValueError("'steps' is not a list")
        return data
    except (ValueError, AttributeError) as e:
        raise HarnessError(f"{path} is not valid: {e}") from None


def load_steps(repo: Path, tree: str) -> list[dict]:
    """Every listed step, or an error if the listing is wrong or misses a suite in `tree`."""
    sources = [REGISTRY] + [f"docs/verification/{d}/suites.json" for d in ls_dir(repo, tree, "docs/verification")]
    steps, problems, seen = [], [], set()
    for path in sources:
        data = _load(repo, tree, path)
        if data is None:
            if path == REGISTRY:
                raise HarnessError(f"{REGISTRY} is not on {MAIN}.")
            continue
        for step in data.get("steps", []):
            name = step.get("id", "?") if isinstance(step, dict) else "?"
            if not isinstance(step, dict) or not re.fullmatch(r"[A-Za-z0-9_-]+", str(name)):
                problems.append(f"{path}: every step needs an 'id' of letters, digits, - and _")
                continue
            if unknown := set(step) - STEP_FIELDS:
                problems.append(f"{path}: step {name} has unknown fields: {', '.join(sorted(unknown))}")
            if step.get("lane") not in LANES or not str(step.get("task", "")).startswith(":"):
                problems.append(f"{path}: step {name} needs a 'task' (:project:name) and a 'lane' ({', '.join(LANES)})")
            if name in seen:
                problems.append(f"{path}: step {name} is listed twice")
            seen.add(name)
            steps.append(step)
    files = git(repo, "ls-tree", "-r", "--name-only", tree, "--", "acceptance/").splitlines()
    manifests = {Path(f).name for f in files if re.fullmatch(r"acceptance/[^/]*MANIFEST\.sha256", f)}
    scripts = {f for f in files if re.fullmatch(r"acceptance/[^/]+/[^/]+\.init\.gradle", f)}
    covered = {c for s in steps for c in s.get("covers", [])}
    used = {i for s in steps for i in s.get("init", [])}
    problems += [f"the suite of acceptance/{m} is in no step's 'covers'" for m in sorted(manifests - covered)]
    problems += [f"{s} is used by no step" for s in sorted(scripts - used)]
    problems += [f"a step covers acceptance/{m}, which does not exist" for m in sorted(covered - manifests)]
    problems += [f"a step uses {f}, which does not exist"
                 for f in sorted((used | {j for s in steps for j in s.get("jars", {}).values()}) - set(files))]
    if problems:
        raise HarnessError("The list of acceptance suites is incomplete or wrong:\n  " + "\n  ".join(problems)
                           + "\nA new suite lists its steps in docs/verification/<ID>/suites.json on verify/<ID> "
                             "(tools/harness/README.md, 'full-run').")
    return steps


def definition(step: dict) -> dict:
    """What makes a result reusable: everything but which manifests the step stands for and when it is needed."""
    return {k: v for k, v in sorted(step.items()) if k not in ("covers", "before")}


def attempt_problem(step: dict, attempt: dict) -> str | None:
    """Why this attempt of `step` is not a pass, from its recorded numbers."""
    if attempt.get("error"):
        return attempt["error"]
    if attempt.get("failed") or attempt.get("errored"):
        return f"{attempt.get('failed', 0)} failed, {attempt.get('errored', 0)} errored"
    if attempt.get("exit") != 0:
        return f"Gradle exited with {attempt.get('exit')}"
    if "cases" in step and (attempt.get("cases") or 0) < step["cases"]:
        return f"{attempt.get('cases')} cases ran, expected at least {step['cases']}"
    if (attempt.get("skipped") or 0) > step.get("skipped", 0):
        return f"{attempt['skipped']} cases skipped, at most {step.get('skipped', 0)} expected"
    return None


# ------------------------------------------------------------------ earlier passes that still count

@functools.lru_cache(maxsize=None)
def _files(repo: Path, tree: str) -> dict[str, str]:
    """Path -> blob of every file in `tree`."""
    lines = git(repo, "ls-tree", "-r", tree).splitlines()
    return {path: meta.split()[2] for meta, path in (l.split("\t", 1) for l in lines)}


@functools.lru_cache(maxsize=None)
def _mentioning(repo: Path, tree: str, text: str) -> frozenset[str]:
    """The files of `tree` that contain `text`."""
    proc = subprocess.run(["git", "-C", str(repo), "grep", "-l", "-I", "-F", "-e", text, tree],
                          capture_output=True, text=True)
    if proc.returncode > 1:
        raise HarnessError(f"git grep failed: {proc.stderr.strip()}")
    return frozenset(l.split(":", 1)[1] for l in proc.stdout.splitlines())


def _suite_dirs(step: dict) -> set[str]:
    """The directories of acceptance/ that the step's own scripts are in."""
    scripts = [*step.get("init", []), *step.get("jars", {}).values()]
    return {Path(s).parts[1] + "/" for s in scripts if len(Path(s).parts) > 2}


def step_inputs(repo: Path, candidate: str, suites: str, runner: str, steps: list[dict], step: dict) -> str:
    """Identifies everything the result of `step` depends on. When in doubt a file counts, which only costs a run.

    Product: every file of the candidate that can affect a build (as for check M2), without UNBUILT.
    Suites: everything under acceptance/ except another suite's directory (one that a listed step's scripts are in)
    that no file this step can read mentions by name, documentation, and the checksums of other suites.
    """
    from invariants import administrative
    files = _files(repo, suites)
    others = set().union(*(_suite_dirs(s) for s in steps)) - _suite_dirs(step)

    def read(path: str) -> bool:
        if path.endswith("MANIFEST.sha256") and "/" not in path:
            return path in step.get("covers", [])
        return not path.endswith(".md") and not path.startswith(tuple(others))

    while more := {d for d in others if any(read(f) for f in _mentioning(repo, suites, d[:-1]))}:
        others -= more
    product = _files(repo, candidate)
    build = [f for f in product if f.endswith((".gradle", ".kts", ".properties")) and not f.startswith(UNBUILT)
             and not administrative(f)]
    unbuilt = tuple(d for d in UNBUILT if not any(read(f) for f in _mentioning(repo, suites, d))
                    and not _mentioning(repo, candidate, d) & set(build))
    parts = [definition(step), runner, sorted((f, b) for f, b in files.items() if read(f)),
             sorted((f, b) for f, b in product.items() if not administrative(f) and not f.startswith(unbuilt))]
    return hashlib.sha256(json.dumps(parts).encode()).hexdigest()


def _machine(environment: dict) -> tuple:
    return tuple(environment.get(k) for k in ("machine", "cpus", "java"))


def earlier_passes(repo: Path, ref: str, candidate: str, suites: str, runner: str, environment: dict,
                   steps: list[dict]) -> dict[str, list[dict]]:
    """For each step whose newest result with the same inputs, in a full run committed on main, `ref` or `nightly`, is a
    pass: its passes with those inputs and their records, newest first. A newer failure is never hidden behind an older
    pass."""
    found: dict[str, list[dict]] = {}
    for where in dict.fromkeys((MAIN, ref, NIGHTLY)):
        for path in _records(repo, where):
            try:
                record = json.loads(show(repo, where, path))
                ran = {s["id"]: s for s in record["steps"] if s["attempts"] and "reused" not in s}
                if _machine(record["environment"]) != _machine(environment) or not all(
                        git_ok(repo, "cat-file", "-e", record[k]) for k in ("candidate", "suites")):
                    continue
                # Records from before the field: the runner's script was the candidate's.
                used = record.get("runner") or runner_id(repo, record["candidate"])
                for step in steps:
                    got = ran.get(step["id"])
                    if not used or got is None or got["definition"] != definition(step):
                        continue
                    tested = product(repo, record["main"], record["candidate"]) if "product" in record else record["candidate"]
                    if (step_inputs(repo, tested, record["suites"], used, steps, step)
                            == step_inputs(repo, candidate, suites, runner, steps, step)):
                        name = f"{NIGHTLY}:{path}" if where == NIGHTLY else path
                        found.setdefault(step["id"], []).append({"record": name, "attempt": got["attempts"][-1]})
            except (ValueError, KeyError, TypeError, AttributeError, HarnessError):
                continue  # not a record, or of commits that no longer merge; it proves nothing
    passes = {}
    for step in steps:
        results = sorted(found.get(step["id"], []), key=lambda r: r["attempt"]["started"], reverse=True)
        if results and not attempt_problem(step, results[0]["attempt"]):
            passes[step["id"]] = [r for r in results if not attempt_problem(step, r["attempt"])]
    return passes


def _records(repo: Path, where: str) -> list[str]:
    """The full-run records committed on a branch: on `nightly` at its root, elsewhere beside the nodes' reports."""
    if not resolve(repo, where):
        return []
    under = [] if where == NIGHTLY else ["--", "docs/verification/"]
    return [p for p in git(repo, "ls-tree", "-r", "--name-only", where, *under).splitlines()
            if RECORD_NAME.fullmatch(Path(p).name)]


def runner_id(repo: Path, ref: str | None = None) -> str:
    """The Gradle script every step is run with: the one beside this file, or that of a commit."""
    if ref is None:
        return git(HERE, "hash-object", "--no-filters", str(HERE / "full-run.init.gradle"))
    return git(repo, "rev-parse", "--verify", "--quiet", f"{ref}:tools/harness/full-run.init.gradle", check=False)


# ------------------------------------------------------------------ which steps acceptance needs

def main_runs(repo: Path) -> list[dict]:
    """The records of `full-run main`, oldest first."""
    return sorted((json.loads(show(repo, NIGHTLY, p)) for p in _records(repo, NIGHTLY)), key=lambda r: r["finished"])


def failing_on_main(repo: Path) -> dict[str, str]:
    """Step -> when it failed, for steps that failed in the last `full-run main` that had them and have not passed in
    an accepted node's full run since."""
    failing: dict[str, str] = {}
    for record in main_runs(repo):
        for step in record["steps"]:
            if not step["attempts"] or attempt_problem(step["definition"], step["attempts"][-1]):
                failing[step["id"]] = record["finished"]
            else:
                failing.pop(step["id"], None)
    for path in _records(repo, MAIN) if failing else []:
        try:
            for step in json.loads(show(repo, MAIN, path))["steps"]:
                last = step["attempts"][-1] if step["attempts"] else None
                if last and last["started"] > failing.get(step["id"], "~") and not attempt_problem(step["definition"], last):
                    del failing[step["id"]]
        except (ValueError, KeyError, TypeError, AttributeError):
            continue  # not a record; it proves nothing
    return failing


def required_steps(repo: Path, main: str, tree: str, head: str, steps: list[dict]) -> dict[str, str]:
    """Step -> why it must pass before `head` is accepted. `full-run main` runs the others afterwards.

    Needed are the suites the node adds or changes (all, for a file they share), those that the changed files need according to the listing
    ('before'), and those that fail on main. A step without 'before' is needed for any change of the product, except a
    timed one.
    """
    from invariants import administrative
    changed = [p for p in git(repo, "diff", "--no-renames", "--name-only", git(repo, "merge-base", main, head), head).splitlines()
               if not administrative(p) and not p.startswith((*UNBUILT, "core/src/test/", "mod/src/test/"))]
    # What is in neither project (the wrapper, versions, settings) can affect everything.
    shared = next((p for p in changed if not p.startswith(("core/", "mod/"))), None)
    before = {s["id"]: definition(s) for s in load_steps(repo, merged_tree(repo, main, main))}
    # Suites that changed: by their scripts' directory or their checksums. Unlike step_inputs() this does not suspect
    # every file that a step could read, since `full-run main` runs what is left out.
    old, new = (_files(repo, suites_id(repo, t)) if suites_id(repo, t) else {} for t in (main, tree))
    suites = [p for p in sorted({*old, *new}) if old.get(p) != new.get(p)]
    dirs = tuple(set().union(*(_suite_dirs(s) for s in steps)))
    common = next((p for p in suites if not p.startswith(dirs or "/") and not p.endswith((".md", "MANIFEST.sha256"))
                   and not re.match(r"src/test/(java|resources)/[^/]+/", p)), None)
    failing = failing_on_main(repo)
    why = {}
    for step in steps:
        timed = step["lane"] == "alone"
        hit = next((p for p in changed if p.startswith(tuple(step.get("before", [] if timed else [""])))), None)
        if before.get(step["id"]) != definition(step):
            why[step["id"]] = NEW
        elif any(p in step.get("covers", []) or p.startswith(tuple(_suite_dirs(step) or "/")) for p in suites):
            why[step["id"]] = "its suite changes"
        elif common and not timed:
            why[step["id"]] = f"acceptance/{common} changes"
        elif hit or shared and not timed:
            why[step["id"]] = f"{hit or shared} changes"
        elif step["id"] in failing:
            why[step["id"]] = f"it fails on {MAIN} since {failing[step['id']]}"
    return why


def selected(step: dict, tests: set[tuple[str, str]]) -> set[tuple[str, str]]:
    """The (class, test) pairs that the step's 'only' and 'exclude' leave, matched as Gradle does."""
    def match(pattern: str, name: tuple[str, str]) -> bool:
        cls, test = name
        if pattern[:1].isupper():  # Gradle then compares the class name without its package
            cls = cls.rsplit(".", 1)[-1]
        return any(fnmatch.fnmatchcase(text, pattern) for text in (cls, cls.split("$")[0], f"{cls}.{test.split('(')[0]}"))
    return {t for t in tests if ("only" not in step or match(step["only"], t))
            and ("exclude" not in step or not match(step["exclude"], t))}


def doubled(tests: dict[str, set[tuple[str, str]]]) -> list[tuple[str, str, int]]:
    """Pairs of steps that run the same tests, and how many."""
    ids = sorted(tests)
    return [(a, b, n) for i, a in enumerate(ids) for b in ids[i + 1:] if (n := len(tests[a] & tests[b]))]


def cost_notes(repo: Path, ref: str, needed: dict[str, str], results: dict[str, dict]) -> list[str]:
    """What the requester should know about the time of the steps that ran: new ones that are long, and old ones that
    have become much slower than in the last committed full run that had them."""
    before: dict[str, dict] = {}
    for where in dict.fromkeys((MAIN, ref, NIGHTLY)):
        for path in _records(repo, where):
            try:
                for s in json.loads(show(repo, where, path))["steps"]:
                    if "reused" not in s and s["attempts"] and s["attempts"][-1]["started"] > before.get(s["id"], {"started": ""})["started"]:
                        before[s["id"]] = s["attempts"][-1]
            except (ValueError, KeyError, TypeError, AttributeError):
                continue  # not a record
    notes = []
    for i, result in results.items():
        if "reused" in result or not result["attempts"]:
            continue
        now, was = result["attempts"][-1]["seconds"], before.get(i, {}).get("seconds")
        if was is not None and now > 1.5 * was and now - was > 300:
            notes.append(f"{i} took {round(now / 60)} min, {round(was / 60)} min the last time")
        elif was is None and needed.get(i) == NEW and now > 600:
            notes.append(f"{i} is new and adds {round(now / 60)} min to every complete run")
    return notes


def candidate_notes(repo: Path, node_id: str, ref: str, head: str) -> list[str]:
    """The notes in the newest full-run record of the candidate, for `accept` to show."""
    newest: dict = {}
    for name in ls_dir(repo, ref, f"docs/verification/{node_id}"):
        if RECORD_NAME.fullmatch(name):
            record = json.loads(show(repo, ref, f"docs/verification/{node_id}/{name}"))
            if record.get("candidate") == head and record.get("finished", "") >= newest.get("finished", ""):
                newest = record
    return newest.get("notes", [])


def main_status(repo: Path) -> str:
    """One line for the requester about the last complete run on main."""
    runs = main_runs(repo)
    if not runs:
        return f"Every suite has not yet run on {MAIN}: start tools/harness/full-run main when you stop for the day."
    last, failing = runs[-1], failing_on_main(repo)
    since = git(repo, "rev-list", "--count", "--grep=^roadmap: .* done$", f"{last['candidate']}..{MAIN}", check=False)
    return (f"Last run of every suite on {MAIN}: {last['finished']}, {last['result']}; {since or '?'} nodes accepted since."
            + (f" STILL FAILING, and needed for every acceptance: {', '.join(sorted(failing))}." if failing else ""))


# ------------------------------------------------------------------ evidence for accept

def exemption(repo: Path, node_id: str) -> str | None:
    """The requester's reason for accepting `node_id` without a full run, from main."""
    return ((_load(repo, MAIN, REGISTRY) or {}).get("exempt") or {}).get(node_id)


def evidence_problems(repo: Path, node_id: str, ref: str, report: str, head: str) -> list[str]:
    """Why the final report (its text) does not show a passing full run for the candidate `head`."""
    name = (field_value(report, "Full run") or "").split(" ")[0].strip("`")
    if not name:
        return ["no 'Full run:' line; the final evaluation needs tools/harness/full-run"]
    path = f"docs/verification/{node_id}/{name}"
    text = show(repo, ref, path) if RECORD_NAME.fullmatch(name) else None
    if text is None:
        return [f"'Full run: {name}' names no full-run record in docs/verification/{node_id}/ on {ref}"]
    try:
        record = json.loads(text)
        results = {s["id"]: s for s in record["steps"]}
        problems = []
        # Judged against the main it ran with: suites accepted since are run by `full-run main`, not again by every node.
        main = record.get("main") or resolve(repo, MAIN)
        if not git_ok(repo, "merge-base", "--is-ancestor", main, MAIN):
            return [f"{name} names {main[:12]}, which is no commit of {MAIN}"]
        written = git(repo, "log", "-1", "--format=%H", ref, "--", path)
        tree = merged_tree(repo, written, main)
        frozen = (field_value(report, "Suite revision") or "").split(" ")[0]
        if resolve(repo, f"refs/tags/{frozen}") and (
                suites_id(repo, merged_tree(repo, ref)) != suites_id(repo, merged_tree(repo, f"refs/tags/{frozen}"))):
            problems.append(f"acceptance/ on {ref} has changed since {frozen}")
        if record["candidate"] != head:
            problems.append(f"{name} is for candidate {record['candidate'][:12]}, not {head[:12]}")
        tested = product(repo, main, head)
        if record.get("product", head) != tested:
            problems.append(f"{name} did not test the candidate together with {main[:12]}, whose code differs; run it again")
        if record["suites"] != suites_id(repo, tree):
            problems.append(f"{name} ran other acceptance suites than those {ref} brings to {MAIN}; run it again")
        steps = load_steps(repo, tree)
        needed = required_steps(repo, main, tree, head, steps)
        earlier = {}
        if any("reused" in s for s in results.values()):
            earlier = earlier_passes(repo, ref, tested, suites_id(repo, tree), record["runner"], record["environment"], steps)
        for step in (s for s in steps if s["id"] in needed):
            got = results.get(step["id"])
            if got is None or got["definition"] != definition(step) or not got["attempts"]:
                problems.append(f"{name}: {step['id']} did not run as now listed ({needed[step['id']]})")
            elif "reused" in got and {"record": got["reused"], "attempt": got["attempts"][-1]} not in earlier.get(step["id"], []):
                problems.append(f"{name}: {step['id']}: the earlier pass in {got['reused']} does not count here; run it again")
            elif why := attempt_problem(step, got["attempts"][-1]):
                problems.append(f"{name}: {step['id']}: {why}")
        if record["result"] != "pass" and not problems:
            problems.append(f"{name}: result {record['result']!r}")
        return problems
    except (ValueError, KeyError, TypeError, AttributeError) as e:
        return [f"{name} is not a full-run record ({type(e).__name__}: {e})"]
    except HarnessError as e:
        return [str(e)]


# ------------------------------------------------------------------ evaluation worktree

def _hashes(cwd: Path, paths: list[str]) -> dict[str, str]:
    """Blob IDs of files on disk; nothing is written to the repository."""
    if not paths:
        return {}
    proc = subprocess.run(["git", "-C", str(cwd), "hash-object", "--no-filters", "--stdin-paths"], check=True,
                          input="\n".join(str(cwd / p) for p in paths), capture_output=True, text=True)
    return dict(zip(paths, proc.stdout.split()))


def suite_differences(ev: Path, tree: str) -> tuple[list[str], dict[str, str]]:
    """Files under acceptance/ in `ev` that differ from `tree`: those to write, and (path -> blob) those on disk
    now that writing or removing would lose."""
    want = {}
    for line in git(ev, "ls-tree", "-r", tree, "--", "acceptance/").splitlines():
        meta, path = line.split("\t", 1)
        want[path] = meta.split()[2]
    listed = set(git(ev, "ls-files", "-co", "--exclude-standard", "--", "acceptance").splitlines()) | set(want)
    have = _hashes(ev, sorted(p for p in listed if (ev / p).is_file()))
    return ([p for p in want if have.get(p) != want[p]], {p: h for p, h in have.items() if want.get(p) != h})


def install_suites(ev: Path, tree: str) -> None:
    """Make acceptance/ in the evaluation worktree exactly that of `tree`. Contents that are in no commit are not
    overwritten."""
    write, replaced = suite_differences(ev, tree)
    lost = [p for p, blob in replaced.items() if not git_ok(ev, "cat-file", "-e", blob)]
    if lost:
        raise HarnessError(f"{ev} has uncommitted changes under acceptance/; move them away first: "
                           + ", ".join(lost[:8]))
    for path in set(replaced) - set(write):
        (ev / path).unlink()
    if write:
        archive = subprocess.run(["git", "-C", str(ev), "archive", tree, "acceptance"], check=True, capture_output=True)
        subprocess.run(["tar", "-xf", "-", "-C", str(ev)], input=archive.stdout, check=True)


def switch(ev: Path, commit: str) -> None:
    """Check out another commit in the evaluation worktree. The suites there, which match no commit's, are put back to
    those of its own commit first; install_suites() refuses if that would lose uncommitted work."""
    git(ev, "reset", "--quiet", "--", "acceptance")
    install_suites(ev, git(ev, "rev-parse", "HEAD^{tree}"))
    git(ev, "checkout", "--quiet", "--detach", commit)


def check_worktree(ev: Path, head: str, tree: str) -> None:
    changed = git(ev, "status", "--porcelain", "--", ".", ":(exclude)acceptance")
    if git(ev, "rev-parse", "HEAD") != head or changed:
        raise HarnessError(f"{ev} is not exactly the candidate {head[:12]}" + (f":\n{changed}" if changed else "."))
    if any(suite_differences(ev, tree)):
        raise HarnessError(f"acceptance/ in {ev} is not the merged suites.")


# ------------------------------------------------------------------ running

def java_home() -> str:
    if os.environ.get("JAVA_HOME"):
        return os.environ["JAVA_HOME"]
    found = sorted(Path("/Library/Java/JavaVirtualMachines").glob("*21*/Contents/Home"))
    if not found:
        raise HarnessError("Set JAVA_HOME to a JDK 21.")
    return str(found[-1])


def run_environment(work: Path) -> dict[str, str]:
    """The environment verifiers have used: IPv4, a temporary directory Java may write to, and a Gradle home that
    is a copy of the user's where a sandbox makes that read-only."""
    env = {**os.environ, "JAVA_HOME": java_home()}
    tmp = work / "tmp"
    tmp.mkdir(parents=True, exist_ok=True)
    options = env.get("JAVA_TOOL_OPTIONS", "").split()  # a sandbox may set only the first of these itself
    for name, value in (("java.net.preferIPv4Stack", "true"), ("java.io.tmpdir", str(tmp))):
        if not any(o.startswith(f"-D{name}=") for o in options):
            options.append(f"-D{name}={value}")
    env["JAVA_TOOL_OPTIONS"] = " ".join(options)
    user = Path("~/.gradle").expanduser()
    if "GRADLE_USER_HOME" not in env and user.is_dir() and not os.access(user, os.W_OK):
        home = work / "gradle-home"
        if not home.exists():
            partial = work / "gradle-home.partial"
            shutil.rmtree(partial, ignore_errors=True)
            partial.mkdir()
            for part in ("caches", "wrapper"):
                if (user / part).is_dir():  # -c: a copy-on-write clone, which takes no space (macOS)
                    flags = "-cR" if sys.platform == "darwin" else "-R"
                    subprocess.run(["cp", flags, str(user / part), str(partial / part)], check=True)
            partial.rename(home)
        env["GRADLE_USER_HOME"] = str(home)
    return env


class Runner:
    def __init__(self, ev: Path, state: Path, work: Path, steps: list[dict], needed: dict[str, str]):
        self.ev, self.state, self.steps, self.needed = ev, state, steps, needed
        self.env = run_environment(work)
        self.guard = threading.Lock()
        self.children: set[subprocess.Popen] = set()
        self.stopping = False
        self.results: dict[str, dict] = {}
        self.jars: dict[str, str] = {}
        self.test_tasks: set[str] = set()
        self.notes: list[str] = []
        # The jar scripts take GRADLE as one word, so the options go into a script of their own.
        self.gradle = state / "gradle"
        base = os.environ.get("SPACE_MOD_GRADLE") or str(ev / "gradlew")
        self.gradle.write_text(f'#!/bin/sh\nexec {shlex.quote(base)} --offline --no-daemon --no-watch-fs "$@"\n')
        self.gradle.chmod(0o755)
        self.env["GRADLE"] = str(self.gradle)

    def say(self, text: str) -> None:
        print(f"{datetime.now():%H:%M:%S} {text}", flush=True)

    def call(self, args: list[str], log: Path, timeout: float = STEP_TIMEOUT) -> int | None:
        """Run a command with its output in `log`. None if it did not finish in time."""
        with log.open("w") as out:
            with self.guard:
                if self.stopping:
                    return None
                proc = subprocess.Popen(args, cwd=self.ev, env=self.env, stdin=subprocess.DEVNULL, stdout=out,
                                        stderr=subprocess.STDOUT, start_new_session=True)
                self.children.add(proc)
            try:
                return proc.wait(timeout)
            except subprocess.TimeoutExpired:
                self.kill(proc)
                return None
            finally:
                self.children.discard(proc)

    @staticmethod
    def kill(proc: subprocess.Popen) -> None:
        for sig in (signal.SIGTERM, signal.SIGKILL):
            try:
                os.killpg(proc.pid, sig)
                proc.wait(20)
                return
            except subprocess.TimeoutExpired:
                continue
            except (ProcessLookupError, PermissionError):
                return

    def stop(self) -> None:
        with self.guard:
            self.stopping = True
            children = list(self.children)
        for proc in children:
            self.kill(proc)

    def command(self, step: dict, info: Path, jars: dict[str, str]) -> list[str]:
        args = [str(self.gradle), "--console=plain"]
        for script in [*step.get("init", []), str(HERE / "full-run.init.gradle")]:
            args += ["-I", script]
        args += [f"-PfullRun.task={step['task']}", f"-PfullRun.info={info}"]
        args += [f"-PfullRun.{k}={step[k]}" for k in ("exclude", "classes") if k in step]
        args += [f"-P{prop}={jars[script]}" for prop, script in step.get("jars", {}).items()]
        return args

    def groups(self) -> list[list[dict]]:
        """The steps that Gradle can be asked about at once: those with the same scripts and jars."""
        groups: dict[str, list[dict]] = {}
        for step in self.steps:
            groups.setdefault(json.dumps([step.get("init", []), step.get("jars", {})]), []).append(step)
        return list(groups.values())

    def check_doubled(self, refuse: bool) -> None:
        """No test in two steps: suites share a source directory, so a suite's own tests can also be in a step that runs
        everything there. For a new step that is refused before anything long; otherwise it is noted."""
        tests: dict[str, set[tuple[str, str]]] = {}
        for n, steps in enumerate(self.groups()):
            steps = [s for s in steps if s["task"] in self.test_tasks]
            if not steps:
                continue
            out, log = self.state / "list" / str(n), self.state / f"list-{n}.log"
            shutil.rmtree(out, ignore_errors=True)
            out.mkdir(parents=True)
            args = [str(self.gradle), "--console=plain"]
            for script in [*steps[0].get("init", []), str(HERE / "full-run-list.init.gradle")]:
                args += ["-I", script]
            args += [f"-P{prop}={self.jars.get(script, self.state / 'not-built.jar')}"
                     for prop, script in steps[0].get("jars", {}).items()]
            tasks = list(dict.fromkeys(s["task"] for s in steps))
            if self.call([*args, f"-PfullRun.list={out}", *tasks], log, 600) != 0:
                # This check saves time and proves nothing about the product, so a run goes on without it.
                self.notes.append(f"could not list the tests of {', '.join(s['id'] for s in steps)} ({log.name}); tests may run twice")
                continue
            for step in steps:
                found = {(case.get("classname", ""), case.get("name", ""))
                         for path in (out / step["task"].split(":")[-1]).glob("TEST-*.xml")
                         for case in ET.parse(path).getroot().iter("testcase")}
                tests[step["id"]] = selected(step, found)
        pairs = doubled(tests)
        if new := [p for p in pairs if refuse and NEW in (self.needed.get(p[0]), self.needed.get(p[1]))]:
            raise HarnessError("Some tests would run twice in every complete run:\n" + "\n".join(
                f"  {n} tests are in both {a} and {b}" for a, b, n in new)
                + "\nTests with a step of their own belong in the suite's directory (acceptance/<suite>/...), where the "
                  "general steps do not see them. Tests under acceptance/src/test run in the general steps and get no "
                  "step of their own. Move them, or drop the step (tools/harness/README.md, 'full-run').")
        self.notes += [f"{n} tests run in both {a} and {b}" for a, b, n in pairs]

    def check_tasks(self) -> None:
        """Before anything long: Gradle knows every listed task, and every test task the suites define is listed."""
        info = self.state / "check.json"
        placeholder = self.state / "not-built.jar"  # some suites define their tasks only when a jar is named
        placeholder.touch()
        defined: set[str] = set()
        for steps in self.groups():
            jars = {script: str(placeholder) for script in steps[0].get("jars", {}).values()}
            info.unlink(missing_ok=True)
            log = self.state / "check.log"
            tasks = list(dict.fromkeys(s["task"] for s in steps))
            if self.call([*self.command(steps[0], info, jars), "--dry-run", *tasks], log, 600) != 0 or not info.exists():
                raise HarnessError(f"Gradle cannot configure {', '.join(tasks)}:\n" + _tail(log))
            defined.update(json.loads(info.read_text())["testTasks"])
        self.test_tasks = defined
        if unlisted := defined - {s["task"] for s in self.steps}:
            raise HarnessError(f"The suites define test tasks that no step runs: {', '.join(sorted(unlisted))}. List "
                               "them (tools/harness/README.md, 'full-run').")

    def prepare(self, pending: list[dict]) -> None:
        """Build what the steps share, one build at a time, so that steps running beside each other only read it."""
        log = self.state / "prepare.log"
        if self.call([str(self.gradle), "--console=plain", ":acceptance:testClasses", ":mod:jar"], log) != 0:
            raise HarnessError("The candidate does not build with the suites:\n" + _tail(log))
        for script in dict.fromkeys(j for s in pending for j in s.get("jars", {}).values()):
            log = self.state / (script.replace("/", "-") + ".log")
            code = self.call(["sh", script], log)
            lines = log.read_text(errors="replace").split("\n")
            jar = next((l.strip() for l in reversed(lines) if l.strip()), "")
            if code != 0 or not (self.ev / jar).is_file():
                raise HarnessError(f"{script} built no jar:\n" + _tail(log))
            self.jars[script] = str(self.ev / jar)

    def run_step(self, step: dict) -> None:
        if self.stopping:
            return
        number = len(self.results[step["id"]]["attempts"]) + 1
        log, info = (self.state / f"{step['id']}-{number}.{ext}" for ext in ("log", "json"))
        self.say(f"{step['id']}: started ({log})")
        wall, awake, load = time.time(), time.monotonic(), os.getloadavg()[0]
        code = self.call([*self.command(step, info, self.jars), step["task"], "--rerun",
                          *(["--tests", step["only"]] if "only" in step else [])], log)
        if self.stopping:
            return
        seconds = time.time() - wall
        attempt = {"started": f"{datetime.fromtimestamp(wall):%Y-%m-%dT%H:%M:%S}", "seconds": round(seconds),
                   "load": round(load, 1), "exit": code, **read_results(step, log, info, wall)}
        # The monotonic clock stands still while a Mac sleeps, which has failed server cases before.
        if (slept := seconds - (time.monotonic() - awake)) > 5:
            attempt["slept"] = round(slept)
        if code is None:
            attempt["error"] = f"did not finish in {STEP_TIMEOUT // 3600} h"
        why = attempt_problem(step, attempt)
        with self.guard:
            self.results[step["id"]]["attempts"].append(attempt)
            self.save()
        self.say(f"{step['id']}: {'FAILED: ' + why if why else 'passed'} ({_counts(attempt)}, {round(seconds)} s"
                 + (f", the machine slept {attempt['slept']} s" if "slept" in attempt else "") + ")")

    def run(self, fresh: bool, earlier: dict[str, list[dict]]) -> None:
        saved = self.state / "state.json"
        old = json.loads(saved.read_text()) if saved.exists() else {}
        pending = []
        for step in (s for s in self.steps if s["id"] in self.needed):
            kept = old.get(step["id"])
            if not kept or kept["definition"] != definition(step):
                kept = {"id": step["id"], "definition": definition(step), "attempts": []}
            self.results[step["id"]] = kept
            if fresh:
                kept.pop("reused", None)
            elif not kept["attempts"] and (found := earlier.get(step["id"])):
                kept.update(attempts=[found[0]["attempt"]], reused=found[0]["record"])
                self.say(f"{step['id']}: passed with the same inputs in {found[0]['record']}; not run again")
                continue
            if fresh or not kept["attempts"] or attempt_problem(step, kept["attempts"][-1]):
                pending.append(step)
            else:
                self.say(f"{step['id']}: passed before on this candidate and these suites; not run again")
        self.save()
        if not pending:
            return
        self.prepare(pending)
        if NEW in self.needed.values() or set(self.needed.values()) == {"every suite"}:
            self.check_doubled(refuse=NEW in self.needed.values())
        errors: list[BaseException] = []

        def lane(name: str) -> None:
            try:
                for step in pending:
                    if step["lane"] == name:
                        self.run_step(step)
            except BaseException as e:  # reported by the main thread
                errors.append(e)

        threads = [threading.Thread(target=lane, args=(name,)) for name in ("cpu", "server")]
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        if errors:
            raise errors[0]
        lane("alone")  # timed checks, with nothing else of this run going on
        if errors:
            raise errors[0]

    def save(self) -> None:
        partial = self.state / "state.json.partial"
        partial.write_text(json.dumps(self.results, indent=1))
        partial.replace(self.state / "state.json")


def read_results(step: dict, log: Path, info: Path, since: float) -> dict:
    """Case counts from this run's JUnit reports, or an error if the task did not really run."""
    line = re.search(rf"^> Task {re.escape(step['task'])}(?: (\S+))?$", log.read_text(errors="replace"), re.M)
    if not line or line.group(1) not in (None, "FAILED"):
        return {"error": f"the task did not run ({line.group(1) if line else 'not reached'})"}
    results = json.loads(info.read_text()).get("results") if info.exists() else None
    if results is None:
        return {"error": "it reports no cases, but 'cases' are listed"} if "cases" in step else {}
    counts = dict.fromkeys(("cases", "failed", "errored", "skipped"), 0)
    for path in Path(results).glob("TEST-*.xml"):
        if path.stat().st_mtime >= since - 1:
            suite = ET.parse(path).getroot()
            for key, name in (("cases", "tests"), ("failed", "failures"), ("errored", "errors"), ("skipped", "skipped")):
                counts[key] += int(suite.get(name, 0))
    return counts


def _counts(attempt: dict) -> str:
    return ", ".join(f"{attempt[k]} {k}" for k in ("cases", "failed", "errored", "skipped") if k in attempt) or "no counts"


def _tail(log: Path) -> str:
    return f"{log}:\n" + "\n".join("    " + l for l in log.read_text(errors="replace").splitlines()[-25:])


def table(steps: list[dict], results: dict[str, dict]) -> str:
    """The report's results table."""
    rows = ["| Step | Executed | Failed | Errored | Skipped | Duration | Attempts | Result |",
            "| --- | --- | --- | --- | --- | --- | --- | --- |"]
    for step in steps:
        tries = results[step["id"]]["attempts"]
        last = tries[-1] if tries else {"error": "not run"}
        cells = [str(last.get(k, "—")) for k in ("cases", "failed", "errored", "skipped")]
        reused = results[step["id"]].get("reused")
        rows.append(f"| `{step['id']}` | {' | '.join(cells)} | {last.get('seconds', 0)} s | {len(tries)} | "
                    f"{attempt_problem(step, last) or 'pass'}{f', reused from {reused}' if reused else ''} |")
    return "\n".join(rows)


def write_record(directory: Path, record: dict) -> Path:
    n = 1
    while (path := directory / f"full-run-{record['candidate'][:12]}-{n}.json").exists():
        n += 1
    path.write_text(json.dumps(record, indent=1) + "\n")
    return path


def run_node(repo: Path, node_id: str, check_only: bool, fresh: bool) -> int:
    from invariants import check_node
    node = get_node(load_roadmap(repo), node_id)
    if node.level not in ("V1", "V2"):
        raise HarnessError(f"{node_id} is {node.level or 'not V1 or V2'}; only independently verified nodes need a full run.")
    branches = node_branches(repo, node_id)
    ref = f"verify/{node_id}"
    if len(branches) != 1 or not resolve(repo, ref):
        raise HarnessError(f"{node_id} needs one node branch and {ref}.")
    head = resolve(repo, branches[0])
    # Hours of work on a candidate that accept would refuse anyway help nobody.
    if stale := [r for r in check_node(repo, node_id) if r.status == "FAIL" and r.check in ("M0", "M1", "M2")]:
        raise HarnessError("This candidate could not be accepted, so a full run would be wasted:\n" + "\n".join(
            f"  {r.check} {r.title}: {r.detail}\n    Next: {r.fix}" for r in stale))
    main = resolve(repo, MAIN)
    tree = merged_tree(repo, ref, main)
    steps = load_steps(repo, tree)
    suite = (field_value(show(repo, ref, f"docs/verification/{node_id}/suite.md"), "Suite revision") or "").split(" ")[0]
    if not suite or not resolve(repo, f"refs/tags/{suite}"):
        raise HarnessError(f"docs/verification/{node_id}/suite.md on {ref} names no frozen suite tag. Freeze first.")
    if suites_id(repo, merged_tree(repo, f"refs/tags/{suite}", main)) != suites_id(repo, tree):
        raise HarnessError(f"acceptance/ on {ref} has changed since {suite}. Freeze a new version first.")

    trees = repo / ".claude" / "worktrees"
    ev, author = trees / f"eval-{node_id}", trees / f"verify-{node_id}"
    if not ev.is_dir():
        raise HarnessError(f"{ev} does not exist; space-agent {node_id} verifier creates it.")
    tested, combined = product(repo, main, head), head
    if tested != head:
        when = git(repo, "log", "-1", "--format=%cI", main)  # the same commit each time, so that a run can be continued
        proc = subprocess.run(["git", "-C", str(repo), "commit-tree", tested, "-p", main, "-p", head, "-m",
                               f"{node_id}: {head[:12]} combined with {MAIN}, for its full run"], check=True, text=True,
                              capture_output=True, env={**os.environ, "GIT_AUTHOR_DATE": when, "GIT_COMMITTER_DATE": when})
        combined = proc.stdout.strip()
    if git(ev, "rev-parse", "HEAD") not in (head, combined):
        raise HarnessError(f"{ev} is not at the candidate. Run: git -C {ev} checkout --detach {head}")
    needed = required_steps(repo, main, tree, head, steps)
    with _machine_lock(repo):
        try:
            if combined != head:
                print(f"full-run: {MAIN} has changed code since the candidate {head[:12]}, so the two are tested together, "
                      f"as commit {combined[:12]}.", flush=True)
                if git(ev, "rev-parse", "HEAD") != combined:
                    switch(ev, combined)
            record, shown = evaluate(repo, node_id, ref, ev, combined, tree, steps, needed, check_only, fresh)
        finally:
            if combined != head and git(ev, "rev-parse", "HEAD") == combined:
                switch(ev, head)
    if record is None:
        return 0
    record.update(candidate=head, product=tested)
    records = author / "docs" / "verification" / node_id
    path = write_record(records if records.is_dir() else ev / "build" / "full-run", {**record, "main": main, "suite": suite})
    print(f"\n{shown}\n\nfull-run: {record['result']} in {record['seconds']} s. Record: {path}\n"
          f"Commit it with the report, which names it: 'Full run: {path.name}'")
    return 0 if record["result"] == "pass" else 1


def run_main(repo: Path, check_only: bool, fresh: bool) -> int:
    """Every suite on main's head, in a worktree of its own."""
    ev = repo / ".claude" / "worktrees" / NIGHTLY
    with _machine_lock(repo):
        head = resolve(repo, MAIN)
        if ev.resolve() not in worktree_paths(repo):
            git(repo, "worktree", "add", "--detach", str(ev), head)
        elif git(ev, "rev-parse", "HEAD") != head:
            git(ev, "checkout", "--quiet", "--detach", head)
        tree = merged_tree(repo, MAIN)
        steps = load_steps(repo, tree)
        record, shown = evaluate(repo, MAIN, MAIN, ev, head, tree, steps, dict.fromkeys((s["id"] for s in steps), "every suite"),
                                 check_only, fresh)
    if record is None:
        return 0
    name = publish_main_run(repo, record)
    print(f"\n{shown}\n\nfull-run: {record['result']} in {record['seconds']} s. Record: {name} on branch {NIGHTLY}\n"
          + main_status(repo))
    if sys.platform == "darwin" and sys.stdout.isatty():
        subprocess.run(["osascript", "-e", f'display notification "Every suite on main: {record["result"]}" '
                                           'with title "space-mod"'], capture_output=True)
    return 0 if record["result"] == "pass" else 1


def publish_main_run(repo: Path, record: dict) -> str:
    """Commit the record to the branch `nightly`, which holds nothing else and is checked out nowhere."""
    tip = resolve(repo, NIGHTLY)
    entries = git(repo, "ls-tree", tip).splitlines() if tip else []
    n = 1
    while (name := f"full-run-{record['candidate'][:12]}-{n}.json") in {e.split("\t")[1] for e in entries}:
        n += 1

    def feed(text: str, *args: str) -> str:
        return subprocess.run(["git", "-C", str(repo), *args], input=text, check=True, capture_output=True, text=True).stdout.strip()

    blob = feed(json.dumps(record, indent=1) + "\n", "hash-object", "-w", "--stdin")
    tree = feed("\n".join([*entries, f"100644 blob {blob}\t{name}"]) + "\n", "mktree")
    commit = git(repo, "commit-tree", tree, *(["-p", tip] if tip else []), "-m", f"full run of {record['candidate'][:12]}: {record['result']}")
    git(repo, "update-ref", f"refs/heads/{NIGHTLY}", commit, tip or "0" * 40)
    return name


def evaluate(repo: Path, node_id: str, ref: str, ev: Path, head: str, tree: str, steps: list[dict], needed: dict[str, str],
             check_only: bool, fresh: bool) -> tuple[dict | None, str]:
    """Run the needed steps in `ev`: the record and its table, or no record after a check."""
    state = ev / "build" / "full-run" / f"{head[:12]}-{suites_id(repo, tree)[:12]}"
    state.mkdir(parents=True, exist_ok=True)
    with (state.parent / "lock").open("w") as own:
        try:
            fcntl.flock(own, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise HarnessError(f"A full run is already going on in {ev}.") from None
        install_suites(ev, tree)
        check_worktree(ev, head, tree)
        work = Path(tempfile.gettempdir()) / "space-mod-full-run" / state.name
        runner = Runner(ev, state, work, steps, needed)
        print(f"full-run: {node_id} candidate {head[:12]}, suites {suites_id(repo, tree)[:12]}. Logs: {state}\n"
              f"{len(needed)} of {len(steps)} steps are needed:", flush=True)
        if node_id != MAIN:
            print("\n".join(f"  {i}: {reason}" for i, reason in needed.items()) + "\nLeft to `full-run main`: "
                  + (", ".join(s["id"] for s in steps if s["id"] not in needed) or "none"), flush=True)
        if sys.platform == "darwin" and shutil.which("caffeinate"):
            subprocess.Popen(["caffeinate", "-is", "-w", str(os.getpid())], stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL)
        started = time.time()
        environment = {"os": platform.platform(), "machine": platform.machine(), "cpus": os.cpu_count(),
                       "java": Path(runner.env["JAVA_HOME"]).parent.parent.name}
        try:
            runner.check_tasks()
            if check_only:
                print("full-run: every suite is listed and Gradle knows every task. Nothing was run.")
                return None, ""
            runner.run(fresh, {} if fresh else earlier_passes(repo, ref, head, suites_id(repo, tree), runner_id(repo),
                                                              environment, steps))
        except BaseException:
            runner.stop()
            raise
        check_worktree(ev, head, tree)
    wanted = [s for s in steps if s["id"] in needed]
    notes = runner.notes + cost_notes(repo, ref, needed, runner.results)
    ok = all(r["attempts"] and not attempt_problem(s, r["attempts"][-1])
             for s in wanted for r in [runner.results[s["id"]]])
    record = {"node": node_id, "candidate": head, "suites": suites_id(repo, tree),
              "result": "pass" if ok else "fail", "finished": f"{datetime.now():%Y-%m-%dT%H:%M:%S}",
              "seconds": round(time.time() - started),
              "runner": runner_id(repo), "environment": environment, "notes": notes,
              "steps": [runner.results[s["id"]] for s in wanted]}
    return record, table(wanted, runner.results) + "".join(f"\n\nNOTE: {n}." for n in notes)


class _machine_lock:
    """One full run at a time on this machine: they would disturb each other's servers and timings."""

    def __init__(self, repo: Path):
        self.path = Path(git(repo, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "space-agent" / "full-run.lock"
        self.file = None

    def __enter__(self):
        try:
            self.path.parent.mkdir(exist_ok=True)
            self.file = self.path.open("w")
        except OSError:
            print(f"full-run: cannot lock {self.path}; make sure that no other full run is going on.", flush=True)
            return self
        try:
            fcntl.flock(self.file, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            print("full-run: waiting for another node's full run to finish.", flush=True)
            fcntl.flock(self.file, fcntl.LOCK_EX)
        return self

    def __exit__(self, *_):
        if self.file:
            self.file.close()


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(prog="full-run", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("node", help="a V1 or V2 node with a submitted candidate, such as BODY-03; or main, for every suite")
    ap.add_argument("--check", action="store_true", help="check the listing and the tasks, run nothing")
    ap.add_argument("--fresh", action="store_true", help="run every step again, reusing nothing")
    args = ap.parse_args(argv)
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(143))  # so that a stopped run stops its Gradle builds
    try:
        repo = main_checkout(Path.cwd())
        if args.node == MAIN:
            return run_main(repo, args.check, args.fresh)
        return run_node(repo, args.node, args.check, args.fresh)
    except HarnessError as e:
        print(f"full-run: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
