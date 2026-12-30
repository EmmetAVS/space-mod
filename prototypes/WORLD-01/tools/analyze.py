#!/usr/bin/env python3
"""Reads a session's recordings and writes analysis.md beside them (spec R7, R8).

    python3 prototypes/WORLD-01/tools/analyze.py prototypes/WORLD-01/run/session-<date-time>

It computes for itself what the prototype claims: what a crossing must keep, from the constants in core's documents
and not from the prototype's code; and what every frame showed, from the raw rows of each client.
"""
import argparse
import collections
import csv
import math
import pathlib
import statistics
import sys

SPACE = "spacemod:space"
SURFACE = "minecraft:overworld"
LOADING = "ReceivingLevelScreen"
# Riders are drawn where they are only this near, at the smallest render distance used: blocks.
NEAR = 100
SEA_LEVEL = 63
# CORE-02 and BODY-01: the Earth's mean radius, the tilt of its pole and its turning; meridian on +x at t = 0.
RADIUS = 6_371_008.8
TILT = math.radians(23.439291111)
RATE = 2 * math.pi * 1.00273781191135448 / 86_400
# Where the surface is, degrees north and east, unless a recording says otherwise.
SAHARA = (20.9, 0.0)


# Vectors.

def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def times(a, s):
    return tuple(x * s for x in a)


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    return math.sqrt(dot(a, a))


def turned(q, v):
    """v turned by the unit quaternion (x, y, z, w)."""
    u = q[:3]
    t = times(cross(u, v), 2)
    return add(add(v, times(t, q[3])), cross(u, t))


# What a crossing keeps.

POLE = (0.0, math.sin(TILT), math.cos(TILT))


def directions(up):
    """East and south at a place, from its vertical and the pole. The craft's own place's, not the site's."""
    east = cross(POLE, up)
    east = times(east, 1 / norm(east))
    return east, cross(east, up)


def site(t_us, place=SAHARA):
    """The vertical of a place on the Earth."""
    latitude, longitude = map(math.radians, place)
    angle = RATE * t_us / 1e6 + longitude
    # On the equator at right angles to the pole; at t = 0 this is +x.
    across = cross(POLE, (1.0, 0.0, 0.0))
    meridian = add(times((1.0, 0.0, 0.0), math.cos(angle)), times(across, math.sin(angle)))
    return add(times(meridian, math.cos(latitude)), times(POLE, math.sin(latitude)))


def native_to_astro(v):
    """The space dimension's axes are astronomical ones with y and z exchanged and one turned round (CORE-02)."""
    return (v[0], -v[2], v[1])


def carried(t_us, x, z, spot=SAHARA):
    """Up, east and south at a block, carried from the site along the great circle."""
    up = site(t_us, spot)
    east, south = directions(up)
    d = math.hypot(x, z)
    if d == 0:
        return up, east, south
    along = add(times(east, x / d), times(south, z / d))
    a = d / RADIUS
    turn = add(times(along, math.cos(a) - 1), times(up, -math.sin(a)))
    return (add(times(up, math.cos(a)), times(along, math.sin(a))), add(east, times(turn, x / d)),
            add(south, times(turn, z / d)))


def under(t_us, r, spot=SAHARA):
    """The block under a position."""
    up = site(t_us, spot)
    east, south = directions(up)
    e, s = dot(r, east), dot(r, south)
    d = RADIUS * math.atan2(math.hypot(e, s), dot(r, up))
    return (0.0, 0.0) if d == 0 else (d * e / math.hypot(e, s), d * s / math.hypot(e, s))


