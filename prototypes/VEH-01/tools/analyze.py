#!/usr/bin/env python3
"""Summarise VEH-01 frame recordings.

For each CSV under the given directory: frame times, how far the seat camera moved relative to its
own craft, and how far each other craft departed from steady motion.
"""

import argparse
import csv
import gzip
import math
import pathlib
import re
import sys

# A new motion description needs a moment to reach the client and blend in.
SETTLE_SECONDS = 0.5
# A cockpit camera further than this from the seat eye point is counted as a jump. Steady motion stays
# well under it; a craft whose pose is set abruptly (a command, a restore) leaves the rider behind for a tick.
JUMP_METRES = 0.01


def percentile(values, q):
    """Nearest-rank percentile."""
    ordered = sorted(values)
    return ordered[max(0, math.ceil(q / 100.0 * len(ordered)) - 1)]


def rms(values):
    return math.sqrt(sum(v * v for v in values) / len(values))


def residuals(times, values):
    """Differences of `values` from their least-squares straight line over `times`."""
    n = len(times)
    mean_t = sum(times) / n
    mean_v = sum(values) / n
    spread = sum((t - mean_t) ** 2 for t in times)
    slope = 0.0 if spread == 0 else sum((t - mean_t) * (v - mean_v) for t, v in zip(times, values)) / spread
    return [v - mean_v - slope * (t - mean_t) for t, v in zip(times, values)]


def angle_between(a, b):
    """Degrees turned between two quaternions (x, y, z, w)."""
    dot = abs(sum(x * y for x, y in zip(a, b)))
    norm = math.sqrt(sum(x * x for x in a) * sum(x * x for x in b))
    return math.degrees(2 * math.acos(min(1.0, dot / norm)))


def parse_crafts(field):
    crafts = {}
    for entry in filter(None, field.split("|")):
        number, x, y, z, qx, qy, qz, qw, epoch, sync, drawn, motion = entry.split(":")
        crafts[int(number)] = {
            "position": (float(x), float(y), float(z)),
            "rotation": (float(qx), float(qy), float(qz), float(qw)),
            "epoch": int(epoch), "sync": sync, "drawn": drawn == "1", "motion": motion,
        }
    return crafts


def read(path):
    frames = []
    with open(path, newline="") as file:
        for row in csv.DictReader(file):
            own = int(row["own"]) if row["own"] else None
            frame = {"time": int(row["time_ns"]) / 1e9, "view": row["view"], "own": own,
                     "crafts": parse_crafts(row["crafts"])}
            if own is not None:
                frame["camera"] = tuple(float(row[k]) for k in ("cam_x", "cam_y", "cam_z"))
                frame["eye"] = tuple(float(row[k]) for k in ("eye_x", "eye_y", "eye_z"))
            frames.append(frame)
    return frames


