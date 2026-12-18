#!/usr/bin/env python3
"""Figures from a REGION-01 session directory: analyze.py <directory> writes analysis.md there.

Inputs: server-*.csv (one row per member per tick, actual position after the tick), events-*.csv,
session-summary.csv, client-<player>-<step label>.csv (one row per rendered frame), the matching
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

# Negative: drawn ahead of the client's own display clock.
DELAYS_MS = range(-200, 501, 5)
SLOW = 10.5          # m/s: the display target applies up to 10; a 10 m/s kick adds to the orbital drift
BEFORE_US = 200_000  # a recentring window starts this long before the server's recentring
WINDOW_US = 2_000_000


def rows(path):
    with open(path, newline="") as file:
        yield from csv.DictReader(file)


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def norm(v):
    return math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])


class Series:
    """A member's actual native position against universe time, microseconds."""

    def __init__(self):
        self.time = []
        self.position = []

    def add(self, time, position):
        if self.time and time <= self.time[-1]:
            return
        self.time.append(time)
        self.position.append(position)

    def at(self, time):
        """Interpolated, or None outside the record or across a gap of more than half a second."""
        i = bisect.bisect_right(self.time, time)
        if i == 0 or i == len(self.time):
            return None
        t0, t1 = self.time[i - 1], self.time[i]
        if t1 - t0 > 500_000:
            return None
        f = (time - t0) / (t1 - t0)
        p, q = self.position[i - 1], self.position[i]
        return (p[0] + f * (q[0] - p[0]), p[1] + f * (q[1] - p[1]), p[2] + f * (q[2] - p[2]))


class Clock:
    """The server's universe time against wall time, to tell when time ran at its ordinary pace."""

    def __init__(self, samples):
        self.wall = [w for w, _ in samples]
        self.time = [t for _, t in samples]

    def steady(self, wall):
        """Neither sprinting, frozen nor stalled in the half second around {@code wall}."""
        i = bisect.bisect_left(self.wall, wall - 250_000)
        j = bisect.bisect_right(self.wall, wall + 250_000) - 1
        if j <= i:
            return False
        return 0.8 <= (self.time[j] - self.time[i]) / (self.wall[j] - self.wall[i]) <= 1.2


def server_series(paths):
    samples = {}
    series = collections.defaultdict(Series)
    errors = []  # (wall, error_m, ticking, running)
    for path in paths:
        for row in rows(path):
            wall = int(row["wall_us"])
            samples[wall] = int(row["t_us"])
            series[row["member"]].add(int(row["t_us"]), (float(row["native_x"]), float(row["native_y"]), float(row["native_z"])))
            errors.append((wall, float(row["error_m"]), int(row["ticking"]), int(row.get("running", 1))))
    errors.sort()
    return series, errors, Clock(sorted(samples.items()))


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
        if not row["crafts"] and not row["cam_x"]:
            continue
        frames.append({
            "wall": int(row["wall_us"]),
            "time": int(row["display_us"]),
            "camera": (float(row["cam_x"]), float(row["cam_y"]), float(row["cam_z"])),
            "first_person": row["first_person"] == "1",
            "eye": (float(row["eye_x"]), float(row["eye_y"]), float(row["eye_z"])) if row["eye_x"] else None,
            "crafts": triples(row["crafts"]),
        })
    return frames


def pair_of(frames, series):
    """The two recorded members that are drawn in the most frames."""
    seen = collections.Counter(name for frame in frames for name in frame["crafts"] if name in series)
    names = [name for name, _ in seen.most_common(2)]
    return tuple(sorted(names)) if len(names) == 2 else None


def residual(frame, series, pair, delay_ms):
    """How far the drawn relative position is from the server's {@code delay_ms} before the frame.

    Relative position does not change when the region is recentred, so recentring alone is not in it.
    """
    a, b = pair
    if frame["time"] < 0 or a not in frame["crafts"] or b not in frame["crafts"]:
        return None
    p, q = series[a].at(frame["time"] - delay_ms * 1000), series[b].at(frame["time"] - delay_ms * 1000)
    if p is None or q is None:
        return None
    return norm(sub(sub(frame["crafts"][b], frame["crafts"][a]), sub(q, p)))


