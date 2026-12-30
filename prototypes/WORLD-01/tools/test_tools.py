"""python3 -m unittest discover -s prototypes/WORLD-01/tools"""
import contextlib
import io
import math
import pathlib
import tempfile
import unittest

import analyze
from analyze import SPACE, SURFACE, Frame

OWN = "0a1b2c3d-0000-0000-0000-000000000001"
OTHER = "0a1b2c3e-0000-0000-0000-000000000002"
MS = 1_000_000
BEGIN, END = 1000 * MS, 1030 * MS


def frame(at, dimension=SURFACE, **changes):
    values = dict(at=at * MS, step=1, running=True, dimension=dimension, screen="", way="HOLD", opacity=0.0,
                  between=False, gave_up=False, own=OWN, seat=0, sky="craft 0a1b2c3d" if dimension == SPACE else "",
                  craft={OWN: (0.1, -1.2, 0.0), OTHER: (10.0, 0.0, 28.0)}, players=1, game="", hand="", yaw=5.0,
                  pitch=0.0)
    return Frame(**(values | changes))


def before():
    return [frame(t) for t in range(0, 1000, 10)]


def after(start=1040):
    return [frame(t, SPACE) for t in range(start, 4000, 10)]


def look(middle, rest=None):
    return analyze.crossing(before() + middle + (after() if rest is None else rest), BEGIN, END, OWN, True)


class CrossingTest(unittest.TestCase):
    def test_a_right_one(self):
        r = look([])
        self.assertEqual((r["cut"], r["gone"], r["stall"], r["usual"], r["wrong"]), (50, 50, 50, 10, {}))

    def test_a_stall(self):
        r = look([], after(1290))
        self.assertEqual((r["cut"], r["stall"]), (300, 300))

    def test_a_stall_after_the_cut(self):
        r = look([], [frame(1040, SPACE)] + after(1500))
        self.assertEqual((r["cut"], r["stall"]), (50, 460))

    def test_loading_screen(self):
        r = look([frame(1040, SPACE, screen=analyze.LOADING), frame(1060, SPACE, screen=analyze.LOADING)], after(1080))
        self.assertEqual((r["cut"], r["wrong"]), (90, {"loading screen": 2}))

    def test_a_frame_without_a_world(self):
        self.assertEqual(look([frame(1035, between=True)])["wrong"], {"no world": 1})

    def test_missing_craft(self):
        self.assertEqual(look([frame(1035, SPACE, craft={}, own="", seat=-1)])["wrong"], {"no craft": 1})

    def test_craft_somewhere_else(self):
        r = look([frame(1035, SPACE, craft={OWN: (300.0, 0.0, 0.0)})])
        self.assertEqual((r["cut"], r["wrong"]), (50, {"craft in the wrong place": 1}))

    def test_the_camera_outside_the_craft(self):
        self.assertEqual(look([], [frame(t, SPACE, craft={OWN: (0, -11.7, 15.6)}) for t in range(1040, 4000, 10)])
                         ["wrong"], {})
        self.assertEqual(look([frame(1035, SPACE, craft={OWN: (0, 0, 12.0)})])["wrong"],
                         {"craft in the wrong place": 1})

    def test_default_sky(self):
        self.assertEqual(look([frame(1035, SPACE, sky="default")])["wrong"], {"wrong sky": 1})

    def test_an_old_picture_over_a_wrong_frame_hides_it(self):
        r = look([frame(1035, between=True, opacity=1.0), frame(1045, SPACE, sky="default", opacity=1.0),
                  frame(1055, SPACE, opacity=0.5)], after(1065))
        self.assertEqual((r["cut"], r["gone"], r["wrong"]), (65, 75, {}))

    def test_a_picture_that_fades_over_a_wrong_frame_does_not(self):
        r = look([frame(1035, SPACE, sky="default", opacity=0.5)])
        self.assertEqual(r["wrong"], {"wrong sky": 1})

    def test_never_right(self):
        r = look([], [frame(t, SPACE, craft={}, own="", seat=-1) for t in range(1040, 4000, 10)])
        self.assertIsNone(r["cut"])

    def test_turned_view(self):
        r = look([], [frame(1040, SPACE, yaw=95.0)] + after(1050))
        self.assertEqual(r["turned"], 90)


