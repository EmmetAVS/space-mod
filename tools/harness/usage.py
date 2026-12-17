"""Token usage of a node's sessions, read from what the backends already record (space-agent usage NODE-ID).

Claude Code: the transcripts under its projects directory, subagents in subagents/ beside them.
OpenCode: the session database in the harness's per-session state directory, subagents by parent_id.
Nothing is collected or stored by the harness itself.
"""

from __future__ import annotations

import datetime
import glob
import json
import os
import re
import sqlite3
from collections import Counter
from pathlib import Path

import backends
from harness_lib import MAIN, field_value, git, ls_dir, resolve, show

# Relative weight of each token class, roughly their ratios in API price lists.
WEIGHTS = {"input": 1, "cache write": 2, "cache read": 0.1, "output": 5}
FIELDS = ("input", "cache write", "cache read", "output", "reasoning")


def model_weights() -> dict:
    """Optional per-model multipliers, e.g. {"haiku": 0.33}: substring of a model ID -> factor. No prices are built in."""
    path = Path(os.environ.get("SPACE_AGENT_USAGE_WEIGHTS", "~/.config/space-mod/usage-weights.json")).expanduser()
    try:
        return {str(k): float(v) for k, v in json.loads(path.read_text()).items()}
    except (OSError, ValueError, AttributeError, TypeError):
        return {}


def weighted(model: str, t: Counter, multipliers: dict) -> float:
    factor = next((v for k, v in multipliers.items() if k in model), 1.0)
    units = sum(t[k] * w for k, w in WEIGHTS.items()) + t["reasoning"] * WEIGHTS["output"]
    return units * factor


class Totals:
    def __init__(self):
        self.rows: dict[tuple[str, str, str], Counter] = {}
        self.sessions = self.delegations = self.failed = 0
        self.seconds = 0.0
        self.opencode_cost = 0.0

    def add(self, backend: str, who: str, model: str, **tokens) -> None:
        self.rows.setdefault((backend, who, model), Counter()).update({k: v or 0 for k, v in tokens.items()})


def claude_usage(repo: Path, node_id: str, out: Totals) -> None:
    projects = Path(os.environ.get("CLAUDE_CONFIG_DIR") or "~/.claude").expanduser() / "projects"
    munge = lambda s: re.sub(r"[^a-zA-Z0-9]", "-", s)
    base = munge(str(repo.resolve() / ".claude" / "worktrees")) + "-"
    names = [munge(f"verify-{node_id}"), munge(f"eval-{node_id}")]
    if not projects.is_dir():
        return
    dirs = [d for d in projects.iterdir() if d.name.startswith(base) and
            (d.name[len(base):].startswith(munge(f"{node_id}-")) or d.name[len(base):] in names)]
    seen: set[str] = set()
    for d in dirs:
        for name in glob.glob(f"{glob.escape(str(d))}/**/*.jsonl", recursive=True):
            worker = "subagents" in Path(name).relative_to(d).parts
            agent_calls: set[str] = set()
            first = last = None
            with open(name, errors="ignore") as f:
                for line in f:
                    try:
                        row = json.loads(line)
                    except ValueError:
                        continue
                    if not isinstance(row, dict):
                        continue
                    if row.get("timestamp"):
                        first, last = first or row["timestamp"], row["timestamp"]
                    message = row.get("message") or {}
                    content = message.get("content")
                    for block in content if isinstance(content, list) else ():
                        if not isinstance(block, dict):
                            continue
                        if block.get("type") == "tool_use" and block.get("name") in ("Agent", "Task") and block["id"] not in agent_calls:
                            agent_calls.add(block["id"])
                            out.delegations += 1
                        if block.get("type") == "tool_result" and block.get("is_error") and block.get("tool_use_id") in agent_calls:
                            out.failed += 1
                    u = message.get("usage")
                    if row.get("type") == "assistant" and u and message.get("id") not in seen and message.get("model") != "<synthetic>":
                        seen.add(message.get("id"))
                        out.add("claude", "worker" if worker else "lead", message.get("model") or "?",
                                **{"requests": 1, "input": u.get("input_tokens"), "output": u.get("output_tokens"),
                                   "cache write": u.get("cache_creation_input_tokens"), "cache read": u.get("cache_read_input_tokens")})
            if not worker and first:
                out.sessions += 1
                parse = lambda s: datetime.datetime.fromisoformat(s.replace("Z", "+00:00"))
                out.seconds += (parse(last) - parse(first)).total_seconds()