def fit_delay(frames, series, pair, steady=lambda wall: True, delays=DELAYS_MS):
    """The single delay that best explains the drawn relative positions, and what it leaves.

    Frames drawn while universe time did not run at its ordinary pace are left out: there a delay in
    universe time means nothing.
    """
    a, b = pair
    usable, unsteady = [], 0
    for frame in frames:
        if frame["time"] < 0 or a not in frame["crafts"] or b not in frame["crafts"]:
            continue
        if not steady(frame["wall"]):
            unsteady += 1
            continue
        time = frame["time"]
        now, earlier = series[a].at(time), series[a].at(time - 100_000)
        now_b, earlier_b = series[b].at(time), series[b].at(time - 100_000)
        if None in (now, earlier, now_b, earlier_b):
            continue
        speed = norm(sub(sub(now_b, now), sub(earlier_b, earlier))) / 0.1
        usable.append((frame, speed))
    slow = [u for u in usable if u[1] <= SLOW]
    chosen = slow if len(slow) >= 50 else usable
    if not chosen:
        return None
    curve = []
    for delay in delays:
        residuals = [r for r in (residual(f, series, pair, delay) for f, _ in chosen) if r is not None]
        if residuals:
            rms = math.sqrt(sum(r * r for r in residuals) / len(residuals))
            curve.append((rms, max(residuals), delay, len(residuals)))
    if not curve:
        return None
    best = min(curve)
    return {
        "delay_ms": best[2], "rms_m": best[0], "max_m": best[1], "frames": best[3],
        # Where the motion is too slight, every delay fits and none is measured.
        "determined": max(c[0] for c in curve) - best[0] > 0.01,
        "speed_max": max(u[1] for u in chosen), "slow_only": chosen is slow, "unsteady": unsteady,
    }


def relative_speed(series, pair, time):
    """m/s from the server's record over the 100 ms before {@code time}, or None."""
    a, b = pair
    found = [series[a].at(time), series[a].at(time - 100_000), series[b].at(time), series[b].at(time - 100_000)]
    if None in found:
        return None
    return norm(sub(sub(found[2], found[0]), sub(found[3], found[1]))) / 0.1


def at_kick_speed(frames, series, pair, kick, steady=lambda wall: True):
    """The frames drawn while the two members moved apart at about the kicked speed.

    A frame is judged by the speed 100 ms before it, which is about what it shows.
    """
    out = []
    for frame in frames:
        if frame["time"] < 0 or not all(name in frame["crafts"] for name in pair) or not steady(frame["wall"]):
            continue
        speed = relative_speed(series, pair, frame["time"] - 100_000)
        if speed is not None and abs(speed - kick) < max(0.5, 0.02 * kick):
            out.append(frame)
    return out


def best_delay(frames, series, pair):
    """(rms, max, delay ms, frames) of the delay that fits these frames best, or None."""
    curve = []
    for delay in DELAYS_MS:
        left = [v for v in (residual(f, series, pair, delay) for f in frames) if v is not None]
        if left:
            curve.append((math.sqrt(sum(v * v for v in left) / len(left)), max(left), delay, len(left)))
    return min(curve) if curve else None


def camera_error(frames):
    errors = [norm(sub(f["camera"], f["eye"])) for f in frames if f["eye"] is not None and f["first_person"]]
    return max(errors) if errors else None


def jumps(frames):
    """(wall, metres): how far each frame departs from the craft continuing as in the frame before,
    measured from the camera. A jump of the region that is not the camera's too shows here."""
    out = []
    for i in range(2, len(frames)):
        first, second, third = frames[i - 2], frames[i - 1], frames[i]
        dt0, dt1 = second["wall"] - first["wall"], third["wall"] - second["wall"]
        if dt0 <= 0 or dt1 <= 0:
            continue
        worst = 0.0
        for name, position in third["crafts"].items():
            if name not in first["crafts"] or name not in second["crafts"]:
                continue
            r0 = sub(first["crafts"][name], first["camera"])
            r1 = sub(second["crafts"][name], second["camera"])
            r2 = sub(position, third["camera"])
            expected = tuple(r1[k] + (r1[k] - r0[k]) * min(dt1 / dt0, 3.0) for k in range(3))
            worst = max(worst, norm(sub(r2, expected)))
        out.append((third["wall"], worst))
    return out


def window_max(values, start, end):
    chosen = [v for wall, v in values if start <= wall < end]
    return max(chosen) if chosen else None


def details(text):
    return dict(part.split("=", 1) for part in text.split(";") if "=" in part)


def recentring(events):
    out = []
    for row in events:
        if row["type"] == "recentre":
            d = details(row["details"])
            d["wall"] = int(row["wall_us"])
            d["blocks"] = norm(tuple(float(v) for v in d["shift"].split()))
            out.append(d)
    return out


def client_events(path):
    return [(int(row["wall_us"]), row["type"], row["details"]) for row in rows(path)]


def disturbances(events, start, end):
    """Events that recentring must not cause."""
    return [f"{kind} {what}".strip() for wall, kind, what in events
            if start <= wall < end and kind in ("added", "removed", "seat", "disconnect")]


