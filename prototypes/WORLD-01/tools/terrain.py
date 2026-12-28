#!/usr/bin/env python3
"""Spec R8: how far terrain keeps up with a craft along the ground, and how fast it is there after coming down.

    ./gradlew -p prototypes/WORLD-01 writeServerLaunch
    python3 prototypes/WORLD-01/tools/terrain.py base        # about 30 minutes: --run 1, 2 and 3 can be done apart
    python3 prototypes/WORLD-01/tools/terrain.py remedies
    python3 prototypes/WORLD-01/tools/terrain.py report      # writes results/terrain.md from what there is

One server at a time and nothing else may run: the figures are times, and making terrain uses every core. That is why
this takes long. Every figure is kept in results/terrain.json.
"""
import argparse
import json
import statistics
import sys

import scenarios
import servers

OUT = servers.ROOT / "results/terrain.json"


def flights(kinds, speeds):
    return [f"{kind}:{speed}" for kind in kinds for speed in speeds]


# label: (view distance, properties, flights)
BASE = {
    "view 10": (10, {}, flights(["new", "old"], [25, 50, 100, 150, 200, 250])
                + flights(["arrive"], [50, 100, 150, 200, 250])),
    "view 5": (5, {}, flights(["new", "old"], [50, 100, 250])),
    "view 20": (20, {}, flights(["new", "old"], [50, 100, 250])),
}
REMEDIES = {
    "view 10, Minecraft as it is": (10, {"world01.keepKnown": "false", "world01.noWaiting": "false"},
                                    flights(["new", "old"], [100, 150, 250])),
    "view 10, craft not kept known": (10, {"world01.keepKnown": "false"}, flights(["new", "old"], [100, 150, 250])),
    "view 10, 5 s asked ahead": (10, {"world01.strip": "5"}, flights(["new", "old"], [100, 150, 250])),
}


def measure(label, run, only=None):
    view, properties, wanted = (BASE | REMEDIES)[label]
    wanted = only or wanted
    directory = servers.ROOT / "run/terrain"
    scenarios.prepare(directory, 25650)
    file = directory / "server.properties"
    file.write_text(file.read_text().replace("view-distance=10", f"view-distance={view}").replace(
        "simulation-distance=10", f"simulation-distance={min(view, 10)}"))
    code = servers.run("server", directory, properties | {"world01.terrain": ",".join(wanted)}, 1200, "4G", light=False)
    if code != 0 or not (directory / "terrain.json").exists():
        sys.exit(f"{label}: the server exited with {code}: run/terrain/server.out")
    # Read again just before writing: this is the only record of a long measurement.
    data = json.loads(OUT.read_text()) if OUT.exists() else {}
    data.setdefault(label, {})[str(run)] = json.loads((directory / "terrain.json").read_text())
    OUT.parent.mkdir(exist_ok=True)
    OUT.write_text(json.dumps(data, indent=1) + "\n")
    print(f"{label}, run {run}: {len(wanted)} flights", flush=True)


def cell(values, form="{:.0f}", scale=1.0):
    values = [v * scale for v in values]
    middle = form.format(statistics.median(values))
    low, high = form.format(min(values)), form.format(max(values))
    return middle if low == high else f"{middle} ({low}–{high})"


def report():
    data = json.loads(OUT.read_text())

    def values(label, kind, speed, name):
        return [f[name] for run in data[label].values() for f in run if f["kind"] == kind and f["speed"] == speed]

    lines = ["# How far terrain keeps up (spec R8)", "",
             "Written by `tools/terrain.py`. One craft, one simulated rider, 10 s of level flight after the whole view had",
             "been sent and nothing was left to do; one server at a time with nothing else running. Median of the runs,",
             "with the range in brackets. *New* terrain has never been made; *made* terrain is on disk and not loaded.", "",
             "- *not running*: share of ticks in which the craft's own chunk ran no entities. Without a remedy, Minecraft",
             "  then takes the craft away from its riders' clients.",
             "- *not sent*: share of ticks in which the rider did not have the chunk they were in.",
             "- *ahead*: metres of terrain the rider had ahead of the craft at the end of the 10 s.",
             "- *craft lost*: share of ticks in which the rider's client had no craft.",
             "- *stood waiting*: how long, of the 10 s of flight, the whole server stood still for a chunk.", ""]
    for label in data:
        runs = data[label]
        lines += [f"## {label[0].upper()}{label[1:]} ({len(runs)} runs)", "",
                  "| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |",
                  "|---|---|---|---|---|---|---|---|"]
        seen = {(f["kind"], f["speed"]) for run in runs.values() for f in run}
        for kind, name in (("new", "new"), ("old", "made")):
            for speed in sorted(s for k, s in seen if k == kind):
                v = lambda key: values(label, kind, speed, key)
                lines.append(f"| {speed} | {name} | {cell(v('not_running'), scale=100)} | "
                             f"{cell(v('not_sent'), scale=100)} | {cell(v('ahead_last'))} | "
                             f"{cell(v('without_craft'), scale=100)} | "
                             f"{cell(v('waited_ms'), '{:.1f}', 0.001)} | {cell(v('tick_ms_max'))} |")
        lines.append("")
        arrivals = sorted(s for k, s in seen if k == "arrive")
        if arrivals:
            lines += ["Arriving straight down at 2.5 km over new terrain, then braking to hover 100 m above it:", "",
                      "| m/s | arrival chunks ready after asking, s | flown on past the limit, s | whole view there after "
                      "the crossing, s | height above ground then, m | crossing, server ms |", "|---|---|---|---|---|---|"]
            for speed in arrivals:
                v = lambda key: values(label, "arrive", speed, key)
                lines.append(f"| {speed} | {cell(v('ready_s'), '{:.2f}')} | {cell(v('waited_s'), '{:.2f}')} | "
                             f"{cell(v('view_s'), '{:.1f}')} | {cell(v('view_height'))} | {cell(v('server_ms'), '{:.1f}')} |")
            lines.append("")
    (servers.ROOT / "results/terrain.md").write_text("\n".join(lines))
    print("results/terrain.md written")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("what", choices=["base", "remedies", "report"])
    parser.add_argument("--run", type=int, action="append", help="only this run, 1 to 3")
    parser.add_argument("--only", help="only this label")
    args = parser.parse_args()
    if args.what != "report":
        for run in args.run or [1, 2, 3]:
            for label in (BASE if args.what == "base" else REMEDIES):
                if args.only in (None, label):
                    measure(label, run)
    report()


if __name__ == "__main__":
    main()
