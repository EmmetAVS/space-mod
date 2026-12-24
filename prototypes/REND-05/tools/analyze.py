#!/usr/bin/env python3
"""Analyses a REND-05 session (spec R7): writes analysis.md into the session's directory.

Truth is computed here, from the states the server recorded, with this file's own orbit propagation:
none of the client's code is used.
"""

import bisect
import collections
import csv
import math
import os
import sys

EARTH_MU = 3.98600435507e14
TICK = 50_000
RANGE = 100_000.0
# 1080 pixels high, 70 degrees of vertical field of view.
PPR = 540 / math.tan(math.radians(35))


# Vectors.

def add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def scale(a, s):
    return (a[0] * s, a[1] * s, a[2] * s)


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def norm(a):
    return math.sqrt(dot(a, a))


def native(a):
    """The game's axes: M (X, Y, Z) = (X, Z, -Y)."""
    return (a[0], a[2], -a[1])


# Motion.

def _stumpff(z):
    if z > 1e-6:
        s = math.sqrt(z)
        return (1 - math.cos(s)) / z, (s - math.sin(s)) / (s * z)
    if z < -1e-6:
        s = math.sqrt(-z)
        return (1 - math.cosh(s)) / z, (math.sinh(s) - s) / (s * -z)
    return 0.5 - z / 24, 1 / 6 - z / 120


def kepler(r0, v0, dt, mu=EARTH_MU):
    """Position and velocity after dt seconds of free motion (universal variables)."""
    if dt == 0:
        return r0, v0
    r = norm(r0)
    vr = dot(r0, v0) / r
    alpha = 2 / r - dot(v0, v0) / mu
    root = math.sqrt(mu)
    x = root * abs(alpha) * dt if abs(alpha) > 1e-12 else root * dt / r
    for _ in range(50):
        c, s = _stumpff(alpha * x * x)
        f = r * vr / root * x * x * c + (1 - alpha * r) * x ** 3 * s + r * x - root * dt
        df = r * vr / root * x * (1 - alpha * x * x * s) + (1 - alpha * r) * x * x * c + r
        step = f / df
        x -= step
        if abs(step) < 1e-9:
            break
    c, s = _stumpff(alpha * x * x)
    f = 1 - x * x / r * c
    g = dt - x ** 3 * s / root
    position = add(scale(r0, f), scale(v0, g))
    far = norm(position)
    fdot = root / (far * r) * x * (alpha * x * x * s - 1)
    gdot = 1 - x * x / far * c
    return position, add(scale(r0, fdot), scale(v0, gdot))


def hermite(t0, r0, v0, t1, r1, v1, t):
    """The cubic through two positions and velocities: what a craft under thrust does in one tick."""
    h = (t1 - t0) / 1e6
    u = (t - t0) / (t1 - t0)
    u2, u3 = u * u, u * u * u
    out = []
    for i in range(3):
        out.append((2 * u3 - 3 * u2 + 1) * r0[i] + (u3 - 2 * u2 + u) * h * v0[i]
                   + (-2 * u3 + 3 * u2) * r1[i] + (u3 - u2) * h * v1[i])
    return tuple(out)


class Orbit:
    """One craft's recorded states: each holds from the tick it was recorded in."""

    def __init__(self):
        self.rows = []  # (t, thrusting, state_t, r, v)
        self.times = []
        self.end = math.inf

    def add(self, t, thrusting, state_t, r, v):
        self.rows.append((t, thrusting, state_t, r, v))
        self.times.append(t)

    @staticmethod
    def _coast(row, t):
        return kepler(row[3], row[4], (t - row[2]) / 1e6)[0]

    def position(self, t):
        """Position at universe time t, or None if the craft did not exist then."""
        if not self.rows or t < self.times[0] or t > self.end:
            return None
        # A change made in the tick at time s holds for times after s.
        i = max(0, bisect.bisect_left(self.times, t) - 1)
        row = self.rows[i]
        after = self.rows[i + 1] if i + 1 < len(self.rows) else None
        if after is not None and (row[1] or after[1]):
            start = max(row[0], after[0] - TICK)
            if (after[0] - row[0] <= TICK or after[1]) and t > start:
                r0, v0 = kepler(row[3], row[4], (start - row[2]) / 1e6)
                r1, v1 = kepler(after[3], after[4], (after[0] - after[2]) / 1e6)
                return hermite(start, r0, v0, after[0], r1, v1, t)
        return self._coast(row, t)