def traffic(path):
    """{unix second: [bytes to server, bytes to clients]} over all connections."""
    seconds = collections.defaultdict(lambda: [0, 0])
    if os.path.exists(path):
        for row in rows(path):
            seconds[int(row["unix_second"])][row["direction"] == "to_client"] += int(row["bytes"])
    return seconds


def traffic(path):
    """{connection: {unix second: bytes to that client}}."""
    out = collections.defaultdict(collections.Counter)
    if os.path.exists(path):
        for row in rows(path):
            if row["direction"] == "to_client":
                out[row["connection"]][int(row["unix_second"])] += int(row["bytes"])
    return out


def rate(connections, first, last):
    """Mean bytes a second to each client over the whole seconds first..last, as "a+b"."""
    return "+".join(str(round(sum(seconds[s] for s in range(first, last + 1)) / (last - first + 1)))
                    for _, seconds in sorted(connections.items())) or "–"


def number(value, pattern="{:.3f}"):
    return "–" if value is None else pattern.format(value)


def table(out, header, body):
    out.append("| " + " | ".join(header) + " |")
    out.append("|" + "---|" * len(header))
    out.extend("| " + " | ".join(str(c) for c in row) + " |" for row in body)
    out.append("")


def analyse(directory):
    series, errors, clock = server_series(sorted(glob.glob(os.path.join(directory, "server-*.csv"))))
    events = [row for path in sorted(glob.glob(os.path.join(directory, "events-*.csv"))) for row in rows(path)]
    summary_path = os.path.join(directory, "session-summary.csv")
    steps = list(rows(summary_path)) if os.path.exists(summary_path) else []
    proxy = traffic(os.path.join(directory, "proxy.csv"))
    clients = collections.defaultdict(dict)  # label -> player -> (frames, events)
    for path in sorted(glob.glob(os.path.join(directory, "client-*.csv"))):
        if path.endswith("-events.csv"):
            continue
        _, player, label = os.path.basename(path)[:-4].split("-", 2)
        event_path = path[:-4] + "-events.csv"
        clients[label][player] = (client_frames(path),
                                  client_events(event_path) if os.path.exists(event_path) else [])

    out = ["# REGION-01 session analysis", ""]
    failures = [row["details"] for row in events if row["type"] == "session-failure"]
    out += ["Failures reported by the session: " + ("; ".join(failures) if failures else "none"), ""]

    out += ["## Mapping: actual position against mapped position, at the end of every tick", ""]
    running = [e for e in errors if e[3] == 1]
    frozen = [e for e in errors if e[3] != 1]
    table(out, ["rows", "max error m", "over 1 mm", "rows with the craft not ticking", "max error m while frozen"],
          [[len(running), number(max((e[1] for e in running), default=None), "{:.6f}"),
            sum(e[1] > 0.001 for e in running), sum(e[2] != 1 for e in running),
            number(max((e[1] for e in frozen), default=None), "{:.6f}")]])

    out += ["## Steps", ""]
    body, shown = [], []
    fitted = {}  # (label, player) -> (pair, delay)
    walls = [e[0] for e in errors]
    for step in steps:
        label = "step%02d-%s-%s" % (int(step["step"]), step["slug"], step["attempt"])
        start, end = int(step["start_wall_us"]), int(step["end_wall_us"])
        mapping = None
        if start:
            inside = errors[bisect.bisect_left(walls, start):bisect.bisect_right(walls, end)]
            mapping = max((e[1] for e in inside if e[3] == 1), default=None)
        body.append([label, step["outcome"], step["rating_A"] or "–", step["rating_B"] or "–", step["marks"],
                     number(mapping, "{:.6f}")])
        for player, (frames, _) in sorted(clients.get(label, {}).items()):
            if len(frames) < 3:
                continue
            seconds = (frames[-1]["wall"] - frames[0]["wall"]) / 1e6
            pair = pair_of(frames, series)
            fit = fit_delay(frames[::2], series, pair, clock.steady) if pair else None
            if fit:
                fitted[(label, player)] = (pair, fit["delay_ms"])
            shown.append([label, player, round(len(frames) / seconds) if seconds else "–",
                          "–" if fit is None else fit["delay_ms"] if fit["determined"] else "any",
                          number(fit and fit["rms_m"]), number(fit and fit["max_m"]),
                          number(fit and fit["speed_max"], "{:.1f}"),
                          "" if fit is None else ("" if fit["slow_only"] else "faster than 10 m/s; ")
                          + (f"{fit['unsteady']} frames with time sped up or stopped" if fit["unsteady"] else ""),
                          number(camera_error(frames), "{:.4f}")])
    table(out, ["step", "outcome", "rating A", "rating B", "marks", "max mapping error m"], body)

    out += ["## What each client drew", "",
            "Delay and residual: the drawn relative position of the two craft against the server's, shifted by the",
            "best single delay in universe time (the client's display clock). `any`: the motion was too slight to",
            "measure a delay. Camera: distance from the eye the seated player should have.", ""]
    table(out, ["step", "client", "frames/s", "delay ms", "rms m", "max m", "relative speed m/s", "note",
                "camera m"], shown)

    out += ["## Recentring", "",
            "Each client (A, B), within 2 s after the recentring. Residual and camera: as above, with the step's",
            "fitted delay. Jump: the largest departure of a drawn craft, seen from the camera, from carrying on as",
            f"before (in brackets: the {WINDOW_US / 1e6:g} s before the recentring). Bytes: per second to each client",
            "(a+b), over the two seconds before, the two during and the two after.", ""]
    body = []
    computed = {(label, player): jumps(frames)
                for label, players in clients.items() for player, (frames, _) in players.items()}
    for r in recentring(events):
        wall = r["wall"]
        start, end = wall - BEFORE_US, wall + WINDOW_US
        label = next(("step%02d-%s-%s" % (int(s["step"]), s["slug"], s["attempt"]) for s in steps
                      if int(s["start_wall_us"]) <= wall <= int(s["end_wall_us"])), "–")
        cells, residuals, cameras, caused = [], [], [], []
        for player, (frames, client_rows) in sorted(clients.get(label, {}).items()):
            values = computed[(label, player)]
            cells.append(player[-1] + " " + number(window_max(values, start, end)) + " ("
                         + number(window_max(values, start - WINDOW_US, start)) + ")")
            inside = [f for f in frames if start <= f["wall"] < end]
            if (label, player) in fitted:
                pair, delay = fitted[(label, player)]
                left = [v for v in (residual(f, series, pair, delay) for f in inside if clock.steady(f["wall"]))
                        if v is not None]
                residuals.append(player[-1] + " " + number(max(left, default=None)))
            cameras.append(player[-1] + " " + number(camera_error(inside), "{:.4f}"))
            caused += [player[-1] + " " + what for what in disturbances(client_rows, start, end)]
        second = wall // 1_000_000
        body.append([label, r.get("cause", ""), r.get("coordinated", ""), "%.0f" % r["blocks"], r.get("floating", ""),
                     r.get("states_identical", ""), "%.2e" % float(r.get("pairwise_change_m", "nan")),
                     r.get("seats_same", ""), "; ".join(residuals) or "–", "; ".join(cameras) or "–",
                     "; ".join(cells) or "–", "; ".join(caused) or "none",
                     "%s / %s / %s" % (rate(proxy, second - 2, second - 1), rate(proxy, second, second + 1),
                                       rate(proxy, second + 2, second + 3))])
    table(out, ["step", "cause", "coordinated", "blocks", "floating", "states identical", "pairwise change m",
                "seats same", "residual m", "camera m", "jump m (before)", "adds, removals, seats", "bytes/s"], body)

    out += ["## Kicks", ""]
    body = []
    for row in events:
        if row["type"] == "kick":
            wall = int(row["wall_us"])
            second = wall // 1_000_000
            speed = norm(tuple(float(v) for v in details(row["details"])["velocity"].split()))
            label = next(("step%02d-%s-%s" % (int(s["step"]), s["slug"], s["attempt"]) for s in steps
                          if int(s["start_wall_us"]) <= wall <= int(s["end_wall_us"])), "–")
            bytes_cell = "%s / %s" % (rate(proxy, second - 3, second - 1), rate(proxy, second, second + 5))
            shown = False
            for player, (frames, _) in sorted(clients.get(label, {}).items()):
                pair = pair_of(frames, series)
                moving = at_kick_speed(frames, series, pair, speed, clock.steady) if pair else []
                best = best_delay(moving, series, pair) if len(moving) >= 10 else None
                if best is None:
                    continue
                shown = True
                seconds = (moving[-1]["wall"] - moving[0]["wall"]) / 1e6
                farthest = max(norm(sub(f["crafts"][pair[1]], f["crafts"][pair[0]])) for f in moving)
                body.append([label, "%.1f" % speed, bytes_cell, player, best[2], number(best[0]), number(best[1]),
                             "%.1f" % seconds, "%.0f" % farthest])
            if not shown:
                body.append([label, "%.1f" % speed, bytes_cell, "–", "–", "–", "–", "–", "–"])
    table(out, ["step", "m/s", "bytes/s before / after", "client", "delay ms", "rms m", "max m",
                "seconds at that speed", "farthest m"], body)

    out += ["## Marks", ""]
    table(out, ["player", "step", "seconds into the step"],
          [[d.get("player", ""), d.get("step", ""), "%.1f" % float(d.get("elapsed", "nan"))]
           for d in (details(row["details"]) for row in events if row["type"] == "mark")])
    return "\n".join(out)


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