class OthersTest(unittest.TestCase):
    def test_how_long_a_craft_is_missing(self):
        seen = [frame(t, craft={OWN: (0, 0, 0)} if 500 <= t < 700 else {OWN: (0, 0, 0), OTHER: (1, 1, 1)})
                for t in range(0, 1000, 10)]
        self.assertEqual(analyze.missing(seen, OTHER, 1), [(0.5, 0.2)])
        self.assertEqual(analyze.missing(seen, OWN, 1), [])

    def test_gone_until_the_end(self):
        seen = [frame(t, craft={} if t >= 500 else {OWN: (0, 0, 0)}) for t in range(0, 1000, 10)]
        self.assertEqual(analyze.missing(seen, OWN, 1), [(0.5, 0.49)])

    def test_a_rider_missing_from_a_craft(self):
        def seen(t):
            drawn, off = not 500 <= t < 700, 12.0 if t == 800 else 0.0
            return frame(t, others=(("b", drawn, OTHER, off),))
        self.assertEqual(analyze.undrawn([seen(t) for t in range(0, 1000, 10)], 1),
                         [(0.5, 0.2, "not drawn"), (0.8, 0.01, "not in their seat")])
        self.assertEqual(analyze.undrawn([frame(t) for t in range(0, 1000, 10)], 1), [])
        self.assertEqual(analyze.others("b:1:-:0"), (("b", True, None, 0.0),))

    def test_keys_let_go_by_the_game(self):
        held = [frame(t, hand="F", game="F") for t in range(0, 1000, 10)]
        self.assertEqual(analyze.keys(held + [frame(t, SPACE, hand="F", game="" if t < 1500 else "F")
                                              for t in range(1040, 4000, 10)], BEGIN, END), 0.46)
        self.assertEqual(analyze.keys(held + [frame(t, SPACE, hand="F", game="F") for t in range(1040, 4000, 10)],
                                      BEGIN, END), 0)
        self.assertIsNone(analyze.keys(before() + after(), BEGIN, END))


def row(t_us, s, v, q, craft=OWN, down=False, spot=analyze.SAHARA):
    """What server-crossings.csv holds for a craft over the site, worked out from the site's own directions."""
    up = analyze.site(t_us, spot)
    east, south = analyze.directions(up)
    out = lambda w: analyze.add(analyze.add(analyze.times(east, w[0]), analyze.times(up, w[1])),
                                analyze.times(south, w[2]))
    r = analyze.add(analyze.times(up, analyze.RADIUS + s[1] - 63), out((s[0], 0, s[2])))
    velocity = analyze.add(out(v), analyze.times(analyze.cross(analyze.POLE, r), analyze.RATE))
    values = dict(t_us=str(t_us), number="1", to="SURFACE" if down else "SPACE", craft=craft, fuel_before="123.25",
                  fuel_after="123.25", seats_before="p:0", seats_after="p:0", refused="0", lat=str(spot[0]), lon=str(spot[1]))
    for names, vector in (("sx sy sz", s), ("svx svy svz", v), ("sqx sqy sqz sqw", (0, 0, 0, 1)), ("rx ry rz", r),
                          ("vx vy vz", velocity), ("oqx oqy oqz oqw", q)):
        values |= dict(zip(names.split(), map(repr, vector)))
    return values


def upright(t_us, spot=analyze.SAHARA):
    """The attitude in space of a craft that is upright and faces south at the site: found from its directions."""
    up = analyze.site(t_us, spot)
    east, south = analyze.directions(up)
    to_native = lambda a: (a[0], a[2], -a[1])
    x, y, z = to_native(east), to_native(up), to_native(south)
    w = math.sqrt(max(0, 1 + x[0] + y[1] + z[2])) / 2
    return ((y[2] - z[1]) / (4 * w), (z[0] - x[2]) / (4 * w), (x[1] - y[0]) / (4 * w), w)


