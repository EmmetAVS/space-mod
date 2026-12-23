"""Tests of the session tools on made-up recordings: python3 -m unittest discover -s tools"""

import os
import tempfile
import unittest

import analyze
import delayproxy
import restarts

START = 1_800_000_000_000_000


def frames(jump_at=None, shift_at=None):
    """A rider in craft a, with craft b passing; 60 frames a second."""
    out = []
    for i in range(120):
        x = 100.0 + (100_000.0 if shift_at is not None and i >= shift_at else 0.0)
        a = (x, 64.0, 100.0)
        b = (x - 10.0 + i / 12.0, 64.0, 100.0)
        if jump_at is not None and i >= jump_at:
            b = (b[0] + 1.0, b[1], b[2])
        out.append({"wall": START + i * 16_667, "camera": (x, 65.0, 100.0), "first_person": True, "own": "a",
                    "eye": (x, 65.0, 100.0), "crafts": {"a": a, "b": b}})
    return out


class AnalysisTest(unittest.TestCase):
    def test_a_shift_of_everything_is_no_jump(self):
        self.assertLess(max(m for _, _, m in analyze.jumps(frames(shift_at=60))), 1e-3)

    def test_something_left_behind_is_a_jump(self):
        self.assertAlmostEqual(1.0, max(m for _, _, m in analyze.jumps(frames(jump_at=60))), places=2)

    def test_only_the_own_craft_and_the_seat_are_faults(self):
        events = [(START + 10, "removed", "craft=b"), (START + 20, "removed", "craft=a"),
                  (START + 30, "seat", "player=x")]
        self.assertEqual(["removed own craft", "seat player=x"],
                         analyze.disturbances(events, frames(), START, START + 1_000_000))


