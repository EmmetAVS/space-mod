#!/usr/bin/env python3
"""One GameTest server per existing mod, side by side, and one with all four: the tests of namespace assy01mods.

Usage: mods.py [mod ...]     (create mekanism ae2 immersiveengineering all)
Needs `fetch_mods.py` and `./gradlew -p prototypes/ASSY-01 writeGameTestServerLaunch` first.
"""
import concurrent.futures, json, os, pathlib, re, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
JARS = {"create": ["create"], "mekanism": ["Mekanism"], "ae2": ["appliedenergistics2", "guideme"],
        "immersiveengineering": ["ImmersiveEngineering"]}
JARS["all"] = sum(JARS.values(), [])
MODS = {mod: mod for mod in JARS}
MODS["all"] = "create,mekanism,ae2,immersiveengineering"
launch = json.loads((ROOT / "build/gametest-launch.json").read_text())


def run(mod):
    directory = ROOT / "build/modruns" / mod
    shutil.rmtree(directory, ignore_errors=True)
    (directory / "mods").mkdir(parents=True)
    for name in JARS[mod]:
        found = list((ROOT / "build/mods").glob(name + "*.jar"))
        assert len(found) == 1, f"{name}: run fetch_mods.py"
        shutil.copy(found[0], directory / "mods")
    tmp = tempfile.gettempdir()
    command = [launch["java"], "-Xmx2G", f"-Djava.io.tmpdir={tmp}", f"-Djna.tmpdir={tmp}", f"-Dassy01.mod={MODS[mod]}"]
    command += launch["jvm"] + ["-Dneoforge.enabledGameTestNamespaces=assy01mods", "-cp", launch["classpath"],
                                launch["main"]] + launch["args"]
    with open(directory / "out.txt", "w") as out:
        code = subprocess.run(command, cwd=directory, stdout=out, stderr=subprocess.STDOUT, timeout=600).returncode
    text = (directory / "out.txt").read_text(errors="replace")
    lines = re.findall(r"(?:ASSY01 .*|.*GAME TESTS COMPLETE.*|.*required tests.*)", text)
    return f"== {mod} exit {code}\n" + "\n".join(line[:int(os.environ.get('CUT', '900'))] for line in lines)


with concurrent.futures.ThreadPoolExecutor(5) as pool:
    print("\n".join(pool.map(run, sys.argv[1:] or JARS)))
