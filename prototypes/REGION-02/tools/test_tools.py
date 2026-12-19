"""Tests of the session tools on made-up recordings: python3 -m unittest discover -s tools"""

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
