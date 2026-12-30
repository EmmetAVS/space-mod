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

/** Acceptance item 7: a world written by the build on main at CR-1's approval, opened by the candidate (R10). */
class EarlierWorldTest {

    /** What the earlier build saved for one craft. */
    private record Saved(String craft, double[] pos, double[] rotation, double fuel, boolean infinite, String body,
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
            // CTRL-02: infinite fuel on for an orbiting craft and a still one, and on then off for another.
            g.set(a, "infinite-fuel on");
            g.set(c, "infinite-fuel on");
            g.set(b, "infinite-fuel on");
            g.set(b, "infinite-fuel off");
            g.unforceAll();
            s.ok("tick freeze");
            s.ticks(3);
            clock = new Game(s).clock();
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
                boolean infinite = e.nbt().contains("CraftInfiniteFuel:1b");
                assertEquals(id.equals(a) || id.equals(c), infinite, "suite setup: " + e.nbt());
                SAVED.put(id, new Saved(id, e.pos(), e.rotation(), savedFuel(e), infinite, body, states.get(id)));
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
        SAVED.put(noFuel, new Saved(noFuel, s.pos(), s.rotation(), 200, false, null, null));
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
        if (saved.body() == null) {
            assertArrayEquals(saved.pos(), r.position(), 0.0, "position");
        } else {
            // REGION-04 R1, R10: an orbiting craft in no region has no position.
            r.assertNowhere();
        }
        Game.assertSameAttitude(saved.rotation(), r.rotation(), 1e-12);
        assertEquals(saved.fuel(), r.fuel(), 0.0, "fuel");
        assertEquals(saved.infinite(), r.infiniteFuel(), "infinite fuel of " + id);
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
        assertEveryEntityOnce(g);
    }

    /**
     * One entity for each craft in the world. REGION-04 R1: an orbiting craft is there only with a player,
     * so a visitor takes a seat in each in turn and then leaves the dimension.
     */
    private static void assertEveryEntityOnce(Game g) {
        List<String> parked = all().stream().filter(id -> !g.record(id).orbiting()).toList();
        for (String id : all()) {
            assertEquals(parked.contains(id) ? 1 : 0, g.entitiesOf(id).size(), "entities of " + id + " " + g.entities());
        }
        assertEquals(parked.size(), g.entities().size(), g.entities().toString());
        g.join("Visitor");
        for (String id : all()) {
            if (parked.contains(id)) {
                continue;
            }
            g.seatUnloaded("Visitor", id, 1);
            assertEquals(1, g.entitiesOf(id).size(), "entities of " + id + " " + g.entities());
            g.s.ok("spacemod craft unseat Visitor");
            g.s.ok("execute in minecraft:overworld run tp Visitor 0 90 0");
            g.await("craft " + id + " left", 40, () -> g.entitiesOf(id).isEmpty());
        }
        g.leave("Visitor");
    }

