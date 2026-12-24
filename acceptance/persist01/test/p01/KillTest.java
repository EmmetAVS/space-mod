package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Acceptance item 2: after a kill, the clock and records are those of one completed write. */
class KillTest {

    /** What one completed write holds: everything in it is told apart by the generation. */
    private record Generation(int n, long clock, double x, int crafts) {}

    private static double x(int n) {
        return 7_000_000 + 1000.0 * n;
    }

    @Test
    void killAroundAWrite() throws InterruptedException {
        Path dir = Env.freshDir("kill");
        Random random = new Random(20261223);
        String marked;
        Generation saved;
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            marked = g.spawn(8, 100, 8, 0);
            s.ok("save-off");
            saved = prepare(g, marked, 1);
            s.ok("save-all flush");
            s.kill();
        }
        int older = 0;
        int newer = 0;
        for (int round = 0; round < 24; round++) {
            Generation next = null;
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                assertWorld(g, marked, saved);
                s.ok("save-off");
                // A few completed writes, then one which the kill races.
                for (int i = random.nextInt(3); i > 0; i--) {
                    saved = prepare(g, marked, saved.n() + 1);
                    s.ok("save-all flush");
                }
                next = prepare(g, marked, saved.n() + 1);
                s.console("save-all flush");
                Thread.sleep(random.nextInt(round % 2 == 0 ? 60 : 250));
                s.kill();
            }
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                long time = g.record(marked).time();
                assertTrue(time == saved.clock() || time == next.clock(),
                        "round " + round + ": clock " + time + " is neither " + saved + " nor " + next);
                if (time == next.clock()) {
                    saved = next;
                    newer++;
                } else {
                    older++;
                }
                assertWorld(g, marked, saved);
                s.kill();
            }
        }
        System.out.println("kill rounds: previous write loaded " + older + ", raced write loaded " + newer);
    }

    /** Changes clock and records together, so that the next write is unlike every other. */
    private static Generation prepare(Game g, String marked, int n) {
        g.s.ok("tick step 3");
        g.s.ticks(6);
        double x = x(n);
        g.orbit(marked, "earth state " + x + " 0 0 0 " + Math.sqrt(Coast.mu("spacemod:earth") / x) + " 0");
        Rec r = g.record(marked);
        // Odd generations have a second craft.
        List<String> others = new ArrayList<>(g.list());
        others.removeIf(line -> line.startsWith(Game.shortId(marked)));
        for (String line : others) {
            g.s.ok("spacemod craft remove " + line.substring(0, 8));
        }
        if (n % 2 == 1) {
            g.spawn(8, 110, 8, 0);
        }
        return new Generation(n, r.time(), x, n % 2 == 1 ? 2 : 1);
    }

    private static void assertWorld(Game g, String marked, Generation expected) {
        Rec r = g.record(marked);
        assertEquals(expected.clock(), r.time(), "clock of generation " + expected.n());
        assertEquals(expected.clock(), r.anchorTime(), "records and clock from one write");
        assertArrayEquals(new double[] {expected.x(), 0, 0},
                java.util.Arrays.copyOf(r.anchorState(), 3), 0.0, "records of generation " + expected.n());
        assertEquals(expected.crafts(), g.list().size(), "craft of generation " + expected.n() + ": " + g.list());
    }
}
