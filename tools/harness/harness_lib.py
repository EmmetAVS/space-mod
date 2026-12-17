"""Shared helpers for the space-mod agent harness.

Reads the roadmap and verification records from git revisions (never from a
working tree), so every result is tied to a commit. Standard library only.
Policy: docs/verification/README.md. Usage: tools/harness/README.md.
"""

from __future__ import annotations

import os
import re
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

ROADMAP_PATH = "docs/roadmap.md"
MAIN = "main"
STATUSES = ("not-started", "planning", "planned", "in-progress", "blocked", "done")
TIERS = ("small", "standard", "advanced", "frontier")
LEVELS = ("V0", "V1", "V2", "review")
READY_START, READY_END = "<!-- ready:start -->", "<!-- ready:end -->"
NODE_ID_RE = re.compile(r"^[A-Z]+-\d+$")
SHA_RE = re.compile(r"\b[0-9a-f]{7,40}\b")


class HarnessError(Exception):
    """A clear, actionable failure. The message is shown to the user as is."""


# --------------------------------------------------------------------------- git

def git(repo: Path, *args: str, check: bool = True) -> str:
    proc = subprocess.run(["git", "-C", str(repo), *args], capture_output=True, text=True)
    if check and proc.returncode != 0:
        raise HarnessError(f"git {' '.join(args)} failed:\n{proc.stderr.strip()}")
    return proc.stdout.strip() if proc.returncode == 0 else ""


def git_ok(repo: Path, *args: str) -> bool:
    return subprocess.run(["git", "-C", str(repo), *args], capture_output=True).returncode == 0


def main_checkout(start: Path) -> Path:
    """The repository's main working tree, from anywhere inside it or its worktrees."""
    common = subprocess.run(
        ["git", "-C", str(start), "rev-parse", "--path-format=absolute", "--git-common-dir"],
        capture_output=True, text=True)
    if common.returncode != 0:
        raise HarnessError(f"{start} is not inside a git repository.")
    root = Path(common.stdout.strip()).parent
    if not (root / ROADMAP_PATH).exists() and not git_ok(root, "cat-file", "-e", f"{MAIN}:{ROADMAP_PATH}"):
        raise HarnessError(f"{root} has no {ROADMAP_PATH} on {MAIN}; is this the space-mod repository?")
    return root


def show(repo: Path, rev: str, path: str) -> str | None:
    proc = subprocess.run(["git", "-C", str(repo), "show", f"{rev}:{path}"], capture_output=True, text=True)
    return proc.stdout if proc.returncode == 0 else None


def ls_dir(repo: Path, rev: str, path: str) -> list[str]:
    out = git(repo, "ls-tree", "--name-only", f"{rev}:{path}", check=False)
    return [line for line in out.splitlines() if line]


def resolve(repo: Path, rev: str) -> str | None:
    out = git(repo, "rev-parse", "--verify", "--quiet", f"{rev}^{{commit}}", check=False)
    return out or None


# ----------------------------------------------------------------------- roadmap

@dataclass
class Node:
    id: str
    title: str
    type: str
    coarse: bool
    deps: list[str]
    status: str
    artifacts: str
    level: str = ""   # V0 | V1 | V2 | review ("" if the column is absent)
    tiers: str = ""   # "plan / exec / verify" tiers, or "provisional"

    def artifact(self, prefix: str) -> str | None:
        """First linked artifact whose docs-relative path contains prefix."""
        for link in re.findall(r"\]\(([^)]+)\)", self.artifacts):
            if prefix in link:
                return "docs/" + link.split("#")[0]
        return None

    def tier(self, role: str) -> str | None:
        """Recommended tier for planner, implementer or verifier, if the roadmap gives one."""
        parts = [p.strip() for p in self.tiers.split("/")]
        index = {"planner": 0, "implementer": 1, "verifier": 2}.get(role)
        if len(parts) != 3 or index is None or parts[index] not in TIERS:
            return None
        return parts[index]


@dataclass
class Roadmap:
    nodes: dict[str, Node]
    graph_nodes: set[str] = field(default_factory=set)
    graph_edges: set[tuple[str, str]] = field(default_factory=set)
    coarse_class: set[str] = field(default_factory=set)
    ready_list: str | None = None  # text between the ready markers, if present


def _cells(line: str) -> list[str]:
    return [c.strip() for c in line.strip().strip("|").split("|")]


def _column(header: list[str], name: str) -> int | None:
    return next((i for i, h in enumerate(header) if h.lower().startswith(name.lower())), None)


