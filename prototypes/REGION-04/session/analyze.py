#!/usr/bin/env python3
"""Sums up a session of session.sh: python3 analyze.py <session directory>. Writes analysis.md there."""
import collections
import csv
import pathlib
import statistics
import sys

JUMP = 0.5  # m: a frame's departure from the motion of the frames before that counts as a jump


def read_client(path):
    """Frames as (seconds, memory in MB, {thing: (x, y, z)}), and the times of marks."""
    frames, marks = [], []
    with open(path, newline="") as file:
        for row in csv.DictReader(file):
            if None in row.values() or not row["nanos"]:
                continue  # cut off by a kill
            at = int(row["nanos"]) / 1e9
            if row["event"]:
                marks.append(at)
                continue
            things = {}
            for thing in filter(None, row["things"].split("|")):
                kind, name, *place = thing.split(":")
                things[f"{kind} {name}"] = tuple(map(float, place))
            frames.append((at, row["riding"], int(row["used_mb"]), things))
    return frames, marks


def distance(p, q):
    return sum((a - b) ** 2 for a, b in zip(p, q)) ** 0.5


def jumps(frames):
    """(seconds into the recording, thing, metres off its course) for each frame that breaks a motion."""
    found = []
    history = collections.defaultdict(lambda: collections.deque(maxlen=8))
    riding = None
    for (before, was_riding, _, old), (now, is_riding, _, new) in zip(frames, frames[1:]):
        step = now - before
        if was_riding != is_riding:
            history.clear()  # what places are measured from has changed
            continue
        if not 0 < step < 0.25:
            continue
        for thing in old.keys() & new.keys():
            velocity = tuple((a - b) / step for a, b in zip(new[thing], old[thing]))
            past = history[thing]
            if len(past) == past.maxlen:
                usual = tuple(statistics.median(v[i] for v in past) for i in range(3))
                off = distance(velocity, usual) * step
                if off > JUMP:
                    found.append((now - frames[0][0], thing, off))
            past.append(velocity)
    return found


def vanished(frames):
    """Craft and players that go or come during a recording: (seconds, thing, 'gone' or 'there', metres away)."""
    found = []
    for (_, _, _, old), (now, _, _, new) in zip(frames, frames[1:]):
        for names, places, what in ((old.keys() - new.keys(), old, "gone"), (new.keys() - old.keys(), new, "there")):
            found += [(now - frames[0][0], thing, what, distance(places[thing], (0, 0, 0)))
                      for thing in sorted(names) if not thing.startswith("item")]
    return found


def rates(frames, seconds=30):
    """Mean frame rate, that of the slowest 1 % of frames, and the memory in use after collections, over the end."""
    frames = [f for f in frames if f[0] >= frames[-1][0] - seconds]
    times = sorted(b[0] - a[0] for a, b in zip(frames, frames[1:]))
    if len(times) < 100:
        return None
    memory = [f[2] for f in frames]
    low = [b for a, b, c in zip(memory, memory[1:], memory[2:]) if b < a and b <= c]
    worst = times[-(len(times) // 100):]
    return len(times) / sum(times), len(worst) / sum(worst), min(low or memory)


def main():
    session = pathlib.Path(sys.argv[1])
    out = [f"# REGION-04 session {session.name}", "", f"Candidate: {(session / 'version.txt').read_text().strip()}", ""]
    frame_rates = []
    failed = []
    for part in ("candidate", "baseline"):
        directory = session / part
        if not (directory / "session.csv").exists():
            continue
        rows = list(csv.reader(open(directory / "session.csv", newline="")))
        steps = [r for r in rows if r[0] == "step"]
        if part == "candidate":
            out += ["| Step | Outcome | Server's checks | Rated A / B | Marks | Jumps drawn (A, B) |", "| --- | --- | --- | --- | --- | --- |"]
        details = []
        for _, number, title, attempt, outcome, verdict, checks, rate_a, rate_b, marks in steps:
            counts = []
            for player in ("PlayerA", "PlayerB"):
                path = directory / f"client-{player}-step{int(number):02d}-{attempt}.csv"
                frames = read_client(path)[0] if path.exists() else []
                if len(frames) < 2:
                    counts.append("-")
                    continue
                broken = jumps(frames)
                counts.append(str(len(broken)))
                details += [f"- step {number}, {player}, {at:.1f} s: {thing} drawn {off:.2f} m off its course"
                            for at, thing, off in broken[:10]]
                details += [f"- step {number}, {player}, {at:.1f} s: {thing} {what}, {away:.0f} m away"
                            for at, thing, what, away in vanished(frames)[:10]]
                if title.startswith("Frame rate") and outcome == "done" and rates(frames):
                    frame_rates.append((title, player, part, *rates(frames)))
            if verdict != "ok" and outcome not in ("skipped", "repeated"):
                failed.append(f"{part} step {number} ({title}): {checks}")
            if part == "candidate":
                out.append(f"| {number} {title}{'' if attempt == '1' else ' #' + attempt} | {outcome} | {checks or '-'} "
                           f"| {rate_a or '-'} / {rate_b or '-'} | {marks} | {', '.join(counts)} |")
        said = [r for r in rows if r[0] in ("note", "mark")]
        if said:
            out += ["", f"## Notes and marks ({part})", ""]
            out += [f"- step {r[1]} {r[2]}, {r[4]}, {r[5]}: {r[6] if r[0] == 'note' else 'marked'}" for r in said]
        if details and part == "candidate":
            out += ["", "## What the windows drew", "", "Going out of view beyond the view distance is right; "
                    "anything nearer is not.", ""] + details
    if frame_rates:
        out += ["", "## Frame rate and memory", "", "Over the last 30 s of a step. Baseline: main before REGION-04.", "",
                "| Step | Window | Build | Frames/s | Slowest 1 % | Memory (MB) |", "| --- | --- | --- | --- | --- | --- |"]
        out += [f"| {t} | {w} | {p} | {mean:.0f} | {low:.0f} | {mb} |"
                for t, w, p, mean, low, mb in sorted(frame_rates, key=lambda r: (r[0], r[1], r[2] != "candidate"))]
    out += ["", "## Failed checks", ""] + ([f"- {f}" for f in failed] or ["None."])
    text = "\n".join(out) + "\n"
    (session / "analysis.md").write_text(text)
    print(text)
    print(f"Written to {session / 'analysis.md'}")


if __name__ == "__main__":
    main()
