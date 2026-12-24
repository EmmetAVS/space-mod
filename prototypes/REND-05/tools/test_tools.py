"""Tests of the session's analysis on invented recordings with known faults.

Run: python3 -m unittest discover -s prototypes/REND-05/tools
"""

import csv
import math
import os
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import analyze  # noqa: E402

RADIUS = 6_771_000.0
SPEED = math.sqrt(analyze.EARTH_MU / RADIUS)
RATE = SPEED / RADIUS
T0 = 10_000_000
WALL = 1_000_000_000
OWN, OTHER = "own-craft", "other-craft"
WIDTH, HEIGHT = 1920, 1080
CAMERA_OFFSET = (0.0, 2.0, 0.0)


def circular(t, ahead):
    """A state on the circular equatorial orbit, `ahead` metres in front, at universe time t."""
    angle = RATE * (t - T0) / 1e6 + ahead / RADIUS
    return ((RADIUS * math.cos(angle), RADIUS * math.sin(angle), 0.0),
            (-SPEED * math.sin(angle), SPEED * math.cos(angle), 0.0))


def clip_matrix():
    """A perspective looking along native -z, column by column."""
    f = 1 / math.tan(math.radians(35))
    m = [0.0] * 16
    m[0] = f * HEIGHT / WIDTH
    m[5] = f
    m[10] = -1.0
    m[14] = -0.1
    m[11] = -1.0
    return m


class Recording:
    """A session of one step: a seated viewer and another craft ahead, 60 frames a second for 4 s."""

    def __init__(self, ahead=150.0, seconds=4.0, kick_at=None, kick=0.0):
        self.ahead = ahead
        self.kick_at = None if kick_at is None else T0 + int(kick_at * 1e6)
        self.kick = kick
        self.frames = int(seconds * 60)
        self.end = T0 + int(seconds * 1e6)

    def state(self, craft, t):
        r, v = circular(t, 0.0 if craft == OWN else self.ahead)
        if craft == OTHER and self.kick_at is not None and t > self.kick_at:
            before_r, before_v = circular(self.kick_at, self.ahead)
            return analyze.kepler(before_r, (before_v[0], before_v[1], self.kick),
                                  (t - self.kick_at) / 1e6)
        return r, v

    def centre(self, t):
        """Where a correct client draws the other craft, with its own at the native origin."""
        return analyze.native(analyze.sub(self.state(OTHER, t)[0], self.state(OWN, t)[0]))

    def write(self, directory, draws_of=None, entity=lambda n: False, picture_shift=None, unseated=0,
              bounds=10):
        def table(name, header, rows):
            with open(os.path.join(directory, name), "w", newline="") as f:
                out = csv.writer(f)
                out.writerow(header.split(","))
                out.writerows(rows)

        orbits = []
        for craft in (OWN, OTHER):
            r, v = self.state(craft, T0)
            orbits.append([0, T0, craft, 0, 1, "spacemod:earth", T0, *r, *v])
        if self.kick_at is not None:
            r, v = circular(self.kick_at, self.ahead)
            orbits.append([0, self.kick_at, OTHER, 0, 1, "spacemod:earth", self.kick_at, *r, v[0], v[1],
                           self.kick])
        table("server-orbits.csv", "wall_us,t_us,craft,thrusting,entity,body,state_t_us,rx,ry,rz,vx,vy,vz", orbits)
        table("server-steps.csv", "wall_us,t_us,step,slug,attempt,scenario,policy,projected,floating,delay_ms,"
              "jitter_ms,picture,pair,start_t_us,end_t_us,start_wall_us,outcome,rating,marks,craft,watched,"
              "closest_m,thrust_ticks,expected,got,check",
              [[WALL + 10**9, self.end, 1, "made-up", 1, "slow", "single", 0, 0, 0, 0,
                1 if picture_shift else 0, 0, T0, self.end, WALL - 1, "done", "", 0, f"{OWN} {OTHER}", OTHER, "150", 0,
                "", "", "ok"]])
        table("server-events.csv", "wall_us,t_us,event,step,attempt,detail", [[WALL, T0, "placed", 1, 1, "seated"]])

        frames, draws, pictures = [], [], []
        for n in range(self.frames):
            t = T0 + n * 16_667
            wall = WALL + n * 16_667
            has_entity = entity(n)
            entities = f"{OWN} {OTHER}" if has_entity else OWN
            seated = n >= unseated
            frames.append([wall, n, 1, t, t + 100_000, "SINGLE", 0, 0, *CAMERA_OFFSET, 0, 0, 0, 0, 0,
                           OWN if seated else "", 0, 1,
                           "0.001", 1000, WIDTH, HEIGHT, 771, entities])
            draws.append([wall, n, OWN, "ENTITY", 0.0, 0.0, 0.0, 2.0, 1, 1, 0, 1])
            others = [self.centre(t)] if draws_of is None else draws_of(n, t)
            for centre in others:
                draws.append([wall, n, OTHER, "STATE", *centre, analyze.norm(centre), 1, 1, 0, 1])
            if picture_shift is not None and others:
                clip = clip_matrix()
                x, y = analyze.project(clip, CAMERA_OFFSET, others[0], WIDTH, HEIGHT)
                px, py = picture_shift
                patch = f"{x + px} {y + py} 100 {round(x + px - 10)} {round(y + py - 5)} {round(x + px + 9)} {round(y + py + 4)}"
                if not seated:
                    patch += ";0 0 9000 0 400 800 599"  # The viewer's own hull, seen before they are in it.
                w, h = bounds, bounds / 2
                pictures.append([wall, n, 1, OTHER, "STATE", 1, WIDTH, HEIGHT, x - w, y - h, x + w, y + h, patch,
                                 " ".join(map(str, clip))])
        table("client-frames.csv", "wall_us,frame,step,display_us,clock_us,policy,marking,frame_seq,cam_x,cam_y,"
              "cam_z,yaw,pitch,player_x,player_y,player_z,own,seat,first_person,eye_error,draw_ns,width,height,"
              "pixels_per_radian,entities", frames)
        table("client-draws.csv", "wall_us,frame,craft,source,x,y,z,distance,scale,hull_share,hidden,in_view", draws)
        table("client-picture.csv", "wall_us,frame,step,craft,source,hull_share,width,height,pred_left,pred_top,"
              "pred_right,pred_bottom,patches,clip", pictures)


