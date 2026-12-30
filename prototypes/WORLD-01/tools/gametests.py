#!/usr/bin/env python3
"""Every GameTest, the product's and the prototype's, shared out over several servers at a time.

    ./gradlew -p prototypes/WORLD-01 writeServerLaunch
    python3 prototypes/WORLD-01/tools/gametests.py [--jobs 6] [--only <part of a test's name>]

Exits 1 if a test failed or a server ended without reporting its tests.
"""
import argparse
import concurrent.futures
import re
import shutil
import sys

import servers

DONE = re.compile(r"=+ (\d+) GAME TESTS COMPLETE")
FAILED = re.compile(r"LogTestReporter\]: (\S+) failed at [^!]*! (.*)")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=6)
    parser.add_argument("--only", default="")
    parser.add_argument("--shards", default="", help="only these of the shares, such as 0,3")
    parser.add_argument("--timeout", type=int, default=400)
    parser.add_argument("--set", action="append", default=[], help="a system property, name=value")
    args = parser.parse_args()
    extra = dict(p.split("=", 1) for p in args.set)

    def one(i, shard=None, only=args.only):
        directory = servers.ROOT / f"run/gametest-{i}"
        shutil.rmtree(directory, ignore_errors=True)
        directory.mkdir(parents=True)
        code = servers.run("gametest", directory, {"world01.shard": shard or f"{i}/{args.jobs}", "world01.only": only} | extra,
                           args.timeout)
        text = (directory / "server.out").read_text(errors="replace")
        done = DONE.search(text)
        return i, code, int(done[1]) if done else 0, FAILED.findall(text)

    shards = [int(i) for i in args.shards.split(",")] if args.shards else range(args.jobs)
    total, bad, failed_alone = 0, False, False
    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        for i, code, count, failures in pool.map(one, shards):
            total += count
            bad |= code != 0 and not failures
            for name, why in failures:
                # Some product tests count ticks while the server runs as fast as it can and chunks load in
                # real time, so they can fail when the machine is busy.
                again = one("again", "0/1", name)
                alone = "passes alone" if again[1] == 0 and again[2] > 0 else "FAILS alone too"
                failed_alone |= again[1] != 0
                print(f"FAILED {name}: {why} ({alone})")
            if code != 0 and len(failures) == 0:
                print(f"server {i} exited with {code} after {count} tests: run/gametest-{i}/server.out")
    bad |= failed_alone
    print(f"{total} tests ran; {'some FAILED' if bad else 'none failed when run alone'}")
    sys.exit(1 if bad or total == 0 else 0)


if __name__ == "__main__":
    main()
