"""The tool with the real game, on a tiny mod that has nothing of this repository but the Gradle wrapper."""
import concurrent.futures
import json
import pathlib
import shutil
import subprocess
import sys
import tempfile
import unittest

TOOL = pathlib.Path(__file__).resolve().parents[1]
OTHER = TOOL / "tests/other-mod/sessions"


def session(*arguments):
    return subprocess.run([sys.executable, str(TOOL / "session"), "--project", str(OTHER / "project.json"), *arguments],
                          capture_output=True, text=True, timeout=500)


class OnATinyMod(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        """Everything at the same time; the builds wait for each other by themselves."""
        def failing(step, last):
            return session("run", "broken", "--headless", "--json", "--step", step, "--last", last)

        with concurrent.futures.ThreadPoolExecutor() as pool:
            jobs = {"hold": pool.submit(session, "run", "hold", "--headless", "--json"),
                    "check": pool.submit(failing, "1", "1"), "throw": pool.submit(failing, "2", "2"),
                    "die": pool.submit(failing, "3", "4"), "wrong": pool.submit(session, "check", "wrong")}
            cls.done = {name: job.result() for name, job in jobs.items()}
        cls.runs = {}
        for name, done in cls.done.items():
            if name != "wrong":
                cls.runs[name] = json.loads(done.stdout.splitlines()[-1])

    @classmethod
    def tearDownClass(cls):
        for run in cls.runs.values():
            directory = pathlib.Path(run["run"])
            shutil.rmtree(directory, ignore_errors=True)
            shutil.rmtree(OTHER / "work" / directory.name, ignore_errors=True)

    def summary(self, name, status):
        self.assertEqual(status, self.done[name].returncode, self.done[name].stdout + self.done[name].stderr)
        return pathlib.Path(self.runs[name]["summary"]).read_text()

    def test_a_player_holds_the_mods_item(self):
        self.assertIn("1 ok", self.summary("hold", 0))

    def test_a_failed_check(self):
        self.assertIn("one is two (it is one)", self.summary("check", 1))

    def test_a_step_that_throws(self):
        text = self.summary("throw", 1)
        self.assertIn("tinymod:nothing", text)
        self.assertIn("Broken.java:", text)

    def test_a_server_that_dies(self):
        text = self.summary("die", 1)
        self.assertIn("ended unexpectedly (exit status 9)", text)
        self.assertIn("step 4", text)

    def test_programs_have_ended(self):
        for name, run in self.runs.items():
            for program in json.loads((pathlib.Path(run["run"]) / "run.json").read_text())["programs"]:
                self.assertIsNotNone(program["exit"], name)

    def test_mistakes_are_reported_with_file_and_line(self):
        self.assertEqual(1, self.done["wrong"].returncode)
        self.assertRegex(self.done["wrong"].stdout, r"Wrong\.java:6: .*cannot find symbol")

    def test_the_tool_names_no_mod_of_this_repository(self):
        mod = json.loads((TOOL.parents[1] / "sessions/project.json").read_text())["mod"]
        found = [str(f) for f in TOOL.rglob("*") if f.is_file() and not {"work", "runs", "build"} & set(f.parts)
                 and mod in f.read_text(errors="replace").lower()]
        self.assertEqual([], found)


class New(unittest.TestCase):
    def test_a_new_session_runs(self):
        name = "fresh"
        shutil.rmtree(OTHER / name, ignore_errors=True)
        self.addCleanup(shutil.rmtree, OTHER / name, True)
        self.assertEqual(0, session("new", name).returncode)
        self.assertEqual(2, session("new", name).returncode)
        done = session("run", name, "--headless", "--json")
        run = json.loads(done.stdout.splitlines()[-1])
        self.assertEqual(0, done.returncode, run)
        shutil.rmtree(run["run"])


if __name__ == "__main__":
    unittest.main()
