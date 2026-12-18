"""Tests of the session tools on made-up recordings: python3 -m unittest discover -s tools"""

import asyncio
import csv
import os
import tempfile
import unittest

import analyze
import delayproxy

A, B = "craft-a", "craft-b"
START = 1_800_000_000_000_000


def place(name, wall):
    """B moves past A at 5 m/s with a turn, so that only the right delay fits."""
    s = (wall - START) / 1e6
    return (100.0, 64.0, 100.0) if name == A else (90.0 + 5.0 * s, 64.0 + 0.2 * s * s, 100.0)


def universe(wall):
    """The server's universe time at a wall time; here it runs at the ordinary pace."""
    return wall - START + 7_000_000


def server_rows(seconds):
    for tick in range(int(seconds * 20)):
        wall = START + tick * 50_000
        for name in (A, B):
            x, y, z = place(name, wall)
            yield {"wall_us": wall, "t_us": universe(wall), "member": name, "native_x": x, "native_y": y, "native_z": z,
                   "error_m": 0.00001, "ticking": 1, "running": 1}


def frames(delay_us, jump_at=None, seconds=8):
    out = []
    for i in range(int(seconds * 60)):
        wall = START + 500_000 + i * 16_667
        crafts = {name: place(name, wall - delay_us) for name in (A, B)}
        if jump_at is not None and i == jump_at:
            x, y, z = crafts[B]
            crafts[B] = (x + 1.0, y, z)
        out.append({"wall": wall, "time": universe(wall), "camera": (100.0, 65.0, 100.0), "first_person": True,
                    "eye": (100.0, 65.0, 100.0), "crafts": crafts})
    return out


def series():
    out = {A: analyze.Series(), B: analyze.Series()}
    for row in server_rows(12):
        out[row["member"]].add(row["t_us"], (row["native_x"], row["native_y"], row["native_z"]))
    return out