def kept(rows):
    """How far one group's crossing departs from keeping everything: metres, metres a second, degrees, and a list.

    `rows` are the group's rows of server-crossings.csv.
    """
    t = int(rows[0]["t_us"])
    vec = lambda row, *keys: tuple(float(row[k]) for k in keys)
    surface = [vec(r, "sx", "sy", "sz") for r in rows]
    space = [vec(r, "rx", "ry", "rz") for r in rows]
    n = len(rows)
    mean_s = times(tuple(map(sum, zip(*surface))), 1 / n)
    mean_r = add(space[0], times(tuple(map(sum, zip(*(sub(r, space[0]) for r in space)))), 1 / n))
    spot = (float(rows[0]["lat"]), float(rows[0]["lon"])) if rows[0].get("lat") else SAHARA
    place = under(t, mean_r, spot)
    up, east, south = carried(t, *place, spot)
    inside = lambda v: (dot(v, east), dot(v, up), dot(v, south))
    distance = abs(norm(mean_r) - RADIUS - (mean_s[1] - SEA_LEVEL))
    if rows[0]["to"] == "SPACE":  # Up: over the same block. Down: where the group is told to come down.
        distance = max(distance, math.hypot(place[0] - mean_s[0], place[1] - mean_s[2]))
    speed = turn = 0.0
    wrong = []
    for row, s, r in zip(rows, surface, space):
        distance = max(distance, norm(sub(inside(sub(r, mean_r)), sub(s, mean_s))))
        ground = times(cross(POLE, r), RATE)
        speed = max(speed, norm(sub(inside(sub(vec(row, "vx", "vy", "vz"), ground)), vec(row, "svx", "svy", "svz"))))
        q, p = vec(row, "sqx", "sqy", "sqz", "sqw"), vec(row, "oqx", "oqy", "oqz", "oqw")
        for axis in ((1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, 1.0)):
            a, b = turned(q, axis), inside(native_to_astro(turned(p, axis)))
            turn = max(turn, math.degrees(math.atan2(norm(cross(a, b)), dot(a, b))))
        if row["fuel_before"] != row["fuel_after"]:
            wrong.append(f"fuel {row['fuel_before']} became {row['fuel_after']}")
        if row["seats_before"] != row["seats_after"] and row["refused"] == "0":
            wrong.append(f"seats {row['seats_before']} became {row['seats_after']}")
    return distance, speed, turn, wrong


# What the frames showed.

Frame = collections.namedtuple("Frame", "at step running dimension screen way opacity between gave_up own seat sky "
                               "craft players game hand yaw pitch others", defaults=[()])


# Where a rider's camera is from their craft's centre: in the seat, or 1.5 times the craft's 13 m behind it.
SEAT, OUTSIDE = 5, 19.5


def others(text):
    """Other players in a frame: (player, whether drawn, their craft or None, metres from their seat)."""
    out = []
    for one in text.split():
        name, drawn, craft, off = one.split(":")
        out.append((name, drawn == "1", None if craft == "-" else craft, float(off)))
    return tuple(out)


def frames(path):
    out = []
    for r in read(path):
        craft = {}
        for one in r["craft"].split():
            name, x, y, z = one.split(":")
            craft[name] = (float(x), float(y), float(z))
        out.append(Frame(int(r["nanos"]), int(r["step"]), r["running"] == "1", r["dimension"], r["screen"], r["way"],
                         float(r["opacity"]), r["between"] == "1", r["gave_up"] == "1", r["own"], int(r["seat"]),
                         r["sky"], craft, int(r["players"]), r["keys_game"], r["keys_hand"], float(r["yaw"]),
                         float(r["pitch"]), others(r.get("others") or "")))
    return out


def faults(frame, craft, side):
    """What is wrong in the picture of the world on `side` for the rider of `craft`; empty if it is right.

    A picture of the old world laid over everything is not wrong, only old, and is not asked about here.
    """
    out = []
    if frame.between:
        out.append("no world")
    if frame.screen == LOADING:
        out.append("loading screen")
    if out:
        return out
    if frame.dimension != side:
        out.append("other world")
    if craft not in frame.craft or frame.own != craft or frame.seat < 0:
        out.append("no craft")
    elif norm(frame.craft[craft]) > SEAT and abs(norm(frame.craft[craft]) - OUTSIDE) > SEAT:
        out.append("craft in the wrong place")
    if frame.dimension == SPACE and frame.sky != "craft " + craft[:8]:
        out.append("wrong sky")
    return out