class Analysis(unittest.TestCase):
    def analysed(self, recording, **faults):
        directory = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, directory)
        recording.write(directory, **faults)
        session, results, flows, pictures, gone = analyze.analyse(directory)
        text = analyze.report(directory)
        self.assertIn("## Copies and position", text)
        return results[0], pictures

    def worst(self, result):
        return max(e[0] for e in result["errors"])

    def test_a_correct_recording_has_no_fault(self):
        result, _ = self.analysed(Recording(), entity=lambda n: n >= 100)
        self.assertEqual((0, 0, 0), (result["zero"], result["two"], result["extra"]))
        self.assertLess(self.worst(result), 1e-3)
        self.assertEqual(0, result["over"])
        self.assertEqual([True], [h["gained"] for h in result["handovers"]])
        self.assertLess(result["handovers"][0]["within"], 1e-3)

    def test_a_missing_frame_is_counted(self):
        recording = Recording()
        result, _ = self.analysed(recording, draws_of=lambda n, t: [] if n in (50, 51) else [recording.centre(t)])
        self.assertEqual((2, 2), (result["zero"], result["run_zero"]))
        self.assertEqual(0, result["two"])

    def test_a_double_is_counted(self):
        recording = Recording()
        result, _ = self.analysed(recording, draws_of=lambda n, t: [recording.centre(t)] * (2 if n == 70 else 1))
        self.assertEqual((1, 1), (result["two"], result["run_two"]))
        self.assertEqual(0, result["zero"])

    def test_a_step_of_a_metre_at_a_hand_over_is_measured(self):
        recording = Recording()

        def draws(n, t):
            x, y, z = recording.centre(t)
            return [(x + (1.0 if n >= 120 else 0.0), y, z)]

        result, _ = self.analysed(recording, draws_of=draws, entity=lambda n: n >= 120)
        handover, = result["handovers"]
        self.assertAlmostEqual(1.0, handover["step"], places=2)
        self.assertAlmostEqual(1.0, handover["within"], places=2)
        self.assertGreater(result["over"], 0)

    def test_a_late_kick_shows_as_an_error(self):
        recording = Recording(kick_at=1.0, kick=10.0)
        # The client goes on as before for 0.2 s after the kick.
        unkicked = Recording()
        late = self.analysed(recording, draws_of=lambda n, t: [
            unkicked.centre(t) if t < recording.kick_at + 200_000 else recording.centre(t)])[0]
        self.assertAlmostEqual(2.0, self.worst(late), delta=0.2)
        self.assertGreater(late["over"], 0)
        on_time = self.analysed(recording)[0]
        self.assertEqual(0, on_time["over"])

    def test_frames_before_the_viewer_is_seated_are_not_picture_checked(self):
        _, pictures = self.analysed(Recording(), picture_shift=(0, 0), unseated=3)
        self.assertEqual(0, pictures[0]["several"])
        self.assertGreater(pictures[0]["checked"], 0)

    def test_a_craft_smaller_than_a_pixel_counts_as_on_screen(self):
        _, pictures = self.analysed(Recording(), picture_shift=(0, 0), bounds=0.0)
        self.assertEqual(0, pictures[0]["unexpected"])
        self.assertLess(max(pictures[0]["offsets"]), 1.0)

    def test_the_picture_is_measured_from_the_true_position(self):
        recording = Recording()
        _, pictures = self.analysed(recording, picture_shift=(0, 0))
        self.assertLess(max(pictures[0]["offsets"]), 1.0)
        _, pictures = self.analysed(recording, picture_shift=(12, 0))
        self.assertAlmostEqual(12, max(pictures[0]["offsets"]), delta=1.0)
        # The craft drawn 2 m to one side, and seen where it was drawn: the picture is off from the truth.
        _, pictures = self.analysed(recording, picture_shift=(0, 0), draws_of=lambda n, t: [
            analyze.add(recording.centre(t), (2.0, 0.0, 0.0))])
        expected = 2.0 / 150 * 540 / math.tan(math.radians(35))
        self.assertAlmostEqual(expected, max(pictures[0]["offsets"]), delta=1.0)


