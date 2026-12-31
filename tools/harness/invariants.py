"""Check the roadmap's structure, or whether a node may be executed or accepted.

    check-invariants roadmap [--rev REV]
    check-invariants NODE-ID [--stage handoff|acceptance] [--branch BRANCH]

Node checks read only git revisions (main, the node branch and the verifier's
branch verify/<ID>), never a working tree, so they give the same answer from
any worktree. `space-agent <ID> accept` runs the acceptance stage (the
default) itself; this command shows the same result without changing anything.
Exit status: 0 all checks pass, 1 a check failed, 2 usage or environment error.
Passing is mechanical: it does not judge whether the work is good, which is
the requester's decision at acceptance.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from harness_lib import (LEVELS, MAIN, ROADMAP_PATH, STATUSES, TIERS, HarnessError, contract_documents, render_ready,  # noqa: E402
                         field_value, get_node, git, git_ok, load_roadmap, ls_dir, main_checkout,
                         node_branches, parse_roadmap, resolve, show)
from full_run import evidence_problems, exemption  # noqa: E402

POLICY = "docs/verification/README.md"


@dataclass
class Result:
    status: str  # PASS, FAIL, N/A
    check: str
    title: str
    detail: str = ""
    fix: str = ""


def report(results: list[Result]) -> int:
    for r in results:
        print(f"{r.status:<6} {r.check:<4} {r.title}")
        for label, text in (("", r.detail), ("Fix: ", r.fix)):
            for i, line in enumerate(text.splitlines()):
                print(f"{'':12}{label if i == 0 else ' ' * len(label)}{line}")
    failed = [r for r in results if r.status == "FAIL"]
    print(f"\n{len(failed)} failed, {sum(r.status == 'PASS' for r in results)} passed, "
          f"{sum(r.status == 'N/A' for r in results)} not applicable.")
    return 1 if failed else 0


# ----------------------------------------------------------------------- roadmap

def check_roadmap(repo: Path, text: str | None = None) -> list[Result]:
    """Check the roadmap on main, or the given roadmap text (e.g. an uncommitted edit)."""
    rm = parse_roadmap(text) if text is not None else load_roadmap(repo)
    nodes, out = rm.nodes, []

    def rule(check: str, title: str, problems: list[str], fix: str) -> None:
        out.append(Result("FAIL", check, title, "\n".join(problems), fix) if problems
                   else Result("PASS", check, title))

    rule("R1", "Every dependency names an existing node",
         [f"{n.id} depends on unknown {d}" for n in nodes.values() for d in n.deps if d not in nodes],
         "Correct the ID in the 'Depends on' column, or add the missing node row and graph node.")
    table_edges = {(d, n.id) for n in nodes.values() for d in n.deps}
    rule("R2", "Node tables and Mermaid graph have the same nodes and edges",
         [f"node only in table: {x}" for x in sorted(set(nodes) - rm.graph_nodes)]
         + [f"node only in graph: {x}" for x in sorted(rm.graph_nodes - set(nodes))]
         + [f"edge only in table: {a} --> {b}" for a, b in sorted(table_edges - rm.graph_edges)]
         + [f"edge only in graph: {a} --> {b}" for a, b in sorted(rm.graph_edges - table_edges)],
         "The tables are canonical: add or remove the matching 'A_1 --> B_2' line or node in the graph.")
    cycle = find_cycle({k: [d for d in v.deps if d in nodes] for k, v in nodes.items()})
    rule("R3", "Dependency graph is acyclic", [" -> ".join(cycle)] if cycle else [],
         "Remove or reverse one edge in the cycle; split the node if both directions seem needed.")
    rule("R4", "Every status is a known status",
         [f"{n.id}: '{n.status}'" for n in nodes.values() if n.status not in STATUSES],
         f"Use one of: {', '.join(STATUSES)} (add a reason after 'blocked').")
    rule("R5", "Started nodes have all dependencies done",
         [f"{n.id} is {n.status} but depends on {d} ({nodes[d].status})"
          for n in nodes.values() if n.status not in ("not-started", "blocked")
          for d in n.deps if d in nodes and nodes[d].status != "done"],
         "Set the node back to not-started (or blocked with the reason) until its dependencies are done.")

    def ancestors(nid: str, seen: set[str] | None = None) -> set[str]:
        seen = set() if seen is None else seen
        for d in nodes[nid].deps:
            if d in nodes and d not in seen:
                seen.add(d)
                ancestors(d, seen)
        return seen

    coarse = {k for k, v in nodes.items() if v.coarse}
    rule("R6", "Coarse nodes are gated by a roadmap-detailing node and marked in the graph",
         [f"{k} is coarse but no RMAP node precedes it" for k in sorted(coarse)
          if not any(a.startswith("RMAP-") for a in ancestors(k))]
         + [f"coarse flag differs between table and graph: {k}" for k in sorted(coarse ^ rm.coarse_class)]
         + [f"{k} is coarse but {nodes[k].status}" for k in sorted(coarse) if nodes[k].status != "not-started"],
         "Add the phase's RMAP node as a dependency, keep the 'class ... coarse' line in sync, "
         "and detail the node (its RMAP node) before starting it.")
    detailed = [n for n in nodes.values() if not n.coarse and n.type in ("impl", "design", "research")]
    if any(n.level or n.tiers for n in nodes.values()):
        bad_tiers = lambda t: len(p := [x.strip() for x in t.split("/")]) != 3 or any(
            x not in (*TIERS, "—", "-") for x in p)
        rule("R7", "Detailed work nodes state a verification level and capability tiers",
             [f"{n.id}: level {n.level!r} (use {', '.join(LEVELS)})" for n in detailed if n.level not in LEVELS]
             + [f"{n.id}: tiers {n.tiers!r} (use 'plan / exec / verify' with {', '.join(TIERS)} or —)"
                for n in detailed if bad_tiers(n.tiers)],
             "Fill the Level and Tiers columns (docs/roadmap.md, Verification and model tiers).")
    if rm.ready_list is not None:
        expected = render_ready(rm)
        rule("R8", "The Ready and active list matches the tables",
             [] if rm.ready_list == expected else [f"expected:\n{expected}"],
             "Replace the text between the ready markers with the expected list (the launcher does this on transitions).")
    return out


def find_cycle(graph: dict[str, list[str]]) -> list[str]:
    state: dict[str, int] = {}
    stack: list[str] = []

    def visit(n: str) -> list[str]:
        state[n] = 1
        stack.append(n)
        for d in graph.get(n, []):
            if state.get(d) == 1:
                return stack[stack.index(d):] + [d]
            if d not in state and (c := visit(d)):
                return c
        state[n] = 2
        stack.pop()
        return []

    for n in graph:
        if n not in state and (c := visit(n)):
            return c
    return []


# -------------------------------------------------------------------------- node

# Paths that cannot change how a candidate builds or behaves: process documents, agent configuration,
# the harness, and acceptance suites (an evaluation always combines the candidate with its own frozen
# suite). Changes to them on main never make a candidate stale, unless the candidate itself changed
# the same file. The node's contract is checked separately, by revision.
ADMINISTRATIVE = ("docs/", ".claude/", ".codex/", "tools/harness/", "acceptance/",
                  "CLAUDE.md", "AGENTS.md", "PLANS.md")


def administrative(path: str) -> bool:
    return path.startswith(ADMINISTRATIVE)


def records_ref(repo: Path, node_id: str) -> str:
    """Where the node's verification records are read: the verifier's branch if it exists, else main
    (records committed before verifier branches existed)."""
    return f"verify/{node_id}" if resolve(repo, f"verify/{node_id}") else MAIN


def integration(repo: Path, head: str) -> tuple[list[str], list[str]]:
    """What prevents merging the candidate into main, and the files that can affect its build or behaviour and that main
    changes. `accept` builds and tests the combination first if there are any of the latter."""
    base = git(repo, "merge-base", MAIN, head)
    touched = set(git(repo, "diff", "--name-only", base, head).splitlines())
    has_code = any(not administrative(p) for p in touched)
    proc = subprocess.run(["git", "-C", str(repo), "merge-tree", "--write-tree", "--name-only", MAIN, head],
                          capture_output=True, text=True)
    if proc.returncode != 0:
        files = [l for l in proc.stdout.splitlines()[1:] if l and not l.startswith(("Auto-merging", "CONFLICT"))]
        return [f"merging it with {MAIN} conflicts in: {', '.join(files[:8]) or '(see git merge-tree)'}"], []
    merged = proc.stdout.splitlines()[0]
    differs = git(repo, "diff", "--name-only", head, merged).splitlines()
    both = [p for p in differs if p in touched and administrative(p)]
    return ([f"{MAIN} also changes documents that the candidate changed: {', '.join(both[:8])}"] if both else [],
            [p for p in differs if has_code and not administrative(p)])


def check_node(repo: Path, node_id: str, stage: str = "acceptance", branch: str | None = None) -> list[Result]:
    """handoff: M0, M1 (may execution start?). acceptance: M0-M4 (may the requester accept?)."""
    node = get_node(load_roadmap(repo), node_id)
    if branch is None:
        found = node_branches(repo, node_id)
        if len(found) != 1:
            raise HarnessError(
                f"{node_id}: expected exactly one branch node/{node_id}-<slug>, found "
                f"{', '.join(found) or 'none'}. Pass --branch to choose one.")
        branch = found[0]
    head = resolve(repo, branch)
    if head is None:
        raise HarnessError(f"Branch {branch} does not exist.")
    out: list[Result] = []

    # M0: the approved spec is on main and states its verification level.
    spec_path = node.artifact("tasks/")
    spec = show(repo, MAIN, spec_path) if spec_path else None
    level = (field_value(spec, "Verification level") or "").upper()[:2]
    current, paths = None, []
    if spec is None and not spec_path and (node.level in ("V0", "review") or node.type == "design"):
        out += [Result("N/A", "M0", f"Approved task spec ({node_id} has none: level {node.level or 'V0'}, {node.type})"),
                Result("N/A", "M1", "Contract unchanged by the branch (no contract)")]
    elif spec is None:
        return [Result("FAIL", "M0", "Approved task spec is on main",
                       f"No task spec for {node_id} on {MAIN} "
                       f"({'no tasks/ link in the roadmap Artifacts column' if not spec_path else spec_path + ' missing'}).",
                       f"The requester approves it: space-agent {node_id} approve")]
    else:
        if node.level in ("V0", "V1", "V2") and level != node.level:
            out.append(Result("FAIL", "M0", "Task spec and roadmap agree on the verification level",
                              f"{spec_path} says {level or 'nothing'}; the roadmap Level column says {node.level}.",
                              "The requester corrects whichever is wrong."))
        elif node.level != "review" and level not in ("V0", "V1", "V2"):
            out.append(Result("FAIL", "M0", "Task spec states its verification level",
                              f"{spec_path} has no 'Verification level: V0|V1|V2' line.", ""))
        else:
            out.append(Result("PASS", "M0", f"Approved task spec is on main ({spec_path}, level {node.level or level})"))
        paths = [spec_path, *contract_documents(spec)]
        current = git(repo, "log", "-1", "--format=%H", MAIN, "--", *paths)
        # M1: the branch has not edited the contract (changes are approved with space-agent approve).
        base = git(repo, "merge-base", MAIN, branch)
        changed = [p for p in paths if show(repo, branch, p) not in (show(repo, MAIN, p), show(repo, base, p))]
        out.append(Result("FAIL", "M1", "Node branch has not edited the spec or contract documents",
                          f"{branch} changes: {', '.join(changed)}",
                          "Undo the edits, or, if the requirement must change, the requester approves the "
                          f"revised spec with space-agent {node_id} approve ({POLICY} §2).")
                   if changed else Result("PASS", "M1", "Node branch has not edited the spec or contract documents"))
    if stage == "handoff":
        return out

    # M2: the branch head is a submitted candidate that is current with main and the contract.
    subject = git(repo, "log", "-1", "--format=%s", head)
    problems = []
    if not re.match(rf"{re.escape(node_id)}: candidate\b", subject):
        problems.append(f"The head of {branch} ({head[:12]}, '{subject}') is not a '{node_id}: candidate C<n>' "
                        "commit: the implementer has not submitted it.")
    if current and not git_ok(repo, "merge-base", "--is-ancestor", current, head):
        problems.append(f"The candidate does not contain the current contract revision {current[:12]}.")
    conflicts, moved = integration(repo, head)
    problems += conflicts
    renew = (f"space-agent {node_id} implementer (merges {MAIN}; the session reruns the tests and commits a new "
             "candidate)" + (f", then space-agent {node_id} verifier for a new final evaluation"
                             if node.level in ("V1", "V2") else ""))
    out.append(Result("FAIL", "M2", "The branch head is a candidate, current with main and the contract",
                      "\n".join(problems), renew)
               if problems else Result("PASS", "M2", f"Candidate {head[:12]} is current ('{subject}')",
                                                 f"{MAIN} has changed since ({', '.join(moved[:5])}{' ...' if len(moved) > 5 else ''}); "
                                                 "accept builds and tests the combination first." if moved else ""))

    # M3: independent verification evidence for exactly this candidate (V1 and V2).
    ref = records_ref(repo, node_id)
    rec_dir = f"docs/verification/{node_id}"
    reports = sorted((n for n in ls_dir(repo, ref, rec_dir) if re.fullmatch(r"R\d+\.md", n)),
                     key=lambda n: int(n[1:-3]))
    latest = show(repo, ref, f"{rec_dir}/{reports[-1]}") if reports else None
    if level in ("V1", "V2") and node.level not in ("V0", "review"):
        suite = show(repo, ref, f"{rec_dir}/suite.md")
        final_name = next((n for n in reversed(reports) if (field_value(show(repo, ref, f"{rec_dir}/{n}"),
                           "Final evaluation") or "").lower().startswith("yes")), None)
        final = show(repo, ref, f"{rec_dir}/{final_name}") if final_name else None
        p = []
        suite_rev = field_value(suite, "Suite revision")
        if suite is None:
            p.append(f"No frozen suite record ({rec_dir}/suite.md on {ref}).")
        elif resolve(repo, (field_value(suite, "Contract revision") or "-").split()[0]) != current:
            p.append(f"suite.md names contract {field_value(suite, 'Contract revision')!r}; current is {current}.")
        if final is None:
            p.append(f"No report with 'Final evaluation: yes' in {rec_dir}/ on {ref}.")
        else:
            verdict = (field_value(final, "Verdict") or "").lower()
            cand, rev = field_value(final, "Candidate"), field_value(final, "Contract revision")
            used = field_value(final, "Suite revision")
            if verdict != "pass":
                p.append(f"{final_name}: verdict {verdict or 'missing'!r}; only 'pass' counts.")
            if not cand or resolve(repo, cand.split()[0]) != head:
                p.append(f"{final_name}: candidate {cand!r} is not the head of {branch} ({head[:12]}).")
            if not rev or resolve(repo, rev.split()[0]) != current:
                p.append(f"{final_name}: contract revision {rev!r}; current is {current}.")
            tag = (used or "").partition(" ")[0]
            if (not re.fullmatch(rf"acceptance/{re.escape(node_id)}/v[0-9]+", tag)
                    or resolve(repo, f"refs/tags/{tag}") is None
                    or tag != (suite_rev or "").partition(" ")[0]):
                p.append(f"{final_name}: suite revision {used!r} is missing, not a tag, or not the frozen "
                         f"suite {suite_rev!r}.")
            exempt = exemption(repo, node_id)
            if exempt is None:
                p += [f"{final_name}: {problem}." for problem in evidence_problems(repo, node_id, ref, final, head)]
        out.append(Result("FAIL", "M3", "A passing final evaluation covers this candidate, contract and suite",
                          "\n".join(p), f"space-agent {node_id} verifier (evaluates the latest candidate)")
                   if p else Result("PASS", "M3", f"Final report {final_name} passes for {head[:12]} ({ref})",
                                    f"No full run is required of {node_id}: {exempt}." if exempt else ""))
    else:
        out.append(Result("N/A", "M3", f"Independent verification (level {node.level or 'V0'}: development "
                          "tests and the candidate's report)"))

    # M4: no requirement decision is still open.
    plan_path = node.artifact("exec-plans/")
    plan = (show(repo, head, plan_path) or show(repo, head, plan_path.replace("/active/", "/completed/"))
            if plan_path else None)
    open_items = [f"ExecPlan: {m}" for m in re.findall(r"CR-\d+ \(proposed\)", plan or "")]
    open_items += [f"{reports[-1]}: {m}" for m in re.findall(r"CR-\d+ \(proposed\)", latest or "")]
    for where in {MAIN, ref}:
        rec = show(repo, where, f"{rec_dir}/consistency.md")
        open_items += [f"consistency.md ({where}): " + line.strip() for line in (rec or "").splitlines()
                       if re.search(r"\bstatus:?\**\s*`?open\b", line, re.I)]
    out.append(Result("FAIL", "M4", "No requirement change or finding is still open", "\n".join(open_items),
                      f"The requester decides; an approved change is published with space-agent {node_id} approve "
                      f"({POLICY} §2).")
               if open_items else Result("PASS", "M4", "No requirement change or finding is still open"))
    return out


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(prog="check-invariants", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("target", help="'roadmap' or a node ID such as CORE-01")
    ap.add_argument("--stage", choices=("handoff", "acceptance"), default="acceptance",
                    help="handoff: may execution start (M0, M1); acceptance (default): may the node be accepted")
    ap.add_argument("--branch", help="node branch (default: the single node/<ID>-* branch)")
    ap.add_argument("--repo", default=".", help="any path inside the repository")
    ap.add_argument("--rev", help="roadmap only: check the roadmap at this revision instead of the working copy")
    args = ap.parse_args(argv)
    try:
        repo = main_checkout(Path(args.repo).resolve())
        if args.target == "roadmap":
            if args.rev:
                text, where = show(repo, args.rev, ROADMAP_PATH), f"at {args.rev}"
                if text is None:
                    raise HarnessError(f"{ROADMAP_PATH} does not exist at {args.rev}.")
            else:  # the working copy of the checkout the command runs in, so edits can be checked before committing
                top = Path(git(Path(args.repo).resolve(), "rev-parse", "--show-toplevel"))
                text, where = (top / ROADMAP_PATH).read_text(), f"working copy in {top}"
            print(f"Roadmap invariants ({ROADMAP_PATH}, {where})", flush=True)
            return report(check_roadmap(repo, text))
        print(f"{args.target} invariants, {args.stage} stage", flush=True)
        return report(check_node(repo, args.target, args.stage, args.branch))
    except HarnessError as e:
        print(f"error: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
