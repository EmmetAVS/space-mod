#!/usr/bin/env python3
"""PLAT-07's planning questions, answered with the game itself: python3 prototypes/PLAT-07/probe.py --help"""
import argparse
import csv
import json
import os
import pathlib
import shutil
import socket
import subprocess
import tempfile
import threading
import time

ROOT = pathlib.Path(__file__).resolve().parent
REPO = ROOT.parents[1]


def gradle(*arguments):
    subprocess.run([str(REPO / "gradlew"), "--offline", "--no-daemon", "-q", "-p", str(ROOT), *arguments], cwd=REPO,
                   check=True)


def product(ref):
    """The product's sources as they were at a commit; returns Gradle's options for them."""
    if ref is None:
        return "worktree", []
    name = subprocess.run(["git", "rev-parse", "--short", ref], cwd=REPO, check=True, capture_output=True,
                          text=True).stdout.strip()
    directory = ROOT / "build/products" / name
    if not directory.exists():
        directory.mkdir(parents=True)
        archive = subprocess.Popen(["git", "archive", name, "core", "mod"], cwd=REPO, stdout=subprocess.PIPE)
        subprocess.run(["tar", "-x", "-C", str(directory)], stdin=archive.stdout, check=True)
    return name, [f"-Pproduct={directory}", f"-PproductName={name}"]


def command(name, kind, properties, memory="2G"):
    launch = json.loads((ROOT / "build" / name / "launch" / f"{kind}.json").read_text())
    temporary = tempfile.gettempdir()
    out = [launch["java"], f"-Xmx{memory}", f"-Djava.io.tmpdir={temporary}", f"-Djna.tmpdir={temporary}"]
    out += [a for a in launch["jvm"] if a != "-Duser.variant" and not a.startswith("-Xmx")]
    out += [f"-D{key}={value}" for key, value in properties.items()]
    return out + ["-cp", launch["classpath"], launch["main"]] + launch["args"]


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def server(name, label, rate, ticks):
    out = ROOT / "run" / f"{name}-{label}"
    shutil.rmtree(out, ignore_errors=True)
    out.mkdir(parents=True)
    (out / "eula.txt").write_text("eula=true\n")  # https://aka.ms/MinecraftEULA, for this project's own server
    port = free_port()
    (out / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "gamemode=creative\nallow-flight=true\nview-distance=5\nmax-tick-time=-1\ngenerate-structures=false\n")
    base = time.monotonic_ns()
    began = time.time_ns()
    with open(out / "console.log", "wb") as log:
        code = subprocess.run(command(name, "server", {
            "plat07.session": "plat07.NamedSession", "plat07.output": out, "plat07.base": base, "plat07.rate": rate, "plat07.ticks": ticks}), cwd=out,
            stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT, timeout=600).returncode
    seconds = (time.monotonic_ns() - base) / 1e9
    wall_ms, nanos = map(int, next(iter(list(csv.reader(open(out / "server.start.csv")))[1:])))
    # Were the two clocks one, the time since the base would be the same by either.
    differ = (nanos - base) / 1e6 - (wall_ms - began / 1e6)
    end = list(csv.DictReader(open(out / "server.end.csv")))[0]
    sizes = {p.name: p.stat().st_size for p in sorted(out.glob("server.*.csv"))}
    print(f"{label}: exit {code}, {seconds:.1f} s in all, Java's and Python's monotonic clocks {differ:+.1f} ms apart, "
          f"recording {end['mean_us_per_tick']} us a tick over {end['ticks']} ticks, missing: {end['missing'] or 'none'}, "
          f"bytes {sizes}", flush=True)


def client(name, seconds):
    out = ROOT / "run/client"
    out.mkdir(parents=True, exist_ok=True)
    with open(out / "console.log", "wb") as log:
        process = subprocess.Popen(command(name, "client", {}) + ["--username", "PlayerA"], cwd=out,
                                   stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT)
        try:
            print("client exit", process.wait(seconds))
        except subprocess.TimeoutExpired:
            print(f"client still runs after {seconds} s")
            process.kill()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--product", help="a commit")
    p.add_argument("--rate", type=int, default=20)
    p.add_argument("--ticks", type=int, default=1200)
    p.add_argument("--jobs", type=int, default=1)
    p.add_argument("--client", type=int, help="start a client for so many seconds instead")
    a = p.parse_args()
    name, options = product(a.product)
    began = time.monotonic()
    gradle("writeLaunch", *options)
    print(f"build {time.monotonic() - began:.0f} s", flush=True)
    if a.client:
        client(name, a.client)
        return
    threads = [threading.Thread(target=server, args=(name, f"{i}", a.rate, a.ticks)) for i in range(a.jobs)]
    [t.start() for t in threads]
    [t.join() for t in threads]


if __name__ == "__main__":
    main()
