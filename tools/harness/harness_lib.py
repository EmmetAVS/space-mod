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
STATUSES = ("not-started", "planning", "in-progress", "blocked", "done")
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

    def artifact(self, prefix: str) -> str | None:
        """First linked artifact whose docs-relative path contains prefix."""
        for link in re.findall(r"\]\(([^)]+)\)", self.artifacts):
            if prefix in link:
                return "docs/" + link.split("#")[0]
        return None


@dataclass
class Roadmap:
    nodes: dict[str, Node]
    graph_nodes: set[str] = field(default_factory=set)
    graph_edges: set[tuple[str, str]] = field(default_factory=set)
    coarse_class: set[str] = field(default_factory=set)


def parse_roadmap(text: str) -> Roadmap:
    nodes: dict[str, Node] = {}
    for line in text.splitlines():
        cells = [c.strip() for c in line.strip().strip("|").split("|")] if line.startswith("| ") else []
        if len(cells) < 8 or not NODE_ID_RE.match(cells[0]):
            continue
        status = next((s for s in STATUSES if cells[5].startswith(s)), cells[5])
        deps = [] if cells[4] in ("—", "-", "") else [d.strip() for d in cells[4].split(",")]
        nodes[cells[0]] = Node(cells[0], cells[1], cells[2], cells[3] == "yes", deps, status, cells[7])
    rm = Roadmap(nodes)
    if "```mermaid" in text:
        mm = text.split("```mermaid", 1)[1].split("```", 1)[0]
        to_id = lambda m: m.replace("_", "-")
        rm.graph_nodes = {to_id(n) for n in re.findall(r"^\s+([A-Z]+_\d+)[\[\{\(]", mm, re.M)}
        rm.graph_edges = {(to_id(a), to_id(b)) for a, b in re.findall(r"\b([A-Z]+_\d+) --> ([A-Z]+_\d+)\b", mm)}
        for m in re.finditer(r"^\s*class ([A-Z0-9_,]+) coarse\s*$", mm, re.M):
            rm.coarse_class |= {to_id(n) for n in m.group(1).split(",")}
    return rm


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
    return re.findall(r"`([^`]+\.[A-Za-z0-9]+)`", m.group(1))
