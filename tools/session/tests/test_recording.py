"""Summary, query, lag and comparison on small recordings whose content is known."""
import json
import math
import pathlib
import sys
import tempfile
import unittest

TOOL = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOL))
import recording  # noqa: E402


def write(directory, *, delay=0.0, jump_at=None, gone=None, checks=("ok",), fps=60, all_jump=None, end=True):
    """Two things for 10 s: "still" stays, "mover" swings. PlayerA rides "still" and sees them `delay` s late."""
    directory.mkdir(parents=True, exist_ok=True)

    def mover(t):
        return 20 + 5 * math.sin(t), 3 * math.cos(t), 0.0

    events = [{"t": 1.0, "step": 1, "attempt": 1, "kind": "step-begin", "by": "server", "title": "Swing", "seconds": 10}]
    events += [{"t": 5.0, "step": 1, "attempt": 1, "kind": "check", "by": "server", "what": f"check {i}", "result": r}
               for i, r in enumerate(checks)]
    events += [{"t": 6.0, "step": 1, "attempt": 1, "kind": "mark", "by": "server", "who": "PlayerA"},
               {"t": 6.5, "step": 1, "attempt": 1, "kind": "region", "by": "server", "thing": "r1", "text": "is new"},
               {"t": 9.0, "step": 1, "attempt": 1, "kind": "note", "by": "server", "who": "PlayerA", "opened": 8.0,
                "text": "it jumped"}]
    if end:
        events += [{"t": 11.0, "step": 1, "attempt": 1, "kind": "step-end", "by": "server", "title": "Swing",
                    "outcome": "done", "marks": 1, "ratings": {"PlayerA": 4}},
                   {"t": 11.1, "step": 0, "attempt": 1, "kind": "session-end", "by": "server"}]
    (directory / "events.jsonl").write_text("".join(json.dumps(e) + "\n" for e in events))
    server = ["t,step,attempt,name,x,y,z"]
    for i in range(200):
        t = 1 + i / 20
        x, y, z = mover(t)
        server += [f"{t:.4f},1,1,still,0,0,0", f"{t:.4f},1,1,mover,{x:.5f},{y:.5f},{z}"]
    (directory / "server.things.csv").write_text("\n".join(server) + "\n")
    drawn, frames = ["t,step,attempt,frame,thing,x,y,z,from"], ["t,step,attempt,frame,ms,used_mb"]
    for i in range(10 * fps):
        t = 1.02 + i / fps
        x, y, z = mover(t - delay)
        off = 1.5 if jump_at is not None and t >= jump_at else 0
        shift = 2.0 if all_jump is not None and t >= all_jump else 0
        if not (gone and gone[0] <= t < gone[1]):
            drawn.append(f"{t:.4f},1,1,{i},mover,{x + off + shift:.5f},{y:.5f},{z},still")
        drawn.append(f"{t:.4f},1,1,{i},stone,{3 + shift},1,1,still")
        frames.append(f"{t:.4f},1,1,{i},{50 if i == 300 else 1000 / fps:.3f},{500 + i % 100}")
    (directory / "PlayerA.drawn.csv").write_text("\n".join(drawn) + "\n")
    (directory / "PlayerA.frames.csv").write_text("\n".join(frames) + "\n")
    (directory / "run.json").write_text(json.dumps({
        "run": directory.name, "session": "s", "title": "Test", "started": "now", "commit": "abc", "seconds": 11,
        "steps": [{"number": 1, "title": "Swing", "seconds": 10, "continues": False}], "chosen": [1],
        "channels": {"server.things": {"t": "s", "step": "", "attempt": "", "name": "", "x": "blocks", "y": "blocks",
                                       "z": "blocks"}}}))
    return recording.Recording(directory)


