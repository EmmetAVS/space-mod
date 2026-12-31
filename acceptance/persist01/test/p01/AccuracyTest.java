package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import p01.Nbt.Compound;
import spacemod.frames.AstroState;

/** Acceptance item 5: accuracy lost (R7), and the unavailable state of R6. */
class AccuracyTest {

    private static final String SUN = "spacemod:sun";

    /** A circular heliocentric state at a radius. */
    private static double[] sun(double radius) {
        return Coast.circular(Coast.mu(SUN), radius);
    }

    /** Stops the server's world, sets the clock and one craft's anchor, and returns the anchor. */
    private static AstroState edit(Path dir, String craft, long clock, long anchorTime, double[] state) {
        Compound root = Universe.read(dir);
        Universe.dataOf(root).put("Clock", clock);
        Universe.craft(root).get(UUID.fromString(craft))
                .put("Trajectory", Universe.trajectory(SUN, anchorTime, state));
        Nbt.write(Universe.file(dir), root);
        return Coast.state(SUN, anchorTime, state);
    }

    /** A stopped world with one craft, unloaded, about the Sun. */
    private static String world(Path dir) {
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            String c = g.spawn(8, 100, 8, 0);
            g.orbit(c, "sun circular 150000000");
            s.stop();
            return c;
        }
    }

    private static boolean storedLost(Path dir, String craft) {
        return (byte) (Byte) Universe.craft(Universe.read(dir)).get(UUID.fromString(craft))
                .compound("Trajectory").get("AccuracyLost") == 1;
    }

    private static boolean readClockAndStop(Server s) {
        s.stop();
        return true;
    }

    @Test
    void timePassingNeverSetsItAndASavedOneStays() {
        Path dir = Env.freshDir("lost-hop");
        String c = world(dir);
        double[] far = sun(3e13);
        AstroState origin = edit(dir, c, 0, 0, far);
        long hops = 2 * Coast.HOP + 5 * Coast.SECOND;
        assertFalse(Coast.stateAt(origin, hops).accuracyGuaranteed(), "suite case: an unguaranteed coast");

        // The anchor does not move, so nothing is lost, though the state is not guaranteed.
        edit(dir, c, 10 * Coast.SECOND, 0, far);
        assertFalse(Coast.stateAt(origin, 10 * Coast.SECOND).accuracyGuaranteed(), "suite case");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            Rec r = g.record(c);
            assertFalse(r.accuracyLost(), "the anchor has not moved");
            assertFalse(r.stateGuaranteed());
            s.stop();
        }

        edit(dir, c, hops, 0, far);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            Rec r = g.record(c);
            assertFalse(r.accuracyLost(), "only a burn sets it (CORE-14 R7): " + r.values());
            assertFalse(r.stateGuaranteed());
            Coast.assertCoasting(origin, r);
            readClockAndStop(s);
        }
        assertFalse(storedLost(dir, c), "saved");

        // Lost in the file: more time, a load and unload, and another restart.
        Compound root = Universe.read(dir);
        Universe.craft(root).get(UUID.fromString(c)).compound("Trajectory").put("AccuracyLost", (byte) 1);
        Universe.dataOf(root).put("Clock", 5 * Coast.HOP);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            assertTrue(g.record(c).accuracyLost(), "through more time");
            // REGION-04 R1: an orbiting craft is loaded with a player and unloaded without one.
            g.join("Alice");
            g.seatUnloaded("Alice", c, 0);
            g.entity(c);
            g.leave("Alice");
            g.unforceAll();
            g.awaitUnloaded(c);
            assertTrue(g.record(c).accuracyLost(), "through load and unload");
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertTrue(g.record(c).accuracyLost(), "through a restart");
            g.orbit(c, "clear");
            assertFalse(g.record(c).orbiting());
            g.orbit(c, "earth circular 400");
            Rec r = g.record(c);
            assertFalse(r.accuracyLost(), "a placement starts a new trajectory");
            assertTrue(r.stateGuaranteed());
            s.stop();
        }
        assertFalse(storedLost(dir, c));

        // A placement over a trajectory that has lost accuracy, without clearing first.
        edit(dir, c, 5 * Coast.HOP, 0, far);
        root = Universe.read(dir);
        Universe.craft(root).get(UUID.fromString(c)).compound("Trajectory").put("AccuracyLost", (byte) 1);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            assertTrue(g.record(c).accuracyLost());
            g.orbit(c, "moon circular 100");
            assertFalse(g.record(c).accuracyLost());
            s.stop();
        }
    }

    @Test
    void anUnguaranteedBurnSetsItAndItStays() {
        Path dir = Env.freshDir("lost-burn");
        String c = world(dir);
        // Inside CORE-01's range but beyond CORE-06's 1e12 m for a burn.
        double[] far = sun(3e12);
        AstroState origin = edit(dir, c, 1000 * Coast.SECOND, 0, far);
        assertTrue(Coast.stateAt(origin, 1000 * Coast.SECOND).accuracyGuaranteed(), "suite case: coast");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            assertFalse(g.record(c).accuracyLost(), "nothing has moved the anchor");
            assertTrue(g.record(c).stateGuaranteed());
            g.forceload(8, 8);
            s.ticks(20);
            // The craft is not loaded. 3e12 m out its place changes by millimetres from tick to tick.
            g.join("Alice");
            g.seatUnloadedPlacedWithinOneTick("Alice", c, 0);
            g.burn("Alice", c, 10);
            Rec burnt = g.record(c);
            assertTrue(burnt.anchorTime() > 0 && burnt.fuel() < 200, "the burn moved the anchor");
            assertTrue(burnt.accuracyLost(), "an unguaranteed burn: " + burnt.values());
            assertFalse(burnt.stateGuaranteed());
            g.burn("Alice", c, 4);
            assertTrue(g.record(c).accuracyLost(), "through another burn");
            g.getUp("Alice");
            g.unforceAll();
            g.tp("Alice", 2000, 100, 2000);
            g.awaitUnloaded(c);
            assertTrue(g.record(c).accuracyLost(), "through unload");
            s.stop();
        }
        assertTrue(storedLost(dir, c));
        Compound root = Universe.read(dir);
        Universe.dataOf(root).put("Clock", Universe.clock(root) + 2 * Coast.HOP);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(30);
            assertTrue(g.record(c).accuracyLost(), "through a restart and more time");
            s.stop();
        }
    }

    /** A guaranteed burn loses nothing; a later one, after accuracy was lost, does not restore it. */
    @Test
    void aGuaranteedBurnNeitherSetsNorClearsIt() {
        Path dir = Env.freshDir("lost-not");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(8, 8);
            String c = g.spawn(8, 100, 8, 0);
            g.orbit(c, "earth circular 400");
            g.joinAndSeat("Alice", c, 0);
            g.burn("Alice", c, 10);
            Rec r = g.record(c);
            assertTrue(r.fuel() < 200);
            assertFalse(r.accuracyLost());
            assertTrue(r.stateGuaranteed());
            s.stop();
        }
        Compound root = Universe.read(dir);
        String c = Universe.craft(root).keySet().iterator().next().toString();
        Universe.craft(root).get(UUID.fromString(c)).compound("Trajectory").put("AccuracyLost", (byte) 1);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(8, 8);
            s.ticks(20);
            assertTrue(g.record(c).accuracyLost(), "as loaded from the file");
            assertFalse(g.record(c).stateGuaranteed());
            g.join("Alice");
            s.ticks(100);
            g.assertSeated("Alice", c, 0);
            g.burn("Alice", c, 10);
            assertTrue(g.record(c).accuracyLost(), "a guaranteed burn does not restore it");
            s.stop();
        }
    }

    /** R3, R6: a state core cannot compute. */
    @Test
    void anUnavailableStateIsReportedAndKept() {
        Path dir = Env.freshDir("unavailable");
        String c = world(dir);
        double[] radial = {1.5e11, 0, 0, 1000, 0, 0};
        for (long clock : new long[] {100 * Coast.SECOND, 3 * Coast.HOP}) {
            edit(dir, c, clock, 0, radial);
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                s.ticks(30);
                Rec r = g.record(c);
                assertTrue(r.stateUnavailable(), "state=" + r.values().get("state"));
                assertTrue(r.values().get("state").length() > "unavailable ".length(), "with the reason");
                assertFalse(r.stateGuaranteed());
                assertEquals(0, r.anchorTime(), "the anchor cannot be moved");
                assertArrayEquals(radial, r.anchorState(), 0.0);
                g.forceload(8, 8);
                s.ticks(20);
                // REGION-04 R12: a craft without a state has no region, entity or Minecraft position.
                g.record(c).assertNowhere();
                assertTrue(g.entitiesOf(c).isEmpty(), "no entity without a state: " + g.entities());
                g.assertListed(java.util.List.of(c));
                s.stop();
            }
            assertArrayEquals(radial, Universe.craft(Universe.read(dir)).values().stream().map(x -> {
                Compound t = x.compound("Trajectory");
                return new double[] {(Double) t.get("X"), (Double) t.get("Y"), (Double) t.get("Z"),
                    (Double) t.get("VX"), (Double) t.get("VY"), (Double) t.get("VZ")};
            }).findFirst().orElseThrow(), 0.0, "kept in the file");
        }
    }
}