# Reading.

def rows(directory, name):
    path = os.path.join(directory, name)
    if not os.path.exists(path):
        return []
    with open(path, newline="") as f:
        return list(csv.DictReader(f))


def vector(row, a, b, c):
    return (float(row[a]), float(row[b]), float(row[c]))


class Session:
    def __init__(self, directory):
        self.directory = directory
        self.orbits = collections.defaultdict(Orbit)
        for row in rows(directory, "server-orbits.csv"):
            self.orbits[row["craft"]].add(int(row["t_us"]), row["thrusting"] == "1", int(row["state_t_us"]),
                                          vector(row, "rx", "ry", "rz"), vector(row, "vx", "vy", "vz"))
        for row in rows(directory, "server-life.csv"):
            if row["craft"] in self.orbits:
                orbit = self.orbits[row["craft"]]
                orbit.end = min(orbit.end, int(row["t_us"]))
        self.steps = rows(directory, "server-steps.csv")
        self.events = rows(directory, "server-events.csv")
        # The server's record of where each player was, for the floating viewer.
        self.viewers = [row for row in rows(directory, "server-viewers.csv")]
        self.viewer_times = [int(row["t_us"]) for row in self.viewers]
        work = rows(directory, "server-work.csv")
        self.work = work
        self.work_wall = [int(row["wall_us"]) for row in work]
        self.frames = rows(directory, "client-frames.csv")
        self.draws = collections.defaultdict(list)
        for row in rows(directory, "client-draws.csv"):
            self.draws[(row["wall_us"], row["frame"])].append(row)
        self.pictures = rows(directory, "client-picture.csv")
        self.proxy = rows(directory, "proxy.csv")

    def server_clock(self, wall):
        """The server's clock value at a wall time: the one its last finished tick moved it to."""
        i = bisect.bisect_right(self.work_wall, wall) - 1
        return None if i < 0 else int(self.work[i]["t_us"]) + TICK

    def floating_truth(self, player, t, craft_position):
        """Where a craft truly is in the floating viewer's coordinates.

        The server's record nearest in time whose place for the player is the client's: the two differ
        by a jump while one side has moved and the other has not.
        """
        lo = bisect.bisect_left(self.viewer_times, t - 500_000)
        hi = bisect.bisect_right(self.viewer_times, t + 500_000)
        best = None
        for row in self.viewers[lo:hi]:
            if not row["rx"]:
                continue
            there = vector(row, "x", "y", "z")
            key = (round(norm(sub(there, player)), 1), abs(int(row["t_us"]) - t))
            if best is None or key < best[0]:
                best = (key, row, there)
        if best is None:
            return None
        row, there = best[1], best[2]
        own = kepler(vector(row, "rx", "ry", "rz"), vector(row, "vx", "vy", "vz"),
                     (t - int(row["state_t_us"])) / 1e6)[0]
        return add(there, native(sub(craft_position, own)))


class Frame:
    """One client frame with its draws, and the truth for each craft of the step."""

    def __init__(self, session, row, craft_ids):
        self.row = row
        self.wall = int(row["wall_us"])
        self.t = int(row["display_us"])
        self.entities = set(row["entities"].split())
        self.draws = collections.defaultdict(list)
        for draw in session.draws.get((row["wall_us"], row["frame"]), []):
            if draw["hidden"] == "0":
                self.draws[draw["craft"]].append(draw)
        self.own = row["own"]
        player = vector(row, "player_x", "player_y", "player_z")
        own_position = session.orbits[self.own].position(self.t) if self.own in session.orbits else None
        own_drawn = self.draws.get(self.own)
        self.expected = {}  # craft -> true native position, or None where it cannot be told
        self.distance = {}
        for craft in craft_ids:
            position = session.orbits[craft].position(self.t) if craft in session.orbits else None
            if position is None:
                continue
            truth = None
            if self.own:
                if own_position is not None and own_drawn:
                    centre = vector(own_drawn[0], "x", "y", "z")
                    truth = add(centre, native(sub(position, own_position)))
                    away = norm(sub(position, own_position))
                else:
                    away = 0.0
            else:
                truth = session.floating_truth(player, self.t, position)
                away = norm(sub(truth, player)) if truth is not None else 0.0
            if away > RANGE:
                continue
            self.expected[craft] = truth
            self.distance[craft] = away

    def error(self, craft):
        """Drawn minus true position, or None."""
        drawn = self.draws.get(craft)
        truth = self.expected.get(craft)
        if not drawn or truth is None:
            return None
        return sub(vector(drawn[0], "x", "y", "z"), truth)


