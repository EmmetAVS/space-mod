"""Check the mechanically verifiable invariants of docs/verification/README.md §3.

    check-invariants roadmap
    check-invariants NODE-ID --stage handoff|acceptance [--branch BRANCH]

Reads only git revisions (main and the node branch), never a working tree,
so the result is tied to commits and safe to run from any worktree, a hook
or CI. Exit status: 0 all checks pass, 1 a check failed, 2 usage or
environment error. Passing does not cover the semantic checks (S1-S3),
which this tool lists for review but never marks as passed; M6 checks only
that a review of the exact candidate recorded a result for each applicable one.
"""

from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from harness_lib import (LEVELS, MAIN, ROADMAP_PATH, STATUSES, TIERS, HarnessError, contract_documents, render_ready,  # noqa: E402
                         field_value, get_node, git, git_ok, load_roadmap, ls_dir, main_checkout,
                         node_branches, parse_roadmap, resolve, show)

POLICY = "docs/verification/README.md"


@dataclass
class Result:
    status: str  # PASS, FAIL, N/A, REVIEW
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
          f"{sum(r.status == 'REVIEW' for r in results)} need review, "
          f"{sum(r.status == 'N/A' for r in results)} not applicable.")
    if any(r.status == "REVIEW" for r in results):
        print("Mechanical checks only: REVIEW items are not verified by this tool "
              f"({POLICY} §3).")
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
          for n in nodes.values() if n.status not in ("not-started",)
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

def check_without_contract(repo: Path, node, stage: str, branch: str, head: str) -> list[Result]:
    """Nodes reviewed by the requester without a task spec (V0 impl, research, design): little to check mechanically."""
    why = f"{node.id} has no task spec (level {node.level or 'V0'}, {node.type})"
    out = [Result("N/A", "M0", f"Approved task spec ({why})"),
           Result("N/A", "M1", "Contract unchanged by the branch (no contract)"),
           Result("N/A", "M2", "ExecPlan names the contract revision (no contract)")]
    if stage == "acceptance":
        out += [Result("N/A", "M3", "Suite (no independent suite)"),
                Result("REVIEW", "M4", f"Development tests (if any) pass on {branch} at {head[:12]} with {MAIN} merged; "
                       "the roadmap's 'Done when' is met", "Run them on that revision and record the result."),
                Result("N/A", "M5", "Change requests (no contract)"),
                Result("N/A", "M6", "Acceptance review record (optional without a contract; the requester "
                       "reviews 'Done when')"),
                Result("N/A", "S1", "ExecPlan restates the spec (no spec)"),
                Result("N/A", "S2", "Deliverables conform to the contract (no contract)"),
                Result("N/A", "S3", "Suite covers the contract (no independent suite)")]
    return out


