package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import p01.Nbt.Compound;

/** Acceptance item 1: restart (R3, R4, R9). */
class RestartTest {

    /** Five craft: about each body, not orbiting, different fuel and attitude, players aboard. */
    static List<String> fleet(Game g) {
        g.join("Alice");
        g.join("Bob");
        g.join("Carol");
        List<String> c = new ArrayList<>();
        double[][] at = {{8, 100, 8}, {40, 101.5, 8}, {8, 103.25, 40}, {40, 100, 40}, {72, 100.125, 8}};
        double[] yaw = {30, 135, -77.5, 0, 201.25};
        for (int i = 0; i < 5; i++) {
            g.forceload(at[i][0], at[i][2]);
        }
        for (int i = 0; i < 5; i++) {
            c.add(g.spawn(at[i][0], at[i][1], at[i][2], yaw[i]));
        }
        g.seat("Alice", c.get(0), 0);
        g.seat("Bob", c.get(0), 2);
        g.seat("Carol", c.get(1), 3);
        g.s.ok("spacemod craft spin " + c.get(3) + " roll 31");
        g.s.ticks(17);
        g.s.ok("spacemod craft stop " + c.get(3));
        g.s.ok("spacemod craft spin " + c.get(3) + " pitch 17");
        g.s.ticks(13);
        g.s.ok("spacemod craft stop " + c.get(3));
        g.orbit(c.get(0), "earth circular 400");
        g.orbit(c.get(1), "moon circular 100 30");
        g.orbit(c.get(2), "sun circular 150000000 7");
        g.orbit(c.get(4), "earth state 7000000 0 0 0 8200 1000");
        g.burn("Alice", c.get(0), 16);
        // Infinite fuel on with a partly used, a set and a full tank; off; and on then off again.
        g.set(c.get(0), "infinite-fuel on");
        g.set(c.get(2), "fuel 37.5");
        g.set(c.get(2), "infinite-fuel on");
        g.set(c.get(3), "fuel 12.25");
        g.set(c.get(4), "infinite-fuel on");
        g.set(c.get(4), "infinite-fuel off");
        return c;
    }

    /** Everything R4 requires to survive a normal stop and start. */
    static void assertSame(Rec before, Rec after) {
        String id = before.id();
        assertEquals(id, after.id());
        if (before.orbiting() && after.orbiting()) {
            // REGION-04 R1, R9: nobody is connected when this is read, so it has no region and no position.
            after.assertNowhere();
        } else {
            assertArrayEquals(before.position(), after.position(), 0.0, "position of " + id);
        }
        Game.assertSameAttitude(before.rotation(), after.rotation(), 1e-12);
        assertEquals(before.fuel(), after.fuel(), 0.0, "fuel of " + id);
        assertEquals(before.infiniteFuel(), after.infiniteFuel(), "infinite fuel of " + id);
        assertEquals(before.orbiting(), after.orbiting(), "trajectory of " + id);
        if (before.orbiting()) {
            assertEquals(before.body(), after.body());
            assertEquals(before.anchorTime(), after.anchorTime());
            assertArrayEquals(before.anchorState(), after.anchorState(), 0.0, "anchor of " + id);
            assertEquals(before.accuracyLost(), after.accuracyLost());
        }
        assertEquals(before.time(), after.time(), "clock");
        if (before.orbiting()) {
            assertArrayEquals(before.state(), after.state(), 0.0, "state of " + id);
            assertEquals(before.stateGuaranteed(), after.stateGuaranteed());
        }
    }

    /** The players aboard, whether they are connected or not, with their seats. */
    static Map<String, Integer> aboard(Rec r) {
        Map<String, Integer> out = new LinkedHashMap<>(r.absent());
        for (int seat = 0; seat < 4; seat++) {
            if (!r.seat(seat).equals("free")) {
                out.put(r.seat(seat), seat);
            }
        }
        return out;
    }