def windows(session):
    """Each step that was finished: (row, the display time its viewer was placed)."""
    out = []
    for step in session.steps:
        placed = [int(e["t_us"]) for e in session.events
                  if e["event"] == "placed" and e["step"] == step["step"]
                  and int(step["start_t_us"]) <= int(e["t_us"]) <= int(step["t_us"])]
        if step["outcome"] == "done" and placed:
            out.append((step, placed[-1]))
    return out


def percentile(values, q):
    if not values:
        return None
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(q * len(ordered)))]


def analyse_step(session, step, placed):
    craft_ids = step["craft"].split()
    start_wall, end_wall = int(step["start_wall_us"]), int(step["wall_us"])
    frames = [Frame(session, row, craft_ids) for row in session.frames
              if start_wall <= int(row["wall_us"]) <= end_wall
              and placed <= int(row["display_us"]) < int(step["t_us"])]
    out = {
        "step": step, "frames": len(frames), "zero": 0, "two": 0, "run_zero": 0, "run_two": 0, "extra": 0,
        "craft_frames": 0, "errors": [], "over": 0, "unmeasured": 0, "handovers": [], "eye": 0.0,
        "lag": [], "draw_ns": [], "interval": [], "policy_mismatch": 0, "sources": collections.Counter(),
    }
    runs = collections.defaultdict(lambda: [0, 0])
    previous = None
    for n, frame in enumerate(frames):
        if frame.row["policy"].lower() != step["policy"]:
            out["policy_mismatch"] += 1
        for craft, truth in frame.expected.items():
            count = len(frame.draws.get(craft, []))
            out["craft_frames"] += 1
            run = runs[craft]
            out["zero"] += count == 0
            out["two"] += count > 1
            run[0] = run[0] + 1 if count == 0 else 0
            run[1] = run[1] + 1 if count > 1 else 0
            out["run_zero"] = max(out["run_zero"], run[0])
            out["run_two"] = max(out["run_two"], run[1])
            if craft == frame.own:
                continue
            error = frame.error(craft)
            if error is None:
                out["unmeasured"] += count > 0
                continue
            size = norm(error)
            away = frame.distance[craft]
            allowed = max(0.1, 0.25 * away / PPR)
            source = frame.draws[craft][0]["source"]
            out["sources"][source] += 1
            out["errors"].append((size, size / max(away, 1.0) * PPR, source))
            out["over"] += size > allowed
        out["extra"] += sum(len(d) for c, d in frame.draws.items() if c not in frame.expected)
        if frame.row["eye_error"]:
            out["eye"] = max(out["eye"], float(frame.row["eye_error"]))
        clock = session.server_clock(frame.wall)
        if clock is not None:
            out["lag"].append((clock - frame.t) / 1000)
        out["draw_ns"].append(int(frame.row["draw_ns"]))
        if previous is not None:
            out["interval"].append((frame.wall - previous.wall) / 1000)
            for craft in (frame.entities ^ previous.entities) & set(frame.expected):
                before = previous.error(craft)
                after = frame.error(craft)
                handover = {"craft": craft, "gained": craft in frame.entities, "distance": frame.distance[craft],
                            "t": frame.t, "wall": frame.wall, "step": None, "within": None}
                if before is not None and after is not None:
                    handover["step"] = norm(sub(after, before))
                    within = handover["step"]
                    for later in frames[n:]:
                        if later.wall - frame.wall > 500_000:
                            break
                        e = later.error(craft)
                        if e is not None:
                            within = max(within, norm(sub(e, before)))
                    handover["within"] = within
                out["handovers"].append(handover)
        previous = frame
    return out


def project(clip, camera, point, width, height):
    """A native position to screen pixels, or None behind the eye. The matrix is column by column."""
    p = (*sub(point, camera), 1.0)
    x, y, _, w = (sum(clip[c * 4 + r] * p[c] for c in range(4)) for r in range(4))
    if w <= 0:
        return None
    return ((x / w + 1) / 2 * width, (1 - y / w) / 2 * height)


