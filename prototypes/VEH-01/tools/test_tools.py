import asyncio
import io
import math
import pathlib
import random
import tempfile
import time
import unittest

import analyze
import delayproxy

HEADER = "time_ns,time_ms,partial_tick,view,own,cam_x,cam_y,cam_z,eye_x,eye_y,eye_z,crafts\n"


def craft(number, x, angle_deg=0.0, epoch=1, drawn=1, motion="linear"):
    half = math.radians(angle_deg) / 2
    return f"{number}:{x}:0:0:0:{math.sin(half)}:0:{math.cos(half)}:{epoch}:s1:{drawn}:{motion}"


class AnalyzeTest(unittest.TestCase):
    def write(self, rows):
        directory = pathlib.Path(tempfile.mkdtemp()) / "veh01-logs"
        directory.mkdir()
        path = directory / "run-PlayerA.csv"
        path.write_text(HEADER + "".join(rows))
        return path

    def rows(self, count, camera_x=lambda i: 2.5, other_x=lambda i: i * 0.4):
        for i in range(count):
            crafts = "|".join([craft(1, 0), craft(2, other_x(i))])
            yield f"{i * 10_000_000},0,0.5,first,1,{camera_x(i)},3.5,8.5,2.5,3.5,8.5,{crafts}\n"

    def test_steady_motion_has_no_shift_or_unevenness(self):
        frames = analyze.read(self.write(self.rows(200)))
        times = analyze.frame_times(frames)
        self.assertAlmostEqual(times["mean_ms"], 10.0)
        self.assertAlmostEqual(times["p99_ms"], 10.0)
        self.assertEqual(analyze.rider_shift(frames)["linear"]["max_m"], 0.0)
        self.assertLess(analyze.unevenness(frames, 2)["linear"]["max_m"], 1e-9)

    def test_shift_and_jump_are_found(self):
        path = self.write(self.rows(200,
                                    camera_x=lambda i: 2.8 if i == 100 else 2.5,
                                    other_x=lambda i: i * 0.4 + (1.0 if i == 120 else 0.0)))
        frames = analyze.read(path)
        self.assertAlmostEqual(analyze.rider_shift(frames)["linear"]["max_m"], 0.3)
        self.assertAlmostEqual(analyze.unevenness(frames, 2)["linear"]["max_m"], 1.0, delta=0.05)
        out = io.StringIO()
        analyze.report(path, out)
        self.assertIn("camera shift from seat max 0.3000 m", out.getvalue())
        self.assertEqual(analyze.rider_shift(frames)["linear"]["jumps"], 1)
        self.assertIn("1 over 1 cm", out.getvalue())

    def test_segments_split_on_epoch_and_skip_the_settling_time(self):
        frames = [{"time": i / 100, "crafts": analyze.parse_crafts(craft(2, i, epoch=1 if i < 150 else 2))}
                  for i in range(300)]
        runs = list(analyze.segments(frames, 2))
        self.assertEqual([len(r) for r in runs], [100, 100])

    def test_steady_turning_is_even_across_half_turns(self):
        frames = [{"time": i / 100, "crafts": analyze.parse_crafts(craft(2, 0, angle_deg=i, motion="spin_y"))}
                  for i in range(400)]
        self.assertLess(analyze.unevenness(frames, 2)["spin_y"]["max_deg"], 1e-4)

    def test_percentile_is_nearest_rank(self):
        self.assertEqual(analyze.percentile(range(1, 101), 99), 99)


class TrafficTest(unittest.TestCase):
    def test_bytes_are_averaged_inside_each_phase(self):
        lines = ["x VEH01_DEMO craft=1 phase=yaw time_ms=10000", "y VEH01_DEMO craft=1 phase=pitch time_ms=20000",
                 "z VEH01_DEMO craft=1 phase=end time_ms=30000"]
        lines = lines[:1] + ["q VEH01_DEMO craft=0 phase=perf_spin-2000 time_ms=40000",
                             "q VEH01_DEMO craft=0 phase=end time_ms=70000"] + lines[1:]
        phases = [p for p in analyze.demo_phases(lines) if p[0] == 1]
        self.assertEqual(phases, [(1, "yaw", 10.0, 20.0), (1, "pitch", 20.0, 30.0)])
        rows = [{"unix_second": str(s), "connection": "7", "direction": d, "bytes": "1000" if s < 20 else "3000",
                 "delay_ms": "0"} for s in range(8, 32) for d in ("to_client", "to_server")]
        self.assertEqual([t["bytes_per_second"] for t in analyze.traffic(phases, rows)], [1000.0, 3000.0])

    def test_server_lines_are_read_once_and_debug_logs_are_left_out(self):
        import gzip
        logs = pathlib.Path(tempfile.mkdtemp()) / "server" / "logs"
        logs.mkdir(parents=True)
        line = "[t] VEH01_DEMO craft=1 phase=still time_ms=1000\n"
        other = "[t] VEH01_METRIC perf label=spin-2000 mean_tick_ms=1.5 worst_tick_ms=2 ticks=600\n"
        (logs / "latest.log").write_text(line + "unrelated\n")
        (logs / "debug.log").write_text(line + other)
        with gzip.open(logs / "2026-12-15-1.log.gz", "wt") as file:
            file.write(line)
        self.assertEqual(analyze.server_lines(logs.parent.parent), [line])