def _model_name(value) -> str:
    try:
        data = json.loads(value)
        return f"{data.get('providerID', '?')}/{data.get('id') or data.get('modelID', '?')}"
    except (TypeError, ValueError, AttributeError):
        return str(value or "?")


def opencode_usage(repo: Path, node_id: str, out: Totals) -> None:
    keys = ["roadmap"] if node_id == "roadmap" else [
        f"{node_id}-{role}" for role in backends.OPENCODE_ROLES if role != "roadmap"]
    for key in keys:
        path = backends.session_root(repo, key) / "data" / "opencode" / "opencode.db"
        if not path.exists():
            continue
        query = ("select parent_id, model, tokens_input, tokens_output, tokens_reasoning, tokens_cache_read, "
                 "tokens_cache_write, cost, time_created, time_updated from session_v2")
        rows = []
        for mode in ("mode=ro", "mode=ro&immutable=1"):  # the second works where the WAL files cannot be opened
            try:
                db = sqlite3.connect(f"{path.as_uri()}?{mode}", uri=True)
                try:
                    rows = db.execute(query).fetchall()
                finally:
                    db.close()
                break
            except sqlite3.Error:
                continue
        for parent, model, inp, output, reasoning, read, write, cost, created, updated in rows:
            out.add("opencode", "worker" if parent else "lead", _model_name(model),
                    **{"input": inp, "output": output, "reasoning": reasoning, "cache read": read, "cache write": write})
            out.opencode_cost += cost or 0
            if parent:
                out.delegations += 1
            else:
                out.sessions += 1
                out.seconds += max(0, (updated or 0) - (created or 0)) / 1000


def outcomes(repo: Path, node_id: str) -> list[str]:
    if node_id == "roadmap":
        return []
    lines = []
    branches = git(repo, "for-each-ref", "--format=%(refname:short)", f"refs/heads/node/{node_id}-*").splitlines()
    subjects = set()
    for branch in branches:
        subjects |= set(git(repo, "log", "--format=%s", "-E", f"--grep=^{re.escape(node_id)}: candidate C[0-9]+", branch).splitlines())
    candidates = {m.group(1) for s in subjects if (m := re.match(rf"{re.escape(node_id)}: candidate (C\d+)", s))}
    lines.append(f"Candidates submitted: {len(candidates)}")
    ref = f"verify/{node_id}" if resolve(repo, f"verify/{node_id}") else MAIN
    directory = f"docs/verification/{node_id}"
    reports = sorted(n for n in ls_dir(repo, ref, directory) if re.fullmatch(r"R\d+\.md", n))
    if reports:
        lines.append("Verification: " + ", ".join(
            f"{n[:-3]} {field_value(show(repo, ref, f'{directory}/{n}') or '', 'Verdict') or '?'}" for n in reports))
    return lines


def report(repo: Path, node_id: str) -> str:
    out = Totals()
    claude_usage(repo, node_id, out)
    opencode_usage(repo, node_id, out)
    if not out.rows:
        return "\n".join(["No token usage recorded by either backend.", *outcomes(repo, node_id)])
    multipliers = model_weights()
    lines = [f"{'backend':9} {'who':7} {'model':28} {'input':>8} {'cache wr':>9} {'cache rd':>9} {'output':>8} {'reason':>7} {'weighted':>9}"]
    k = lambda n: f"{n / 1000:,.0f}k"
    total = 0.0
    for (backend, who, model), t in sorted(out.rows.items()):
        w = weighted(model, t, multipliers)
        total += w
        lines.append(f"{backend:9} {who:7} {model[:28]:28} {k(t['input']):>8} {k(t['cache write']):>9} {k(t['cache read']):>9} "
                     f"{k(t['output']):>8} {k(t['reasoning']):>7} {k(w):>9}")
    lines += [f"{'total':96}{k(total):>9}", "",
              "weighted = input x1 + cache write x2 + cache read x0.1 + (output + reasoning) x5"
              + (", times " + ", ".join(f"{m} x{v:g}" for m, v in multipliers.items()) if multipliers else
                 "; all models count the same (set multipliers in ~/.config/space-mod/usage-weights.json)") + ".",
              "It compares runs. It is not money and not your subscription quota."]
    if out.opencode_cost:
        lines.append(f"OpenCode's own API-price estimate for its sessions: ${out.opencode_cost:,.2f} (not what a subscription is charged).")
    lines += ["", f"Sessions: {out.sessions}   first-to-last activity: {out.seconds / 3600:.1f} h (includes idle time)",
              f"Delegations: {out.delegations}" + (f"   refused or failed Claude subagent calls: {out.failed}" if out.failed else ""),
              *outcomes(repo, node_id)]
    return "\n".join(lines)