def analyse_pictures(session, results):
    frames = {(row["wall_us"], row["frame"]): row for row in session.frames}
    out = []
    for result in results:
        step = result["step"]
        if step["picture"] != "1":
            continue
        start_wall, end_wall = int(step["start_wall_us"]), int(step["wall_us"])
        craft_ids = step["craft"].split()
        entry = {"step": step, "checked": 0, "none": 0, "several": 0, "unexpected": 0, "offsets": [],
                 "near_handover": collections.Counter()}
        for row in session.pictures:
            frame_row = frames.get((row["wall_us"], row["frame"]))
            if frame_row is None or not start_wall <= int(row["wall_us"]) <= end_wall:
                continue
            # Before the viewer is seated, their own hull is not known as theirs and is marked too.
            if step["floating"] != "1" and not frame_row["own"]:
                continue
            frame = Frame(session, frame_row, craft_ids)
            craft = row["craft"]
            truth = frame.expected.get(craft)
            if truth is None or not row["pred_left"] or not frame.draws.get(craft):
                continue
            width, height = int(row["width"]), int(row["height"])
            left, top, right, bottom = (float(row[k]) for k in ("pred_left", "pred_top", "pred_right",
                                                                "pred_bottom"))
            # A craft drawn as a point has bounds smaller than a pixel: its centre says whether it shows.
            on = (min(right, width) - max(left, 0) >= 1 and min(bottom, height) - max(top, 0) >= 1
                  or 0 <= (left + right) / 2 <= width and 0 <= (top + bottom) / 2 <= height)
            whole = left >= 0 and top >= 0 and right <= width and bottom <= height
            # Each is the centre (decimals), the pixel count and the bounds.
            patches = [list(map(float, p.split())) for p in row["patches"].split(";") if p]
            entry["checked"] += 1
            if not on:
                entry["unexpected"] += len(patches) > 0
                continue
            entry["none"] += len(patches) == 0
            entry["several"] += len(patches) > 1
            for handover in result["handovers"]:
                if handover["craft"] == craft and abs(handover["wall"] - int(row["wall_us"])) <= 500_000:
                    entry["near_handover"]["gained" if handover["gained"] else "lost"] += 1
            if len(patches) != 1 or not whole:
                continue
            clip = [float(v) for v in row["clip"].split()]
            camera = vector(frame_row, "cam_x", "cam_y", "cam_z")
            drawn = project(clip, camera, vector(frame.draws[craft][0], "x", "y", "z"), width, height)
            true = project(clip, camera, truth, width, height)
            if drawn is None or true is None:
                continue
            _, _, _, pl, pt, pr, pb = patches[0]
            seen = ((pl + pr + 1) / 2, (pt + pb + 1) / 2)
            should = ((left + right) / 2 + true[0] - drawn[0], (top + bottom) / 2 + true[1] - drawn[1])
            entry["offsets"].append(math.hypot(seen[0] - should[0], seen[1] - should[1]))
        out.append(entry)
    return out


def destroyed(session, results):
    """For each craft destroyed while drawn: the frames that show it afterwards."""
    out = []
    for result in results:
        step = result["step"]
        start_wall, end_wall = int(step["start_wall_us"]), int(step["wall_us"])
        for craft in step["craft"].split():
            end = session.orbits[craft].end if craft in session.orbits else math.inf
            if not end < int(step["t_us"]) - 500_000:
                continue
            seen_before = returned = 0
            for row in session.frames:
                if not start_wall <= int(row["wall_us"]) <= end_wall:
                    continue
                drawn = any(d["craft"] == craft and d["hidden"] == "0"
                            for d in session.draws.get((row["wall_us"], row["frame"]), []))
                if int(row["display_us"]) <= end:
                    seen_before += drawn
                else:
                    returned += drawn
            out.append({"step": step["step"], "craft": craft, "before": seen_before, "after": returned})
    return out


def traffic(session, step, placed):
    """Messages of craft states to the viewer in a step, after its first second."""
    start, end = placed + 1_000_000, int(step["t_us"])
    lo = bisect.bisect_left(session.viewer_times, start)
    hi = bisect.bisect_left(session.viewer_times, end)
    part = session.viewers[lo:hi]
    seconds = max((end - start) / 1e6, 1e-9)
    thrusting = sum(1 for craft in step["craft"].split() if craft in session.orbits
                    for row in session.orbits[craft].rows if row[1] and start <= row[0] < end) * TICK / 1e6
    return {"bytes": sum(int(r["bytes"]) for r in part), "records": sum(int(r["records"]) for r in part),
            "seconds": seconds, "others": len(step["craft"].split()) - 1, "thrust_seconds": thrusting,
            "work_ns": [int(r["work_ns"]) for r in part]}


