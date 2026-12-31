"""What the launcher does when a program fails to start, crashes, hangs or is interrupted; the proxy; the windows."""
import json
import os
import pathlib
import random
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest

TESTS = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(TESTS.parent))
import delayproxy  # noqa: E402
import launcher  # noqa: E402


def alive(pid):
    until = time.monotonic() + 3  # what has just been killed may still wait to be collected
    while time.monotonic() < until:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return False
        time.sleep(0.05)
    return True


class Launching(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.home = pathlib.Path(temporary.name).resolve()
        (self.home / "one").mkdir()
        (self.home / "one/session.json").write_text(json.dumps({"session": "x.X", "players": ["PlayerA"]}))
        (self.home / "project.json").write_text(json.dumps({"mod": "m", "versions": {"moddev": "1", "neoforge": "1"},
                                                            "root": "."}))

    def start(self, mode, *options, stall=60):
        return subprocess.Popen([sys.executable, str(TESTS / "drive.py"), str(self.home / "project.json"), *options],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                env={**os.environ, "STANDIN": mode, "SESSION_STALL_SECONDS": str(stall)})

    def finish(self, child, status):
        out, _ = child.communicate(timeout=60)
        self.assertEqual(status, child.returncode, out)
        self.assertLessEqual(len(out.splitlines()), 30)
        run = next((self.home / "runs").iterdir())
        pids = [int(p) for p in (run / "pids").read_text().split()]
        self.assertTrue(pids)
        self.assertEqual([], [p for p in pids if alive(p)], "still running")
        return out, (run / "summary.md").read_text(), run

    def play(self, mode, status, *options, **how):
        return self.finish(self.start(mode, *(options or ["--headless"]), **how), status)

    def test_good(self):
        out, summary, _ = self.play("good", 0)
        self.assertIn("Result: all well", out)
        self.assertIn("complete", summary)

    def test_a_failed_check(self):
        out, summary, run = self.play("bad-check", 1)
        self.assertIn("it works", summary)
        self.assertIn(f"session query {run.name} problems", out.splitlines()[-1])

    def test_the_server_does_not_start(self):
        _, summary, _ = self.play("crash-at-start", 1)
        self.assertIn("ended unexpectedly (exit status 1)", summary)

    def test_the_session_cannot_start(self):
        out, _, _ = self.play("cannot-start", 2)
        self.assertIn("there is no class X", out)

    def test_the_server_crashes(self):
        _, summary, _ = self.play("crash", 1)
        self.assertIn("ended unexpectedly", summary)
        self.assertIn("step 1 step 1 did not run to its end", summary)

    def test_the_server_hangs_and_ignores_being_stopped(self):
        _, summary, _ = self.play("hang", 1, stall=1.5)
        self.assertIn("no progress", summary)

    def test_a_client_crashes(self):
        _, summary, _ = self.play("client-crash", 1, "--unattended")
        self.assertIn("PlayerA's game ended before the session did", summary)

    def test_a_restart_goes_on_with_the_next_step(self):
        _, summary, run = self.play("restart", 0)
        self.assertEqual(2, len(json.loads((run / "run.json").read_text())["programs"]))
        self.assertIn("| 2 step 2 |", summary)

    def test_interrupted(self):
        for signum in (signal.SIGINT, signal.SIGTERM):
            with self.subTest(signum):
                shutil.rmtree(self.home / "runs", ignore_errors=True)
                child = self.start("interrupted", "--unattended")
                until = time.monotonic() + 30
                while time.monotonic() < until and not (
                        list((self.home / "runs").glob("*/pids"))
                        and len(next((self.home / "runs").glob("*/pids")).read_text().split()) >= 4):
                    time.sleep(0.05)
                child.send_signal(signum)
                _, summary, _ = self.finish(child, 1)
                self.assertIn("interrupted", summary)

    def test_shares(self):
        steps = [{"number": n + 1, "seconds": s, "continues": c}
                 for n, (s, c) in enumerate([(60, False), (10, False), (10, True), (30, False), (5, False)])]
        self.assertEqual([[1, 5], [2, 3, 4]], launcher.shares(steps, [1, 2, 3, 4, 5], 2))
        self.assertEqual([2, 3], launcher.choose(steps, 3, 3))
        with self.assertRaises(launcher.Problem):
            launcher.choose(steps, 6, None)

    def test_other_mods_are_downloaded_once_and_checked(self):
        import hashlib
        import http.server
        data, asked = b"a mod", []

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                asked.append(self.path)
                self.send_response(200)
                self.end_headers()
                self.wfile.write(data)

            def log_message(self, *a):
                pass

        server = http.server.HTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        project = launcher.Project(self.home / "project.json")
        mod = {"url": f"http://127.0.0.1:{server.server_port}/some.jar", "sha256": hashlib.sha256(data).hexdigest()}
        for _ in range(2):
            jar, = launcher.fetch_mods(project, "one", {"mods": [mod]})
            self.assertEqual(data, jar.read_bytes())
        self.assertEqual(1, len(asked))
        with self.assertRaisesRegex(launcher.Problem, "not the file"):
            launcher.fetch_mods(project, "one", {"mods": [{**mod, "sha256": "0" * 64}]})
        with self.assertRaisesRegex(launcher.Problem, "needs its sha256"):
            launcher.fetch_mods(project, "one", {"mods": [{"url": mod["url"]}]})


class Delays(unittest.TestCase):
    def test_order_is_kept_whatever_the_jitter(self):
        rng, previous = random.Random(1), 0.0
        for i in range(500):
            at = delayproxy.release_time(i / 1000, previous, 100, 80, rng)
            self.assertGreaterEqual(at, previous)
            self.assertLessEqual(at, max(previous, i / 1000 + 0.18))
            previous = at

    def test_whoever_changes_the_delay_need_not_wait_for_the_answer(self):
        proxy = delayproxy.Proxy(1, ["A"], 0, 0).start()
        self.addCleanup(proxy.stop)
        wrong = []
        proxy.loop.call_soon_threadsafe(proxy.loop.set_exception_handler, lambda loop, what: wrong.append(what))
        for _ in range(20):
            with socket.create_connection(("127.0.0.1", proxy.control)) as c:
                c.sendall(b"delay 7 0\n")
                c.recv(1)
        time.sleep(0.2)
        self.assertEqual(7, proxy.delay_ms)
        self.assertEqual([], wrong)

    def test_forwarding_counting_and_changing_the_delay(self):
        echo = socket.create_server(("127.0.0.1", 0))
        self.addCleanup(echo.close)

        def serve():
            peer, _ = echo.accept()
            with peer:
                while data := peer.recv(65536):
                    peer.sendall(data)

        threading.Thread(target=serve, daemon=True).start()
        rows = []
        proxy = delayproxy.Proxy(echo.getsockname()[1], ["A", "B"], 40, 0, lambda *r: rows.append(r)).start()
        self.addCleanup(proxy.stop)
        self.assertNotEqual(proxy.ports["A"], proxy.ports["B"])
        with socket.create_connection(("127.0.0.1", proxy.ports["A"])) as s:
            def there_and_back():
                at = time.monotonic()
                s.sendall(b"x" * 1000)
                got = 0
                while got < 1000:
                    got += len(s.recv(65536))
                return time.monotonic() - at
            slow = there_and_back()
            self.assertGreaterEqual(slow, 0.08)
            with socket.create_connection(("127.0.0.1", proxy.control)) as c:
                c.sendall(b"delay 0 0\n")
                self.assertEqual(b"ok\n", c.recv(100))
                c.sendall(b"nonsense\n")
                self.assertIn(b"error", c.recv(100))
            self.assertLess(there_and_back(), 0.04)
            time.sleep(1.2)
        self.assertEqual(2000, sum(r[2] for r in rows if r[:2] == ("A", "to_server")))
        self.assertEqual(2000, sum(r[2] for r in rows if r[:2] == ("A", "to_client")))


class WindowPlaces(unittest.TestCase):
    # x, y, width, height of the usable area: a notebook, a common one, a wide one, one to the left of the first.
    DISPLAYS = [(0, 33, 1512, 949), (0, 25, 1920, 1055), (0, 25, 3440, 1415), (-2560, 25, 2560, 1415), (0, 25, 1280, 695)]
    FRAME = (0, 28, 0, 0)

    def test_windows_are_on_the_display_and_do_not_cover_each_other(self):
        cases = [(n, i, *d, *self.FRAME) for d in self.DISPLAYS for n in (1, 2, 3, 4) for i in range(n)]
        java = pathlib.Path(launcher.java_home()) / "bin/java"
        done = subprocess.run([java, TESTS.parent / "src/main/java/session/client/Windows.java",
                               *(str(v) for case in cases for v in case)], capture_output=True, text=True, check=True)
        places = {case: tuple(map(int, line.split())) for case, line in zip(cases, done.stdout.splitlines(), strict=True)}
        for display in self.DISPLAYS:
            x, y, width, height = display
            for n in (1, 2, 3, 4):
                outer = []
                for i in range(n):
                    a, b, w, h = places[(n, i, *display, *self.FRAME)]
                    outer.append((a, b - 28, a + w, b + h))
                for left, top, right, bottom in outer:
                    self.assertTrue(x <= left < right <= x + width and y <= top < bottom <= y + height, (display, n))
                for i, p in enumerate(outer):
                    for q in outer[:i]:
                        self.assertTrue(p[0] >= q[2] or q[0] >= p[2] or p[1] >= q[3] or q[1] >= p[3], (display, n))
                if n == 1:
                    self.assertEqual((x, y, x + width, y + height), outer[0])
                if n == 2:
                    self.assertEqual(width // 2, outer[0][2] - outer[0][0])
                    self.assertEqual(min(height, width // 2 * 3 // 4), outer[0][3] - outer[0][1])


if __name__ == "__main__":
    unittest.main()
