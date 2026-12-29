package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Acceptance items 9 (the recentring interval, R3 and R13) and 8 (height, R3). The interval cases
 * run with the game running, so that server ticks and universe time go together.
 */
class RecentreTest {

    /** Watches a region's origin and returns the universe times, in ticks, at which it was replaced. */
    private static List<Long> watch(Game g, String region, int ticks, Runnable eachTime) {
        List<Long> replaced = new ArrayList<>();
        Out last = g.region(region);
        long start = last.time() / 50_000;
        while (last.time() / 50_000 - start < ticks) {
            eachTime.run();
            Out now = g.region(region);
            double[] coasted = Space.at(last.get("body"), last.time(), last.numbers("origin", 6), now.time());
            if (Space.distance(Space.pos(coasted), Space.pos(now.numbers("origin", 6))) > 0.01) {
                replaced.add(now.time() / 50_000);
            }
            last = now;
        }
        return replaced;
    }

    /** The mean is pushed beyond the threshold all the time, so the interval alone paces recentring. */
    @ParameterizedTest
    @CsvSource({"0, 40, 400", "10, 10, 200", "100, 100, 500"})
    void neverCloserThanTheIntervalAndSoonAfterIt(int property, int interval, int ticks) {
        Server.Options options = Server.options().view(10);
        if (property > 0) {
            options.property("spacemod.region.recentreTicks", property);
        }
        try (Server s = Server.start(Env.freshDir("interval-" + property), options)) {
            Game g = new Game(s);
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 10, at[1], at[2]);
            g.await("F floats", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(a)));
            String region = g.regionOf(a);
            int[] side = {1};
            List<Long> times = watch(g, region, ticks, () -> {
                // Always 180 blocks from the craft, on alternating sides.
                double[] craft = g.entity(a).pos();
                side[0] = -side[0];
                g.tp("F", craft[0] + 180 * side[0], craft[1], craft[2]);
            });
            assertTrue(times.size() >= ticks / (interval + 20) - 1, "recentred " + times);
            for (int i = 1; i < times.size(); i++) {
                long gap = times.get(i) - times.get(i - 1);
                assertTrue(gap >= interval - 4, "closer than the interval of " + interval + " ticks: " + times);
            }
        }
    }

    /** R1, whatever fraction of a block the mean of craft and player has moved by along each axis. */
    @Test
    void aRecentredRegionIsAnchoredAtTheCentreOfItsCell() {
        double[][] moves = {{181.98, 0.98, 1.98}, {180.5, -1.5, 0.5}, {-181.02, 1.02, -1.02}, {0.6, 111.4, 181.2},
                {-0.02, -111.02, -0.02}, {180, 0, 0}};
        try (Server s = Server.start(Env.freshDir("recentre-anchor"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 8, at[1], at[2]);
            String region = g.regionOf(a);
            List<String> wrong = new ArrayList<>();
            for (double[] move : moves) {
                g.advance(60);
                s.ticks(20);
                double[] craft = g.entity(a).pos();
                g.tp("F", Space.add(craft, move));
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 1);
                s.ticks(20);
                assertEquals(region, g.regionOf(a));
                try {
                    Game.assertAnchoredAtTheCentre(g.region(region));
                } catch (AssertionError e) {
                    wrong.add(java.util.Arrays.toString(move) + ": " + e.getMessage());
                }
                g.tp("F", Space.add(g.entity(a).pos(), new double[] {8, 0, 0}));
            }
            assertEquals(List.of(), wrong);
        }
    }

    @Test
    void underSteadyThrustTheIntervalHolds() {
        try (Server s = Server.start(Env.freshDir("interval-thrust"),
                Server.options().property("spacemod.region.recentreTicks", 160))) {
            Game g = new Game(s);
            String a = g.launch("A", Space.base());
            String region = g.regionOf(a);
            for (int i = 0; i < 4; i++) {
                s.request("pilot", "A", a, 0, 1, false);
                s.ticks(1);
            }
            s.request("pilot", "A", a, 0, 0, true);
            int[] n = {0};
            List<Long> times = watch(g, region, 540, () -> {
                // Keeps the engine lit: CTRL-01 R1 cuts it after 0.5 s without input.
                s.request("pilot", "A", a, 0, 0, false);
                if (++n[0] % 10 == 0) {
                    g.assertSeated("A", a, 0);
                }
            });
            assertTrue(g.craft(a).number("fuel_kg") < 100, "the engine was burning");
            assertTrue(times.size() >= 2, "recentred " + times);
            for (int i = 1; i < times.size(); i++) {
                assertTrue(times.get(i) - times.get(i - 1) >= 156, "closer than 160 ticks: " + times);
            }
        }
    }

    @Test
    void heightHarmsNothingAndBlocksReachFromMinus384To639() {
        try (Server s = Server.start(Env.freshDir("height"))) {
            Game g = new Game(s);
            g.forceload(200, 200);
            s.ticks(30);
            g.block(200, -384, 200, "minecraft:stone");
            g.block(200, 639, 200, "minecraft:stone");
            assertTrue(g.isBlock(200, -384, 200, "minecraft:stone"));
            assertTrue(g.isBlock(200, 639, 200, "minecraft:stone"));
            for (int y : new int[] {-385, 640}) {
                assertTrue(!s.run("execute in spacemod:space run setblock 200 " + y + " 200 minecraft:stone")
                        .success(), "no blocks at " + y);
            }
            String craft = g.spawn(210, -700, 210);
            g.arrive("A", 200.5, 64, 205.5);
            s.ok("gamemode survival A");
            g.summonItem("deep", new double[] {205.5, -900, 205.5});
            g.summonRidden("high", new double[] {195.5, 1500, 205.5});
            for (double y : new double[] {-900, 1500}) {
                g.tp("A", 200.5, y, 205.5);
                s.ticks(200);
                Game.Player p = g.player("A");
                assertTrue(p.alive() && p.health() == 20.0, "unharmed at " + y + ": " + p);
                assertEquals(y, p.pos()[1], 0.01, "stays");
            }
            assertEquals(-900, g.thing("deep").pos()[1], 0.01);
            assertEquals(1500, g.thing("high").pos()[1], 0.01);
            assertEquals(1, g.tagged("highc").size());
            assertEquals(-700, g.entity(craft).pos()[1], 0.01);
        }
    }
}
