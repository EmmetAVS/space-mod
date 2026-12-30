#!/usr/bin/env python3
"""Flies every scenario with simulated players on real servers, several at a time, and checks each tick.

    ./gradlew -p prototypes/WORLD-01 writeServerLaunch
    python3 prototypes/WORLD-01/tools/scenarios.py [--jobs 7] [--only up:250,loop:200]

Writes run/check/scenarios.json. Exits 1 if a check failed, a server did not finish, or the scenario flown without
sending chunks ahead passed: that one shows that a rider without a craft would be noticed.
"""
import argparse
import concurrent.futures
import json
import shutil
import sys

import servers

# Name and about how long it flies, longest first, so that they share out well.
ALL = {"orbit:550": 180, "orbit-together:550": 180, "ground:200": 82, "loop:200": 80, "climb:550": 70, "together:100": 66, "apart-down:50": 42, "down:50": 38, "down:250": 38,
       "slanted-down:250": 38, "apart-up:50": 30, "up:50": 24, "up:250": 24, "slanted-up:250": 24, "early:200": 20,
       "up:100:late": 24, "up:250:sprint": 15, "down:250:sprint": 15}
PROPERTIES = """online-mode=false
level-seed=1
view-distance=10
simulation-distance=10
server-port={port}
spawn-protection=0
max-tick-time=-1
sync-chunk-writes=false
"""


THREADS = {"max.bg.threads": 2}  # Each server would otherwise use every core for its terrain.


def template():
    """A world whose spawn is already made, so that no server spends its start on that."""
    directory = servers.ROOT / "run/template"
    if not (directory / "check.json").exists():
        prepare(directory, 25599, copy=False)
        if servers.run("server", directory, {"world01.check": "up:250"}, 300) != 0:
            sys.exit("could not make the world: run/template/server.out")
    return directory


def prepare(directory, port, extra="", copy=True):
    """A new server directory. The port differs so that servers can run side by side."""
    source = template() / "world" if copy else None
    shutil.rmtree(directory, ignore_errors=True)
    directory.mkdir(parents=True)
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(PROPERTIES.format(port=port) + extra)
    if source:
        shutil.copytree(source, directory / "world", ignore=shutil.ignore_patterns("session.lock"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=7)
    parser.add_argument("--only", default="")
    parser.add_argument("--record", action="store_true", help="also write the server's recording")
    args = parser.parse_args()
    names = args.only.split(",") if args.only else sorted(ALL, key=ALL.get, reverse=True)
    shares = [[] for _ in range(min(args.jobs, len(names)))]
    for name in names:
        min(shares, key=lambda s: sum(ALL.get(n, 40) for n in s)).append(name)

    template()

    def one(i):
        directory = servers.ROOT / f"run/check/{i}"
        prepare(directory, 25600 + i)
        properties = {"world01.check": ",".join(shares[i])} | THREADS
        if args.record:
            properties["world01.output"] = directory / "recording"
        code = servers.run("server", directory, properties, 240, "1500M")
        report = directory / "check.json"
        return code, json.loads(report.read_text()) if report.exists() else {}

    results, bad = {}, False
    with concurrent.futures.ThreadPoolExecutor(len(shares)) as pool:
        for i, (code, report) in enumerate(pool.map(one, range(len(shares)))):
            results.update(report)
            if code != 0 or set(report) != set(shares[i]):
                bad = True
                print(f"server {i} exited with {code} after {len(report)} of {len(shares[i])}: run/check/{i}/server.out")
    for name in names:
        if name not in results:
            continue
        r = results[name]
        expected = name.endswith(":late")
        good = bool(r["problems"]) == expected
        bad |= not good
        print(f"{'ok    ' if good else 'FAILED'} {name}{' (has to have problems)' if expected else ''}")
        for line in r["problems"] + r["crossings"] + r["seen by others"]:
            print("         " + line)
        print("         " + ", ".join(f"{k}: {v:.4g}" for k, v in r.items() if isinstance(v, (int, float))))
    (servers.ROOT / "run/check/scenarios.json").write_text(json.dumps(results, indent=1))
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
