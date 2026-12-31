"""`session run` with the stand-in in the game's place: drive.py <project.json> <option>..."""
import pathlib
import subprocess
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import launcher  # noqa: E402

STANDIN = {"command": [sys.executable, str(pathlib.Path(__file__).with_name("standin.py"))]}
launcher.build = lambda *a: {"server": STANDIN, "client": STANDIN}
launcher.environment = lambda project: dict(__import__("os").environ)
launcher.list_steps = lambda *a: ([{"number": n, "title": f"step {n}", "seconds": 1, "continues": False}
                                   for n in (1, 2)], None)
_popen = subprocess.Popen


def popen(command, *a, **k):  # no need to keep a computer awake for this
    return _popen([sys.executable, "-c", ""] if command[0] == "caffeinate" else command, *a, **k)


subprocess.Popen = popen
source = pathlib.Path(__file__).resolve().parents[1] / "session"
sys.argv = ["session", "--project", sys.argv[1], "run", "one", *sys.argv[2:]]
exec(compile(source.read_text(), str(source), "exec"), {"__name__": "__main__", "__file__": str(source)})