    static void assertFileMatches(Compound root, Rec r) {
        Compound c = Universe.craft(root).get(UUID.fromString(r.id()));
        assertTrue(c != null, "no record in the file for " + r.id());
        if (r.orbiting()) {
            assertFalse(c.containsKey("Position") || c.containsKey("Dimension"),
                    "REGION-04 R10: neither Dimension nor Position on an orbit: " + c.keySet());
        } else {
            assertEquals("spacemod:space", c.get("Dimension"));
            Nbt.ListTag p = c.list("Position");
            assertArrayEquals(r.position(),
                    new double[] {(Double) p.get(0), (Double) p.get(1), (Double) p.get(2)}, 0.0);
        }
        Nbt.ListTag q = c.list("Rotation");
        Game.assertSameAttitude(r.rotation(),
                new double[] {(Double) q.get(0), (Double) q.get(1), (Double) q.get(2), (Double) q.get(3)}, 1e-12);
        assertEquals(r.fuel(), (Double) c.get("Fuel"), 0.0);
        assertEquals(r.infiniteFuel(), Universe.infiniteFuel(c), "InfiniteFuel of " + r.id());
        Map<String, Integer> players = new LinkedHashMap<>();
        for (Object o : c.list("Aboard")) {
            players.put(Nbt.uuid(((Compound) o).get("Player")).toString(), (Integer) ((Compound) o).get("Seat"));
        }
        assertEquals(aboard(r), players, "Aboard of " + r.id());
        assertEquals(r.orbiting(), c.containsKey("Trajectory"));
        if (r.orbiting()) {
            Compound t = c.compound("Trajectory");
            assertEquals(r.body(), t.get("Body"));
            assertEquals(r.anchorTime(), t.longValue("Time"));
            double[] a = r.anchorState();
            String[] keys = {"X", "Y", "Z", "VX", "VY", "VZ"};
            for (int i = 0; i < 6; i++) {
                assertEquals(a[i], (Double) t.get(keys[i]), 0.0, keys[i]);
            }
            assertEquals(r.accuracyLost() ? 1 : 0, (byte) (Byte) t.get("AccuracyLost"));
        }
        assertEquals(r.time(), Universe.clock(root), "Clock");
    }

    private static Map<String, Rec> records(Game g, List<String> crafts) {
        Map<String, Rec> out = new LinkedHashMap<>();
        for (String c : crafts) {
            out.put(c, g.record(c));
        }
        return out;
    }

    private static List<String> playersOf(List<String> crafts, String craft) {
        int i = crafts.indexOf(craft);
        return i == 0 ? List.of("Alice", "Bob") : i == 1 ? List.of("Carol") : List.of();
    }

