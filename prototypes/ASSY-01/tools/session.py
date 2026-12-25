#!/usr/bin/env python3
"""The requester's session (spec R9): builds, starts a server and the game with the four mods, and joins.

    python3 prototypes/ASSY-01/tools/session.py [--step N] [--headless]

The session runs by itself once the game has joined, restarts the server when a step says so, and ends by
itself; Ctrl-C stops it early. --step N starts at step N, after a session that was broken off.
--headless: no window; the server plays the requester, as a rehearsal of every step.
"""
import argparse
import datetime
import hashlib
import json
import os
import pathlib
import platform
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import uuid

ROOT = pathlib.Path(__file__).resolve().parents[1]
REPO = ROOT.parents[1]
PORT = 25565
OPTIONS = {"onboardAccessibility": "false", "skipMultiplayerWarning": "true", "tutorialStep": "none",
           "pauseOnLostFocus": "false", "joinedFirstServer": "true", "bobView": "false", "renderDistance": "10"}


def gradle(log, *tasks):
    command = [os.environ.get("GRADLE", str(REPO / "gradlew")), "-p", str(ROOT)] + os.environ.get(
        "GRADLE_FLAGS", "").split() + list(tasks)
    with open(log, "ab") as out:
        return subprocess.Popen(command, cwd=REPO, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT,
                                start_new_session=True)


def stop(process):
    """Ends a program this script started, with whatever it started in turn."""
    if process is not None and process.poll() is None:
        try:
            os.killpg(process.pid, signal.SIGTERM)
            process.wait(30)
        except (ProcessLookupError, subprocess.TimeoutExpired):
            pass


def mods(directory):
    (directory / "mods").mkdir(parents=True, exist_ok=True)
    for old in (directory / "mods").glob("*.jar"):
        old.unlink()
    for jar in (ROOT / "build/mods").glob("*.jar"):
        shutil.copy(jar, directory / "mods")


def prepare_server(directory):
    mods(directory)
    # The Minecraft EULA (https://aka.ms/MinecraftEULA), as for this project's other development servers.
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={PORT}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\ngamemode=creative\ndifficulty=peaceful\n"
        "view-distance=10\nsimulation-distance=10\nspawn-protection=0\nmax-tick-time=-1\n")
    digest = bytearray(hashlib.md5(b"OfflinePlayer:Requester").digest())
    digest[6] = digest[6] & 0x0F | 0x30
    digest[8] = digest[8] & 0x3F | 0x80
    (directory / "ops.json").write_text(json.dumps([{"uuid": str(uuid.UUID(bytes=bytes(digest))),
                                                     "name": "Requester", "level": 4}]))


def prepare_client():
    directory = ROOT / "run/client"
    mods(directory)
    options = directory / "options.txt"
    kept = [line for line in options.read_text().splitlines() if line.split(":")[0] not in OPTIONS] \
        if options.exists() else []
    options.write_text("\n".join(kept + [f"{key}:{value}" for key, value in OPTIONS.items()]) + "\n")


def server(launch, directory, session, step, headless, number):
    command = [launch["java"], "-Xmx3G", f"-Djava.io.tmpdir={tempfile.gettempdir()}",
               f"-Djna.tmpdir={tempfile.gettempdir()}"] + [a for a in launch["jvm"] if a != "-Duser.variant"]
    command += [f"-Dassy01.session={session}", f"-Dassy01.step={step}"]
    if headless:
        command.append("-Dassy01.headless=true")
    command += ["-cp", launch["classpath"], launch["main"]] + launch["args"]
    out = open(session / f"server-{number}.log", "ab")
    return subprocess.Popen(command, cwd=directory, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT,
                            start_new_session=True)


def events(session):
    path = session / "session.tsv"
    if not path.exists():
        return []
    return [line.split("\t", 4) for line in path.read_text().splitlines()]


