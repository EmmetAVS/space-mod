#!/usr/bin/env python3
"""Runs every case of region04.Probe: a server that is killed, then one that looks at what is left.

    ./gradlew -p prototypes/REGION-04 writeServerLaunch
    python3 prototypes/REGION-04/tools/probe.py [--jobs 4] [case ...]
"""
import argparse
import concurrent.futures
import json
import pathlib
import shutil
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
CASES = ["block", "chunks", "chunks-both-unload", "held", "held-saved", "held-both-unload",
         "held-both-unload-saved", "adopt", "adopt-stale", "adopt-unwritten", "adopt-chunk-first", "costs",
         "costs-things"]


def server(launch, directory, case, after, out):
    # SIGKILL-like: the probe ends its process with Runtime.halt.
    command = [launch["java"], "-Xmx1G", f"-Djava.io.tmpdir={tempfile.gettempdir()}",
               f"-Djna.tmpdir={tempfile.gettempdir()}", f"-Dregion04.case={case}", f"-Dregion04.out={out}",
               f"-Dregion04.after={'true' if after else 'false'}"]
    command += [a for a in launch["jvm"] if a != "-Duser.variant"]
    command += ["-cp", launch["classpath"], launch["main"]] + launch["args"]
    with open(directory / "server.out", "ab") as log:
        return subprocess.run(command, cwd=directory, stdout=log, stderr=subprocess.STDOUT, timeout=120).returncode


def run(launch, case, port):
    directory = ROOT / "build/probe" / case
    shutil.rmtree(directory, ignore_errors=True)
    directory.mkdir(parents=True)
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\nspawn-monsters=false\nmax-tick-time=-1\n")
    text = []
    for after in ([False] if case.startswith("costs") else [False, True]):
        out = directory / f"{'after' if after else 'before'}.txt"
        code = server(launch, directory, case, after, out)
        text.append(f"  exit {code}\n" + (out.read_text() if out.exists() else "no result"))
    return case, "".join(text)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--jobs", type=int, default=4)
    parser.add_argument("cases", nargs="*")
    args = parser.parse_args()
    launch = json.loads((ROOT / "build/server-launch.json").read_text())
    cases = args.cases or CASES
    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        for case, text in pool.map(lambda c: run(launch, c[1], 25800 + c[0]), enumerate(cases)):
            print(f"== {case}\n{text}", flush=True)


if __name__ == "__main__":
    main()