class KeptTest(unittest.TestCase):
    T = 40_000_000

    def pair(self, **changes):
        q = upright(self.T)
        rows = [row(self.T, (-5.0, 3063.0, -14.0), (10.0, 250.0, 0.0), q),
                row(self.T, (5.0, 3064.0, 14.0), (10.0, 250.0, 0.0), q, OTHER)]
        rows[1] |= changes
        return rows

    def test_everything_kept(self):
        distance, speed, turn, wrong = analyze.kept(self.pair())
        self.assertLess(distance, 1e-5)
        self.assertLess(speed, 1e-5)
        self.assertLess(turn, 1e-5)
        self.assertEqual(wrong, [])

    def test_another_place(self):
        cape = (28.5, -80.6)
        rows = [row(self.T, (0.0, 3063.0, 0.0), (0.0, 550.0, 0.0), upright(self.T, cape), spot=cape)]
        distance, speed, turn, _ = analyze.kept(rows)
        self.assertLess(max(distance, speed, turn), 1e-5)
        rows[0] |= dict(lat="20.9", lon="0")
        self.assertGreater(analyze.kept(rows)[0], 1e6)

    def test_a_craft_two_millimetres_off(self):
        rows = self.pair()
        rows[1]["rx"] = repr(float(rows[1]["rx"]) + 0.002)
        self.assertAlmostEqual(analyze.kept(rows)[0], 0.001, delta=1e-5)  # Half: the pair's middle moved too.

    def test_forgotten_turning_of_the_ground(self):
        rows = self.pair()
        rows[0]["vy"] = repr(float(rows[0]["vy"]) - 434)
        self.assertGreater(analyze.kept(rows)[1], 400)

    def test_turned_craft(self):
        rows = self.pair(oqx="0.0", oqy="0.0", oqz="0.0", oqw="1.0")
        self.assertGreater(analyze.kept(rows)[2], 10)

    def test_fuel_and_seats(self):
        self.assertEqual(len(analyze.kept(self.pair(fuel_after="500.0", seats_after="p:1"))[3]), 2)


class ReadTest(unittest.TestCase):
    def test_a_last_line_cut_off(self):
        with tempfile.TemporaryDirectory() as directory:
            path = pathlib.Path(directory) / "some.csv"
            path.write_text("t_us,others\n1,a:1:b:2\n2,a:1:b")
            self.assertEqual([{"t_us": "1", "others": "a:1:b:2"}], analyze.read(path))


class ReportTest(unittest.TestCase):
    def test_a_session_with_a_fault_says_so(self):
        with tempfile.TemporaryDirectory() as name:
            session = pathlib.Path(name)
            (session / "clientA").mkdir()
            (session / "server-steps.csv").write_text(
                "wall_us,t_us,step,slug,attempt,scenario,speed,way,lean,swapped,view,delay_ms,jitter_ms,flight_t_us,"
                "outcome,rating_a,rating_b,marks,craft,check\n"
                f'1,50000000,1,up-250,1,up,250,HOLD,0,0,10,0,0,30000000,done,5,,1,{OWN} {OTHER},"ok"\n'
                '1,60000000,2,down-250,1,down,250,HOLD,0,0,10,0,0,51000000,skipped,,,0,,""\n')
            (session / "server-events.csv").write_text(
                'wall_us,t_us,event,step,attempt,detail\n1,42500000,note,1,1,"PlayerA: blinked, once"\n'
                '10000000,60000000,step-end,2,1,"skipped"\n')
            (session / "clientA/client-crossings.csv").write_text(
                "wall_us,nanos,phase,number,way,to_space,craft,lean,step\n"
                f"1,{BEGIN},begin,1,HOLD,1,{OWN},0,1\n1,{END},end,1,HOLD,1,{OWN},0,1\n"
                # After the last step's end the craft fall and cross once more: of no step.
                f"20000000,{9000 * MS},begin,2,HOLD,0,{OWN},0,2\n20000000,{9001 * MS},end,2,HOLD,0,{OWN},0,2\n")
            shown = before() + [frame(1035, SPACE, sky="default")] + after()
            (session / "clientA/client-frames.csv").write_text(
                "wall_us,nanos,frame,step,running,dimension,screen,way,opacity,between,gave_up,own,seat,sky,craft,"
                "players,keys_game,keys_hand,yaw,pitch\n" + "".join(
                    f"1,{f.at},1,{f.step},1,{f.dimension},{f.screen},{f.way},{f.opacity},{int(f.between)},0,{f.own},"
                    f"{f.seat},{f.sky},{' '.join(f'{k}:{v[0]}:{v[1]}:{v[2]}' for k, v in f.craft.items())},1,,,"
                    f"{f.yaw},{f.pitch}\n" for f in shown))
            with contextlib.redirect_stdout(io.StringIO()):
                problems = analyze.analyse(session)
            self.assertEqual(len(problems), 2, problems)
            text = (session / "analysis.md").read_text()
            self.assertIn("step 2 (down-250) was not finished: not tested", text)
            self.assertIn("1 × wrong sky", text)
            self.assertIn("12.5 s into the flight: note PlayerA: blinked, once", text)


if __name__ == "__main__":
    unittest.main()
