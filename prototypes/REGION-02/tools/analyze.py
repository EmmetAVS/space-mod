#!/usr/bin/env python3
"""The measurements of spec R8 from a REGION-02 session directory: analyze.py <directory>.

Writes analysis.md there. Inputs: server-*.csv (one row per member per tick), events-*.csv,
session-summary.csv, client-<player>-<step label>.csv (one row per rendered frame) with its
-events.csv, and proxy.csv. One machine, so everything is matched by wall clock.
"""

import argparse
import bisect
import collections
import csv
import glob
import math
import os
import sys

csv.field_size_limit(10 ** 7)

BEFORE_US = 200_000    # a transfer's window starts this long before the server made it
WINDOW_US = 2_000_000  # and ends this long after


def rows(path):
    with open(path, newline="") as file:
        yield from csv.DictReader(file)


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def norm(v):
    return math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])


def details(text):
    return dict(part.split("=", 1) for part in text.split(";") if "=" in part)


def triples(text):
    """"name:x:y:z|..." as {name: (x, y, z)}."""
    out = {}
    for item in filter(None, text.split("|")):
        name, x, y, z = item.split(":")
        out[name] = (float(x), float(y), float(z))
    return out


def client_frames(path):
    frames = []
    for row in rows(path):
        if not row["cam_x"]:
            continue
        frames.append({
            "wall": int(row["wall_us"]),
            "camera": (float(row["cam_x"]), float(row["cam_y"]), float(row["cam_z"])),
            "first_person": row["first_person"] == "1",
            "own": row["own"],
            "eye": (float(row["eye_x"]), float(row["eye_y"]), float(row["eye_z"])) if row["eye_x"] else None,
            "crafts": triples(row["crafts"]),
        })
    return frames


def client_events(path):
    return [(int(row["wall_us"]), row["type"], row["details"]) for row in rows(path)]


def jumps(frames):
    """(wall, craft, metres): how far each frame departs from a craft carrying on, seen from the camera,
    as in the two frames before. A shift that moves the camera and everything with it does not show;
    anything that does not move with the rest does."""
    out = []
    for i in range(2, len(frames)):
        first, second, third = frames[i - 2], frames[i - 1], frames[i]
        dt0, dt1 = second["wall"] - first["wall"], third["wall"] - second["wall"]
        if dt0 <= 0 or dt1 <= 0:
            continue
        for name, position in third["crafts"].items():
            if name not in first["crafts"] or name not in second["crafts"]:
                continue
            r0 = sub(first["crafts"][name], first["camera"])
            r1 = sub(second["crafts"][name], second["camera"])
            r2 = sub(position, third["camera"])
            expected = tuple(r1[k] + (r1[k] - r0[k]) * min(dt1 / dt0, 3.0) for k in range(3))
            out.append((third["wall"], name, norm(sub(r2, expected))))
    return out


def camera_error(frames):
    errors = [norm(sub(f["camera"], f["eye"])) for f in frames if f["eye"] is not None and f["first_person"]]
    return max(errors) if errors else None


def disturbances(events, frames, start, end):
    """What a transfer must not cause, in [start, end): the player's own or a fellow-moving craft added or
    removed, a seat change or a disconnect. Craft that merely come into or leave view are not faults."""
    own = {f["own"] for f in frames if start - WINDOW_US <= f["wall"] < end and f["own"]}
    out = []
    for wall, kind, what in events:
        if not start <= wall < end:
            continue
        if kind in ("seat", "disconnect"):
            out.append(f"{kind} {what}".strip())
        elif kind in ("added", "removed") and any(what == "craft=" + craft for craft in own):
            out.append(f"{kind} own craft")
    return out


def traffic(path):
    """{connection: {unix second: bytes to that client}}."""
    out = collections.defaultdict(collections.Counter)
    if os.path.exists(path):
        for row in rows(path):
            if row["direction"] == "to_client":
                out[row["connection"]][int(row["unix_second"])] += int(row["bytes"])
    return out


def rate(connections, first, last):
    """Bytes a second over the whole seconds first..last, summed over the clients."""
    total = sum(seconds[s] for seconds in connections.values() for s in range(first, last + 1))
    return round(total / (last - first + 1)) if connections else None


def number(value, pattern="{:.3f}"):
    return "–" if value is None else pattern.format(value)


def table(out, header, body):
    out.append("| " + " | ".join(header) + " |")
    out.append("|" + "---|" * len(header))
    out.extend("| " + " | ".join(str(c) for c in row) + " |" for row in body)
    out.append("")


def read_server(directory):
    errors, homes = [], collections.defaultdict(set)
    for path in sorted(glob.glob(os.path.join(directory, "server-*.csv"))):
        for row in rows(path):
            # A row cut short by a killed server is left out.
            if row.get("running") in (None, ""):
                continue
            errors.append((int(row["wall_us"]), float(row["error_m"]), row["running"] == "1", row["member"]))
            homes[(row["wall_us"], row["member"])].add(row["region"])
    errors.sort()
    return errors, sum(len(regions) > 1 for regions in homes.values())