class AnalysisTest(unittest.TestCase):
    def test_recovers_a_known_delay(self):
        fit = analyze.fit_delay(frames(150_000), series(), (A, B))
        self.assertEqual(150, fit["delay_ms"])
        self.assertTrue(fit["determined"])
        self.assertLess(fit["max_m"], 0.01)

    def test_leaves_sped_up_time_out_of_the_fit(self):
        fit = analyze.fit_delay(frames(150_000), series(), (A, B), lambda wall: wall < START + 4_000_000)
        self.assertEqual(150, fit["delay_ms"])
        self.assertGreater(fit["unsteady"], 100)
        clock = analyze.Clock([(START + i * 50_000, i * (50_000 if i < 40 else 500_000)) for i in range(80)])
        self.assertTrue(clock.steady(START + 1_000_000))
        self.assertFalse(clock.steady(START + 3_000_000))

    def test_measures_only_the_frames_at_the_kicked_speed(self):
        # B moves at 5 m/s at first and faster later, past the tolerance.
        moving = analyze.at_kick_speed(frames(150_000), series(), (A, B), 5.0)
        self.assertTrue(10 < len(moving) < len(frames(150_000)))
        rms, largest, delay, count = analyze.best_delay(moving, series(), (A, B))
        self.assertEqual(150, delay)
        self.assertLess(largest, 0.01)

    def test_reports_a_one_frame_jump_in_its_window_only(self):
        values = analyze.jumps(frames(150_000, jump_at=300))
        wall = frames(150_000)[300]["wall"]
        self.assertGreater(analyze.window_max(values, wall - 200_000, wall + 2_000_000), 0.9)
        self.assertLess(analyze.window_max(values, wall - 2_200_000, wall - 200_000), 0.01)

    def test_reports_removals_and_seat_changes(self):
        events = [(START, "removed", "craft=x"), (START + 10, "mark", "step=1"), (START + 9_000_000, "seat", "p")]
        self.assertEqual(["removed craft=x"], analyze.disturbances(events, START - 1, START + 1_000_000))

    def test_writes_a_report_from_a_session_directory(self):
        with tempfile.TemporaryDirectory() as directory:
            def write(name, header, body):
                with open(os.path.join(directory, name), "w", newline="") as file:
                    writer = csv.DictWriter(file, header)
                    writer.writeheader()
                    writer.writerows(body)

            write("server-session.csv", ["wall_us", "t_us", "member", "native_x", "native_y", "native_z", "error_m",
                                         "ticking", "running"], server_rows(12))
            recentre = START + 5_500_000
            write("events-session.csv", ["wall_us", "type", "details"], [
                {"wall_us": recentre, "type": "recentre", "details": "cause=command;coordinated=false;shift=16 0 0;"
                 "floating=0;states_identical=true;pairwise_change_m=0.0;seats_same=true"},
                {"wall_us": START + 2_000_000, "type": "kick", "details": "member=x;velocity=1 0 0"}])
            write("proxy.csv", ["unix_second", "connection", "direction", "bytes"],
                  [{"unix_second": recentre // 10**6, "connection": c, "direction": "to_client", "bytes": n}
                   for c, n in ((1, 800), (2, 600))])
            write("session-summary.csv", ["step", "slug", "attempt", "start_wall_us", "end_wall_us", "outcome",
                                          "rating_A", "rating_B", "marks"],
                  [{"step": 1, "slug": "pair", "attempt": 1, "start_wall_us": START, "end_wall_us": START + 10**7,
                    "outcome": "done", "rating_A": 4, "rating_B": "", "marks": 0}])
            write("client-PlayerA-step01-pair-1.csv",
                  ["wall_us", "display_us", "first_person", "cam_x", "cam_y", "cam_z", "eye_x", "eye_y", "eye_z", "crafts"],
                  [{"wall_us": f["wall"], "display_us": f["time"], "first_person": 1, "cam_x": 100, "cam_y": 65, "cam_z": 100, "eye_x": 100,
                    "eye_y": 65, "eye_z": 100.005,
                    "crafts": "|".join("%s:%r:%r:%r" % ((n,) + p) for n, p in f["crafts"].items())}
                   for f in frames(150_000)])
            write("client-PlayerA-step01-pair-1-events.csv", ["wall_us", "type", "details"],
                  [{"wall_us": recentre + 100_000, "type": "removed", "details": "craft=craft-b"}])
            self.assertEqual(0, analyze.main([directory]))
            with open(os.path.join(directory, "analysis.md")) as file:
                report = file.read()
            self.assertIn("| step01-pair-1 | PlayerA | 60 | 150 |", report)
            self.assertIn("A removed craft=craft-b", report)
            self.assertIn("0.0050", report)
            self.assertIn("0+0 / 400+300 / 0+0", report)


class ProxyTest(unittest.TestCase):
    def test_release_time_keeps_order(self):
        self.assertEqual(5.0, delayproxy.release_time(1.0, 5.0, 100, 0))
        self.assertAlmostEqual(1.1, delayproxy.release_time(1.0, 0.0, 100, 0))

    def test_control_port_changes_the_delay(self):
        async def run(log):
            args = delayproxy.parser().parse_args(["--listen", "0", "--control", "0", "--log", log])
            ready = asyncio.get_running_loop().create_future()
            proxy = asyncio.create_task(delayproxy.serve(args, ready))
            _, control = await ready
            reader, writer = await asyncio.open_connection("127.0.0.1", control)
            writer.write(b"delay 100 30\n")
            self.assertEqual(b"ok\n", await reader.readline())
            writer.write(b"nonsense\n")
            self.assertTrue((await reader.readline()).startswith(b"error"))
            writer.close()
            proxy.cancel()
            await asyncio.gather(proxy, return_exceptions=True)
            return args.delay_ms, args.jitter_ms

        with tempfile.TemporaryDirectory() as directory:
            self.assertEqual((100, 30), asyncio.run(run(os.path.join(directory, "proxy.csv"))))


if __name__ == "__main__":
    unittest.main()
