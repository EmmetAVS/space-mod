package p01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import p01.Nbt.Compound;

/** R9 and R10: the clock does not advance beyond 2^62 (CORE-14 R7), and an old clock value up to it is continued. */
class ClockLimitTest {

    private static final long MAX = Universe.MAX_CLOCK;
    private static final String EARTH = "spacemod:earth";

    /** A stopped world with one orbiting craft, unloaded. */
    private static String world(Path dir) {
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            String c = g.spawn(8, 100, 8, 0);
            g.orbit(c, "earth circular 400");
            g.unforceAll();
            s.stop();
            return c;
        }
    }

    /** Sets the clock, and anchors the craft there. */
    private static void setClock(Path dir, String craft, long clock) {
        Compound root = Universe.read(dir);
        Universe.dataOf(root).put("Clock", clock);
        Universe.craft(root).get(UUID.fromString(craft)).put("Trajectory",
                Universe.trajectory(EARTH, clock, Coast.circular(Coast.mu(EARTH), 6_771_000)));
        Nbt.write(Universe.file(dir), root);
    }

    @Test
    void theClockStopsAtTheLimit() {
        Path dir = Env.freshDir("clock-limit");
        String c = world(dir);
        // Two ticks short.
        setClock(dir, c, MAX - 2 * Coast.TICK);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(40);
            assertEquals(MAX, g.clock());
            s.ticks(40);
            assertEquals(MAX, g.record(c).time(), "it stays there");
            g.assertListed(List.of(c));
            s.ok("save-all flush");
            s.ticks(3);
            assertEquals(MAX, Universe.clock(Universe.read(dir)));
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(20);
            assertEquals(MAX, g.clock(), "the saved file loads");
            g.orbit(c, "earth circular 500");
            Rec r = g.record(c);
            assertEquals(MAX, r.anchorTime());
            assertFalse(r.stateUnavailable());
            s.stop();
        }
        assertEquals(MAX, Universe.clock(Universe.read(dir)));
    }

    @Test
    void theClockDoesNotPassTheLimitByPartOfATick() {
        Path dir = Env.freshDir("clock-limit-part");
        String c = world(dir);
        setClock(dir, c, MAX - 75_000);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(40);
            long stopped = g.clock();
            assertTrue(stopped >= MAX - 25_000 && stopped <= MAX, "clock " + stopped);
            s.ticks(40);
            assertEquals(stopped, g.clock(), "it stays there");
            s.stop();
        }
        assertTrue(Universe.clock(Universe.read(dir)) <= MAX);
    }

    @Test
    void anOldClockFileAtTheLimitIsContinued() {
        oldClock("old-clock-limit", MAX);
    }

    @Test
    void anOldClockFileJustShortOfTheLimitIsContinuedUpToIt() {
        oldClock("old-clock-short", MAX - 2 * Coast.TICK);
    }

    private static void oldClock(String name, long micros) {
        Path dir = Env.freshDir(name);
        world(dir);
        int dataVersion = (Integer) Universe.read(dir).get("DataVersion");
        Path clock = Universe.data(dir).resolve(Universe.CLOCK);
        try {
            Files.delete(Universe.file(dir));
            Files.deleteIfExists(Universe.old(dir));
            Env.delete(dir.resolve("world/dimensions/spacemod/space"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Nbt.write(clock, new Compound().with("data", new Compound().with("micros", micros))
                .with("DataVersion", dataVersion));
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(40);
            assertEquals(MAX, g.clock());
            s.ok("save-all flush");
            s.ticks(3);
            assertEquals(MAX, Universe.clock(Universe.read(dir)));
            assertFalse(Files.exists(clock), "renamed");
            assertTrue(Files.exists(Universe.data(dir).resolve(Universe.MIGRATED)), "renamed to .migrated");
            s.stop();
        }
    }
}