def analyse(directory):
    errors, shared = read_server(directory)
    walls = [e[0] for e in errors]
    events = [row for path in sorted(glob.glob(os.path.join(directory, "events-*.csv"))) for row in rows(path)
              if row.get("details") is not None]
    events.sort(key=lambda row: int(row["wall_us"]))
    summary_path = os.path.join(directory, "session-summary.csv")
    steps = list(rows(summary_path)) if os.path.exists(summary_path) else []
    proxy = traffic(os.path.join(directory, "proxy.csv"))
    clients = collections.defaultdict(dict)  # label -> player -> (frames, events, jumps)
    for path in sorted(glob.glob(os.path.join(directory, "client-*.csv"))):
        if path.endswith("-events.csv"):
            continue
        _, player, label = os.path.basename(path)[:-4].split("-", 2)
        frames = client_frames(path)
        event_path = path[:-4] + "-events.csv"
        clients[label][player] = (frames, client_events(event_path) if os.path.exists(event_path) else [],
                                  jumps(frames))

    def step_of(wall):
        for s in steps:
            if int(s["start_wall_us"]) <= wall <= int(s["end_wall_us"]):
                return "step%02d-%s-%s" % (int(s["step"]), s["slug"], s["attempt"])
        return "–"

    out = ["# REGION-02 session analysis", ""]
    failures = [row["details"] for row in events if row["type"] == "session-failure"]
    out += ["Failures reported by the session: " + ("; ".join(failures) if failures else "none"), ""]

    out += ["## Mapping and membership, at the end of every tick", ""]
    running = [e for e in errors if e[2]]
    table(out, ["rows", "max error m", "over 1 mm", "a craft in two regions in one tick"],
          [[len(running), number(max((e[1] for e in running), default=None), "{:.6f}"),
            sum(e[1] > 0.001 for e in running), shared]])

    out += ["## Steps", "",
            "`expected` and `got` are the merges (M) and splits (S) of the decision rules alone and of the game.", ""]
    body = []
    for s in steps:
        inside = errors[bisect.bisect_left(walls, int(s["start_wall_us"])):
                        bisect.bisect_right(walls, int(s["end_wall_us"]))]
        label = "step%02d-%s-%s" % (int(s["step"]), s["slug"], s["attempt"])
        cameras = "; ".join(f"{p[-1]} {number(camera_error(f), '{:.4f}')}"
                            for p, (f, _, _) in sorted(clients.get(label, {}).items())) or "–"
        body.append([label, s["outcome"], s["expected"] or "–", s["got"] or "–", s["rating_A"] or "–",
                     s["rating_B"] or "–", s["marks"],
                     number(max((e[1] for e in inside if e[2]), default=None), "{:.6f}"), cameras])
    table(out, ["step", "outcome", "expected", "got", "rating A", "rating B", "marks", "max mapping error m",
                "camera from seat eye m"], body)

    out += ["## Transfers", "",
            "Jump: the largest departure, in the 2 s after, of a drawn craft as seen from the camera from carrying",
            "on as before (in brackets: the 2 s before). Camera: from the eye the seated player should have.",
            "Faults: the player's own craft added or removed, a seat change or a disconnect. Bytes: a second to both",
            "clients together, over the 2 s before, during and after.", ""]
    body = []
    for row in events:
        if row["type"] != "transfer":
            continue
        d = details(row["details"])
        wall = int(row["wall_us"])
        start, end = wall - BEFORE_US, wall + WINDOW_US
        label = step_of(wall)
        jump, camera, faults = [], [], []
        for player, (frames, client_rows, found) in sorted(clients.get(label, {}).items()):
            after = max((m for w, _, m in found if start <= w < end), default=None)
            before = max((m for w, _, m in found if start - WINDOW_US <= w < start), default=None)
            jump.append(f"{player[-1]} {number(after)} ({number(before)})")
            inside = [f for f in frames if start <= f["wall"] < end]
            camera.append(f"{player[-1]} {number(camera_error(inside), '{:.4f}')}")
            faults += [f"{player[-1]} {what}" for what in disturbances(client_rows, frames, start, end)]
        second = wall // 1_000_000
        body.append([label, d.get("kind", ""), d.get("procedure", ""), d.get("cause", ""),
                     d.get("craft", "").count("+") + 1, d.get("riders", ""), d.get("floating", ""),
                     "%.0f" % float(d.get("blocks", "nan")), d.get("states_identical", ""), d.get("seats_same", ""),
                     "%.2g / %.2g" % (float(d.get("floating_dr_m", "nan")), float(d.get("floating_dv_ms", "nan"))),
                     "%.2g" % float(d.get("mapping_error_m", "nan")), "%.1f" % float(d.get("server_ms", "nan")),
                     "; ".join(jump) or "–", "; ".join(camera) or "–", "; ".join(faults) or "none",
                     "%s / %s / %s" % (rate(proxy, second - 2, second - 1), rate(proxy, second, second + 1),
                                       rate(proxy, second + 2, second + 3))])
    table(out, ["step", "kind", "procedure", "cause", "craft", "riders", "floating", "blocks", "states identical",
                "seats same", "floating dr m / dv m/s", "mapping error m", "server ms", "jump m (before)",
                "camera m", "faults", "bytes/s"], body)

    out += ["## Restarts", ""]
    table(out, ["step", "failed checks"],
          [[d.get("slug", ""), d.get("failed") or "none"]
           for d in (details(row["details"]) for row in events if row["type"] == "restart-check")])

    out += ["## Marks", ""]
    table(out, ["player", "step", "seconds into the step"],
          [[d.get("player", ""), d.get("step", ""), number(seconds_into(steps, row), "{:.1f}")]
           for row, d in ((row, details(row["details"])) for row in events if row["type"] == "mark")])
    return "\n".join(out)


def seconds_into(steps, event):
    wall = int(event["wall_us"])
    for s in steps:
        if int(s["start_wall_us"]) <= wall <= int(s["end_wall_us"]):
            return (wall - int(s["start_wall_us"])) / 1e6
    return None


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory")
    args = parser.parse_args(argv)
    if not glob.glob(os.path.join(args.directory, "server-*.csv")):
        print("no server recording in " + args.directory, file=sys.stderr)
        return 1
    path = os.path.join(args.directory, "analysis.md")
    with open(path, "w") as file:
        file.write(analyse(args.directory))
    print("wrote " + path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
