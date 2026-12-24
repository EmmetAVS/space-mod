#!/usr/bin/env python3
"""One GameTest server per existing mod, side by side: every block of it taken out and put back."""
import concurrent.futures, json, pathlib, re, shutil, subprocess, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
JARS = {"create": ["create"], "mekanism": ["Mekanism"], "ae2": ["appliedenergistics2", "guideme"],
        "immersiveengineering": ["ImmersiveEngineering"], "minecraft": []}
launch = json.loads((ROOT / "build/gametest-launch.json").read_text())


def run(mod):
    d = ROOT / "build/modruns" / mod
    shutil.rmtree(d, ignore_errors=True)
    (d / "mods").mkdir(parents=True)
    for name in JARS[mod]:
        for jar in (ROOT / "build/mods").glob(name + "*.jar"):
            shutil.copy(jar, d / "mods")
    tmp = tempfile.gettempdir()
    # Without a mod: the tipping count instead.
    only = "tip" if mod == "minecraft" else "mods"
    command = [launch["java"], "-Xmx2G", f"-Djava.io.tmpdir={tmp}", f"-Djna.tmpdir={tmp}", f"-Dassy01.only={only}", f"-Dassy01.mod={mod}"]
    command += launch["jvm"] + ["-cp", launch["classpath"], launch["main"]] + launch["args"]
    with open(d / "out.txt", "w") as out:
        code = subprocess.run(command, cwd=d, stdout=out, stderr=subprocess.STDOUT, timeout=170).returncode
    lines = re.findall(r"ASSY01 (?:mod|cause|tip).*", (d / "out.txt").read_text(errors="replace"))
    return f"== {mod} exit {code}\n" + "\n".join(line[:900] for line in lines)


with concurrent.futures.ThreadPoolExecutor(5) as pool:
    print("\n".join(pool.map(run, sys.argv[1:] or JARS)))