def crossing(all_frames, begin, end, craft, to_space, before=1.0, after=4.0):
    """One client's crossing: cut, stall and frames with a wrong picture. Times in ms; None if it never came right."""
    old, new = (SURFACE, SPACE) if to_space else (SPACE, SURFACE)
    near = [f for f in all_frames if begin - before * 1e9 <= f.at <= end + after * 1e9]
    ahead = [f for f in near if f.at <= begin]
    out = {"frames": len(near), "cut": None, "gone": None, "stall": None, "usual": None, "wrong": {}, "turned": None}
    if len(ahead) < 2:
        return out
    out["usual"] = statistics.median(b.at - a.at for a, b in zip(ahead, ahead[1:])) / 1e6
    # A frame is noted when it is finished: a stall shows as a long time between two.
    gaps = [(b.at - a.at, a) for a, b in zip(near, near[1:]) if b.at >= begin and a.at <= end + 2e9]
    out["stall"] = max(g for g, _ in gaps) / 1e6 if gaps else None
    shows_old = [f for f in near if f.opacity == 0 and f.at <= end and not faults(f, craft, old)]
    last = shows_old[-1] if shows_old else None
    first = next((f for f in near if last and f.at > last.at and f.opacity < 1 and not faults(f, craft, new)), None)
    if first:
        out["cut"] = (first.at - last.at) / 1e6
        out["turned"] = max(abs(first.yaw - last.yaw), abs(first.pitch - last.pitch))
        clear = next((f for f in near if f.at >= first.at and f.opacity == 0), None)
        out["gone"] = (clear.at - last.at) / 1e6 if clear else None
    wrong = collections.Counter()
    for f in near:
        if last and f.at > last.at and f.opacity < 1:
            for fault in faults(f, craft, new):
                wrong[fault] += 1
        elif f.at <= begin and f.opacity == 0:
            for fault in faults(f, craft, old):
                wrong[fault + " before"] += 1
    out["wrong"] = dict(wrong)
    out["gave_up"] = any(f.gave_up for f in near)
    return out


def missing(all_frames, craft, step):
    """The stretches, in s, in which a craft of the step is not in the frames of a client while the step flies."""
    out, since, last = [], None, None
    start = None
    for f in all_frames:
        if f.step != step or not f.running:
            continue
        start = f.at if start is None else start
        if craft in f.craft and not f.between:
            if since is not None:
                out.append(((since - start) / 1e9, (f.at - since) / 1e9))
                since = None
        elif since is None:
            since = f.at
        last = f.at
    if since is not None and last is not None:
        out.append(((since - start) / 1e9, (last - since) / 1e9))
    return out


def undrawn(all_frames, step):
    """Stretches in s in which another rider's craft was in the picture and they were not, or not in their seat."""
    out, start, open_ = [], None, {}
    mine = [f for f in all_frames if f.step == step and f.running]
    for i, f in enumerate(mine):
        start = f.at if start is None else start
        bad = {}
        if not f.between and f.screen != LOADING and f.opacity < 1:
            for name, drawn, craft, off in f.others:
                if craft in f.craft and norm(f.craft[craft]) < NEAR and (not drawn or off > 1):
                    bad[name] = "not drawn" if not drawn else "not in their seat"
        for name in list(open_):
            if name not in bad or bad[name] != open_[name][1] or i == len(mine) - 1:
                since, what = open_.pop(name)
                out.append(((since - start) / 1e9, (f.at - since) / 1e9, what))
        for name, what in bad.items():
            open_.setdefault(name, (f.at, what))
    return out


def keys(all_frames, begin, end):
    """Seconds after the crossing for which the game does not know of keys that are held; None if none is held."""
    held = [f for f in all_frames if end <= f.at <= end + 4e9 and f.hand]
    if not held or not any(f.hand and f.at <= begin for f in all_frames if f.at > begin - 1e9):
        return None
    lost = [f for f in held if set(f.hand) - set(f.game)]
    return (lost[-1].at - end) / 1e9 if lost else 0.0


# The report.

