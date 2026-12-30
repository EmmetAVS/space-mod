#!/usr/bin/env python3
"""The session's world, and the session without windows: every step with simulated players, as a check of the script.

    python3 prototypes/WORLD-01/tools/headless.py world <directory>   # copies the world into a new server directory
    python3 prototypes/WORLD-01/tools/headless.py run [--jobs 8]      # what session.sh --headless does

The terrain under the session's flights is made once and kept in run/session-world. The steps are shared out among
several servers, consecutive ones together. Exits 1 unless every step ran and every check in it held.
"""
import argparse
import concurrent.futures
import csv
import fcntl
import shutil
import sys

import scenarios
import servers

# The whole length of slanted flights at 10 chunks, and 32 chunks around the place where everything else happens.
TERRAIN = "-2200:2800:-224:240,-544:560:-544:560"
# The first step of each server's share, and one past the last: about 200 s of flight each.
SHARES = [1, 7, 10, 15, 17, 19, 21, 23, 25, 27, 28, 29, 30, 31]
STEPS = SHARES[-1] - 1


def world():
    directory = servers.ROOT / "run/session-world"
    done = directory / "complete"
    if not done.exists():
        print("Making the session's terrain, once (some minutes)...", flush=True)
        scenarios.prepare(directory, 25660, copy=False)
        if servers.run("server", directory, {"world01.generate": TERRAIN}, 1800, "4G", light=False) != 0:
            sys.exit("could not make the terrain: run/session-world/server.out")
        done.write_text(TERRAIN)
    return directory / "world"


def share(first, last, port):
    directory = servers.ROOT / f"run/headless/{first}"
    scenarios.prepare(directory, port, copy=False)
    shutil.copytree(world(), directory / "world", ignore=shutil.ignore_patterns("session.lock"))
    out = directory / "recording"
    code = servers.run("server", directory, scenarios.THREADS | {
        "world01.session": "true", "world01.fake": "true", "world01.step": first, "world01.last": last,
        "world01.output": out}, 420, "2G")
    file = out / "server-steps.csv"
    rows = list(csv.DictReader(file.open())) if file.exists() else []
    return code, rows


def run(jobs):
    # Two at once would delete each other's worlds.
    lock = open(servers.ROOT / "run/headless.lock", "w")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        sys.exit("another rehearsal is running")
    world()
    shares = [(a, b - 1, 25670 + i) for i, (a, b) in enumerate(zip(SHARES, SHARES[1:]))]
    bad = False
    seen = set()
    with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
        for (first, last, _), (code, rows) in zip(shares, pool.map(lambda s: share(*s), shares)):
            if code != 0:
                bad = True
                print(f"steps {first} to {last}: the server exited with {code}: run/headless/{first}/server.out")
            for row in rows:
                good = row["outcome"] == "done" and row["check"] == "ok"
                bad |= not good
                seen.add(int(row["step"]))
                print(f"{'ok    ' if good else 'FAILED'} {row['step']:>2} {row['slug']} {row['way']} {row['outcome']} "
                      f"{row['check']}")
    missing = set(range(1, STEPS + 1)) - seen
    if missing:
        print("not run:", *sorted(missing))
    sys.exit(1 if bad or missing else 0)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("what", choices=["world", "run"])
    parser.add_argument("directory", nargs="?")
    parser.add_argument("--jobs", type=int, default=8)
    args = parser.parse_args()
    if args.what == "world":
        shutil.copytree(world(), args.directory, ignore=shutil.ignore_patterns("session.lock"))
    else:
        run(args.jobs)


if __name__ == "__main__":
    main()
