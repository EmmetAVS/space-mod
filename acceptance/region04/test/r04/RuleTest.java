package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;
import static r04.Game.merge;
import static r04.Game.split;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Acceptance item 2: where regions exist (R1) and who shares one (R2). */
class RuleTest {

    private static Server server(String name, int view) {
        return Server.start(Env.freshDir(name), Server.options().view(view));
    }

    /** Ticks after which two craft, coasting from {@code a} and {@code b}, are that far apart. */
    private static int ticksUntil(double[] a, double[] b, double distance, boolean growing) {
        for (int n = 0; n <= 4000; n++) {
            double d = Space.distance(Space.pos(Space.at(Space.EARTH, 0, a, n * 50_000L)),
                    Space.pos(Space.at(Space.EARTH, 0, b, n * 50_000L)));
            if (growing ? d >= distance : d <= distance) {
                return n;
            }
        }
        throw new AssertionError("suite case: never " + distance + " apart");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 4, 10, 32})
    void mergeDistanceFollowsTheViewDistance(int view) {
        try (Server s = server("merge-distance-" + view, view)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double m = merge(view);
            double in = apart(m - 6);
            double out = apart(m + 8);
            // In any direction: one inside along a slant, one outside the opposite way.
            String near = g.unmanned(Space.offset(Space.base(), 0.6 * in, 0.8 * in, 0));
            String far = g.unmanned(Space.offset(Space.base(), -0.6 * out, -0.8 * out, 0));
            g.await("the craft inside the merge distance joins", 100, () -> !g.regionOf(near).equals("none"));
            s.ticks(150);
            g.assertSameRegion(a, near);
            assertEquals("none", g.regionOf(far), "a craft beyond the merge distance has no region");
            assertEquals("none", g.craft(far).get("position"));
            assertTrue(g.entitiesOf(far).isEmpty(), "and no entity");
            Out r = g.region(g.regionOf(a));
            assertEquals(m, r.number("merge_distance"), 0.0);
            assertEquals(split(view), r.number("split_distance"), 0.0);
            assertTrue(r.ids("craft").containsAll(List.of(a, near)) && r.ids("craft").size() == 2, "" + r.values());
            assertEquals(List.of(Universe.offline("A").toString()), r.ids("players"));
            assertEquals("none", r.get("structure"));
            assertEquals(1, g.regions().size());
            g.assertPlaced(near);
        }
    }

    @Test
    void mergingLooksTwentySecondsAhead() {
        try (Server s = server("twenty-seconds", 4)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double m = merge(4);
            double[] base = Space.base();
            // Inside now; 20 s from now 40 m outside.
            String leaving = g.unmanned(Space.offset(base, new double[] {apart(m - 20), 0, 0},
                    new double[] {3, 0, 0}));
            // Inside now and still inside 20 s from now.
            String slow = g.unmanned(Space.offset(base, new double[] {-apart(m - 20), 0, 0},
                    new double[] {-0.5, 0, 0}));
            // Inside now, on the far side of the other in 20 s.
            String fast = g.unmanned(Space.offset(base, new double[] {0, 0, apart(m - 6)}, new double[] {0, 0, -30}));
            g.await("the slow one joins", 100, () -> !g.regionOf(slow).equals("none"));
            s.ticks(150);
            g.assertSameRegion(a, slow);
            assertEquals("none", g.regionOf(leaving), "leaving within 20 s");
            assertEquals("none", g.regionOf(fast), "a fast pass causes no transfer");
        }
    }

    @Test
    void anApproachMergesOnceWithinTheDistance() {
        try (Server s = server("approach", 4)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] from = Space.offset(Space.base(), new double[] {0, apart(merge(4) + 20), 0},
                    new double[] {0, -2, 0});
            long t0 = g.clock();
            String b = g.unmanned(from);
            assertEquals(t0, g.clock(), "frozen");
            s.ticks(120);
            assertEquals("none", g.regionOf(b), "still beyond the merge distance");
            int near = ticksUntil(Space.base(), from, apart(merge(4) + 8), false);
            g.advance(near);
            s.ticks(120);
            assertEquals("none", g.regionOf(b), "still beyond the merge distance after closing in");
            g.advance(ticksUntil(Space.base(), from, apart(merge(4) - 8), false) - near);
            g.await("merged once within", 100, () -> !g.regionOf(b).equals("none"));
            g.assertSameRegion(a, b);
        }
    }

    @Test
    void membersStayToTheSplitDistanceAndLeaveBeyondIt() {
        try (Server s = server("hysteresis", 10)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] from = Space.offset(Space.base(), new double[] {0, apart(80), 0}, new double[] {0, 5, 0});
            String b = g.unmanned(from);
            g.await("joined", 100, () -> !g.regionOf(b).equals("none"));
            String region = g.regionOf(a);
            int done = 0;
            // Beyond the merge distance (192 m) and up to the split distance (320 m) it stays.
            for (double gap : new double[] {200, 260, 313}) {
                int n = ticksUntil(Space.base(), from, apart(gap), true);
                g.advance(n - done);
                done = n;
                s.ticks(110);
                assertEquals(region, g.regionOf(a), "gap " + gap);
                assertEquals(region, g.regionOf(b), "linked at a gap of " + gap);
                g.assertPlaced(b);
            }
            g.advance(ticksUntil(Space.base(), from, apart(327), true) - done);
            g.await("left beyond the split distance", 100, () -> g.regionOf(b).equals("none"));
            g.await("and its entity is gone", 40, () -> g.entitiesOf(b).isEmpty());
            assertEquals(region, g.regionOf(a));
            assertEquals(1, g.regions().size(), "a group without player or structure gets no region");
            assertEquals("none", g.craft(b).get("position"));
        }
    }

    @Test
    void aConstantDistanceNeverChangesRegionOnAPolarOrbit() {
        try (Server s = server("constant", 10)) {
            Game g = new Game(s);
            g.freeze();
            double i = Math.PI / 2;
            java.util.function.DoubleFunction<double[]> ahead =
                    chord -> Space.circular(2 * Math.asin(chord / (2 * Space.R)), i);
            String a = g.launch("A", Space.circular(0, i));
            String inBand = g.unmanned(ahead.apply(apart(150)));
            String outside = g.unmanned(ahead.apply(-apart(210)));
            g.await("joined at view distance 10", 100, () -> !g.regionOf(inBand).equals("none"));
            // At 4 the gap of 150 m is beyond merging (96) and within splitting (224).
            g.viewDistance(4);
            String region = g.regionOf(a);
            for (int k = 0; k < 6; k++) {
                g.advance(5000);
                s.ticks(20);
                assertEquals(region, g.regionOf(a), "after " + 250 * (k + 1) + " s");
                assertEquals(region, g.regionOf(inBand), "after " + 250 * (k + 1) + " s");
                assertEquals("none", g.regionOf(outside), "after " + 250 * (k + 1) + " s");
                g.assertPlaced(inBand);
            }
        }
    }

    /** Two players, each in a craft in a region of their own, {@code gap} apart. */
    private record Pair(String a, String b, String ra, String rb) {}

    private static Pair pair(Game g, double gap) {
        String a = g.launch("A", Space.base());
        String b = g.launch("B", Space.offset(Space.base(), apart(gap), 0, 0));
        g.s.ticks(40);
        g.assertDifferentRegions(a, b);
        return new Pair(a, b, g.regionOf(a), g.regionOf(b));
    }

    private static void floating(Game g, String name, String craft) {
        double[] p = g.entity(craft).pos();
        g.arrive(name, p[0], p[1] + 6, p[2]);
        g.await(name + " is in the craft's region", 100,
                () -> g.regionOfPlayer(name).equals(g.regionOf(craft)));
    }

    private static void awaitMerge(Game g, Pair p) {
        g.awaitSameRegion(p.a(), p.b(), 200);
        assertEquals(1, g.regions().size());
    }

    @Test
    void theSideWithMoreConnectedPlayersStays() {
        try (Server s = server("stays-players", 2)) {
            Game g = new Game(s);
            g.freeze();
            Pair p = pair(g, 150);
            floating(g, "C", p.b());
            // Raising the view distance is what brings them together.
            g.viewDistance(10);
            awaitMerge(g, p);
            assertEquals(p.rb(), g.regionOf(p.a()), "the younger region has more players and is kept");
        }
    }

    @Test
    void thenTheSideWithMoreCraftStays() {
        try (Server s = server("stays-craft", 2)) {
            Game g = new Game(s);
            g.freeze();
            Pair p = pair(g, 150);
            String extra = g.unmanned(Space.offset(Space.base(), apart(150) + 60, 0, 0));
            g.awaitSameRegion(p.b(), extra, 100);
            g.viewDistance(10);
            awaitMerge(g, p);
            assertEquals(p.rb(), g.regionOf(p.a()));
        }
    }

    @Test
    void thenTheOlderRegionStays() {
        try (Server s = server("stays-older", 2)) {
            Game g = new Game(s);
            g.freeze();
            Pair p = pair(g, 150);
            g.viewDistance(10);
            awaitMerge(g, p);
            assertEquals(p.ra(), g.regionOf(p.b()));
        }
    }

    @Test
    void loweringTheViewDistanceSplitsAndTheSideWithMorePlayersKeepsTheRegion() {
        try (Server s = server("split-players", 2)) {
            Game g = new Game(s);
            g.freeze();
            Pair p = pair(g, 260);
            floating(g, "C", p.b());
            g.viewDistance(32);
            awaitMerge(g, p);
            String merged = g.regionOf(p.a());
            g.viewDistance(2);
            g.await("split", 200, () -> !g.regionOf(p.a()).equals(g.regionOf(p.b())));
            assertEquals(merged, g.regionOf(p.b()));
            assertNotEquals("none", g.regionOf(p.a()), "the side that goes has a player and gets a region");
        }
    }

    @Test
    void inAnEvenSplitTheSmallestIdStays() {
        try (Server s = server("split-even", 2)) {
            Game g = new Game(s);
            g.freeze();
            Pair p = pair(g, 260);
            g.viewDistance(32);
            awaitMerge(g, p);
            String merged = g.regionOf(p.a());
            g.viewDistance(2);
            g.await("split", 200, () -> !g.regionOf(p.a()).equals(g.regionOf(p.b())));
            List<String> a = new ArrayList<>(List.of(p.a(), Universe.offline("A").toString()));
            List<String> b = new ArrayList<>(List.of(p.b(), Universe.offline("B").toString()));
            java.util.Collections.sort(a);
            java.util.Collections.sort(b);
            boolean aStays = a.get(0).compareTo(b.get(0)) < 0;
            assertEquals(merged, g.regionOf(aStays ? p.a() : p.b()), "smallest craft or player ID as text");
        }
    }

    @Test
    void membersAboutDifferentBodiesShareARegion() {
        try (Server s = server("bodies", 4)) {
            Game g = new Game(s);
            g.freeze();
            // Far from the Earth: a craft about the Sun does not feel the Earth's gravity, and near it
            // would not stay within the merge distance for 20 s (R2). Here it drifts 8 m in that time.
            double radius = 1e8;
            double[] far = {radius, 0, 0, 0, Math.sqrt(3.986004418e14 / radius), 0};
            String a = g.launch("A", far);
            long t = g.clock();
            double[] bySun = Space.convert(Space.offset(far, 40, 0, 0), Space.EARTH, Space.SUN, t);
            String b = g.unmanned(Space.SUN, bySun);
            g.await("the craft about the Sun joins", 100, () -> !g.regionOf(b).equals("none"));
            g.assertSameRegion(a, b);
            g.assertPlaced(b);
            double[] at = g.entity(a).pos();
            assertArrayEquals(new double[] {at[0] + 40, at[1], at[2]}, g.entity(b).pos(), 0.01);
            assertEquals("spacemod:sun", g.craft(b).get("body"), "its trajectory is not changed");
        }
    }

    private static void assertNewCell(Out region, int ring) {
        double[] anchor = region.numbers("anchor", 3);
        int i = Game.cell(anchor[0]);
        int k = Game.cell(anchor[2]);
        assertEquals(ring, Math.max(Math.abs(i), Math.abs(k)), "ring of the cell of " + anchor[0] + " " + anchor[2]);
        assertArrayEquals(new double[] {100_000.0 * i, 128, 100_000.0 * k}, anchor, 1.0,
                "anchored within 1 block of the centre of its cell at y 128");
    }

    @Test
    void aRegionEndsWithItsLastPlayerAndItsCellIsFreeAgain() {
        try (Server s = server("end", 4)) {
            Game g = new Game(s);
            String a = g.launch("A", Space.base());
            String first = g.regionOf(a);
            assertNewCell(g.region(first), 1);
            String b = g.launch("B", Space.offset(Space.base(), 100_000, 0, 0));
            String second = g.regionOf(b);
            assertNewCell(g.region(second), 1);
            double[] p = g.region(first).numbers("anchor", 3);
            double[] q = g.region(second).numbers("anchor", 3);
            assertTrue(Space.distance(p, q) > 50_000, "each region has its own cell");
            g.leave("A");
            s.ticks(20);
            assertEquals(List.of(second.substring(0, 8)), g.regions());
            assertEquals("none", g.regionOf(a));
            assertEquals("none", g.craft(a).get("position"));
            assertTrue(g.entitiesOf(a).isEmpty(), "no entity for a craft in no region");
            g.join("A");
            g.settle(a);
            g.assertSeated("A", a, 0);
            assertNotEquals(first, g.regionOf(a), "nothing about a region is saved");
            assertNewCell(g.region(g.regionOf(a)), 1);
        }
    }

    @Test
    void aCellWithBlocksIsNotTaken() {
        try (Server s = server("occupied-cells", 2)) {
            Game g = new Game(s);
            for (int i = -1; i <= 1; i++) {
                for (int k = -1; k <= 1; k++) {
                    if (i != 0 || k != 0) {
                        int cellX = i;
                        int cellZ = k;
                        g.forceload(100_000 * i, 100_000 * k);
                        g.await("chunk loaded", 200,
                                () -> g.chunkLoaded(100_000 * cellX, 30, 100_000 * cellZ));
                        g.block(100_000 * i, 30, 100_000 * k, "minecraft:stone");
                    }
                }
            }
            g.unforceAll();
            s.ticks(100);
            String a = g.launch("A", Space.base());
            assertNewCell(g.region(g.regionOf(a)), 2);
            assertEquals(List.of(), g.structures(), "blocks in a cell without a region are no structure");
        }
    }

    @Test
    void noRegionAndNoLoadedChunkWithoutAPlayer() {
        Path dir = Env.freshDir("nobody");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            String a = g.unmanned(Space.base());
            String b = g.unmanned(Space.offset(Space.base(), 40, 0, 0));
            s.ticks(400);
            for (String craft : List.of(a, b)) {
                assertEquals("none", g.regionOf(craft));
                assertEquals("none", g.craft(craft).get("position"));
                assertTrue(g.entitiesOf(craft).isEmpty());
            }
            assertEquals(List.of(), g.regions());
            assertEquals(0, g.loadedChunks(), "loaded chunks in the space dimension");
            // A player elsewhere changes nothing; one who comes and goes leaves nothing loaded.
            g.join("A");
            s.ticks(40);
            assertEquals(List.of(), g.regions());
            String c = g.launch("B", Space.offset(Space.base(), 100_000, 0, 0));
            g.leave("B");
            g.leave("A");
            s.ticks(400);
            assertEquals(List.of(), g.regions());
            assertTrue(g.entitiesOf(c).isEmpty());
            assertEquals(0, g.loadedChunks(), "no chunk is kept loaded");
        }
    }
}