class Recordings(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.home = pathlib.Path(self.temporary.name)

    def make(self, name="run", **how):
        return write(self.home / name, **how)

    def test_a_good_run(self):
        text, fine = recording.summary(self.make())
        self.assertTrue(fine, text)
        self.assertIn("complete, all checks passed", text)
        self.assertNotIn("jumped", text.replace('"it jumped"', ""))
        self.assertIn("| 1 Swing | 1.0 to 11.0 | done | 1 ok | PlayerA 4 | 1 | 0 |", text)

    def test_marks_and_notes_have_what_was_near(self):
        text, _ = recording.summary(self.make(jump_at=7.0))
        mark, note = text.index("**mark 1**"), text.index("**note 1**")
        self.assertIn("region r1 is new", text[mark:note])
        self.assertIn("mover jumped 1.5", text[mark:note])
        self.assertIn("mover jumped 1.5", text[note:text.index("## Drawn off")])
        self.assertIn("(chat opened 8.00)", text)

    def test_failures_come_first_and_fail_the_run(self):
        text, fine = recording.summary(self.make(checks=("ok", "FAILED")))
        self.assertFalse(fine)
        self.assertLess(text.index("check 1"), text.index("## Steps"))

    def test_a_run_broken_off_is_not_complete(self):
        rec = self.make(end=False)
        with open(rec.directory / "events.jsonl", "a") as f:
            f.write('{"t": 7, "kind": "cut o')
        with open(rec.directory / "server.things.csv", "a") as f:
            f.write("11.0,1,1,mov")
        text, fine = recording.summary(recording.Recording(rec.directory))
        self.assertFalse(fine)
        self.assertIn("did not run to its end", text)
        self.assertIn("did not reach its end", text)

    def test_one_thing_off_its_course(self):
        found = self.make(jump_at=5.0).jumps()
        self.assertEqual([("mover", 1.5)], [(j["thing"], round(j["off"], 1)) for j in found])
        self.assertAlmostEqual(5.0, found[0]["t"], delta=0.02)

    def test_everything_off_is_said_once_as_the_viewer(self):
        found = self.make(all_jump=5.0).jumps()
        self.assertEqual(["everything"], [j["thing"] for j in found])
        self.assertAlmostEqual(2.0, found[0]["off"], delta=0.05)

    def test_a_change_of_course_is_said_once(self):
        rec = self.make()
        rows = ["t,step,attempt,name,x,y,z"]
        x = 0.0
        for i in range(100):
            x += 0.1 if i < 50 else 1.1
            rows += [f"{1 + i / 20:.4f},1,1,still,0,0,0", f"{1 + i / 20:.4f},1,1,mover,{x:.4f},0,0"]
        (rec.directory / "server.things.csv").write_text("\n".join(rows) + "\n")
        found = [j for j in recording.Recording(rec.directory).jumps() if j["channel"] == "server.things"]
        self.assertEqual([("mover", True, 1.0)], [(j["thing"], j.get("goes_on"), round(j["off"], 2)) for j in found])

    def test_uneven_frames_are_no_jumps_of_a_fast_thing_but_sideways_is(self):
        rec = self.make()
        rows = ["t,step,attempt,frame,thing,x,y,z,from"]
        for i in range(400):
            t = 1 + i / 100
            x = 300 * (t + (0.004 if i % 7 == 0 else 0))  # drawn up to 4 ms late: 1.2 m
            rows.append(f"{t:.4f},1,1,{i},fast,{x:.3f},{1.5 if i >= 200 else 0},0,viewer")
        (rec.directory / "PlayerA.own.csv").write_text("\n".join(rows) + "\n")
        found = [j for j in recording.Recording(rec.directory).jumps() if j["channel"] == "PlayerA.own"]
        self.assertEqual([3.0], [round(j["t"], 2) for j in found])

    def test_marks_and_notes_are_tables(self):
        for name in ("marks", "notes"):
            _, rows, count = recording.query(self.make(), name)
            self.assertEqual(count, len(rows))
            self.assertGreater(count, 0)

    def test_a_frame_with_nothing_in_it_is_seen(self):
        rec = self.make()
        rows = ["t,step,attempt,frame,thing,x,y,z"]
        for i in range(0, 400, 2):
            if i not in (100, 300, 302):
                rows += [f"{1 + i / 100:.4f},1,1,{i},{name},0,0,{z}" for name, z in (("one", 5), ("two", 6))]
        (rec.directory / "PlayerA.own.csv").write_text("\n".join(rows) + "\n")
        found = [p for p in recording.Recording(rec.directory).presence() if p["channel"] == "PlayerA.own"]
        self.assertEqual([("one", 2.0, 0.02), ("one", 4.0, 0.04), ("two", 2.0, 0.02), ("two", 4.0, 0.04)],
                         sorted((p["thing"], round(p["t"], 3), round(p["gone_s"], 3)) for p in found))

    def test_there_and_back_are_two_jumps(self):
        rec = self.make()
        file = rec.directory / "PlayerA.drawn.csv"
        lines = file.read_text().splitlines()
        i = next(i for i, l in enumerate(lines) if l.startswith("6.0") and ",stone," in l)
        lines[i] = lines[i].replace(",stone,3,", ",stone,4,")
        file.write_text("\n".join(lines) + "\n")
        self.assertEqual(["stone", "stone"], [j["thing"] for j in recording.Recording(rec.directory).jumps()])

    def test_refused_movement_is_not_a_flood(self):
        rec = self.make()
        with open(rec.directory / "events.jsonl", "a") as f:
            for i in range(40):
                f.write(json.dumps({"t": (0.5 if i < 20 else 4) + i / 100, "step": 1, "attempt": 1, "by": "server",
                                    "kind": "refused-movement", "text": f"PlayerA moved too quickly! {i},0,0"}) + "\n")
        text, _ = recording.summary(recording.Recording(rec.directory))
        self.assertEqual(1, text.split("## Events")[1].count("moved too quickly"))
        self.assertRegex(text, r"refused \d+ times while steps were set up")

    def test_a_thing_missing_for_some_frames(self):
        found = [p for p in self.make(gone=(5.0, 5.05)).presence()]
        self.assertEqual([("mover", "was missing")], [(p["thing"], p["what"]) for p in found])
        self.assertAlmostEqual(0.05, found[0]["gone_s"], delta=0.02)

    def test_frame_times(self):
        rec = self.make()
        rate = rec.rates(rec.attempts()[0])["PlayerA"]
        self.assertAlmostEqual(60, rate["fps"], delta=1)
        self.assertEqual(50, rate["longest_ms"])
        self.assertLess(rate["slowest_fps"], 50)

    def test_query(self):
        rec = self.make()
        columns, rows, count = recording.query(rec, "server.things", columns=["t", "x"], where=["name=mover"],
                                               since=2, until=3, every=2, limit=5)
        self.assertEqual((["t", "x"], 5, 11), (columns, len(rows), count))
        _, rows, count = recording.query(rec, "server.things")
        self.assertEqual((200, 400), (len(rows), count))
        _, rows, _ = recording.query(rec, "server.things", around="mark 1", within=0.5, limit=0)
        self.assertTrue(all(5.5 <= float(r[0]) <= 6.5 for r in rows) and len(rows) >= 38)
        _, rows, _ = recording.query(rec, "server.things", columns=["x", "name"], where=["name=still"], stats=True)
        self.assertEqual(["x", 200, 0, 0, 0, 0, 0, ""], rows[0])
        self.assertEqual("still x200", rows[1][-1])
        self.assertEqual([], recording.query(rec, "server.things", step=2)[1])
        with self.assertRaisesRegex(KeyError, "has no column w; it has"):
            recording.query(rec, "server.things", columns=["w"])
        with self.assertRaisesRegex(KeyError, "there is no channel nothing"):
            recording.query(rec, "nothing")
        with self.assertRaisesRegex(KeyError, "1 of \\\\?\"mark"):
            rec.moment("mark 2")

    def test_channels_and_state_near(self):
        rec = self.make()
        listed = {c: (n, about) for c, n, about in recording.channels(rec)[1]}
        self.assertEqual(400, listed["server.things"][0])
        self.assertIn("x [blocks]", listed["server.things"][1])
        timeline, state = recording.state_near(rec, "note 1", None)
        self.assertTrue(any("region r1" in what for _, what, _ in timeline))
        self.assertEqual(2, len(state["server.things"][1]))
        self.assertAlmostEqual(8.0, float(state["server.things"][1][0][0]), delta=0.03)

    def test_lag(self):
        out = recording.lag(self.make(delay=0.15), "still", "mover", "PlayerA")
        self.assertAlmostEqual(150, out["delay_ms"], delta=5)
        self.assertLess(out["largest_m"], 0.02)

    def test_compare(self):
        columns, rows = recording.compare(self.make("one"), self.make("two", fps=30, checks=("FAILED",)))
        self.assertEqual(["step", "what", "one", "two"], columns)
        found = {what: (a, b) for _, what, a, b in rows}
        self.assertEqual(("1 ok", "1 FAILED"), found["checks"])
        self.assertAlmostEqual(60, found["PlayerA frames/s"][0], delta=1)
        self.assertAlmostEqual(30, found["PlayerA frames/s"][1], delta=1)

    def test_a_summary_has_at_most_200_lines_and_says_what_it_left_out(self):
        rec = self.make()
        with open(rec.directory / "events.jsonl", "a") as f:
            for i in range(400):
                for kind in ("note", "check", "region", f"own{i % 30}", "error"):
                    f.write(json.dumps({"t": 6 + i / 100, "step": 1, "attempt": 1, "kind": kind, "text": f"n{i}",
                                        "what": "w", "result": "FAILED", "who": "PlayerA"}) + "\n")
        text, _ = recording.summary(recording.Recording(rec.directory))
        self.assertLessEqual(len(text.splitlines()), 200)
        self.assertRegex(text, r"\.\.\. and \d+ more: `session query run problems --limit 0`")

    def test_the_headline_counts_what_was_not_done(self):
        rec = self.make()
        with open(rec.directory / "events.jsonl", "a") as file:
            file.write('{"t": 2, "step": 1, "attempt": 1, "kind": "check", "what": "x", "result": "not done"}\n')
        text, _ = recording.summary(recording.Recording(rec.directory))
        self.assertRegex(text.splitlines()[0], r", \d+ not done$")

    def test_a_rider_goes_with_what_they_sit_in(self):
        rec = self.make()
        craft, players = ["t,step,attempt,name,x,y,z"], ["t,step,attempt,name,x,y,z,riding"]
        for i in range(60):
            t, x = 1 + i / 20, 0 if i < 40 else 7
            craft += [f"{t:.4f},1,1,cart,{x},0,0", f"{t:.4f},1,1,other,0,0,0"]
            players += [f"{t:.4f},1,1,PlayerA,{x},1,0,cart", f"{t:.4f},1,1,PlayerB,{x},1,0,"]
        (rec.directory / "server.things.csv").write_text("\n".join(craft) + "\n")
        (rec.directory / "server.players.csv").write_text("\n".join(players) + "\n")
        found = recording.Recording(rec.directory).jumps()
        self.assertEqual(1, sum(j["thing"] == "cart" for j in found))
        self.assertEqual([], [j for j in found if j["thing"] == "PlayerA"])

    def test_a_mark_has_only_what_its_own_server_did(self):
        write(self.home / "all" / "share-1")
        write(self.home / "all" / "share-2")
        file = self.home / "all/share-2/events.jsonl"
        file.write_text(file.read_text().replace('"step": 1', '"step": 2').replace("r1", "r2"))
        text, _ = recording.summary(recording.Recording(self.home / "all"))
        block = text[text.index("**mark 1**"):text.index("**mark 2**")]
        self.assertIn("region r1", block)
        self.assertNotIn("region r2", block)

    def test_shares_are_read_as_one_run(self):
        write(self.home / "all" / "share-1")
        write(self.home / "all" / "share-2")
        rec = recording.Recording(self.home / "all")
        self.assertEqual(800, sum(1 for _ in rec.rows("server.things")))
        self.assertEqual(2, sum(e["kind"] == "mark" for e in rec.events))


if __name__ == "__main__":
    unittest.main()