    @Test
    void stopAndStartKeepsEveryCraftAndPlayer() {
        Path dir = Env.freshDir("restart");
        List<String> crafts;
        Map<String, Rec> before;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            crafts = fleet(g);
            g.unforceAll();
            s.ok("spacemod craft move " + crafts.get(3) + " 1.5 0.25 -2");
            s.ticks(10);
            s.ok("tick freeze");
            s.ticks(3);
            before = records(g, crafts);
            assertEquals(5, before.values().stream().map(Rec::time).distinct().count() == 1 ? 5 : 0, "frozen clock");
            assertTrue(before.get(crafts.get(0)).fuel() < 200, "the burn used fuel");
            assertEquals(List.of(true, false, true, false, false),
                    crafts.stream().map(x -> before.get(x).infiniteFuel()).toList(), "infinite fuel");
            assertEquals(37.5, before.get(crafts.get(2)).fuel(), 0.0);
            assertEquals(12.25, before.get(crafts.get(3)).fuel(), 0.0);
            assertEquals(Map.of(Universe.offline("Alice").toString(), 0, Universe.offline("Bob").toString(), 2),
                    aboard(before.get(crafts.get(0))));
            assertEquals(Map.of(Universe.offline("Carol").toString(), 3), aboard(before.get(crafts.get(1))));
            // Players still seated when the server stops.
            s.stop();
        }
        Compound root = Universe.read(dir);
        assertEquals(new java.util.HashSet<>(crafts.stream().map(UUID::fromString).toList()),
                Universe.craft(root).keySet());
        before.values().forEach(r -> assertFileMatches(root, r));

        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            g.assertListed(crafts);
            for (String craft : crafts) {
                Rec after = g.record(craft);
                assertSame(before.get(craft), after);
                assertEquals(aboard(before.get(craft)), after.absent(), "everyone aboard is now absent");
                for (int seat = 0; seat < 4; seat++) {
                    assertEquals("free", after.seat(seat));
                }
                if (after.orbiting()) {
                    Coast.assertCoasting(before.get(craft).anchor(), after);
                }
            }
            s.ok("tick unfreeze");
            for (String name : List.of("Carol", "Alice", "Bob")) {
                g.join(name);
            }
            s.ticks(100);
            g.assertSeated("Alice", crafts.get(0), 0);
            g.assertSeated("Bob", crafts.get(0), 2);
            g.assertSeated("Carol", crafts.get(1), 3);
            for (String name : List.of("Alice", "Bob", "Carol")) {
                g.assertStill(name);
                assertEquals(Game.SPACE, g.player(name).dimension());
            }
            for (String craft : crafts.subList(0, 2)) {
                Rec r = g.record(craft);
                assertTrue(r.loaded());
                assertTrue(r.absent().isEmpty(), "nobody is absent any more: " + r.values());
                double[] appeared = g.assertInRegion(craft).pos();
                s.ticks(20);
                assertArrayEquals(appeared, g.assertInRegion(craft).pos(), Game.PLACE,
                        "a craft that has just appeared is still");
                for (String name : playersOf(crafts, craft)) {
                    assertTrue(Game.aboard(r, name).startsWith("seat"));
                }
            }
            for (String name : List.of("Alice", "Bob", "Carol")) {
                g.getUp(name);
                g.assertStill(name);
            }
            for (String craft : crafts) {
                if (!before.get(craft).orbiting()) {
                    double[] p = before.get(craft).position();
                    g.forceload(p[0], p[2]);
                }
            }
            s.ticks(20);
            // REGION-04 R1: the orbiting craft that nobody is aboard come into the world with a player.
            String[] visitors = {"Dave", "Erin"};
            for (int i = 0; i < 2; i++) {
                String craft = crafts.get(i == 0 ? 2 : 4);
                g.record(craft).assertNowhere();
                assertTrue(g.entitiesOf(craft).isEmpty(), "no entity for a craft in no region");
                g.join(visitors[i]);
                g.seatUnloaded(visitors[i], craft, 1);
            }
            assertEquals(5, g.entities().size(), "one entity per craft: " + g.entities());
            for (String craft : crafts) {
                Game.Entity e = g.entity(craft);
                Rec r = g.record(craft);
                if (r.orbiting()) {
                    g.assertInRegion(craft);
                } else {
                    assertArrayEquals(before.get(craft).position(), e.pos(), 0.0, "entity position");
                }
                Game.assertSameAttitude(r.rotation(), e.rotation(), 1e-6);
                if (e.fuel() != null) {
                    assertEquals(before.get(craft).fuel(), e.fuel(), 0.0, "entity fuel");
                }
                if (r.orbiting()) {
                    Coast.assertCoasting(before.get(craft).anchor(), r);
                }
            }
            g.assertListed(crafts);
            // R2: the craft that reappeared has the record's infinite fuel: a burn moves it and uses none.
            g.seat("Alice", crafts.get(0), 0);
            Rec unburnt = g.record(crafts.get(0));
            g.burn("Alice", crafts.get(0), 10);
            Rec burnt = g.record(crafts.get(0));
            assertTrue(burnt.anchorTime() > unburnt.anchorTime(), "the engine ran");
            assertEquals(unburnt.fuel(), burnt.fuel(), 0.0, "infinite fuel");
            g.getUp("Alice");
            s.stop();
        }
        // A second stop and start, with the clock running up to the stop.
        Map<String, Rec> second;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(40);
            s.ok("tick freeze");
            s.ticks(3);
            second = records(g, crafts);
            s.stop();
        }
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            g.assertListed(crafts);
            for (String craft : crafts) {
                assertSame(second.get(craft), g.record(craft));
            }
            s.stop();
        }
    }

    /** R3: states at any time, around the instants of the former 30-day hops too, and saved anchors that stay (CORE-14 R4). */
    @Test
    void statesAtAnyTimeAndAnchorsThatStay() {
        Path dir = Env.freshDir("hops");
        List<String> crafts;
        Map<String, Rec> origin;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            crafts = fleet(g);
            for (String name : List.of("Alice", "Bob", "Carol")) {
                g.getUp(name);
                // REGION-04 R5, R10: a player who leaves while floating is saved with a state, which the clock
                // values written below would be older than. Outside the dimension they have none.
                g.s.ok("execute in minecraft:overworld run tp " + name + " 0 90 0");
                g.leave(name);
            }
            g.unforceAll();
            s.ok("tick freeze");
            s.ticks(3);
            origin = records(g, crafts);
            s.stop();
        }
        long first = origin.get(crafts.get(1)).anchorTime();
        long last = origin.values().stream().filter(Rec::orbiting).mapToLong(Rec::anchorTime).max().orElseThrow();
        long hop = Coast.HOP;
        long[] times = {last + 1, first + hop - 1, first + hop, first + hop + 1, last + hop + 1,
            first + 2 * hop, first + 2 * hop + 1, last + 3 * hop + 123_457};
        int n = 0;
        for (long t : times) {
            Path copy = Env.freshDir("hops-" + (n++));
            Env.copyTree(dir.resolve("world"), copy.resolve("world"));
            Compound root = Universe.read(copy);
            Universe.dataOf(root).put("Clock", t);
            Nbt.write(Universe.file(copy), root);
            try (Server s = Server.start(copy, Server.options().freeze())) {
                Game g = new Game(s);
                for (String craft : crafts) {
                    Rec r = g.record(craft);
                    assertEquals(t, r.time());
                    assertFalse(r.loaded(), "nothing has loaded " + craft);
                    if (r.orbiting()) {
                        Coast.assertCoasting(origin.get(craft).anchor(), r);
                    }
                }
                s.ok("tick unfreeze");
                s.ticks(30);
                s.ok("save-all flush");
                assertEquals(0, s.request("chunks").getAsJsonArray("loads").size(),
                        "R2: no chunk loaded because of a craft that is not loaded");
                assertAnchorsKept(Universe.read(copy), origin);
                for (String craft : crafts) {
                    Rec r = g.record(craft);
                    assertFalse(r.loaded());
                    if (r.orbiting()) {
                        Coast.assertCoasting(origin.get(craft).anchor(), r);
                    }
                }
                s.stop();
            }
            assertAnchorsKept(Universe.read(copy), origin);
            Env.delete(copy);
        }
    }

    /** CORE-14 R4: every stored anchor is the one last set, bit for bit, however late the clock. */
    private static void assertAnchorsKept(Compound root, Map<String, Rec> origin) {
        for (Map.Entry<UUID, Compound> e : Universe.craft(root).entrySet()) {
            Rec from = origin.get(e.getKey().toString());
            if (!from.orbiting()) {
                assertFalse(e.getValue().containsKey("Trajectory"));
                continue;
            }
            Compound t = e.getValue().compound("Trajectory");
            assertEquals(from.anchorTime(), t.longValue("Time"), "Time of " + e.getKey());
            double[] expected = from.anchorState();
            double[] stored = {(Double) t.get("X"), (Double) t.get("Y"), (Double) t.get("Z"),
                (Double) t.get("VX"), (Double) t.get("VY"), (Double) t.get("VZ")};
            assertArrayEquals(expected, stored, 0.0, "stored anchor of " + e.getKey());
        }
    }

    /** R2 and CTRL-01 R3: a burn in progress is not saved, so it never continues from a save. */
    @Test
    void aBurnInProgressDoesNotContinueAfterARestart() {
        Path dir = Env.freshDir("mid-burn");
        String craft;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            craft = g.spawn(8, 100, 8, 0);
            g.orbit(craft, "earth circular 400");
            g.joinAndSeat("Alice", craft, 0);
            for (int i = 0; i < 4; i++) {
                g.press("Alice", craft, 1, false);
            }
            g.press("Alice", craft, 0, true);
            for (int i = 0; i < 20; i++) {
                s.ticks(1);
                g.press("Alice", craft, 0, false);
            }
            assertTrue(g.entity(craft).fuel() < 200, "suite case: burning when the server stops");
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(8, 8);
            Rec loaded = g.record(craft);
            g.join("Alice");
            s.ticks(100);
            g.assertSeated("Alice", craft, 0);
            Rec later = g.record(craft);
            assertTrue(loaded.fuel() < 200, "the fuel used before the stop stays used");
            assertEquals(loaded.fuel(), later.fuel(), 0.0, "no fuel is used after the restart");
            assertEquals(loaded.anchorTime(), later.anchorTime(), "no burn moves the anchor");
            assertArrayEquals(loaded.anchorState(), later.anchorState(), 0.0);
            s.stop();
        }
    }

    /** R4: the file is written when Minecraft saves the world by itself. */
    @Test
    void autosaveWritesTheFile() {
        Path dir = Env.freshDir("autosave");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            String craft = g.spawn(8, 100, 8, 40);
            g.orbit(craft, "earth circular 500");
            s.ticks(5);
            long start = g.record(craft).time();
            s.ok("tick sprint 6200");
            g.await("the sprint", 8000, () -> g.record(craft).time() >= start + 6200 * Coast.TICK);
            s.ticks(5);
            Compound root = Universe.read(dir);
            assertTrue(Universe.craft(root).containsKey(UUID.fromString(craft)), "autosave wrote the record");
            assertTrue(Universe.clock(root) >= start + 4000 * Coast.TICK,
                    "autosave wrote the clock: " + Universe.clock(root) + " after " + start);
            s.kill();
        }
    }
}