class Motion(unittest.TestCase):
    def test_a_circular_orbit(self):
        r0, v0 = circular(T0, 0.0)
        for seconds in (0.05, 60.0, 3000.0, -60.0):
            r, v = analyze.kepler(r0, v0, seconds)
            expected_r, expected_v = circular(T0 + int(seconds * 1e6), 0.0)
            self.assertLess(analyze.norm(analyze.sub(r, expected_r)), 1e-5)
            self.assertLess(analyze.norm(analyze.sub(v, expected_v)), 1e-8)

    def test_an_elliptical_orbit_against_integration(self):
        r, v = (RADIUS, 0.0, 0.0), (500.0, SPEED * 1.1, 300.0)
        state = list(r) + list(v)

        def rate(s):
            d = math.sqrt(s[0] ** 2 + s[1] ** 2 + s[2] ** 2) ** 3
            return s[3:] + [-analyze.EARTH_MU * s[i] / d for i in range(3)]

        h = 0.1
        for _ in range(3000):
            k1 = rate(state)
            k2 = rate([a + h / 2 * b for a, b in zip(state, k1)])
            k3 = rate([a + h / 2 * b for a, b in zip(state, k2)])
            k4 = rate([a + h * b for a, b in zip(state, k3)])
            state = [a + h / 6 * (b + 2 * c + 2 * d + e) for a, b, c, d, e in zip(state, k1, k2, k3, k4)]
        position, _ = analyze.kepler(r, v, 300.0)
        self.assertLess(analyze.norm(analyze.sub(position, tuple(state[:3]))), 1e-3)

    def test_a_tick_of_thrust(self):
        # Constant acceleration from rest at 20 m/s²: the cubic is exact.
        middle = analyze.hermite(0, (0, 0, 0), (0, 0, 0), 50_000, (0.025, 0, 0), (1.0, 0, 0), 25_000)
        self.assertAlmostEqual(0.00625, middle[0], places=9)


if __name__ == "__main__":
    unittest.main()
