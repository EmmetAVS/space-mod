#!/usr/bin/env python3
"""REGION-04 development check: kills a real dedicated server at every step of every kind of transfer,
starts it again and counts everything (spec R6, R7, R11 and R13). The mod's side is
spacemod.gametest.RestartCases.

    python3 tools/region/restarts.py [--jobs 6] [case ...]

A case is <what>:<step>, killed by -Dspacemod.region.haltAt; <what>+<ticks>, killed that many ticks after
it began, with saves in between; or old+<ticks>, the same for a world whose things are in chunk files.
~<ticks> at its end has both servers hold back chunks that long. stop+<ticks> kills nothing: a server that
players have just come to and left must stop. again+<ticks> kills nothing either: a floating player who
comes back must get a region. The case cost measures instead.
Needs JAVA_HOME. GRADLE names another Gradle command than ./gradlew. Writes only below mod/build/restarts.
"""
import argparse
import concurrent.futures
import os
import pathlib
import re
import shlex
import shutil
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
WORK = ROOT / "mod/build/restarts"
KILLED = 86
LIMIT = 90  # seconds for one server; most need 15 to 25
CASES = [f"{kind}:{step}" for kind, steps in {
    "merge": "asked moving done", "split": "asked moving done", "join": "done", "leave": "moving done",
    "recentre": "asked moving done", "return": "asked moving done", "command": "asked moving done",
    "anchor": "moving done", "end": "moving done"}.items() for step in steps.split()]
CASES += [f"{what}+{ticks}" for what, ticks in [
    ("merge,join,anchor", 3), ("merge,join,anchor", 31), ("merge,join,anchor", 90), ("merge,join,anchor", 171),
    ("split,end", 57), ("split,end", 333), ("clear", 2), ("clear", 33), ("leave", 1), ("leave", 40),
    ("command,recentre", 64), ("none", 26)]]
# Again with chunks that come late, some killed while everything waits for them.
CASES += [case + "~60" for case in ["merge:done", "split:moving", "leave:done", "recentre:done", "return:done",
                                    "command+20", "command:done", "clear+20", "none+5"]]
# A stop as usual, 30 ticks after two players have come and gone with so many ticks between their steps.
CASES += [f"stop+{ticks}" for ticks in range(1, 9)]
# A floating player back so many ticks after a sprint, in which chunks had no time to be unloaded.
CASES += [f"again+{ticks}" for ticks in range(4)]
CASES += ["old+2", "old+6", "old+12", "old+60", "old:adopted"]


def server_command():
    """The server's own Java command: Gradle says it, and then prepares it without the smoke run's stop."""
    gradle = shlex.split(os.environ.get("GRADLE", str(ROOT / "gradlew")))
    said = subprocess.run(gradle + ["--info", ":mod:runServer", "-PsmokeStop"], cwd=ROOT, text=True,
                          capture_output=True)
    found = re.search(r"Command: (.*net\.neoforged\.devlaunch\.Main.*)", said.stdout)
    if said.returncode or not found:
        sys.exit("the smoke run failed:\n" + said.stdout[-3000:] + said.stderr[-2000:])
    subprocess.run(gradle + [":mod:prepareServerRun"], cwd=ROOT, check=True, capture_output=True)
    return shlex.split(found.group(1))


def serve(command, directory, port, phase, *properties, view=5):
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\nspawn-monsters=false\nmax-tick-time=-1\n"
        f"view-distance={view}\nsimulation-distance={view}\nsync-chunk-writes=false\n")
    out = directory / f"{phase}.txt"
    out.unlink(missing_ok=True)
    options = [f"-Dspacemod.restart.phase={phase}", f"-Dspacemod.restart.out={out}", "-Xmx1500M", *properties]
    with open(directory / "server.log", "ab") as log:
        try:
            code = subprocess.run([command[0], *options, *command[1:]], cwd=directory, stdout=log,
                                  stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, timeout=LIMIT).returncode
        except subprocess.TimeoutExpired:
            code = f"none in {LIMIT} s"
    return code, out.read_text().strip() if out.exists() else "no result"


def run(command, case, port):
    directory = WORK / re.sub(r"\W", "-", case)
    shutil.rmtree(directory, ignore_errors=True)
    if case == "cost":
        shutil.copytree(WORK / "new", directory)
        code, text = serve(command, directory, port, "cost")
        return case, text if code == 0 else f"exit {code}, {text}"
    if case.startswith(("stop+", "again+")):
        directory.mkdir()
        phase, _, ticks = case.partition("+")
        code, text = serve(command, directory, port, phase, f"-Dspacemod.restart.stepTicks={ticks}", view=10)
        return case, text if code == 0 else f"exit {code}, {text}"
    case, _, hold = case.partition("~")
    held = [f"-Dspacemod.region.holdChunks={hold}"] if hold else []
    old = case.startswith("old")
    shutil.copytree(WORK / ("old" if old else "new"), directory)
    what, step, ticks = re.fullmatch(r"([\w,]+)(?::(\w+))?(?:\+(\d+))?", case).groups()
    do = "old" if old else what
    if step == "adopted":
        # Not killed at all: things taken over, and a stop as usual.
        code, text = serve(command, directory, port, "check", f"-Dspacemod.restart.do={do}")
        if code or text != "fine":
            return case, f"first start: exit {code}, {text}"
    else:
        kill = f"-Dspacemod.region.haltAt={what}:{step}" if step else f"-Dspacemod.restart.killAfter={ticks}"
        code, text = serve(command, directory, port, "run", kill, f"-Dspacemod.restart.do={do}", *held)
        if code != KILLED:
            return case, f"was not killed: exit {code}, {text}"
    code, text = serve(command, directory, port, "check", f"-Dspacemod.restart.do={do}", *held)
    return case + (f"~{hold}" if hold else ""), text if code == 0 else f"exit {code}, {text}"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--jobs", type=int, default=6)
    parser.add_argument("cases", nargs="*")
    args = parser.parse_args()
    cases = args.cases or CASES
    command = server_command()
    shutil.rmtree(WORK, ignore_errors=True)
    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        made = {}
        needed = () if all(case.startswith("stop") for case in cases) else (("new", "make"), ("old", "old"))
        WORK.mkdir(parents=True)
        for world, phase in needed:
            (WORK / world).mkdir(parents=True)
            made[world] = pool.submit(serve, command, WORK / world, 25900 + len(made), phase)
        for world, result in made.items():
            if result.result() != (0, "fine"):
                sys.exit(f"could not make the {world} world: {result.result()}; see {WORK / world}/server.log")
        failed = 0
        runs = [pool.submit(run, command, case, 25910 + i) for i, case in enumerate(cases)]
        for done in concurrent.futures.as_completed(runs):
            case, text = done.result()
            failed += text != "fine" and case != "cost"
            print(f"{case:28} {text}".replace("\n", "\n" + " " * 29), flush=True)
    print(f"{len(cases) - failed} of {len(cases)} cases are fine")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
