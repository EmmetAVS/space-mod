"""Stands in for the game: writes what a server or client writes, and behaves as STANDIN says."""
import json
import os
import pathlib
import signal
import subprocess
import sys
import time

at = dict(a[2:].split("=", 1) for a in sys.argv[1:] if a.startswith("-D"))
out, program = pathlib.Path(at["session.out"]), at["session.program"]
mode = os.environ.get("STANDIN", "good")
with open(out / "pids", "a") as f:  # a child too, as a program can start others
    child = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(300)"])
    f.write(f"{os.getpid()}\n{child.pid}\n")


def event(kind, step=1, **more):
    t = (time.monotonic_ns() - int(at["session.base"])) / 1e9
    with open(out / "events.jsonl", "a") as f:
        f.write(json.dumps({"t": t, "step": step, "attempt": 1, "kind": kind, "by": program, **more}) + "\n")


if program != "server":
    if mode == "client-crash":
        sys.exit(3)
    time.sleep(300)
if mode == "crash-at-start":
    print("java.lang.Error: no")
    sys.exit(1)
if mode == "cannot-start":
    event("cannot-start", 0, text="there is no class X")
    time.sleep(300)
pathlib.Path(at["session.control"]).write_text("{}")
steps = [int(s) for s in at["session.steps"].split(",")]
state = pathlib.Path(at["session.state"])
if state.exists():
    steps = steps[1:]
for step in steps:
    event("step-begin", step, title=f"step {step}", seconds=1)
    for i in range(3):
        pathlib.Path(at["session.alive"]).write_text(f"{step} {i}")
        time.sleep(0.05)
    if mode == "crash":
        os.kill(os.getpid(), signal.SIGKILL)
    if mode in ("hang", "interrupted"):
        if mode == "hang":
            signal.signal(signal.SIGTERM, signal.SIG_IGN)
        while True:
            if mode == "interrupted":
                pathlib.Path(at["session.alive"]).write_text(str(time.time()))
            time.sleep(0.1)
    if mode == "bad-check":
        event("check", step, what="it works", result="FAILED")
    event("step-end", step, title=f"step {step}", outcome="done")
    if mode == "restart" and not state.exists():
        state.write_text("next")
        event("restart", step, how="kill", properties={"spare": "1"})
        os._exit(17)
event("session-end", 0)
