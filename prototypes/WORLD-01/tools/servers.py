"""Starts the prototype's servers without Gradle, from what `writeServerLaunch` wrote."""
import json
import pathlib
import signal
import subprocess
import tempfile
import time

ROOT = pathlib.Path(__file__).resolve().parents[1]


# For servers whose times are not looked at: most of such a short run would go into optimising code that hardly runs.
LIGHT = ["-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"]


def command(kind, properties, memory="1G", light=True):
    """kind: "server" or "gametest"."""
    launch = json.loads((ROOT / f"build/launch/{kind}.json").read_text())
    temporary = tempfile.gettempdir()
    out = [launch["java"], f"-Xmx{memory}", f"-Djava.io.tmpdir={temporary}", f"-Djna.tmpdir={temporary}"]
    out += LIGHT if light else []
    out += [a for a in launch["jvm"] if a != "-Duser.variant" and not a.startswith(("-Xmx", "-Djava.io.tmpdir"))]
    out += [f"-D{key}={value}" for key, value in properties.items()]
    return out + ["-cp", launch["classpath"], launch["main"]] + launch["args"]


BROKEN_TERRAIN = "Minecraft's light engine died"


def run(kind, directory, properties, timeout, memory="1G", light=True):
    """Runs one server in `directory` to its end and returns its exit code; its output is in server.out.

    One that takes too long is made to write what its threads are doing, then killed, and gives "timeout". One whose
    light engine died (a race inside Minecraft: LinearPalette is read while another thread adds to it) makes no more
    terrain and cannot stop either; it is killed at once and gives BROKEN_TERRAIN.
    """
    start = time.monotonic()
    with open(directory / "server.out", "ab") as out:
        process = subprocess.Popen(command(kind, properties, memory, light), cwd=directory, stdin=subprocess.DEVNULL,
                                   stdout=out, stderr=subprocess.STDOUT)
        try:
            while time.monotonic() - start < timeout:
                try:
                    return process.wait(2)
                except subprocess.TimeoutExpired:
                    if "MissingPaletteEntryException" in (directory / "server.out").read_text(errors="replace"):
                        return BROKEN_TERRAIN
            process.send_signal(signal.SIGQUIT)
            time.sleep(3)
            return "timeout"
        finally:
            process.kill()
            process.wait()
