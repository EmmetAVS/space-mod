#!/usr/bin/env python3
"""The measurements of spec R8 from a REGION-02 session directory: analyze.py <directory>.

Writes analysis.md there. Inputs: server-*.csv (one row per member per tick), events-*.csv,
session-summary.csv, client-<player>-<step label>.csv (one row per rendered frame) with its
-events.csv, and proxy.csv. Drawn positions are matched to the server's by universe time (the client's
display clock); everything else by wall clock, which is one machine's.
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

DELAYS_MS = range(-200, 501, 5)
SAME_PLACE = 16.0      # blocks: a member that moved further between two ticks was transferred, not flying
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
        # A recording stopped with Ctrl+C can end in half a line: fields missing at its end.
        if not row["cam_x"] or any(value is None for value in row.values()):
            continue
        frames.append({
            "wall": int(row["wall_us"]),
            "time": int(row["display_us"]),
            "camera": (float(row["cam_x"]), float(row["cam_y"]), float(row["cam_z"])),
            "first_person": row["first_person"] == "1",
            "own": row["own"],
            "eye": (float(row["eye_x"]), float(row["eye_y"]), float(row["eye_z"])) if row["eye_x"] else None,
            "crafts": triples(row["crafts"]),
            "seated": bool(row["own"] and row["seat"]),
            "player_tick": row.get("p_tick", ""),
        })
    return frames


def client_events(path):
    """(wall, type, details). An added or removed entity's details are what it is, as ``craft=...``; where it
    was and why it was removed follow after a ``;`` in the file, for reading by hand."""
    return [(int(row["wall_us"]), row["type"],
             row["details"].split(";")[0] if row["type"] in ("added", "removed") else row["details"])
            for row in rows(path)]


class Series:
    """A member's native position and region against universe time, microseconds."""

    def __init__(self):
        self.time = []
        self.place = []

    def add(self, time, position, region):
        if self.time and time <= self.time[-1]:
            return
        self.time.append(time)
        self.place.append((position, region))

    def at(self, time):
        """(position, region), interpolated, or None outside the record, across a gap of over half a
        second, or across a transfer."""
        i = bisect.bisect_right(self.time, time)
        if i == 0 or i == len(self.time):
            return None
        t0, t1 = self.time[i - 1], self.time[i]
        (p, before), (q, after) = self.place[i - 1], self.place[i]
        if t1 - t0 > 500_000 or before != after or norm(sub(q, p)) > SAME_PLACE:
            return None
        f = (time - t0) / (t1 - t0)
        return tuple(p[k] + f * (q[k] - p[k]) for k in range(3)), before


class Clock:
    """The server's universe time against wall time, to tell when time ran at its ordinary pace."""

    def __init__(self, samples):
        self.wall = [w for w, _ in samples]
        self.time = [t for _, t in samples]

    def steady(self, wall):
        """Neither sprinting, frozen nor stalled in the half second around ``wall``."""
        i = bisect.bisect_left(self.wall, wall - 250_000)
        j = bisect.bisect_right(self.wall, wall + 250_000) - 1
        if j <= i:
            return False
        return 0.8 <= (self.time[j] - self.time[i]) / (self.wall[j] - self.wall[i]) <= 1.2


def residual(frame, series, delay_ms):
    """The largest error of a drawn relative position between two craft that the server had in one region
    ``delay_ms`` before the frame; None with no such pair. A shift of the whole region is not in it."""
    if frame["time"] < 0:
        return None
    time = frame["time"] - delay_ms * 1000
    known = []
    for name, drawn in frame["crafts"].items():
        found = series[name].at(time) if name in series else None
        if found:
            known.append((drawn, found[0], found[1]))
    worst = None
    for i, (drawn_a, a, region_a) in enumerate(known):
        for drawn_b, b, region_b in known[i + 1:]:
            if region_a == region_b:
                value = norm(sub(sub(drawn_b, drawn_a), sub(b, a)))
                worst = value if worst is None else max(worst, value)
    return worst


def fit_delay(frames, series, steady=lambda wall: True, delays=DELAYS_MS):
    """The single delay that best explains the drawn relative positions: (delay ms, rms m, max m, frames),
    or None with fewer than ten frames to judge by."""
    chosen = [f for f in frames if steady(f["wall"])]
    curve = []
    for delay in delays:
        left = [v for v in (residual(f, series, delay) for f in chosen) if v is not None]
        if len(left) >= 10:
            curve.append((math.sqrt(sum(v * v for v in left) / len(left)), max(left), delay, len(left)))
    if not curve:
        return None
    rms, worst, delay, count = min(curve)
    return delay, rms, worst, count