def check_node(repo: Path, node_id: str, stage: str, branch: str | None) -> list[Result]:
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
    if spec is None and not spec_path and (node.level in ("V0", "review") or node.type == "design"):
        return check_without_contract(repo, node, stage, branch, head)
    if spec is None:
        out.append(Result("FAIL", "M0", "Approved task spec is on main",
                          f"No task spec for {node_id} on {MAIN} "
                          f"({'no tasks/ link in the roadmap Artifacts column' if not spec_path else spec_path + ' missing'}).",
                          "The requester commits the approved spec to main and links it in the node's Artifacts column."))
        return out
    if node.level in ("V0", "V1", "V2") and level != node.level:
        out.append(Result("FAIL", "M0", "Task spec and roadmap agree on the verification level",
                          f"{spec_path} says {level or 'nothing'}; the roadmap Level column says {node.level}.",
                          "The requester corrects whichever is wrong (the spec only through a change request)."))
    elif node.level == "review" and level not in ("V0", "V1", "V2"):
        out.append(Result("PASS", "M0", f"Approved task spec is on main ({spec_path}, requester review)"))
    elif level not in ("V0", "V1", "V2"):
        out.append(Result("FAIL", "M0", "Task spec states its verification level",
                          f"{spec_path} has no 'Verification level: V0|V1|V2' line.",
                          f"The requester adds the level to the spec on {MAIN} ({POLICY} §5)."))
    else:
        out.append(Result("PASS", "M0", f"Approved task spec is on main ({spec_path}, level {level})"))

    paths = [spec_path, *contract_documents(spec)]
    current = git(repo, "log", "-1", "--format=%H", MAIN, "--", *paths)

    # M1: the branch has not edited the contract.
    base = git(repo, "merge-base", MAIN, branch)
    changed = "\n".join(p for p in paths
                        if show(repo, branch, p) not in (show(repo, MAIN, p), show(repo, base, p)))
    out.append(Result("FAIL", "M1", "Node branch has not edited the spec or contract documents",
                      f"{branch} changes: {', '.join(changed.splitlines())}",
                      f"Undo these edits on {branch} (e.g. git checkout {MAIN} -- <path>; commit). "
                      "If the requirement must change, record a change request instead "
                      f"({POLICY} §2).")
               if changed else Result("PASS", "M1", "Node branch has not edited the spec or contract documents"))

    # M2: the ExecPlan names the current contract revision.
    plan_path = node.artifact("exec-plans/")
    plan = None
    if plan_path:
        plan = show(repo, branch, plan_path) or show(repo, branch, plan_path.replace("/active/", "/completed/"))
    if plan is None:
        out.append(Result("FAIL", "M2", "ExecPlan names the current contract revision",
                          f"No ExecPlan found on {branch} (roadmap link: {plan_path or 'none'}).",
                          "Link the ExecPlan in the node's Artifacts column and commit it on the node branch."))
    else:
        recorded = field_value(plan, "Contract revision")
        full = resolve(repo, recorded.split()[0]) if recorded else None
        if full == current:
            out.append(Result("PASS", "M2", f"ExecPlan names the current contract revision ({current[:12]})"))
        else:
            since = git(repo, "log", "--oneline", f"{full}..{current}", "--", *paths) if full else ""
            out.append(Result(
                "FAIL", "M2", "ExecPlan names the current contract revision",
                (f"ExecPlan records {recorded!r}" if recorded else "ExecPlan has no 'Contract revision:' line")
                + f"; current is {current}." + (f"\nContract changes not yet propagated:\n{since}" if since else ""),
                "Implementation (or planning) agent: restate the approved changes in the ExecPlan, set "
                f"'Contract revision: {current}' and commit on {branch}."))

    if stage == "handoff":
        out.append(Result("REVIEW", "S1", "ExecPlan restates the spec faithfully; no Decision Log entry "
                          "changes observable behaviour without a change request"))
        return out

    # M3/M4: suite freeze record and final report are current and cover the head.
    rec_dir = f"docs/verification/{node_id}"
    if level == "V0" or (node.level == "review" and level not in ("V1", "V2")):
        out.append(Result("N/A", "M3", f"Suite and final report name the current contract revision ({node.level or 'V0'}: no suite)"))
        out.append(Result("REVIEW", "M4", f"{node.level or 'V0'}: development tests (if any) pass on {branch} at "
                          f"{head[:12]} with {MAIN} merged",
                          "The acceptance review records the result for that revision (consistency.md)."))
    else:
        suite = show(repo, MAIN, f"{rec_dir}/suite.md")
        reports = sorted((n for n in ls_dir(repo, MAIN, rec_dir) if re.fullmatch(r"R\d+\.md", n)),
                         key=lambda n: int(n[1:-3]))
        final = next((n for n in reversed(reports)
                      if (field_value(show(repo, MAIN, f"{rec_dir}/{n}"), "Final evaluation") or "").lower()
                      .startswith("yes")), None)
        final_text = show(repo, MAIN, f"{rec_dir}/{final}") if final else None

        stale = []
        for label, text in (("suite.md", suite), (final or "final report", final_text)):
            rev = field_value(text, "Contract revision")
            if text is None:
                stale.append(f"{label}: missing on {MAIN}")
            elif not rev or resolve(repo, rev.split()[0]) != current:
                stale.append(f"{label}: contract revision {rev!r}, current {current[:12]}")
        out.append(Result("FAIL", "M3", "Suite and final report name the current contract revision",
                          "\n".join(stale),
                          "Verification agent: re-freeze the suite against the current contract "
                          "(new tag and suite.md) and run a new final evaluation.")
                   if stale else Result("PASS", "M3", "Suite and final report name the current contract revision"))

        problems = []
        if final_text is None:
            problems.append(f"No report with 'Final evaluation: yes' in {rec_dir}/ on {MAIN}.")
        else:
            verdict = (field_value(final_text, "Verdict") or "").lower()
            cand = field_value(final_text, "Candidate")
            cand_full = resolve(repo, cand.split()[0]) if cand else None
            if verdict != "pass":
                problems.append(f"{final}: verdict {verdict or 'missing'!r}; only 'pass' counts.")
            if cand_full != head:
                problems.append(f"{final}: candidate {cand!r} is not the head of {branch} ({head[:12]}).")
            # Records are committed to main after the evaluation, so main may be ahead of the
            # candidate, but only by documentation (records, roadmap status, other specs; contract
            # changes are caught by M3). Anything else is untested with the candidate.
            if cand_full:
                untested = sorted({p for p in git(repo, "log", "--format=", "--name-only",
                                                  f"{cand_full}..{MAIN}").splitlines()
                                   if p and not p.startswith("docs/")})
                if untested:
                    problems.append(f"{MAIN} has changes the candidate does not contain: "
                                    + ", ".join(untested[:8]) + (" ..." if len(untested) > 8 else ""))
        out.append(Result("FAIL", "M4", "Final report passes and covers the revision to be merged",
                          "\n".join(problems),
                          f"Merge {MAIN} into {branch}, commit '<ID>: candidate C<n>', and have the "
                          "verification agent run a final evaluation of that exact commit.")
                   if problems else Result("PASS", "M4", f"Final report {final} passes for {head[:12]}"))

    # M5: nothing still open.
    open_items = [f"ExecPlan: {m}" for m in re.findall(r"CR-\d+ \(proposed\)", plan or "")]
    consistency = show(repo, MAIN, f"{rec_dir}/consistency.md")
    open_items += ["consistency.md: " + line.strip() for line in (consistency or "").splitlines()
                   if re.search(r"\bstatus:?\**\s*`?open\b", line, re.I)]
    out.append(Result("FAIL", "M5", "No change request or consistency finding is open", "\n".join(open_items),
                      "The requester decides each change request; close each finding by fixing the wrong "
                      f"artifact or by an approved change request ({POLICY} §2-3).")
               if open_items else Result("PASS", "M5", "No change request or consistency finding is open"))
    has_suite = level in ("V1", "V2") and node.level != "review"
    out += check_review(repo, node_id, consistency, head, current, branch, has_suite)
    return out