def frame_times(frames):
    """Mean, 99th percentile and mean of the worst 1 %, in milliseconds."""
    steps = [(b["time"] - a["time"]) * 1000 for a, b in zip(frames, frames[1:])]
    if not steps:
        return None
    worst = sorted(steps)[-max(1, len(steps) // 100):]
    return {"frames": len(frames), "seconds": frames[-1]["time"] - frames[0]["time"],
            "mean_ms": sum(steps) / len(steps), "p99_ms": percentile(steps, 99),
            "worst1_mean_ms": sum(worst) / len(worst), "max_ms": max(steps)}


def rider_shift(frames):
    """Distance of the cockpit camera from the seat eye point, per motion kind of the own craft."""
    shifts = {}
    for f in frames:
        if f["own"] is None or f["view"] != "first" or f["own"] not in f["crafts"]:
            continue
        kind = f["crafts"][f["own"]]["motion"]
        shifts.setdefault(kind, []).append(math.dist(f["camera"], f["eye"]))
    return {kind: {"frames": len(v), "max_m": max(v), "rms_m": rms(v),
                   "jumps": sum(1 for d in v if d > JUMP_METRES)} for kind, v in shifts.items()}


def segments(frames, number):
    """Runs of frames in which craft `number` kept one motion description, after it settled."""
    run, epoch, began = [], None, 0.0
    for f in frames:
        craft = f["crafts"].get(number)
        if craft is None or craft["epoch"] != epoch:
            if len(run) > 2:
                yield run
            run = []
            epoch = None if craft is None else craft["epoch"]
            began = f["time"]
        if craft is not None and f["time"] - began >= SETTLE_SECONDS:
            run.append((f["time"], craft))
    if len(run) > 2:
        yield run


def unevenness(frames, number):
    """Departure of another craft from constant velocity and constant turning rate."""
    found = {}
    for run in segments(frames, number):
        times = [t for t, _ in run]
        off = [residuals(times, [c["position"][i] for _, c in run]) for i in range(3)]
        distances = [math.sqrt(sum(off[i][k] ** 2 for i in range(3))) for k in range(len(run))]
        turned = [0.0]
        for (_, a), (_, b) in zip(run, run[1:]):
            turned.append(turned[-1] + angle_between(a["rotation"], b["rotation"]))
        angles = [abs(v) for v in residuals(times, turned)]
        kind = run[0][1]["motion"]
        entry = found.setdefault(kind, {"position": [], "angle": [], "not_drawn": 0})
        entry["position"] += distances
        entry["angle"] += angles
        entry["not_drawn"] += sum(not c["drawn"] for _, c in run)
    return {kind: {"frames": len(e["position"]), "max_m": max(e["position"]), "rms_m": rms(e["position"]),
                   "max_deg": max(e["angle"]), "rms_deg": rms(e["angle"]), "not_drawn": e["not_drawn"]}
            for kind, e in found.items()}


def report(path, out=sys.stdout):
    frames = read(path)
    print(f"== {path}", file=out)
    times = frame_times(frames)
    if times is None:
        print("  too few frames", file=out)
        return
    syncs = sorted({c["sync"] for f in frames for c in f["crafts"].values()})
    print("  frames {frames} over {seconds:.1f} s; frame time mean {mean_ms:.2f} ms, p99 {p99_ms:.2f} ms, "
          "worst-1% mean {worst1_mean_ms:.2f} ms, max {max_ms:.1f} ms".format(**times)
          + f"; sync {'+'.join(syncs) or 'none'}", file=out)
    for kind, s in rider_shift(frames).items():
        print(f"  own craft, {kind}: camera shift from seat max {s['max_m']:.4f} m, rms {s['rms_m']:.4f} m "
              f"({s['frames']} frames, {s['jumps']} over {JUMP_METRES * 100:.0f} cm)", file=out)
    owners = {f["own"] for f in frames}
    for number in sorted({n for f in frames for n in f["crafts"]} - owners):
        for kind, u in unevenness(frames, number).items():
            print(f"  craft {number}, {kind}: off steady motion max {u['max_m']:.3f} m rms {u['rms_m']:.3f} m, "
                  f"turn max {u['max_deg']:.3f} deg rms {u['rms_deg']:.3f} deg; "
                  f"outside the camera's view in {u['not_drawn']} of {u['frames']} frames", file=out)


PHASE_LINE = re.compile(r"VEH01_DEMO craft=(\d+) phase=(\S+) time_ms=(\d+)")


def demo_phases(lines):
    """(craft, phase, begin second, end second) for each demo phase in server log lines."""
    marks = [(int(m[1]), m[2], int(m[3]) / 1000) for m in map(PHASE_LINE.search, lines) if m]
    phases = []
    for i, (craft, name, began) in enumerate(marks):
        if name == "end":
            continue
        later = [t for c, _, t in marks[i + 1:] if c == craft]
        if later:
            phases.append((craft, name, began, later[0]))
    return phases


def traffic(phases, rows):
    """Mean bytes per second to each client during each phase, leaving out its first and last second."""
    found = []
    for craft, name, began, ended in phases:
        first, last = math.ceil(began) + 1, math.floor(ended) - 1
        if last <= first:
            continue
        totals = {}
        for row in rows:
            if row["direction"] == "to_client" and first <= int(row["unix_second"]) < last:
                key = (row["connection"], row["delay_ms"])
                totals[key] = totals.get(key, 0) + int(row["bytes"])
        for (connection, delay), total in sorted(totals.items()):
            found.append({"craft": craft, "phase": name, "began": began, "connection": connection,
                          "delay_ms": delay, "bytes_per_second": total / (last - first)})
    return found


def server_lines(directory):
    """VEH01_ lines of every server log, each once: the game also writes debug logs and archives that
    repeat the same lines, and a line carries its own millisecond time stamp."""
    seen, lines = set(), []
    for log in sorted(directory.rglob("server/logs/*.log*")):
        if log.name.startswith("debug"):
            continue
        opener = gzip.open if log.suffix == ".gz" else open
        with opener(log, "rt", errors="replace") as file:
            for line in file:
                if "VEH01_" in line and line not in seen:
                    seen.add(line)
                    lines.append(line)
    return lines


def report_traffic(directory, out=sys.stdout):
    lines = server_lines(directory)
    for line in lines:
        if "VEH01_METRIC perf" in line:
            print("  " + line[line.index("VEH01_METRIC"):].strip(), file=out)
    proxy = directory / "proxy.csv"
    if not proxy.exists():
        return
    with open(proxy, newline="") as file:
        rows = list(csv.DictReader(file))
    print(f"== traffic to clients, from {proxy}", file=out)
    for t in traffic(demo_phases(lines), rows):
        print("  craft {craft} {phase} at {began:.0f}, connection {connection}, delay {delay_ms} ms: "
              "{bytes_per_second:.0f} B/s".format(**t), file=out)


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("directory", type=pathlib.Path)
    args = p.parse_args(argv)
    logs = sorted(args.directory.rglob("veh01-logs/*.csv"))
    if not logs:
        print(f"no recordings under {args.directory}")
        return 1
    for path in logs:
        report(path)
    report_traffic(args.directory)
    return 0


if __name__ == "__main__":
    sys.exit(main())