def analyse(session, headless):
    """The session's own account of itself: per step what was said, done and checked."""
    rows = events(session)
    steps = {}
    for row in rows:
        steps.setdefault((int(row[1]), row[2]), []).append((row[3], row[4] if len(row) > 4 else ""))
    checks = [detail for row in rows if row[3] == "check" for detail in [row[4]]]
    bad = [c for c in checks if "DIFFERS" in c]
    failures = [row for row in rows if row[3] in ("failure", "not-done")]
    ended = any(row[3] == "session-end" for row in rows)
    # What the server says when it does not accept a player's movement (R13).
    complaints = [f"- {log.name}: {line}" for log in sorted(session.glob("server-*.log"))
                  for line in log.read_text(errors="replace").splitlines()
                  if any(phrase in line for phrase in ("pulled back", "moved wrongly", "moved too quickly",
                                                       "for floating", "has not said it was carried", "Timed out"))]
    lines = ["# ASSY-01 session", "",
             f"{'Rehearsal without a window' if headless else 'With the requester'}. "
             f"{'Ran to its end.' if ended else 'DID NOT REACH ITS END.'} "
             f"{len(checks) - len(bad)} of {len(checks)} automatic checks pass; "
             f"{sum(row[3] == 'failure' for row in rows)} failures; "
             f"{len(complaints)} complaints from the server about movement.", "",
             "| step | | rating | marks | notes | how it ended |", "|---|---|---|---|---|---|"]
    for (number, slug), happened in sorted(steps.items()):
        def of(name):
            return [detail for event, detail in happened if event == name]
        rating = of("rating")
        lines.append(f"| {number} | {slug} | {rating[-1] if rating else ''} | {len(of('mark'))} | {len(of('note'))} | "
                     f"{', '.join(of('step-end')) or ('restarted the server' if of('restart') else '')} |")
    for title, name in (("Marks (what the panel said at the time)", "mark"), ("Notes", "note"),
                        ("Operations", "operation"), ("Checks", "check"),
                        ("Failures and things not done", None)):
        found = failures if name is None else [row for row in rows if row[3] == name]
        lines += ["", f"## {title}", ""] + ([f"- step {row[1]} {row[2]}: {row[4]}" for row in found] or ["None."])
    lines += ["", "## Complaints from the server about movement", ""] + (complaints or ["None."])
    (session / "analysis.md").write_text("\n".join(lines) + "\n")
    return ended and not bad and not complaints and not any(row[3] == "failure" for row in rows)


def machine(session):
    def ask(*command):
        try:
            return subprocess.run(command, capture_output=True, text=True, cwd=REPO).stdout.strip()
        except OSError:
            return ""
    changed = len(ask("git", "status", "--porcelain").splitlines())
    (session / "machine.txt").write_text(
        f"date: {datetime.datetime.now(datetime.timezone.utc):%Y-%m-%dT%H:%M:%SZ}\n"
        f"commit: {ask('git', 'rev-parse', '--short', 'HEAD')} {changed} uncommitted\n"
        f"system: {platform.system()} {platform.release()} {platform.machine()}\n"
        f"processor: {ask('sysctl', '-n', 'machdep.cpu.brand_string')}\n"
        f"memory bytes: {ask('sysctl', '-n', 'hw.memsize')}\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--step", type=int, default=1)
    parser.add_argument("--headless", action="store_true")
    args = parser.parse_args()
    session = ROOT / f"run/session-{datetime.datetime.now():%Y%m%d-%H%M%S}"
    directory = session / "server"
    directory.mkdir(parents=True)
    print(f"Session directory: {session}\nFetching the mods and building...", flush=True)
    if subprocess.run([sys.executable, str(ROOT / "tools/fetch_mods.py")], cwd=REPO).returncode:
        sys.exit("The mods could not be fetched.")
    if gradle(session / "build.log", "writeServerLaunch").wait():
        sys.exit(f"The build failed: {session / 'build.log'}")
    launch = json.loads((ROOT / "build/server-launch.json").read_text())
    prepare_server(directory)
    machine(session)
    running, client, number, step = None, None, 1, args.step
    try:
        print("Starting the server...", flush=True)
        running = server(launch, directory, session, step, args.headless, number)
        log = session / f"server-{number}.log"
        while "Done (" not in log.read_text(errors="replace"):
            if running.poll() is not None:
                sys.exit(f"The server did not start: {log}")
            time.sleep(1)
        if not args.headless:
            prepare_client()
            print("Starting the game...", flush=True)
            client = gradle(session / "client.log", "runClient", "-PautoJoin")
            print("The session starts by itself when the game has joined, and ends by itself.", flush=True)
        began = time.time()
        while True:
            try:
                running.wait(2)
            except subprocess.TimeoutExpired:
                if client is not None and client.poll() is not None:
                    time.sleep(10)  # At the session's end the game closes first and the server just after.
                    if running.poll() is None:
                        print(f"The game has closed before the session ended: {session / 'client.log'}\n"
                              "To go on, run this script again with --step and the number of the step you were on.")
                        break
                if args.headless and time.time() - began > 900:
                    print("The rehearsal took more than 15 minutes; stopping it.")
                    break
                continue
            rows = events(session)
            if any(row[3] == "session-end" for row in rows):
                break
            # A step stopped the server on purpose: start it again, and the session carries on from its state.
            restarts = sum(row[3] == "restart" for row in rows)
            if restarts < number:
                print(f"The server stopped unexpectedly: {session / f'server-{number}.log'}")
                break
            number += 1
            print("Restarting the server...", flush=True)
            running = server(launch, directory, session, step, args.headless, number)
    finally:
        stop(running)
        if client is not None:
            try:
                client.wait(30)
            except subprocess.TimeoutExpired:
                pass
        stop(client)
    for name in ("latest.log",):
        source = ROOT / "run/client/logs" / name
        if not args.headless and source.exists():
            shutil.copy(source, session / "client-latest.log")
    passed = analyse(session, args.headless)
    print(f"Logs and the analysis are in {session}\n{(session / 'analysis.md')}")
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