def read(path):
    if not path.exists():
        return []
    with open(path, newline="") as file:
        # A session ended with Ctrl+C can leave the last line half written.
        return list(csv.DictReader(line for line in file if line.endswith("\n")))


def ms(value):
    return "–" if value is None else f"{value:.0f}"


def analyse(session):
    lines = [f"# Analysis of {session.name}", ""]
    problems = []
    steps = read(session / "server-steps.csv")
    ends = [int(e["wall_us"]) for e in read(session / "server-events.csv") if e["event"] == "step-end"]
    # Not of craft that were let go when the session was over, whose riders may have left.
    crossings = [c for c in read(session / "server-crossings.csv") if not ends or int(c["wall_us"]) <= max(ends)]
    names = {int(s["step"]): s for s in steps}

    lines += ["## Steps", "", "| step | name | attempt | way | view | outcome | rating A | rating B | marks | check |",
              "|" + "---|" * 10]
    for s in steps:
        lines.append(f"| {s['step']} | {s['slug']} | {s['attempt']} | {s['way']}{' lean' if s['lean'] == '1' else ''} | "
                     f"{s['view']} | {s['outcome']} | {s['rating_a']} | {s['rating_b']} | {s['marks']} | {s['check']} |")
        if s["outcome"] == "failed" or s["outcome"] == "done" and s["check"] != "ok":
            problems.append(f"step {s['step']} ({s['slug']}): {s['outcome']}, {s['check']}")
    done = {int(s["step"]) for s in steps if s["outcome"] == "done"}
    for number in sorted(names):
        if number not in done:
            problems.append(f"step {number} ({names[number]['slug']}) was not finished: not tested")

    lines += ["", "## What was kept, computed here", "",
              "Largest departures. Allowed: 1 mm, 1 mm/s, 0.001 degrees; fuel and seats equal.", "",
              "| crossing | to | craft | mm | mm/s | degrees | else | server, ms |", "|" + "---|" * 8]
    groups = collections.OrderedDict()
    for r in crossings:
        groups.setdefault(r["number"], []).append(r)
    whole = {r["number"]: float(r["ms"]) for r in read(session / "server-ticks.csv")}
    for number, rows in groups.items():
        distance, speed, turn, wrong = kept(rows)
        if distance > 1e-3 or speed > 1e-3 or turn > 1e-3 or wrong:
            problems.append(f"crossing {number} did not keep everything: {distance:.3g} m, {speed:.3g} m/s, "
                            f"{turn:.3g} degrees {wrong}")
        lines.append(f"| {number} | {rows[0]['to']} | {len(rows)} | {distance * 1e3:.3g} | {speed * 1e3:.3g} | "
                     f"{turn:.2g} | {'; '.join(wrong)} | {float(rows[0]['server_ms']):.0f}"
                     f"{f' of {whole[number]:.0f}' if number in whole else ''} |")

    lines += ["", "## Cuts and stalls", "",
              "Times in ms. *cut*: from the last live frame of the old world to the first right one of the new. *gone*: "
              "until nothing of the old picture is left. *stall*: the longest time between two frames. *usual*: the "
              "median before. *look*: how far the view turned over the cut, degrees. *work*: what the client's time "
              "went into.", "",
              "| step | name | client | way | to | cut | gone | stall | usual | look | wrong frames | work |",
              "|" + "---|" * 12]
    clients = {}
    for letter in "AB":
        directory = session / f"client{letter}"
        clients[letter] = frames(directory / "client-frames.csv")
        marks = read(directory / "client-crossings.csv")
        spent = [(int(r["nanos"]), r["what"], float(r["ms"])) for r in read(directory / "client-times.csv")]
        begin = None
        for m in marks:
            if m["phase"] == "begin":
                begin = m
            if m["phase"] != "end" or begin is None:
                continue
            if ends and int(m["wall_us"]) > max(ends):
                begin = None
                continue  # Craft that were let go when the session was over.
            step = names.get(int(m["step"]))
            a, b = int(begin["nanos"]), int(m["nanos"])
            # Not into the setting up of the next step, which takes everyone away.
            over = [(w - int(m["wall_us"])) / 1e6 for w in ends if w > int(m["wall_us"])]
            r = crossing(clients[letter], a, b, m["craft"], m["to_space"] == "1", after=min([4.0, *over]))
            work = ", ".join(f"{what} {took:.0f}" for at, what, took in spent if a - 5e6 <= at <= b + 5e8 and took >= 1)
            slug = step["slug"] if step else "?"
            wrong = ", ".join(f"{n} × {k}" for k, n in r["wrong"].items()) or "none"
            lines.append(f"| {m['step']} | {slug} | {letter} | {m['way']}{' lean' if m['lean'] == '1' else ''} | "
                         f"{'space' if m['to_space'] == '1' else 'surface'} | {ms(r['cut'])} | {ms(r['gone'])} | "
                         f"{ms(r['stall'])} | {ms(r['usual'])} | {ms(r['turned'])} | {wrong} | {work} |")
            if r["cut"] is None:
                problems.append(f"step {m['step']} ({slug}), client {letter}: the new world was never right within 4 s")
            elif m["way"] == "HOLD" and (r["wrong"] or r["gave_up"]):
                problems.append(f"step {m['step']} ({slug}), client {letter}: wrong frames with hold: {wrong}"
                                f"{', gave up' if r['gave_up'] else ''}")
            lost = keys(clients[letter], a, b)
            if lost is not None:
                lines.append(f"|  | keys held: the game did not know of them for {lost:.2f} s |" + " |" * 10)
            begin = None

    lines += ["", "## Craft out of sight", "",
              "While a step flew: from when after its start, and for how long, a client did not have a craft of the step.",
              ""]
    for s in steps:
        if s["outcome"] != "done":
            continue
        for letter, seen in clients.items():
            mine = [f for f in seen if f.step == int(s["step"]) and f.running]
            for i, craft in enumerate(s["craft"].split()):
                gone = missing(mine, craft, int(s["step"]))
                if gone:
                    lines.append(f"- step {s['step']} ({s['slug']}), client {letter}, craft {i + 1}: "
                                 + ", ".join(f"at {a:.1f} s for {d:.2f} s" for a, d in gone))

    lines += ["", "## Riders missing from craft", "",
              "While a step flew: another player's craft was in the picture, and they were not.", ""]
    if not any(f.others for seen in clients.values() for f in seen):
        lines.append("Not recorded.")
    for s in steps:
        for letter, seen in clients.items():
            for a, d, what in undrawn(seen, int(s["step"])) if s["outcome"] == "done" else ():
                lines.append(f"- step {s['step']} ({s['slug']}), client {letter}: {what} at {a:.2f} s for {d:.3f} s")
                problems.append(f"step {s['step']} ({s['slug']}), client {letter}: a rider was {what} for {d:.3f} s")

    lines += ["", "## Notes, marks and events", ""]
    for e in read(session / "server-events.csv"):
        if e["event"] in ("note", "mark", "failure", "pause", "rating"):
            slug = names[int(e["step"])]["slug"] if int(e["step"]) in names else "?"
            begun = next((s for s in steps if s["step"] == e["step"] and s["attempt"] == e["attempt"]), None)
            into = f", {(int(e['t_us']) - int(begun['flight_t_us'])) / 1e6:.1f} s into the flight" if begun else ""
            lines.append(f"- step {e['step']} ({slug}){into}: {e['event']} {e['detail']}")
            if e["event"] == "failure":
                problems.append(f"step {e['step']} ({slug}): {e['detail']}")

    lines[2:2] = ["## To be explained", ""] + ([f"- {p}" for p in problems] or ["Nothing."]) + [""]
    (session / "analysis.md").write_text("\n".join(lines) + "\n")
    return problems


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("session", type=pathlib.Path)
    args = parser.parse_args()
    if not (args.session / "server-steps.csv").exists():
        sys.exit("no session recorded there")
    problems = analyse(args.session)
    print(f"{args.session / 'analysis.md'}: {len(problems)} things to explain")


if __name__ == "__main__":
    main()
