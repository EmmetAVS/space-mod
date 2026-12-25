#!/usr/bin/env python3
"""Spec R6: interrupt every operation at every step boundary, restart, and check what recovery made.

Each case is two real dedicated servers in turn on the same world, three where recovery is interrupted
too: one builds a structure, performs the operation and ends as the case says; the last recovers and is
checked (assy01.restart.Harness).

    python3 prototypes/ASSY-01/tools/fetch_mods.py
    ./gradlew -p prototypes/ASSY-01 writeServerLaunch
    python3 prototypes/ASSY-01/tools/restarts.py [--jobs 6] [--only disassemble:CHANGE]

Writes results/restarts.md. Exits 1 if any case of the procedure failed or did not run.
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
MODS = {"mekanism": ["Mekanism"], "create": ["create"], "ae2": ["appliedenergistics2", "guideme"],
        "immersiveengineering": ["ImmersiveEngineering"]}
PARTS = ["once", "contents", "lost", "gained", "drops", "others", "unfinished", "wires", "tank"]
CHUNKS = ["halt", "chunks1", "chunks2", "chunks3"]


def cases():
    """(operation, step, how, subject, recoverHalt)"""
    out = []
    for operation in ("assemble", "disassemble"):
        steps = ["CHECK", "SAVE", "RECORD", "CHANGE", "STORE"] + (["DROP"] if operation == "disassemble" else []) + ["CLOSE"]
        for step in steps:
            for how in CHUNKS if step == "CHANGE" else ["halt"]:
                out.append((operation, step, how, "fixture", ""))
        for again in ("CHANGE", "STORE"):
            out.append((operation, "RECORD", "halt", "fixture", again))
        out.append((operation, "CHANGE", "chunks2", "lying", ""))
        for mod in MODS:
            out.append((operation, "CHANGE", "chunks2", mod, ""))
    # Poured into the multi-block tank since the game's last save, whose content is outside its blocks.
    out += [("assemble", step, "fresh", "mekanism", "") for step in ("CHANGE", "CLOSE")]
    out.append(("assemble", "DROP", "halt", "immersiveengineering", ""))  # only a cut or kept wire drops there
    for step in ("held", "disassembled"):
        for how in ("orderly", "abrupt"):
            out.append(("none", step, how, "fixture", ""))
    out += [("assemble", "CLOSE", how, "players", "") for how in ("playerssaved", "playersnotsaved")]
    return out


def baseline_cases():
    """The same stops with the craft saved only as the game saves its own data."""
    out = []
    for operation in ("assemble", "disassemble"):
        for step in ("CHECK", "RECORD", "CHANGE"):
            for how in CHUNKS if step == "CHANGE" else ["halt"]:
                out.append((operation, step, how, "fixture", ""))
    return out


def server(launch, directory, properties, timeout):
    command = [launch["java"], "-Xmx1500M", f"-Djava.io.tmpdir={tempfile.gettempdir()}",
               f"-Djna.tmpdir={tempfile.gettempdir()}"] + [a for a in launch["jvm"] if a != "-Duser.variant"]
    command += [f"-D{key}={value}" for key, value in properties.items()]
    command += ["-cp", launch["classpath"], launch["main"]] + launch["args"]
    with open(directory / "server.out", "ab") as out:
        return subprocess.run(command, cwd=directory, stdout=out, stderr=subprocess.STDOUT, timeout=timeout).returncode


def read(path):
    return dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)


def label(case):
    return ":".join(case[:4]) + (f":recovery-{case[4]}" if case[4] else "")


def run(launch, work, port, case, baseline, timeout):
    operation, step, how, subject, again = case
    directory = work / label(case).replace(":", "-")
    shutil.rmtree(directory, ignore_errors=True)
    (directory / "mods").mkdir(parents=True)
    for name in MODS.get(subject, []):
        found = list((ROOT / "build/mods").glob(name + "*.jar"))
        assert len(found) == 1, f"{name}: run fetch_mods.py"
        shutil.copy(found[0], directory / "mods")
    # The Minecraft EULA, as for this project's other development servers.
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\ndifficulty=peaceful\nspawn-protection=0\nmax-tick-time=-1\nview-distance=6\n")
    result = {"case": case}
    base = {"assy01.baseline": "true"} if baseline else {}
    first, second = directory / "case.txt", directory / "verify.txt"
    try:
        code = server(launch, directory, base | {"assy01.case": ":".join(case[:4]), "assy01.caseOut": first}, timeout)
        if first.exists():
            return result | {"error": read(first).get("error", "unexpected result file")}
        expected = 0 if how == "orderly" else 17
        if code != expected:
            return result | {"error": f"the first server exited with {code}, not {expected}"}
        if "restart case stopping" not in (directory / "server.out").read_text(errors="replace"):
            return result | {"error": "the first server ended without reaching the halt point"}
        if again:
            code = server(launch, directory, base | {"assy01.recoverHalt": again}, timeout)
            if code != 17:
                return result | {"error": f"recovery was not cut off: the server exited with {code}"}
        code = server(launch, directory, base | {"assy01.verify": "true", "assy01.caseOut": second}, timeout)
        if not second.exists():
            return result | {"error": f"the last server exited with {code} and wrote no result"}
        found = read(second)
        if "error" in found:
            return result | {"error": found["error"]}
        return result | {"found": found}
    except subprocess.TimeoutExpired:
        return result | {"error": f"a server ran longer than {timeout} s"}


def verdict(result):
    if "error" in result:
        return False
    case, found = result["case"], result["found"]
    if case[3] == "players":
        # One star with the players saved; the other way round is there to show what that saves.
        stars = "1" if case[2] == "playerssaved" else "2"
        parts = [p for p in PARTS if p not in ("gained", "lost", "contents", "others")]
        return found.get("stars") == stars and all(found.get(p, "") == "" for p in parts)
    return all(found.get(part, "") == "" for part in PARTS)


def outcome(result):
    """What became of the structure, for the baseline table."""
    if "error" in result:
        return "not run"
    found = result["found"]
    words = [word for word, part in (("lost", "lost"), ("duplicated", "gained")) if found.get(part)]
    if words:
        return " and ".join(words)
    return "intact" if all(found.get(p, "") == "" for p in ("once", "contents")) else "damaged"


def report(results, baseline, out):
    passed = sum(map(verdict, results))
    lines = ["# Interrupted operations (spec R6)", "",
             "Written by tools/restarts.py. Each case is real dedicated servers in turn on one world: the first builds",
             "a structure across four chunks, performs the operation and ends; the last recovers and is checked before",
             "its first tick. `halt` ends the process just after the step; `chunksN` first writes N of the four changed",
             "chunks; `recovery-STEP` ends a second server in the middle of recovering. Subjects: the vanilla fixture",
             "with the test machine, the same laid on its side, the fixture with one mod's working setup, and a player's",
             "item moved into a chest just before assembly, with and without players saved in SAVE (the second is",
             "expected to duplicate it, and passes if it does).", "",
             "Parts: once (wholly blocks or wholly a craft), contents (identical by R3), lost and gained (census),",
             "drops (each exactly once), others (no other block changed), unfinished (no record or stamp left open),",
             "wires (kept or cut as they should be), tank (a Mekanism multi-block tank's content, which is kept outside",
             "its blocks, read once it has formed again). `data` counts block data lines a mod wrote anew on loading;",
             "`stale` counts chunks still carrying a finished operation's mark, which nothing reads.", "",
             f"**{passed} of {len(results)} cases pass.**", "",
             "| operation | stopped after | how | subject | is | " + " | ".join(PARTS) + " | data | stale |",
             "|" + "---|" * (len(PARTS) + 7)]
    notes = []
    for result in results:
        operation, step, how, subject, again = result["case"]
        if again:
            how += f", recovery-{again}"
        if "error" in result:
            cells = ["—"] + ["not run"] * len(PARTS) + ["—", "—"]
            notes.append(f"- {label(result['case'])}: {result['error']}")
        else:
            found = result["found"]
            cells = [found.get("state", "?")]
            cells += ["pass" if found.get(p, "") == "" else ("expected" if subject == "players" and verdict(result)
                                                             else "FAIL") for p in PARTS]
            cells += [found.get("data") or "0", found.get("stale") or "0"]
            if not verdict(result):
                notes += [f"- {label(result['case'])} {p}: {found[p]}" for p in PARTS if found.get(p)]
        lines.append(f"| {operation} | {step} | {how} | {subject} | " + " | ".join(cells) + " |")
    if notes:
        lines += ["", "## Failures", ""] + notes
    lines += ["", "## Baseline: the game's ordinary world save", "",
              "The same stops with the craft kept in the game's saved data and nothing written at once. These are not",
              "expected to pass; they show that the cases above test something.", "",
              "| operation | stopped after | how | is | the structure |", "|---|---|---|---|---|"]
    for result in baseline:
        operation, step, how, _, _ = result["case"]
        state = result.get("found", {}).get("state", result.get("error", "?"))
        lines.append(f"| {operation} | {step} | {how} | {state} | {outcome(result)} |")
    out.write_text("\n".join(lines) + "\n")
    return passed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=6)
    parser.add_argument("--only", default="", help="run cases whose operation:step:how:subject starts with this")
    parser.add_argument("--port", type=int, default=25800)
    parser.add_argument("--timeout", type=int, default=240)
    args = parser.parse_args()
    launch = json.loads((ROOT / "build/server-launch.json").read_text())
    ports = list(range(args.port, args.port + args.jobs))

    def one(job):
        case, baseline = job
        port = ports.pop()
        try:
            result = run(launch, ROOT / "build" / ("baseline" if baseline else "restarts"), port, case, baseline,
                         args.timeout)
        finally:
            ports.append(port)
        word = outcome(result) if baseline else ("pass" if verdict(result) else "FAIL")
        print(("baseline " if baseline else "") + word, label(case), result.get("error", ""), flush=True)
        return result

    jobs = [(c, False) for c in cases()] + [(c, True) for c in baseline_cases()]
    jobs = [j for j in jobs if label(j[0]).startswith(args.only)]
    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        done = list(pool.map(one, jobs))
    results = [r for r, j in zip(done, jobs) if not j[1]]
    baseline = [r for r, j in zip(done, jobs) if j[1]]
    out = ROOT / ("results/restarts.md" if not args.only else "build/restarts/selected.md")
    out.parent.mkdir(parents=True, exist_ok=True)
    passed = report(results, baseline, out)
    print(f"{passed} of {len(results)} cases pass; {out}")
    sys.exit(0 if passed == len(results) else 1)


if __name__ == "__main__":
    main()