    @Test
    void openedByTheCandidate() {
        Path dir = copy("open");
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            assertEquals(clock, new Game(s).clock(), "the clock continues from the old file");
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
            assertTrue(new Game(s).clock() > clock);
            g.join("Alice");
            s.ticks(100);
            // Seated when the earlier build stopped: rejoining must not add or lose a craft.
            assertOneOfEach(g);
            // The migrated infinite fuel works: a burn moves the craft and uses none.
            g.seat("Alice", a, 0);
            Rec unburnt = g.record(a);
            g.burn("Alice", a, 10);
            Rec burnt = g.record(a);
            assertTrue(burnt.anchorTime() > unburnt.anchorTime(), "the engine ran");
            assertEquals(unburnt.fuel(), burnt.fuel(), 0.0, "infinite fuel");
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertOneOfEach(g);
            s.stop();
        }
        assertFalse(Files.exists(Universe.data(dir).resolve(Universe.CLOCK)));
    }

    /** Every place in the tag that holds this long, as a way of replacing it. */
    private static void fieldsHolding(Compound tag, long value, long replacement, List<Runnable> out) {
        tag.forEach((key, v) -> {
            if (v instanceof Long l && l == value) {
                out.add(() -> tag.put(key, replacement));
            } else if (v instanceof Compound inner) {
                fieldsHolding(inner, value, replacement, out);
            }
        });
    }

    /**
     * Gives saved craft other orbit times. FLY-01 does not name the key, so the field is found by its
     * value: every orbit in the earlier world was placed at the one, frozen, clock value.
     */
    private static void setOrbitTimes(Path dir, Map<String, Long> times) {
        int[] found = {0};
        Region.edit(dir.resolve("world/dimensions/spacemod/space/entities"), chunk -> {
            boolean any = false;
            for (Object o : chunk.list("Entities")) {
                Compound e = (Compound) o;
                Long time = e.containsKey("CraftId") ? times.get(Nbt.uuid(e.get("CraftId")).toString()) : null;
                if (time != null) {
                    List<Runnable> fields = new ArrayList<>();
                    fieldsHolding(e, clock, time, fields);
                    assertEquals(1, fields.size(), "suite setup: one field holds the orbit time: " + e);
                    fields.get(0).run();
                    found[0]++;
                    any = true;
                }
            }
            return any;
        });
        assertEquals(times.size(), found[0], "suite setup: orbit times changed");
    }

    private static void assertDropped(Game g, String id) {
        Rec r = g.record(id);
        assertFalse(r.orbiting(), "a negative orbit time gives no trajectory: " + r.values());
        assertEquals("none", r.region());
        assertArrayEquals(SAVED.get(id).pos(), r.position(), 0.0);
        assertEquals(SAVED.get(id).fuel(), r.fuel(), 0.0);
    }

    private static void assertOrbit(Game g, String id, long anchorTime, boolean lost) {
        Rec r = g.record(id);
        assertTrue(r.orbiting(), "orbit of " + id);
        r.assertNowhere();
        assertEquals(SAVED.get(id).body(), r.body());
        assertEquals(anchorTime, r.anchorTime(), "anchor time of " + id);
        assertArrayEquals(SAVED.get(id).state(), r.anchorState(), 0.0, "position and velocity are kept");
        assertEquals(lost, r.accuracyLost(), "accuracy lost of " + id);
        if (lost) {
            assertFalse(r.stateGuaranteed());
        }
    }

    /**
     * R10 and R7: a negative orbit time gives no trajectory; one later than the clock + 50,000 keeps
     * position and velocity at the clock with accuracy lost; times inside are kept.
     */
    @TestFactory
    List<DynamicTest> orbitTimesOutsideTheLimits() {
        long ahead = Universe.TIME_AHEAD;
        return List.of(
                DynamicTest.dynamicTest("justOutsideAndInside", () -> orbitTimes("near",
                        -1, clock + ahead + 1, clock + ahead)),
                DynamicTest.dynamicTest("farOutsideAndZero", () -> orbitTimes("far",
                        Long.MIN_VALUE, Long.MAX_VALUE, 0)));
    }

    private static void orbitTimes(String name, long negative, long late, long kept) {
        Path dir = copy("times-" + name);
        setOrbitTimes(dir, Map.of(a, negative, b, late, empty, kept));
        for (int again = 0; again < 2; again++) {
            // Frozen, so the clock stays at the value in the old file.
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                assertEquals(clock, g.clock());
                load(g, PLACES);
                g.assertListed(all());
                assertDropped(g, a);
                assertOrbit(g, b, clock, true);
                assertOrbit(g, empty, kept, false);
                s.stop();
            }
            // The file written from them is valid.
            assertEquals(clock, Universe.clock(Universe.read(dir)));
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            assertTrue(g.record(b).accuracyLost(), "stays lost");
            s.stop();
        }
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
                assertTrue(new Game(s).clock() >= clock, "the clock never starts again from zero");
                load(g, moved);
                load(g, PLACES);
                g.s.ticks(20);
                for (String id : all()) {
                    assertEquals(SAVED.get(id).fuel(), g.record(id).fuel(), 0.0, "fuel of " + id);
                    assertEquals(SAVED.get(id).infinite(), g.record(id).infiniteFuel(), "infinite fuel of " + id);
                }
                g.assertListed(all());
                assertEveryEntityOnce(g);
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
