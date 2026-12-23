package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import p01.Nbt.Compound;

/** Acceptance item 7: a world written by the build on main at approval, opened by the candidate (R10). */
class EarlierWorldTest {

    /** What the earlier build saved for one craft. */
    private record Saved(String craft, double[] pos, double[] rotation, double fuel, String body,
            double[] state) {}

    private static Path earlier;
    private static long clock;
    private static final Map<String, Saved> SAVED = new LinkedHashMap<>();
    private static String a;
    private static String b;
    private static String c;
    private static String empty;
    private static String noFuel;

    private static final double[] A = {8, 100, 8};
    private static final double[] B = {408, 90.5, 8};
    private static final double[] C = {8, 120.25, -392};
    private static final double[] EMPTY = {-392, 100, 8};
    private static final double[] NO_FUEL = {8, 100, 408};
    private static final double[][] PLACES = {A, B, C, EMPTY, NO_FUEL};

    private static long universeTime(Server s) {
        Matcher m = Pattern.compile("Universe time: (\\d+) ").matcher(s.ok("spacemod clock").text());
        assertTrue(m.find());
        return Long.parseLong(m.group(1));
    }

    @BeforeAll
    static void writeTheEarlierWorld() {
        earlier = Env.freshDir("earlier-world");
        try (Server s = Server.start(earlier, Server.options().mod(Env.earlierJar()))) {
            Game g = new Game(s);
            for (double[] p : PLACES) {
                g.forceload(p[0], p[2]);
            }
            a = g.spawn(A[0], A[1], A[2], 33);
            b = g.spawn(B[0], B[1], B[2], -120);
            c = g.spawn(C[0], C[1], C[2], 200);
            empty = g.spawn(EMPTY[0], EMPTY[1], EMPTY[2], 0);
            noFuel = g.spawn(NO_FUEL[0], NO_FUEL[1], NO_FUEL[2], 90);
            s.ok("spacemod craft spin " + c + " pitch 25");
            s.ticks(20);
            s.ok("spacemod craft stop " + c);
            g.orbit(a, "earth circular 400");
            g.orbit(empty, "earth circular 450");
            g.join("Bob");
            g.joinAndSeat("Alice", a, 0);
            g.burn("Alice", a, 20);
            g.seat("Bob", empty, 0);
            g.burn("Bob", empty, 660);
            g.getUp("Bob");
            g.tp("Bob", 2000, 100, 2000);
            g.unforceAll();
            s.ok("tick freeze");
            s.ticks(3);
            clock = universeTime(s);
            Map<String, double[]> states = Map.of(
                    a, new double[] {7_100_000, 0, 0, 0, 7500, 900},
                    b, new double[] {0, 2_500_000, 0, -1400, 0, 100},
                    empty, new double[] {-7_000_000, 0, 0, 0, -7546, 0});
            g.orbit(a, "earth state " + join(states.get(a)));
            for (int i = 0; i < PLACES.length; i++) {
                g.forceload(PLACES[i][0], PLACES[i][2]);
            }
            s.ticks(20);
            g.orbit(b, "moon state " + join(states.get(b)));
            g.orbit(empty, "earth state " + join(states.get(empty)));
            for (String id : List.of(a, b, c, empty, noFuel)) {
                Game.Entity e = g.entity(id);
                String body = id.equals(b) ? "spacemod:moon" : states.containsKey(id) ? "spacemod:earth" : null;
                SAVED.put(id, new Saved(id, e.pos(), e.rotation(), savedFuel(e), body, states.get(id)));
            }
            g.unforceAll();
            // Alice is still seated when the server stops.
            s.stop();
        }
        assertTrue(SAVED.get(a).fuel() < 200, "used fuel");
        assertEquals(0, SAVED.get(empty).fuel(), 0.0, "a dry tank");
        assertEquals(clock, Nbt.read(Universe.data(earlier).resolve(Universe.CLOCK)).compound("data")
                .longValue("micros"));
        assertFalse(Files.exists(Universe.file(earlier)), "the earlier build writes no universe file");

        // One craft as a save from before fuel existed.
        Path entities = earlier.resolve("world/dimensions/spacemod/space/entities");
        int changed = Region.edit(entities, chunk -> {
            boolean any = false;
            for (Object o : chunk.list("Entities")) {
                Compound e = (Compound) o;
                if (e.containsKey("CraftId") && Nbt.uuid(e.get("CraftId")).toString().equals(noFuel)) {
                    any = e.remove("CraftFuel") != null;
                }
            }
            return any;
        });
        assertEquals(1, changed, "suite setup: removed one fuel field");
        Saved s = SAVED.get(noFuel);
        SAVED.put(noFuel, new Saved(noFuel, s.pos(), s.rotation(), 200, null, null));
    }

    /** The fuel the earlier build saves with the entity; frozen, it has no telemetry to ask. */
    private static double savedFuel(Game.Entity e) {
        Matcher m = Pattern.compile("CraftFuel:([0-9.E-]+)d").matcher(e.nbt());
        assertTrue(m.find(), e.nbt());
        return Double.parseDouble(m.group(1));
    }

    private static String join(double[] v) {
        return String.join(" ", java.util.Arrays.stream(v).mapToObj(Double::toString).toList());
    }

    private static Path copy(String name) {
        Path dir = Env.freshDir("earlier-" + name);
        Env.copyTree(earlier.resolve("world"), dir.resolve("world"));
        return dir;
    }

    private static void load(Game g, double[]... places) {
        for (double[] p : places) {
            g.forceload(p[0], p[2]);
        }
        g.s.ticks(20);
    }

