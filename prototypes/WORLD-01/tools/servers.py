"""Starts the prototype's servers without Gradle, from what `writeServerLaunch` wrote."""
import json
import pathlib
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]


def command(kind, properties, memory="1G"):
    """kind: "server" or "gametest"."""
    launch = json.loads((ROOT / f"build/launch/{kind}.json").read_text())
    temporary = tempfile.gettempdir()
    out = [launch["java"], f"-Xmx{memory}", f"-Djava.io.tmpdir={temporary}", f"-Djna.tmpdir={temporary}"]
    out += [a for a in launch["jvm"] if a != "-Duser.variant" and not a.startswith(("-Xmx", "-Djava.io.tmpdir"))]
    out += [f"-D{key}={value}" for key, value in properties.items()]
    return out + ["-cp", launch["classpath"], launch["main"]] + launch["args"]


def run(kind, directory, properties, timeout, memory="1G"):
    """Runs one server in `directory` to its end and returns its exit code; its output is in server.out."""
    with open(directory / "server.out", "ab") as out:
        return subprocess.run(command(kind, properties, memory), cwd=directory, stdin=subprocess.DEVNULL, stdout=out,
                              stderr=subprocess.STDOUT, timeout=timeout).returncode