def presence(events, start, end, own):
    """What a client had removed or added in [start, end), and for how long it was gone."""
    out = []
    for i, (wall, kind, what) in enumerate(events):
        if not start <= wall < end or kind not in ("added", "removed"):
            continue
        subject = what.split("=", 1)[0]
        name = "own craft" if subject == "craft" and what.split("=", 1)[1] in own else "another " + subject
        if kind == "removed":
            back = next((w for w, k, x in events[i + 1:] if k == "added" and x == what), None)
            out.append(f"{name} removed, " + (f"back after {(back - wall) / 1e6:.2f} s" if back else "not back"))
        elif not any(k == "removed" and x == what and start <= w <= wall for w, k, x in events[:i]):
            out.append(f"{name} added")
    return out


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


def seated_ticks(frames, grace_s=3):
    """(the middle count, the number of seconds under 10) of different ticks of the player itself seen in a
    second while seated, leaving out the first {grace_s} s of the sitting and the last second (cut short).
    A seated player whose craft is not ticked on its client is not ticked either and sends nothing: that is
    0 or 1 a second, against 20 (more while time is sped up). A few low seconds are a client that stalled
    (seen where a sprint starts or ends); a faulty sitting has most of them low. None if the player was
    never seated for long enough."""
    per_second = {}
    for f in frames:
        if f.get("seated") and f.get("player_tick") != "":
            per_second.setdefault(f["wall"] // 1_000_000, set()).add(f["player_tick"])
    seconds = sorted(per_second)
    if len(seconds) <= grace_s + 1:
        return None
    counts = sorted(len(per_second[second]) for second in seconds[grace_s:-1])
    return counts[len(counts) // 2], sum(c < 10 for c in counts)


def own_craft(frames, start, end):
    return {f["own"] for f in frames if start - WINDOW_US <= f["wall"] < end and f["own"]}


def disturbances(events, frames, start, end):
    """What a transfer must not cause, in [start, end): the player's own craft added or removed, a seat
    change or a disconnect. Other craft coming into or leaving view are listed apart."""
    own = own_craft(frames, start, end)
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


def whole(row):
    """False for a line cut short by a killed server, or run together with the next one."""
    return None not in row and all(value is not None for value in row.values()) and row.get("running") in ("0", "1")


def read_server(directory):
    errors, homes = [], collections.defaultdict(set)
    series, samples = collections.defaultdict(Series), {}
    for path in sorted(glob.glob(os.path.join(directory, "server-*.csv"))):
        for row in rows(path):
            if not whole(row):
                continue
            errors.append((int(row["wall_us"]), float(row["error_m"]), row["running"] == "1", row["member"]))
            samples[int(row["wall_us"])] = int(row["t_us"])
            series[row["member"]].add(int(row["t_us"]), (float(row["native_x"]), float(row["native_y"]),
                                                         float(row["native_z"])), row["region"])
            homes[(row["wall_us"], row["member"])].add(row["region"])
    errors.sort()
    return errors, sum(len(regions) > 1 for regions in homes.values()), series, Clock(sorted(samples.items()))


def analyse(directory):
    errors, shared, series, clock = read_server(directory)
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

    fitted = {(label, player): fit_delay(frames[::5], series, clock.steady)
              for label, players in clients.items() for player, (frames, _, _) in players.items()}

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
        ticking = "; ".join(f"{p[-1]} " + ("–" if seated_ticks(f) is None else "%d (%d s low)" % seated_ticks(f))
                            for p, (f, _, _) in sorted(clients.get(label, {}).items())) or "–"
        body.append([label, s["outcome"], s["expected"] or "–", s["got"] or "–", s["rating_A"] or "–",
                     s["rating_B"] or "–", s["marks"],
                     number(max((e[1] for e in inside if e[2]), default=None), "{:.6f}"), cameras, ticking])
    table(out, ["step", "outcome", "expected", "got", "rating A", "rating B", "marks", "max mapping error m",
                "camera from seat eye m", "seated ticks/s, middle (seconds under 10)"], body)

    out += ["## What each client drew", "",
            "The drawn relative position of craft in one region against the server's, shifted by the best single",
            "delay in universe time over the step; frames while time was sped up or stopped are left out.", ""]
    table(out, ["step", "client", "delay ms", "rms m", "max m", "frames judged"],
          [[label, player, fit[0], number(fit[1]), number(fit[2]), fit[3]]
           for (label, player), fit in sorted(fitted.items()) if fit])

    out += ["## Transfers", "",
            "Each client (A, B), from 0.2 s before to 2 s after. Residual: as above, the largest. Jump: the largest",
            "departure of a drawn craft, as seen from the camera, from carrying on as before (in brackets: the 2 s",
            "before). Camera: from the eye the seated player should have. Faults: the player's own craft added or",
            "removed, a seat change or a disconnect. Removed or added: every craft and player, with the time gone.",
            "Bytes: a second to both clients together, over the 2 s before, during and after.", ""]
    body = []
    for row in events:
        if row["type"] != "transfer":
            continue
        d = details(row["details"])
        wall = int(row["wall_us"])
        start, end = wall - BEFORE_US, wall + WINDOW_US
        label = step_of(wall)
        jump, camera, faults, left, seen = [], [], [], [], []
        for player, (frames, client_rows, found) in sorted(clients.get(label, {}).items()):
            after = max((m for w, _, m in found if start <= w < end), default=None)
            before = max((m for w, _, m in found if start - WINDOW_US <= w < start), default=None)
            jump.append(f"{player[-1]} {number(after)} ({number(before)})")
            inside = [f for f in frames if start <= f["wall"] < end]
            camera.append(f"{player[-1]} {number(camera_error(inside), '{:.4f}')}")
            fit = fitted.get((label, player))
            if fit:
                values = [v for v in (residual(f, series, fit[0]) for f in inside if clock.steady(f["wall"]))
                          if v is not None]
                left.append(f"{player[-1]} {number(max(values, default=None))}")
            seen += [f"{player[-1]} {what}" for what in
                     presence(client_rows, start, end, own_craft(frames, start, end))]
            faults += [f"{player[-1]} {what}" for what in disturbances(client_rows, frames, start, end)]
        second = wall // 1_000_000
        body.append([label, d.get("kind", ""), d.get("procedure", ""), d.get("cause", ""),
                     d.get("craft", "").count("+") + 1, d.get("riders", ""), d.get("floating", ""),
                     "%.0f" % float(d.get("blocks", "nan")), d.get("states_identical", ""), d.get("seats_same", ""),
                     "%.2g / %.2g" % (float(d.get("floating_dr_m", "nan")), float(d.get("floating_dv_ms", "nan"))),
                     "%.2g" % float(d.get("mapping_error_m", "nan")), "%.1f" % float(d.get("server_ms", "nan")),
                     "; ".join(left) or "–", "; ".join(jump) or "–", "; ".join(camera) or "–",
                     "; ".join(faults) or "none", "; ".join(seen) or "none",
                     " / ".join(number(rate(proxy, second + first, second + first + 1), "{}") for first in (-2, 0, 2))])
    table(out, ["step", "kind", "procedure", "cause", "craft", "riders", "floating", "blocks", "states identical",
                "seats same", "floating dr m / dv m/s", "mapping error m", "server ms", "residual m",
                "jump m (before)", "camera m", "faults", "removed or added", "bytes/s"], body)

    out += ["## Restarts", ""]
    table(out, ["step", "failed checks"],
          [[d.get("slug", ""), d.get("failed") or "none"]
           for d in (details(row["details"]) for row in events if row["type"] == "restart-check")])

    out += ["## Marks", ""]
    table(out, ["player", "step", "seconds into the step"],
          [[d.get("player", ""), d.get("step", ""), number(seconds_into(steps, row), "{:.1f}")]
           for row, d in ((row, details(row["details"])) for row in events if row["type"] == "mark")])

    out += ["## Notes typed in chat", ""]
    table(out, ["player", "step", "seconds into the step", "note"], notes(steps, events))
    return "\n".join(out)


def notes(steps, events):
    """Rows (player, step, seconds into the step, text) of what the players typed in the game's chat."""
    rows_ = []
    for row in events:
        if row["type"] != "note":
            continue
        d = details(row["details"])
        rows_.append([d.get("player", ""), d.get("step", ""), number(seconds_into(steps, row), "{:.1f}"),
                      d.get("text", "")])
    return rows_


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