    private static void assertMigrated(Game g, String id) {
        Saved saved = SAVED.get(id);
        Rec r = g.record(id);
        assertEquals(id, r.id());
        assertArrayEquals(saved.pos(), r.position(), 0.0, "position");
        Game.assertSameAttitude(saved.rotation(), r.rotation(), 1e-12);
        assertEquals(saved.fuel(), r.fuel(), 0.0, "fuel");
        assertEquals(saved.body() != null, r.orbiting(), "orbit of " + id);
        if (saved.body() != null) {
            assertEquals(saved.body(), r.body());
            assertEquals(clock, r.anchorTime());
            assertArrayEquals(saved.state(), r.anchorState(), 0.0);
            assertFalse(r.accuracyLost());
        }
        assertEquals("none", r.values().get("absent"), "nobody aboard");
        for (int seat = 0; seat < 4; seat++) {
            assertEquals("free", r.seat(seat));
        }
    }

    private static List<String> all() {
        return List.of(a, b, c, empty, noFuel);
    }

    private static void assertOneOfEach(Game g) {
        load(g, PLACES);
        g.assertListed(all());
        assertEquals(5, g.entities().size(), g.entities().toString());
        for (String id : all()) {
            g.entity(id);
        }
    }

    @Test
    void openedByTheCandidate() {
        Path dir = copy("open");
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            assertEquals(clock, universeTime(s), "the clock continues from the old file");
            g.assertListed(List.of());
            load(g, A);
            g.assertListed(List.of(a));
            assertMigrated(g, a);
            load(g, PLACES);
            g.assertListed(all());
            all().forEach(id -> assertMigrated(g, id));
            s.ok("save-all flush");
            s.ticks(3);
            assertTrue(Files.exists(Universe.file(dir)));
            assertFalse(Files.exists(Universe.data(dir).resolve(Universe.CLOCK)), "renamed");
            assertTrue(Files.exists(Universe.data(dir).resolve(Universe.MIGRATED)), "renamed to .migrated");
            assertEquals(clock, Universe.clock(Universe.read(dir)));
            s.ok("tick unfreeze");
            s.ticks(20);
            assertTrue(universeTime(s) > clock);
            g.join("Alice");
            s.ticks(100);
            // Seated when the earlier build stopped: rejoining must not add or lose a craft.
            assertOneOfEach(g);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertOneOfEach(g);
            s.stop();
        }
        assertFalse(Files.exists(Universe.data(dir).resolve(Universe.CLOCK)));
    }

    private interface Moment {
        void run(Game g);
    }

    /** R10: not lost or duplicated if the process is killed at any later moment. */
    @TestFactory
    List<DynamicTest> killedAfterwards() {
        Map<String, Moment> moments = new LinkedHashMap<>();
        moments.put("beforeAnyChunkLoaded", g -> { });
        moments.put("justAfterTheRecords", g -> load(g, PLACES));
        moments.put("afterUnloadingAgain", g -> {
            load(g, PLACES);
            g.unforceAll();
            all().forEach(g::awaitUnloaded);
            g.s.ticks(100);
        });
        moments.put("afterTheFirstSave", g -> {
            load(g, PLACES);
            g.s.ok("save-all flush");
        });
        moments.put("afterTheFirstSaveAndUnload", g -> {
            load(g, PLACES);
            g.s.ok("save-all flush");
            g.unforceAll();
            all().forEach(g::awaitUnloaded);
            g.s.ticks(100);
        });
        moments.put("afterMovingItToAnotherChunk", g -> {
            move(g);
            g.unforceAll();
            g.awaitUnloaded(c);
            g.s.ticks(100);
        });
        moments.put("afterMovingItAndSaving", g -> {
            load(g, PLACES);
            g.s.ok("save-all flush");
            move(g);
            g.s.ok("save-all flush");
        });
        List<DynamicTest> out = new ArrayList<>();
        moments.forEach((name, moment) -> out.add(DynamicTest.dynamicTest(name, () -> killedAt(name, moment))));
        return out;
    }

    /** Flies the craft that is not orbiting 64 blocks east, across chunks. */
    private static void move(Game g) {
        g.s.ok("execute in spacemod:space run forceload add 8 -392 88 -392");
        g.s.ticks(20);
        g.s.ok("spacemod craft move " + c + " 40 0 0");
        g.s.ticks(32);
        g.s.ok("spacemod craft stop " + c);
        g.s.ticks(2);
        assertTrue(g.entity(c).pos()[0] > 60, "suite setup: moved " + g.entity(c).pos()[0]);
    }

    private static void killedAt(String name, Moment moment) {
        Path dir = copy("kill-" + name);
        try (Server s = Server.start(dir)) {
            moment.run(new Game(s));
            s.kill();
        }
        double[][] moved = {{72, 120, -392}};
        for (int again = 0; again < 2; again++) {
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                assertTrue(universeTime(s) >= clock, "the clock never starts again from zero");
                load(g, moved);
                load(g, PLACES);
                g.s.ticks(20);
                for (String id : all()) {
                    assertEquals(1, g.entitiesOf(id).size(), name + ": entities of " + id + " " + g.entities());
                    assertEquals(SAVED.get(id).fuel(), g.record(id).fuel(), 0.0, "fuel of " + id);
                }
                g.assertListed(all());
                assertEquals(5, g.entities().size(), g.entities().toString());
                if (again == 0) {
                    s.ok("save-all flush");
                    s.kill();
                } else {
                    s.stop();
                }
            }
        }
    }
}