def proxy_rate(session, step):
    start, end = int(step["start_wall_us"]) / 1e6, int(step["wall_us"]) / 1e6
    total = sum(int(r["bytes"]) for r in session.proxy
                if r["direction"] == "to_client" and start <= int(r["unix_second"]) <= end)
    return total / max(end - start, 1e-9) if session.proxy else None


def fmt(value, digits=2):
    return "–" if value is None else f"{value:.{digits}f}"


def analyse(directory):
    session = Session(directory)
    results, flows = [], {}
    for step, placed in windows(session):
        results.append(analyse_step(session, step, placed))
        flows[step["step"], step["attempt"]] = traffic(session, step, placed)
    return session, results, flows, analyse_pictures(session, results), destroyed(session, results)


def report(directory):
    session, results, flows, pictures, gone = analyse(directory)
    lines = ["# REND-05 session analysis", "", f"Session: `{os.path.basename(os.path.abspath(directory))}`", ""]
    machine = os.path.join(directory, "machine.txt")
    if os.path.exists(machine):
        with open(machine) as f:
            lines += ["```", f.read().rstrip(), "```", ""]
    if session.frames:
        first = session.frames[-1]
        lines += [f"Window {first['width']}×{first['height']}, {float(first['pixels_per_radian']):.0f} pixels "
                  "per radian at the centre (the targets are for 771).", ""]
    else:
        lines += ["**No client recordings**: a headless run, or the client recorded nothing. Only the "
                  "server's figures below mean anything.", ""]

    done = {r["step"]["step"] for r in results}
    lines += ["## Steps", "",
              "| Step | Name | Policy | Outcome | Rating | Marks | Nearest, m | Merges and splits |",
              "| --- | --- | --- | --- | --- | --- | --- | --- |"]
    for s in session.steps:
        lines.append(f"| {s['step']} | {s['slug']} | {s['policy']} | {s['outcome']} | {s['rating'] or '–'} | "
                     f"{s['marks']} | {s['closest_m'] or '–'} | {s['got'] or '–'} "
                     f"{'' if s['check'] != 'MISMATCH' else '(expected ' + (s['expected'] or 'none') + ')'} |")
    lines += ["", f"Steps with a finished run: {len(done)}: {', '.join(sorted(done, key=int)) or 'none'}. Any "
              "other step of the session is **not tested**.", ""]

    lines += ["## Copies and position (R7)", "",
              "Copies: craft-frames with 0 or 2 drawings of an expected craft, and the longest run of each. "
              "Error: drawn against true relative position, of the craft other than the viewer's own.", "",
              "| Step | Name | Policy | Craft-frames | 0 (run) | 2+ (run) | Unexpected | Error median / p99 / max, m "
              "| max, px | Over target | Not measured |",
              "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
    for r in results:
        s = r["step"]
        sizes = [e[0] for e in r["errors"]]
        lines.append(f"| {s['step']} | {s['slug']} | {s['policy']} | {r['craft_frames']} | {r['zero']} "
                     f"({r['run_zero']}) | {r['two']} ({r['run_two']}) | {r['extra']} | "
                     f"{fmt(percentile(sizes, 0.5), 3)} / {fmt(percentile(sizes, 0.99), 3)} / "
                     f"{fmt(max(sizes, default=None), 3)} | {fmt(max((e[1] for e in r['errors']), default=None))} "
                     f"| {r['over']} | {r['unmeasured']} |")
    mismatched = sum(r["policy_mismatch"] for r in results)
    if mismatched:
        lines += ["", f"**{mismatched} frames were drawn under the other policy than their step's.**"]

    lines += ["", "## Hand-overs", "",
              "Step: the change in (drawn − true) from the last frame before to the first after; within: the "
              "largest such change in the next 0.5 s. Target ≤ 0.1 m.", "",
              "| Step | Name | Policy | Craft | Entity | Distance, m | Step, m | Within 0.5 s, m |",
              "| --- | --- | --- | --- | --- | --- | --- | --- |"]
    for r in results:
        s = r["step"]
        for h in r["handovers"]:
            lines.append(f"| {s['step']} | {s['slug']} | {s['policy']} | {h['craft'][:8]} | "
                         f"{'gained' if h['gained'] else 'lost'} | {h['distance']:.0f} | {fmt(h['step'], 3)} | "
                         f"{fmt(h['within'], 3)} |")

    lines += ["", "## Picture check", "",
              "| Step | Name | Policy | Frames | None seen | Several | Seen when off screen | Offset from truth "
              "median / p99 / max, px | Frames by a hand-over (gained / lost) |",
              "| --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
    for p in pictures:
        s = p["step"]
        o = p["offsets"]
        lines.append(f"| {s['step']} | {s['slug']} | {s['policy']} | {p['checked']} | {p['none']} | {p['several']} "
                     f"| {p['unexpected']} | {fmt(percentile(o, 0.5))} / {fmt(percentile(o, 0.99))} / "
                     f"{fmt(max(o, default=None))} | {p['near_handover']['gained']} / "
                     f"{p['near_handover']['lost']} |")

    if gone:
        lines += ["", "## Destroyed craft", ""]
        lines += [f"- Step {g['step']}, craft {g['craft'][:8]}: drawn in {g['before']} frames before its end and "
                  f"{g['after']} after it." for g in gone]

    lines += ["", "## Camera, display time and cost", "",
              "| Step | Name | Rider eye max, m | Display behind server, ms (median / p99 / max) | Craft drawing, "
              "ms (median / p99) | Frame interval, ms (median / p99) |",
              "| --- | --- | --- | --- | --- | --- |"]
    for r in results:
        s = r["step"]
        lag, ns, gap = r["lag"], [v / 1e6 for v in r["draw_ns"]], r["interval"]
        note = " (picture check)" if s["picture"] == "1" else " (delayed)" if s["delay_ms"] != "0" else ""
        lines.append(f"| {s['step']} | {s['slug']}{note} | {fmt(r['eye'], 4) if r['frames'] else '–'} | "
                     f"{fmt(percentile(lag, 0.5), 0)} / {fmt(percentile(lag, 0.99), 0)} / "
                     f"{fmt(max(lag, default=None), 0)} | {fmt(percentile(ns, 0.5), 3)} / "
                     f"{fmt(percentile(ns, 0.99), 3)} | {fmt(percentile(gap, 0.5), 1)} / "
                     f"{fmt(percentile(gap, 0.99), 1)} |")

    lines += ["", "## Traffic and server time", "",
              "State messages to the viewer after a step's first second (payload bytes), and all bytes to the "
              "client through the proxy.", "",
              "| Step | Name | Other craft | Records | Bytes/s | Bytes/s per craft | Thrust, s | Server per viewer "
              "per tick, µs (median / p99) | All traffic to client, kB/s |",
              "| --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
    for r in results:
        s = r["step"]
        f = flows[s["step"], s["attempt"]]
        rate = f["bytes"] / f["seconds"]
        work = [v / 1000 for v in f["work_ns"]]
        total = proxy_rate(session, s)
        lines.append(f"| {s['step']} | {s['slug']} | {f['others']} | {f['records']} | {rate:.1f} | "
                     f"{rate / max(f['others'], 1):.1f} | {f['thrust_seconds']:.1f} | "
                     f"{fmt(percentile(work, 0.5), 0)} / {fmt(percentile(work, 0.99), 0)} | "
                     f"{'–' if total is None else f'{total / 1000:.1f}'} |")
    total_ns = [int(w["total_ns"]) / 1000 for w in session.work]
    lines += ["", f"The table's own work at the end of each server tick: median {fmt(percentile(total_ns, 0.5), 0)} "
              f"µs, p99 {fmt(percentile(total_ns, 0.99), 0)} µs, over {len(total_ns)} ticks.", ""]

    lines += ["## Notes, marks and faults", ""]
    said = [e for e in session.events if e["event"] in ("note", "mark", "failure", "pause")]
    lines += [f"- step {e['step']}: {e['event']} {e['detail']}".rstrip() for e in said] or ["None."]
    return "\n".join(lines) + "\n"


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: analyze.py <session directory>")
    directory = sys.argv[1]
    text = report(directory)
    path = os.path.join(directory, "analysis.md")
    with open(path, "w") as out:
        out.write(text)
    print(f"Analysis written to {path}")


if __name__ == "__main__":
    main()