def node_row(text: str, node_id: str) -> str:
    """The node's row of the roadmap as "Column: value" lines, or "" if it has none."""
    header: list[str] | None = None
    for line in text.splitlines():
        if not line.startswith("| "):
            continue
        cells = _cells(line)
        if cells[0] == "ID":
            header = cells
        elif header and cells[0] == node_id and len(cells) == len(header):
            return "\n".join(f"{h}: {c}" for h, c in zip(header, cells) if c)
    return ""


def parse_roadmap(text: str) -> Roadmap:
    """Parse node tables by their header names, plus the Mermaid graph and the ready list."""
    nodes: dict[str, Node] = {}
    header: list[str] | None = None
    for line in text.splitlines():
        if not line.startswith("| "):
            header = None if not line.startswith("|") else header
            continue
        cells = _cells(line)
        if cells[0] == "ID":
            header = cells
            continue
        if header is None or not NODE_ID_RE.match(cells[0]) or len(cells) != len(header):
            continue
        col = lambda name: (cells[i] if (i := _column(header, name)) is not None else "")
        status_cell = col("Status")
        status = next((s for s in sorted(STATUSES, key=len, reverse=True) if status_cell.startswith(s)), status_cell)
        deps_cell = col("Depends on")
        deps = [] if deps_cell in ("—", "-", "") else [d.strip() for d in deps_cell.split(",")]
        nodes[cells[0]] = Node(cells[0], col("Node"), col("Type"), col("Coarse") == "yes", deps, status,
                               col("Artifacts"), col("Level"), col("Tiers"))
    rm = Roadmap(nodes)
    if "```mermaid" in text:
        mm = text.split("```mermaid", 1)[1].split("```", 1)[0]
        to_id = lambda m: m.replace("_", "-")
        rm.graph_nodes = {to_id(n) for n in re.findall(r"^\s+([A-Z]+_\d+)[\[\{\(]", mm, re.M)}
        rm.graph_edges = {(to_id(a), to_id(b)) for a, b in re.findall(r"\b([A-Z]+_\d+) --> ([A-Z]+_\d+)\b", mm)}
        for m in re.finditer(r"^\s*class ([A-Z0-9_,]+) coarse\s*$", mm, re.M):
            rm.coarse_class |= {to_id(n) for n in m.group(1).split(",")}
    if READY_START in text and READY_END in text:
        rm.ready_list = text.split(READY_START, 1)[1].split(READY_END, 1)[0].strip()
    return rm


def render_ready(rm: Roadmap) -> str:
    """The "Ready and active" list, computed from the tables."""
    by_status = lambda s: [n.id for n in rm.nodes.values() if n.status == s]
    ready = [n.id for n in rm.nodes.values() if n.status == "not-started" and not n.coarse
             and n.type not in ("gate",) and not unmet_deps(rm, n)]
    gates = [n.id for n in rm.nodes.values() if n.type == "gate" and n.status != "done" and not unmet_deps(rm, n)]
    fmt = lambda ids: ", ".join(ids) if ids else "none"
    return "\n".join([
        f"- Ready to plan: {fmt(ready)}.",
        f"- Planning: {fmt(by_status('planning'))}.",
        f"- Planned (approved, awaiting execution): {fmt(by_status('planned'))}.",
        f"- In progress: {fmt(by_status('in-progress'))}.",
        f"- Blocked: {fmt(by_status('blocked'))}.",
        f"- Gates ready to check: {fmt(gates)}.",
    ])


# Mermaid class for each status. 'planned' shares the planning colour; 'not-started' is unstyled.
STATUS_CLASSES = {"done": "done", "in-progress": "inprogress", "planning": "planning", "planned": "planning",
                  "blocked": "blocked"}


def refresh_graph_classes(text: str) -> str:
    """Return the roadmap text with the graph's status class lines rebuilt from the node tables."""
    if "```mermaid" not in text:
        return text
    head, rest = text.split("```mermaid", 1)
    mm, tail = rest.split("```", 1)
    names = "|".join(sorted(set(STATUS_CLASSES.values())))
    mm = re.sub(rf"^[ \t]*class [A-Z0-9_,]+ (?:{names})[ \t]*\n", "", mm, flags=re.M)
    groups: dict[str, list[str]] = {}
    for n in parse_roadmap(text).nodes.values():
        if n.status in STATUS_CLASSES:
            groups.setdefault(STATUS_CLASSES[n.status], []).append(n.id.replace("-", "_"))
    mm += "".join(f"    class {','.join(ids)} {cls}\n" for cls, ids in groups.items())
    return head + "```mermaid" + mm + "```" + tail


