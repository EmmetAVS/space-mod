#!/usr/bin/env python3
"""Spec R8: times both operations by step in a dedicated server, and writes results/measurements.md.

    ./gradlew -p prototypes/ASSY-01 writeServerLaunch
    python3 prototypes/ASSY-01/tools/measure.py
"""
import collections
import json
import pathlib
import platform
import shutil
import statistics
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
STEPS = ["CHECK", "SAVE", "RECORD", "CHANGE", "STORE", "DROP", "CLOSE", "after", "total"]
TARGETS = {2000: 100, 50000: 500}


def run(launch, work, out, busy):
    directory = work / ("busy" if busy else "quiet")
    shutil.rmtree(directory, ignore_errors=True)
    directory.mkdir(parents=True)
    # The Minecraft EULA, as for this project's other development servers.
    (directory / "eula.txt").write_text("eula=true\n")
    distance = 10 if busy else 6
    (directory / "server.properties").write_text(
        "online-mode=false\nserver-ip=127.0.0.1\nserver-port=25950\nlevel-type=minecraft\\:flat\n"
        f"generate-structures=false\ndifficulty=peaceful\nspawn-protection=0\nmax-tick-time=-1\n"
        f"view-distance={distance}\nsimulation-distance={distance}\n")
    command = [launch["java"], "-Xmx3G", f"-Djava.io.tmpdir={tempfile.gettempdir()}",
               f"-Djna.tmpdir={tempfile.gettempdir()}"] + [a for a in launch["jvm"] if a != "-Duser.variant"]
    command += [f"-Dassy01.measure={out}", f"-Dassy01.busy={str(busy).lower()}", "-cp", launch["classpath"],
                launch["main"]] + launch["args"]
    with open(directory / "server.out", "ab") as log:
        subprocess.run(command, cwd=directory, stdout=log, stderr=subprocess.STDOUT, timeout=1800, check=True)


def ask(*command):
    try:
        return subprocess.run(command, capture_output=True, text=True, cwd=ROOT).stdout.strip()
    except OSError:
        return "?"


def main():
    launch = json.loads((ROOT / "build/server-launch.json").read_text())
    work = ROOT / "build/measure"
    work.mkdir(parents=True, exist_ok=True)
    out = work / "measurements.csv"
    out.unlink(missing_ok=True)
    for busy in (False, True):
        run(launch, work, out, busy)
    values = collections.defaultdict(list)
    for line in out.read_text().splitlines():
        world, blocks, operation, what, _, value = line.split(",")
        values[world, int(blocks), operation, what].append(float(value))
    # A server that crashes part way may still leave with no error: every walk must have been measured.
    missing = [f"{blocks} {where}" for blocks in (2000, 50000)
               for where in ("none", "on level", "in level", "on leaning", "in leaning")
               if ("quiet", blocks, "walk " + where, "client us median") not in values]
    if missing:
        sys.exit(f"Not measured: {', '.join(missing)}; see {work}/quiet/server.out")
    worlds = sorted({k[0] for k in values}, reverse=True)
    sizes = sorted({k[1] for k in values})
    memory = ask("sysctl", "-n", "hw.memsize")
    lines = ["# Measurements (spec R8)", "",
             "Written by tools/measure.py. A dedicated server with a 3 GB heap, flat world, simulated players (no",
             "network or client). `quiet`: view distance 6, one player. `busy`: view distance 10, two players and,",
             "just before each operation, a block changed in every loaded chunk around them. One block in 50 is a",
             "chest with all 27 slots full. Each figure is the median of five runs after two warm-up runs, in ms;",
             "`max` is the slowest total of the five. A step's time runs from the previous step's end to its own.",
             "Tick times: 600 ticks each, three stretches of 200 held and none turn about. The chests' contents",
             "are regular and compress well, so a record of varied contents would be larger.", "",
             f"Machine: {ask('sysctl', '-n', 'machdep.cpu.brand_string')}, "
             f"{int(memory) / 1073741824 if memory.isdigit() else 0:.0f} GB, {platform.system()} {platform.release()}; "
             f"commit {ask('git', 'rev-parse', '--short', 'HEAD')}"
             + (" with uncommitted changes" if ask("git", "status", "--porcelain", "--", "src", "tools") else "")
             + ".", "",
             "| world | blocks | operation | " + " | ".join(STEPS) + " | max | target | met |",
             "|" + "---|" * (len(STEPS) + 6)]
    for world in worlds:
        for blocks in sizes:
            for operation in ("assemble", "disassemble"):
                if (world, blocks, operation, "total") not in values:
                    continue
                cells = [f"{statistics.median(values[world, blocks, operation, s]):.1f}"
                         if (world, blocks, operation, s) in values else "—" for s in STEPS]
                total = statistics.median(values[world, blocks, operation, "total"])
                target = TARGETS.get(blocks) if world == "quiet" else None
                lines.append(f"| {world} | {blocks} | {operation} | " + " | ".join(cells) +
                             f" | {max(values[world, blocks, operation, 'total']):.1f} | "
                             f"{'≤ ' + str(target) if target else '—'} | "
                             f"{('yes' if total <= target else 'no') if target else '—'} |")
    lines += ["", "## Sizes", "", "| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |",
              "|---|---|---|---|---|"]
    for world in worlds:
        for blocks in sizes:
            if (world, blocks, "size", "record bytes") in values:
                lines.append(f"| {world} | {blocks} | " + " | ".join(
                    f"{values[world, blocks, 'size', w][0]:.0f}" for w in ("record bytes", "client bytes",
                                                                           "chunks loaded")) + " |")
    lines += ["", "## Server time per tick over 600 ticks, craft held against none, ms", "",
              "| world | blocks | held: median | mean | p95 | none: median | mean | p95 |", "|" + "---|" * 8]
    for world in worlds:
        for blocks in sizes:
            if (world, blocks, "tick held", "median") in values:
                lines.append(f"| {world} | {blocks} | " + " | ".join(
                    f"{values[world, blocks, 'tick ' + w, m][0]:.3f}" for w in ("held", "none")
                    for m in ("median", "mean", "p95")) + " |")
    lines += ["", "## A player walking on and in a held craft (R13), against none", "",
              "Quiet world, 600 ticks each, the player walking to and fro. `none`: on the ground, no craft near. `on`: on",
              "the craft's top; `in`: in a passage 3 wide and high through it; `leaning`: at 20 degrees, where the craft is",
              "solid in cubes of 1/8 block. Server: the whole tick with the server's handling of the player's movement, ms.",
              "Client: the player's own move against the craft, in microseconds, run by a client without a window in the",
              "server's process: it is the collision's cost, not a game's frame.", "",
              "| blocks | walking | server ms: median | mean | p95 | client us: median | mean | p95 |", "|" + "---|" * 8]
    for blocks in sizes:
        for where in ("none", "on level", "in level", "on leaning", "in leaning"):
            key = "quiet", blocks, "walk " + where
            if key + ("server ms median",) in values:
                lines.append(f"| {blocks} | {where} | " + " | ".join(
                    f"{values[key + (unit + ' ' + m,)][0]:.{3 if unit == 'server ms' else 1}f}"
                    for unit in ("server ms", "client us") for m in ("median", "mean", "p95")) + " |")
    result = ROOT / "results/measurements.md"
    result.write_text("\n".join(lines) + "\n")
    print(result)


if __name__ == "__main__":
    sys.exit(main())