# Semantic checks a review session records in consistency.md, by whether the node has an independent suite.
# S3 needs the suite, which the reviewer may not read: the verifier's freeze record covers it (policy §3).
REVIEWED = ("S1", "S2")
REVIEW_TITLES = {
    "S1": "ExecPlan restates the spec faithfully; no Decision Log entry changes observable behaviour without a CR",
    "S2": "Implementer documentation and deliverables conform to the contract",
    "S3": "The suite tests the contract, all of it and only it",
}


def latest_review(consistency: str | None) -> tuple[str | None, str]:
    """The last '## ' section of consistency.md that names a candidate: (section text, heading)."""
    sections = re.split(r"^(?=## )", consistency or "", flags=re.M)
    for sec in reversed(sections):
        if field_value(sec, "Candidate"):
            return sec, sec.splitlines()[0].lstrip("# ").strip()
    return None, ""


def check_review(repo: Path, node_id: str, consistency: str | None, head: str, current: str, branch: str,
                 has_suite: bool) -> list[Result]:
    """M6: an acceptance review of exactly this candidate and contract revision, with a result for each
    applicable semantic check. Pending and failed reviews are reported differently; neither passes."""
    rec = f"docs/verification/{node_id}/consistency.md"
    launch = f"tools/harness/space-agent roadmap --review {node_id}"
    section, heading = latest_review(consistency)
    title = "Acceptance review is recorded for this candidate and contract revision"
    if section is None:
        return [Result("FAIL", "M6", title, f"Review pending: {rec} on {MAIN} has no review entry naming a "
                       "'Candidate:'." if consistency is not None else f"Review pending: {rec} is missing on {MAIN}.",
                       f"Start a fresh review session: {launch}")] + \
               [Result("REVIEW", c, REVIEW_TITLES[c] + " (not yet reviewed)") for c in REVIEWED] + \
               [Result("REVIEW" if has_suite else "N/A", "S3", REVIEW_TITLES["S3"]
                       + ("" if has_suite else " (no independent suite)"))]
    problems, pending, results = [], [], []
    cand = field_value(section, "Candidate")
    if resolve(repo, cand.split()[0]) != head:
        problems.append(f"'{heading}' reviewed {cand}, but the head of {branch} is {head}: the candidate changed "
                        "after the review, so it needs a renewed review.")
    rev = field_value(section, "Contract revision")
    if current and (not rev or resolve(repo, rev.split()[0]) != current):
        problems.append(f"'{heading}' names contract revision {rev!r}; current is {current}.")
    for c in REVIEWED:
        value = (field_value(section, c) or "").strip()
        word = value.split()[0].strip(".,:;—-").lower() if value else ""
        if word == "pass":
            results.append(Result("REVIEW", c, REVIEW_TITLES[c], f"Recorded by the review as: {value}"))
        elif word in ("finding", "fail", "findings"):
            problems.append(f"{c}: inconsistency found — {value}")
            results.append(Result("FAIL", c, REVIEW_TITLES[c], f"Review found an inconsistency: {value}"))
        elif word in ("n/a", "na"):
            problems.append(f"{c} is applicable to {node_id} but recorded as not applicable: {value}")
            results.append(Result("FAIL", c, REVIEW_TITLES[c], f"Wrongly recorded as not applicable: {value}"))
        else:
            pending.append(c)
            results.append(Result("REVIEW", c, REVIEW_TITLES[c] + " (review pending)",
                                  f"No result recorded in '{heading}'" + (f": {value}" if value else ".")))
    results.append(Result("REVIEW" if has_suite else "N/A", "S3", REVIEW_TITLES["S3"]
                          + ("" if has_suite else " (no independent suite)"),
                          "Covered by the verifier's freeze record; the requester spot-checks." if has_suite else ""))
    if pending:
        problems.append(f"Review pending for {', '.join(pending)} in '{heading}' (no 'pass' or 'finding' recorded).")
    head_result = (Result("FAIL", "M6", title, "\n".join(problems),
                          "Fix the artifact a finding names (new candidate), then renew the review: " + launch)
                   if problems else Result("PASS", "M6", f"{title} ({heading}, {head[:12]})"))
    return [head_result] + results


    return out


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(prog="check-invariants", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("target", help="'roadmap' or a node ID such as CORE-01")
    ap.add_argument("--stage", choices=("handoff", "acceptance"), help="required for a node")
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
        if not args.stage:
            raise HarnessError("Pass --stage handoff or --stage acceptance for a node.")
        print(f"{args.target} invariants, {args.stage} stage", flush=True)
        return report(check_node(repo, args.target, args.stage, args.branch))
    except HarnessError as e:
        print(f"error: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
