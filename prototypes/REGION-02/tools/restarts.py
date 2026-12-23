#!/usr/bin/env python3
"""Spec R6: interrupt every transfer at every step boundary, restart, and check what recovery made.

Each case is two real dedicated servers in turn on the same world: one sets the case up, makes the
transfer and stops as the case says; the next recovers and is checked (region02.restart.Harness).

    ./gradlew -p prototypes/REGION-02 writeServerLaunch
    python3 prototypes/REGION-02/tools/restarts.py [--jobs 6] [--only near:merge]

Writes results/restarts.md. Exits 1 if any part of the invariant failed or any case did not run.
"""
import argparse
import concurrent.futures
import json
import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
PARTS = ["once", "states", "mapping", "ids", "seats", "floating", "count"]
TRANSFERS = [("distant", "merge"), ("distant", "split"), ("near", "merge"), ("near", "split"), ("near", "hop")]
STEPS = ["NONE", "JOURNAL", "LOAD", "NOTIFY", "MOVE", "COMMIT", "RELEASE"]


def modes(step):
    if step == "NONE":  # the baseline: no transfer interrupted
        return ["orderly", "abrupt"]
    out = ["orderly", "abrupt", "abrupt-flushed"]
    if step in ("JOURNAL", "COMMIT"):
        out.append("records-behind")
    if step in ("MOVE", "COMMIT", "RELEASE"):
        out += ["destination-only", "source-only"]
    return out


def cases():
    return [(p, k, s, m) for p, k in TRANSFERS for s in STEPS for m in modes(s)]


def server(launch, directory, properties, timeout):
    command = [launch["java"], "-Xmx1G", f"-Djava.io.tmpdir={tempfile.gettempdir()}", f"-Djna.tmpdir={tempfile.gettempdir()}"] + [a for a in launch["jvm"] if a != "-Duser.variant"]
    command += [f"-D{key}={value}" for key, value in properties.items()]
    command += ["-cp", launch["classpath"], launch["main"]] + launch["args"]
    with open(directory / "server.out", "ab") as out:
        return subprocess.run(command, cwd=directory, stdout=out, stderr=subprocess.STDOUT, timeout=timeout).returncode


def read(path):
    return dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)


def run(launch, work, port, case, timeout):
    name = ":".join(case)
    directory = work / "-".join(case)
    shutil.rmtree(directory, ignore_errors=True)
    directory.mkdir(parents=True)
    # The Minecraft EULA, as for this project's other development servers.
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\ndifficulty=peaceful\nspawn-protection=0\nmax-tick-time=-1\nview-distance=8\n")
    result = {"case": case}
    try:
        first, second = directory / "case.txt", directory / "verify.txt"
        code = server(launch, directory, {"region02.case": name, "region02.caseOut": first}, timeout)
        if first.exists():
            return result | {"error": read(first).get("error", "unexpected result file")}
        expected = 0 if case[3] == "orderly" else 17
        if code != expected:
            return result | {"error": f"the first server exited with {code}, not {expected}"}
        if case[2] != "NONE" and "restart case stopping" not in (directory / "server.out").read_text(errors="replace"):
            return result | {"error": "the first server ended without reaching the halt point"}
        code = server(launch, directory, {"region02.verify": "true", "region02.caseOut": second}, timeout)
        if not second.exists():
            return result | {"error": f"the second server exited with {code} and wrote no result"}
        found = read(second)
        if "error" in found:
            return result | {"error": found["error"]}
        return result | {"found": found}
    except subprocess.TimeoutExpired:
        return result | {"error": f"a server ran longer than {timeout} s"}


def verdict(result):
    return "error" not in result and all(result["found"].get(part) == "" for part in PARTS)


def report(results, out):
    passed = sum(map(verdict, results))
    lines = ["# Interrupted transfers (spec R6)", "",
             "Written by tools/restarts.py. Two dedicated servers per case on one world; two seated players and one",
             "floating, all simulated. `orderly` is a stop, `abrupt` ends the process with nothing saved since just",
             "before the transfer, `abrupt-flushed` saves everything first; `records-behind` also leaves the",
             "region records a step old; `destination-only` and `source-only` put only those chunks' entities on disk.",
             "",
             "Parts: once (each craft once, in one region), states (as persisted), mapping (within 1 mm),",
             "ids (regions, anchors, origins), seats (same seat after rejoining), floating (where they left, within",
             "1 cm), count (no extra craft). Recovery: transfers rolled forward / copies removed / craft made again.",
             "", f"**{passed} of {len(results)} cases pass.**", "",
             "| procedure | transfer | stopped after | how | " + " | ".join(PARTS) + " | recovery |",
             "|" + "---|" * (len(PARTS) + 5)]
    notes = []
    for result in results:
        procedure, kind, step, mode = result["case"]
        if "error" in result:
            cells = ["not run"] * len(PARTS) + ["—"]
            notes.append(f"- {':'.join(result['case'])}: {result['error']}")
        else:
            found = result["found"]
            cells = ["pass" if found.get(part) == "" else "FAIL" for part in PARTS]
            cells.append(f"{len([x for x in found.get('rolled_forward', '').split('|') if x.strip()])} / "
                         f"{found.get('copies_removed', '?')} / {found.get('remade', '?')}")
            notes += [f"- {':'.join(result['case'])} {part}: {found[part]}" for part in PARTS if found.get(part)]
        lines.append(f"| {procedure} | {kind} | {step} | {mode} | " + " | ".join(cells) + " |")
    if notes:
        lines += ["", "## Failures", ""] + notes
    out.write_text("\n".join(lines) + "\n")
    return passed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=6)
    parser.add_argument("--only", default="", help="run cases whose procedure:kind:step:mode starts with this")
    parser.add_argument("--port", type=int, default=25700)
    parser.add_argument("--timeout", type=int, default=180)
    args = parser.parse_args()
    launch = json.loads((ROOT / "build/server-launch.json").read_text())
    work = ROOT / "build/restarts"
    chosen = [c for c in cases() if ":".join(c).startswith(args.only)]
    ports = list(range(args.port, args.port + args.jobs))

    def one(case):
        port = ports.pop()
        try:
            result = run(launch, work, port, case, args.timeout)
        finally:
            ports.append(port)
        print(("pass " if verdict(result) else "FAIL ") + ":".join(case), result.get("error", ""), flush=True)
        return result

    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        results = list(pool.map(one, chosen))
    out = ROOT / ("results/restarts.md" if not args.only else "build/restarts/selected.md")
    passed = report(results, out)
    print(f"{passed} of {len(results)} cases pass; {out}")
    sys.exit(0 if passed == len(results) else 1)


if __name__ == "__main__":
    main()