class ProxyTest(unittest.TestCase):
    def test_accepts_connections_on_ipv6_loopback_too(self):
        import socket
        try:
            socket.socket(socket.AF_INET6).close()
            probe = socket.socket(socket.AF_INET6)
            probe.bind(("::1", 0))
            probe.close()
        except OSError:
            self.skipTest("no IPv6 loopback on this machine")

        async def run():
            async def echo(reader, writer):
                writer.write(await reader.read(1024))
                await writer.drain()
                writer.close()

            target = await asyncio.start_server(echo, "127.0.0.1", 0)
            proxy = None
            try:
                log = pathlib.Path(tempfile.mkdtemp()) / "proxy.csv"
                args = delayproxy.parser().parse_args(
                    ["--listen", "0", "--target", str(target.sockets[0].getsockname()[1]),
                     "--delay-ms", "0", "--log", str(log)])
                ready = asyncio.get_running_loop().create_future()
                proxy = asyncio.create_task(delayproxy.serve(args, ready))
                port = await ready
                # The same port answers on both loopback addresses.
                for host in ("127.0.0.1", "::1"):
                    reader, writer = await asyncio.open_connection(host, port)
                    writer.write(b"hi")
                    await writer.drain()
                    self.assertEqual(await asyncio.wait_for(reader.readexactly(2), 5), b"hi", host)
                    writer.close()
            finally:
                if proxy is not None:
                    proxy.cancel()
                    try:
                        await proxy
                    except asyncio.CancelledError:
                        pass
                target.close()
                await target.wait_closed()

        asyncio.run(run())

    def test_release_keeps_order_and_stays_within_jitter(self):
        rng = random.Random(1)
        previous = 0.0
        for i in range(1000):
            now = i * 0.001
            release = delayproxy.release_time(now, previous, 100, 30, rng)
            self.assertGreaterEqual(release, previous)
            self.assertGreaterEqual(release, now + 0.070 - 1e-9)
            self.assertLessEqual(release, now + 0.130 + 1e-9)
            previous = release

    def test_forwards_bytes_in_order_with_delay_and_counts_them(self):
        async def run():
            async def echo(reader, writer):
                while data := await reader.read(1024):
                    writer.write(data)
                    await writer.drain()
                writer.close()

            target = await asyncio.start_server(echo, "127.0.0.1", 0)
            log = pathlib.Path(tempfile.mkdtemp()) / "proxy.csv"
            args = delayproxy.parser().parse_args(
                ["--listen", "0", "--target", str(target.sockets[0].getsockname()[1]),
                 "--delay-ms", "50", "--jitter-ms", "10", "--log", str(log)])
            ready = asyncio.get_running_loop().create_future()
            proxy = asyncio.create_task(delayproxy.serve(args, ready))
            reader, writer = await asyncio.open_connection("127.0.0.1", await ready)
            began = time.monotonic()
            for part in (b"abc", b"def", b"ghi"):
                writer.write(part)
                await writer.drain()
            echoed = await asyncio.wait_for(reader.readexactly(9), 5)
            took = time.monotonic() - began
            writer.close()
            await asyncio.sleep(0.2)
            proxy.cancel()
            try:
                await proxy
            except asyncio.CancelledError:
                pass
            target.close()
            return echoed, took, log.read_text().splitlines()

        echoed, took, lines = asyncio.run(run())
        self.assertEqual(echoed, b"abcdefghi")
        self.assertGreaterEqual(took, 0.079)
        totals = {}
        for line in lines[1:]:
            _, _, direction, size, _, _ = line.split(",")
            totals[direction] = totals.get(direction, 0) + int(size)
        self.assertEqual(totals, {"to_server": 9, "to_client": 9})


if __name__ == "__main__":
    unittest.main()