def set_row(text: str, node_id: str, *, status: str | None = None, artifacts: str | None = None) -> str:
    """Return the roadmap text with one node's Status and/or Artifacts cell replaced, and the ready list and graph status colours refreshed."""
    out, header, found = [], None, False
    for line in text.splitlines():
        if line.startswith("| "):
            cells = _cells(line)
            if cells[0] == "ID":
                header = cells
            elif header and cells[0] == node_id and len(cells) == len(header):
                for name, value in (("Status", status), ("Artifacts", artifacts)):
                    if value is not None:
                        cells[_column(header, name)] = value
                line = "| " + " | ".join(cells) + " |"
                found = True
        out.append(line)
    if not found:
        raise HarnessError(f"{node_id} has no row in {ROADMAP_PATH}.")
    new = "\n".join(out) + ("\n" if text.endswith("\n") else "")
    new = refresh_graph_classes(new)
    if READY_START in new and READY_END in new:
        head, rest = new.split(READY_START, 1)
        _, tail = rest.split(READY_END, 1)
        new = head + READY_START + "\n" + render_ready(parse_roadmap(new)) + "\n" + READY_END + tail
    return new


def load_roadmap(repo: Path, rev: str = MAIN) -> Roadmap:
    text = show(repo, rev, ROADMAP_PATH)
    if text is None:
        raise HarnessError(f"Cannot read {ROADMAP_PATH} at {rev}.")
    return parse_roadmap(text)


def get_node(rm: Roadmap, node_id: str) -> Node:
    if not NODE_ID_RE.match(node_id):
        raise HarnessError(f"'{node_id}' is not a node ID (expected e.g. CORE-02).")
    if node_id not in rm.nodes:
        raise HarnessError(f"Node {node_id} is not in {ROADMAP_PATH} on {MAIN}.")
    return rm.nodes[node_id]


def unmet_deps(rm: Roadmap, node: Node) -> list[str]:
    return [f"{d} ({rm.nodes[d].status if d in rm.nodes else 'missing'})"
            for d in node.deps if d not in rm.nodes or rm.nodes[d].status != "done"]


# ----------------------------------------------------------------- node branches

def node_branches(repo: Path, node_id: str) -> list[str]:
    out = git(repo, "for-each-ref", "--format=%(refname:short)", f"refs/heads/node/{node_id}-*")
    # Exclude branches of longer IDs that share the prefix (e.g. CORE-1 vs CORE-10).
    return [b for b in out.splitlines() if b and re.match(rf"^node/{re.escape(node_id)}-[a-z]", b)]


def worktree_paths(repo: Path) -> set[Path]:
    """Resolved paths of every registered worktree, including detached ones."""
    return {Path(line[len("worktree "):]).resolve()
            for line in git(repo, "worktree", "list", "--porcelain").splitlines() if line.startswith("worktree ")}


def worktrees(repo: Path) -> dict[str, Path]:
    """branch name -> worktree path, for worktrees that have a branch checked out."""
    result, path = {}, None
    for line in git(repo, "worktree", "list", "--porcelain").splitlines():
        if line.startswith("worktree "):
            path = Path(line[len("worktree "):])
        elif line.startswith("branch refs/heads/") and path is not None:
            result[line[len("branch refs/heads/"):]] = path
    return result


# ------------------------------------------------------ verification record fields

def field_value(text: str | None, name: str) -> str | None:
    """Value of a 'Name: value' line (optionally bold or a list item)."""
    if not text:
        return None
    m = re.search(rf"^[-*\s]*\**{re.escape(name)}\**:\**\s*(.+?)\s*$", text, re.M | re.I)
    return m.group(1).strip("` ") if m else None


def contract_documents(spec_text: str) -> list[str]:
    """Repo paths listed under a '## Contract documents' heading."""
    m = re.search(r"^##+\s*Contract documents\s*$(.*?)(?=^##|\Z)", spec_text, re.M | re.S)
    if not m:
        return []
    # Only list items count; prose such as "None. Documentation such as `x.md` ..." does not.
    items = [line for line in m.group(1).splitlines() if re.match(r"\s*[-*]\s", line)]
    return [p for line in items for p in re.findall(r"`([^`]+\.[A-Za-z0-9]+)`", line)[:1]]
