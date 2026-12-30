#!/usr/bin/env python3
"""Spec R6: riders who disconnect, servers that stop or are killed, and a refused rider, around a crossing.

Each case is two real servers in turn on one world: the first flies two linked craft, one rider in each, to a crossing
and ends as the case says; the next is looked at once both players are back (world01.check.RestartCheck).

    ./gradlew -p prototypes/WORLD-01 writeServerLaunch
    python3 prototypes/WORLD-01/tools/restarts.py [--jobs 8] [--only up:kill]

Writes results/restarts.md, unless --only is given. Exits 1 unless every case passes.
"""
import argparse
import concurrent.futures
import itertools
import json
import queue
import sys

import scenarios
import servers

# How the first server ends, and whether the craft is then across. Killed ones go back to what was last written.
CASES = {
    "stop-before": (False, "orderly stop in the tick of the crossing, before it"),
    "stop-after": (True, "orderly stop in the tick of the crossing, after it"),
    "kill-before": (False, "killed before the crossing; everything last saved before it"),
    "kill-after": (False, "killed after the crossing; everything last saved before it"),
    "kill-universe": (True, "killed after the crossing with only the universe file written since"),
    "kill-players": (False, "killed after the crossing with only the players' files written since"),
    "leave-before": (True, "rider A disconnects 2 s after the start, before the crossing; is back 2 s after it"),
    "leave-during": (True, "rider A disconnects in the tick of the crossing; is back 2 s after it"),
    "refuse": (True, "another mod refuses rider B the change of dimension"),
}
DIMENSION = {"SURFACE": "minecraft:overworld", "SPACE": "spacemod:space"}
STOPS = 4
SEATS = {"PlayerA": 2, "PlayerB": 1}


def judge(found, side, how):
    """What is wrong with one server's description."""
    wrong = []
    seats = dict(SEATS)
    if how == "refuse":
        del seats["PlayerB"]
    craft = found["craft"]
    if len(craft) != 2 or found["entities in all"] != 2 or any(c["entities"] != 1 for c in craft):
        wrong.append("not each craft exactly once")
    if any(c["side"] != side for c in craft):
        wrong.append(f"not on the {side} side")
    if sorted(c["fuel"] for c in craft) != [123.25, 124.25]:
        wrong.append("fuel")
    if not all(c["linked"] for c in craft):
        wrong.append("link")
    by_fuel = sorted(craft, key=lambda c: c["fuel"])
    wanted = [{k: v} if k in seats else {} for k, v in SEATS.items()]
    if [c["aboard"] for c in by_fuel] != wanted or [c["sitting"] for c in by_fuel] != wanted:
        wrong.append(f"seats {[c['sitting'] for c in by_fuel]}")
    for name, player in found["players"].items():
        there = side if name in seats else ("SURFACE" if side == "SPACE" else "SPACE")
        if player["dimension"] != DIMENSION[there]:
            wrong.append(f"{name} in {player['dimension']}")
        if not player["client agrees"]:
            wrong.append(f"{name}'s client thinks otherwise about their seat")
    # Not closer: craft that coast 30 m apart are pulled 1 to 2 mm further apart by the tide while this runs. How
    # exactly a crossing keeps the distance is checked at the crossing itself.
    if abs(found["distance"] - 885 ** 0.5) > 0.01:
        wrong.append(f"distance {found['distance']}")
    return wrong


def stop_flying(repeat, port):
    """An orderly stop in mid-flight over new terrain. @return whether the server ended"""
    directory = servers.ROOT / f"run/restarts/stop-flying-{repeat}"
    scenarios.prepare(directory, port)
    return servers.run("server", directory, scenarios.THREADS | {
        "world01.restart": "stop-flying", "world01.repeat": repeat}, 75) == 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=8)
    parser.add_argument("--only", default="", help="only cases beginning with this")
    args = parser.parse_args()
    scenarios.template()
    cases = [f"{way}:{how}" for way, how in itertools.product(("up", "down"), CASES)]
    cases = [c for c in cases if c.startswith(args.only)]
    ports = queue.SimpleQueue()
    for i in range(args.jobs):
        ports.put(25620 + i)

    def one(case):
        port = ports.get()
        try:
            way, how = case.split(":")
            directory = servers.ROOT / "run/restarts" / case.replace(":", "-")
            scenarios.prepare(directory, port)
            code = servers.run("server", directory, {"world01.restart": case} | scenarios.THREADS, 75)
            first = json.loads((directory / "case.json").read_text())
            if "error" in first:
                return [first["error"]]
            if code != (17 if how.startswith("kill") else 0):
                return [f"the first server exited with {code}"]
            across = CASES[how][0]
            side = {("up", True): "SPACE", ("up", False): "SURFACE", ("down", True): "SURFACE",
                    ("down", False): "SPACE"}[way, across]
            wrong = []
            if "craft" in first:
                wrong += ["before the restart: " + w for w in judge(first, side, how)]
            if how.startswith("leave") and first["while away"] != {"aboard": {"PlayerA": 2}, "riders": 0}:
                wrong.append(f"while away: {first['while away']}")
            code = servers.run("server", directory, {"world01.restart": "verify"} | scenarios.THREADS, 75)
            second = json.loads((directory / "verify.json").read_text())
            if "error" in second or code != 0:
                return wrong + [second.get("error", f"the second server exited with {code}")]
            if any(c["side"] != side for c in second["saved"].values()):
                wrong.append(f"saved on the other side than {side}")
            return wrong + judge(second, side, how)
        except Exception as e:
            return [f"{type(e).__name__}: {e}"]
        finally:
            ports.put(port)

    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        flying = [] if args.only else [pool.submit(stop_flying, i, 25640 + i) for i in range(STOPS)]
        results = dict(zip(cases, pool.map(one, cases)))
        ended = sum(f.result() for f in flying)
    for case, wrong in results.items():
        print(("pass   " if not wrong else "FAILED ") + case, "; ".join(wrong))
    passed = sum(not wrong for wrong in results.values())
    print(f"{passed} of {len(cases)} cases pass")
    if not args.only:
        print(f"{ended} of {STOPS} servers stopped in flight over new terrain came to an end")
    if not args.only:
        lines = ["# Disconnects, stops, kills and a refused rider (spec R6)", "",
                 "Written by `tools/restarts.py`. Two linked craft 30 m apart, a simulated rider in each, seats 2 and 1.",
                 "A second server on the same world is looked at once both players are back. A case passes if each craft",
                 "exists exactly once, on the side its record was last saved on, with its fuel and link, 30 m apart to 1 cm, and",
                 "each rider sits in their old seat, in the same dimension, by the server's and their client's account.", "",
                 f"**{passed} of {len(cases)} pass.**", "",
                 "| case | what happens | craft afterwards | up | down |", "|---|---|---|---|---|"]
        for how, (across, text) in CASES.items():
            marks = ["pass" if not results[f"{way}:{how}"] else "FAIL: " + "; ".join(results[f"{way}:{how}"])
                     for way in ("up", "down")]
            lines.append(f"| {how} | {text} | {'across' if across else 'not across'} | {marks[0]} | {marks[1]} |")
        lines += ["", f"An orderly stop 3 s into a flight at 250 m/s over terrain still being made: {ended} of {STOPS} "
                  "servers came to an end."]
        (servers.ROOT / "results").mkdir(exist_ok=True)
        (servers.ROOT / "results/restarts.md").write_text("\n".join(lines) + "\n")
    sys.exit(0 if passed == len(cases) and (args.only or ended == STOPS) else 1)


if __name__ == "__main__":
    main()