class NotesTest(unittest.TestCase):
    def test_a_seated_player_that_is_not_ticked_is_found(self):
        def seated(ticking):
            out = []
            for i in range(600):  # 10 s at 60 frames a second
                tick = str(i // 3 if ticking else 7)
                out.append({"wall": START + i * 16_667, "seated": True, "player_tick": tick})
            return out

        middle, low = analyze.seated_ticks(seated(True))
        self.assertGreaterEqual(middle, 18)
        self.assertEqual(low, 0)
        middle, low = analyze.seated_ticks(seated(False))
        self.assertEqual(middle, 1)
        self.assertGreaterEqual(low, 5)
        self.assertIsNone(analyze.seated_ticks(seated(True)[:100]))
        self.assertIsNone(analyze.seated_ticks([{"wall": START, "seated": False, "player_tick": "1"}]))

    def test_an_entity_event_is_named_without_its_place_and_reason(self):
        with tempfile.TemporaryDirectory() as directory:
            path = os.path.join(directory, "events.csv")
            with open(path, "w") as file:
                file.write("wall_us,type,details\n")
                file.write("5,removed,craft=a;at=1.0 2.0 3.0;chunk_loaded=true;reason=DISCARDED\n")
                file.write("6,shift,coordinated=true;shift=1 2 3\n")
            self.assertEqual(analyze.client_events(path),
                             [(5, "removed", "craft=a"), (6, "shift", "coordinated=true;shift=1 2 3")])

    def test_a_recording_cut_in_the_middle_of_a_line_is_read_up_to_it(self):
        with tempfile.TemporaryDirectory() as directory:
            path = os.path.join(directory, "client.csv")
            header = ("wall_us,display_us,partial,first_person,cam_x,cam_y,cam_z,own,seat,eye_x,eye_y,eye_z,"
                      "crafts,players,p_tick")
            with open(path, "w") as file:
                file.write(header + "\n")
                file.write("1,2,0.5,0,1.0,2.0,3.0,,,,,,,,7\n")
                file.write("3,4,0.5,0,1.0")  # cut here
            self.assertEqual(len(analyze.client_frames(path)), 1)

    def test_chat_notes_are_listed_with_their_step_and_time(self):
        steps = [{"start_wall_us": str(START), "end_wall_us": str(START + 10_000_000)}]
        events = [{"type": "mark", "wall_us": str(START), "details": "player=a;step=1"},
                  {"type": "note", "wall_us": str(START + 2_500_000),
                   "details": "player=PlayerB;step=1;text=it jumped, then a=b"}]
        self.assertEqual([["PlayerB", "1", "2.5", "it jumped, then a=b"]], analyze.notes(steps, events))


def flight(delay_us, shift_tick=None):
    """The server's record of two craft, b passing a at 5 m/s with a turn, and frames drawn late. From
    ``shift_tick`` the whole region is 100,000 blocks away: a transfer."""
    def place(name, t):
        s = t / 1e6
        x = 100_000.0 if shift_tick is not None and t >= shift_tick * 50_000 else 0.0
        return (x + 100.0, 64.0, 100.0) if name == "a" else (x + 90.0 + 5.0 * s, 64.0 + 0.2 * s * s, 100.0)

    series = {"a": analyze.Series(), "b": analyze.Series()}
    for tick in range(200):
        region = "q" if shift_tick is not None and tick >= shift_tick else "p"
        for name in "ab":
            series[name].add(tick * 50_000, place(name, tick * 50_000), region)
    frames = []
    for i in range(400):
        t = 1_000_000 + i * 16_667
        frames.append({"wall": START + t, "time": t,
                       "crafts": {name: place(name, t - delay_us) for name in "ab"}})
    return series, frames


class ResidualTest(unittest.TestCase):
    def test_recovers_a_known_delay(self):
        series, frames = flight(150_000)
        delay, rms, worst, count = analyze.fit_delay(frames, series)
        self.assertEqual(150, delay)
        self.assertLess(worst, 1e-3)

    def test_a_transfer_of_the_whole_region_is_no_error(self):
        series, frames = flight(100_000, shift_tick=80)
        self.assertLess(max(v for v in (analyze.residual(f, series, 100) for f in frames) if v is not None), 1e-3)

    def test_a_craft_drawn_out_of_place_is(self):
        series, frames = flight(100_000)
        x, y, z = frames[50]["crafts"]["b"]
        frames[50]["crafts"]["b"] = (x + 0.5, y, z)
        self.assertAlmostEqual(0.5, analyze.residual(frames[50], series, 100), places=3)

    def test_a_removal_is_reported_with_its_length(self):
        events = [(START, "removed", "craft=a"), (START + 1_000_000, "added", "craft=a"),
                  (START + 10, "added", "player=x")]
        self.assertEqual(["own craft removed, back after 1.00 s", "another player added"],
                         analyze.presence(events, START, START + 2_000_000, {"a"}))


class LogTest(unittest.TestCase):
    def test_a_line_cut_by_a_killed_server_is_left_out(self):
        header = "wall_us,t_us,tick,region,member,native_x,native_y,native_z,error_m,ticking,seats,running\n"
        good = "1,2,3,r,m,0,0,0,0.0,1,,1\n"
        with tempfile.TemporaryDirectory() as directory:
            with open(os.path.join(directory, "server-session.csv"), "w") as out:
                out.write(header + good + "1,2,3,r,ff" + good + "1,2,3,r\n" + good.replace("1,2,3", "4,5,6"))
            errors, shared = analyze.read_server(directory)[:2]
        self.assertEqual(2, len(errors))
        self.assertEqual(0, shared)


class ProxyTest(unittest.TestCase):
    def test_delayed_data_never_overtakes(self):
        self.assertEqual(5.0, delayproxy.release_time(1.0, 5.0, 100, 0))
        self.assertAlmostEqual(1.1, delayproxy.release_time(1.0, 0.0, 100, 0))


class RestartsTest(unittest.TestCase):
    def test_every_transfer_is_interrupted_at_every_boundary(self):
        cases = restarts.cases()
        self.assertEqual(len(cases), len(set(cases)))
        for procedure, kind in restarts.TRANSFERS:
            for step in restarts.STEPS:
                modes = {m for p, k, s, m in cases if (p, k, s) == (procedure, kind, step)}
                self.assertLessEqual({"orderly", "abrupt"}, modes)

    def test_a_case_passes_only_with_every_part(self):
        found = {part: "" for part in restarts.PARTS}
        self.assertTrue(restarts.verdict({"found": found}))
        self.assertFalse(restarts.verdict({"found": found | {"seats": "lost"}}))
        self.assertFalse(restarts.verdict({"error": "did not run"}))


if __name__ == "__main__":
    unittest.main()
