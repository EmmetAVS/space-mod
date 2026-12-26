package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;
import static r04.Game.merge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Acceptance item 1: merge, split, join, leave and recentring change nothing but the place (R3, R4). */
class PreservationTest {

    /** The craft lines that a transfer may not change, bit for bit. */
    static final List<String> UNCHANGED = List.of("id", "dimension", "rotation", "fuel_kg", "infinite_fuel",
            "seat0", "seat1", "seat2", "seat3", "absent", "trajectory", "body", "anchor_time", "anchor_state",
            "accuracy_lost", "state", "state_guaranteed");

    static Map<String, String> fixed(Game g, String craft) {
        Out record = g.craft(craft);
        Map<String, String> out = new LinkedHashMap<>();
        UNCHANGED.forEach(k -> out.put(k, record.get(k)));
        return out;
    }

    /** The states of things in a region, about the Earth. */
    static Map<String, double[]> things(Game g, List<String> tags, String region) {
        Map<String, double[]> out = new LinkedHashMap<>();
        tags.forEach(t -> out.put(t, g.stateOfThing(t, region)));
        // A rider is part of the thing it rides (spec, terms) and moves as that does. Minecraft keeps the
        // rider's own velocity at zero, whatever the vehicle's is.
        for (String rider : tags) {
            for (String vehicle : tags) {
                if (g.thing(rider).vehicle().equals(g.thing(vehicle).uuid())) {
                    out.put(rider, Space.state(Space.pos(out.get(rider)), Space.vel(out.get(vehicle))));
                }
            }
        }
        return out;
    }

    static void assertStates(Map<String, double[]> before, Map<String, double[]> after) {
        before.forEach((tag, state) -> {
            assertArrayEquals(Space.pos(state), Space.pos(after.get(tag)), 0.01, "position of " + tag);
            assertArrayEquals(Space.vel(state), Space.vel(after.get(tag)), 0.01, "velocity of " + tag);
        });
    }

    /** What each moved player had in view, of the things that move with them. */
    static Map<String, Set<Integer>> views(Game g, Map<String, List<Integer>> expected) {
        Map<String, Set<Integer>> out = new LinkedHashMap<>();
        expected.forEach((name, ids) -> {
            // At long view distances the chunks, and the entities in them, take a while to be sent.
            g.await(name + " has in view what stands beside them: " + ids, 600,
                    () -> g.known(name).containsAll(ids));
            out.put(name, Set.copyOf(ids));
        });
        return out;
    }

    static void assertNothingRemoved(Game g, Map<String, Set<Integer>> had) {
        had.forEach((name, ids) -> {
            List<Integer> lost = new ArrayList<>(g.removedFrom(name));
            lost.retainAll(ids);
            assertEquals(List.of(), lost, "removed from " + name + "'s client, of " + ids);
            assertTrue(g.known(name).containsAll(ids), name + " no longer has in view " + ids);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5, 10, 32})
    void mergeAndSplit(int view) {
        double m = merge(view);
        try (Server s = Server.start(Env.freshDir("preserve-" + view), Server.options().view(view))) {
            Game g = new Game(s);
            g.freeze();
            double distance = apart(m + 170);
            double[] there = Space.offset(Space.base(), new double[] {distance, 0, 0}, new double[] {0, 0.2, 0});
            // The side that stays has three players, the side that moves two.
            String a = g.launch("A", Space.base());
            double[] atA = g.entity(a).pos();
            for (int seat = 1; seat <= 2; seat++) {
                g.arrive("A" + seat, atA[0], atA[1] + 4, atA[2]);
                g.seat("A" + seat, a, seat);
                s.ticks(5);
            }
            String b = g.launch("B", there);
            double[] atB = g.entity(b).pos();
            g.arrive("F", atB[0] + 10, atB[1], atB[2]);
            g.await("F is in B's region", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(b)));
            String home = g.regionOf(a);
            String away = g.regionOf(b);
            assertNotEquals(home, away);
            g.summonItem("item", new double[] {atB[0] + 6, atB[1] + 2, atB[2] + 9}, new double[] {0.01, 0, 0.005});
            g.summonRidden("pig", new double[] {atB[0] - 8, atB[1], atB[2]});
            // Minecraft puts a summoned rider on its vehicle in the next tick that is not frozen.
            g.advance(2);
            s.ticks(30);
            List<String> tags = List.of("item", "pig", "pigc");

            List<Integer> moved = new ArrayList<>(List.of(g.entity(b).entityId()));
            tags.forEach(t -> moved.add(g.thing(t).entityId()));
            int pilotB = g.player("B").entityId();
            int floating = g.player("F").entityId();
            Map<String, List<Integer>> expected = new LinkedHashMap<>();
            expected.put("B", with(moved, floating));
            expected.put("F", with(moved, pilotB));
            Map<String, Set<Integer>> had = views(g, expected);

            Map<String, String> craftA = fixed(g, a);
            Map<String, String> craftB = fixed(g, b);
            double[] pilot = g.stateOfPlayer("F", Space.EARTH);
            Map<String, double[]> states = things(g, tags, away);
            String chickenOn = g.thing("pigc").vehicle();
            assertEquals(g.thing("pig").uuid(), chickenOn);

            // Two craft in between join the two regions, with the clock standing still.
            g.mark();
            double[] present = g.craft(a).numbers("state", 6);
            String link1 = g.unmanned(Space.offset(present, distance / 3, 0, 0));
            String link2 = g.unmanned(Space.offset(present, 2 * distance / 3, 0, 0));
            g.awaitSameRegion(a, b, 300);
            g.awaitSameRegion(a, link2, 100);
            s.ticks(40);
            assertEquals(home, g.regionOf(a), "the side with more players stays");
            check(g, a, b, craftA, craftB, pilot, states, home, had);
            g.assertPlaced(link1);
            g.assertPlaced(link2);
            assertEquals(chickenOn, g.thing("pigc").vehicle(), "whoever rides something still rides it");

            // And leave it again: the gap of m + 170 m is beyond splitting.
            g.mark();
            g.remove(link2);
            g.remove(link1);
            g.await("split", 300, () -> !g.regionOf(a).equals(g.regionOf(b)));
            s.ticks(40);
            assertEquals(home, g.regionOf(a));
            String next = g.regionOf(b);
            assertNotEquals("none", next);
            assertNotEquals(away, next, "a region's ID is not used again");
            check(g, a, b, craftA, craftB, pilot, states, next, had);
            assertEquals(chickenOn, g.thing("pigc").vehicle());
        }
    }

    private static List<Integer> with(List<Integer> list, int more) {
        List<Integer> out = new ArrayList<>(list);
        out.add(more);
        return out;
    }

    private static void check(Game g, String a, String b, Map<String, String> craftA, Map<String, String> craftB,
            double[] pilot, Map<String, double[]> states, String regionOfB, Map<String, Set<Integer>> had) {
        assertEquals(craftA, fixed(g, a), "nothing but the place changes");
        assertEquals(craftB, fixed(g, b), "nothing but the place changes");
        g.assertPlaced(a);
        g.assertPlaced(b);
        g.assertSeated("A", a, 0);
        g.assertSeated("A1", a, 1);
        g.assertSeated("A2", a, 2);
        g.assertSeated("B", b, 0);
        assertEquals(regionOfB, g.regionOfPlayer("F"), "F stays with the craft beside them");
        double[] now = g.stateOfPlayer("F", Space.EARTH);
        assertArrayEquals(Space.pos(pilot), Space.pos(now), 0.01, "position of the floating player");
        assertStates(states, things(g, List.copyOf(states.keySet()), regionOfB));
        assertNothingRemoved(g, had);
    }

    @ParameterizedTest
    @ValueSource(ints = {4})
    void recentring(int view) {
        try (Server s = Server.start(Env.freshDir("recentre-preserve"), Server.options().view(view))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] atA = g.entity(a).pos();
            g.arrive("P", atA[0], atA[1] + 4, atA[2]);
            g.seat("P", a, 1);
            g.arrive("F", atA[0] + 8, atA[1], atA[2]);
            g.summonItem("item", new double[] {atA[0] + 6, atA[1] + 2, atA[2] + 9}, new double[] {0.01, 0, 0});
            g.summonRidden("pig", new double[] {atA[0] - 8, atA[1], atA[2]});
            // Past the recentring interval since the region began.
            g.advance(60);
            s.ticks(10);
            String region = g.regionOf(a);
            Out before = g.region(region);
            double[] anchor = before.numbers("anchor", 3);
            List<String> tags = List.of("item", "pig", "pigc");

            // Below both thresholds: a mean 50 blocks out and 28 up moves nothing.
            double[] craftAt = g.entity(a).pos();
            g.tp("F", anchor[0] + 100 - (craftAt[0] - anchor[0]), anchor[1] + 56 - (craftAt[1] - anchor[1]), anchor[2]);
            s.ticks(120);
            assertArrayEquals(craftAt, g.entity(a).pos(), 1e-6, "no recentring below the thresholds");
            assertArrayEquals(before.numbers("origin", 6), g.region(region).numbers("origin", 6), 1e-6);

            // Far out and not looking at the others: F moves away, then the region is recentred.
            for (double[] away : new double[][] {{180, 0, 0}, {0, 110, 0}}) {
                List<Integer> moved = new ArrayList<>(List.of(g.entity(a).entityId()));
                tags.forEach(t -> moved.add(g.thing(t).entityId()));
                Map<String, List<Integer>> expected = new LinkedHashMap<>();
                expected.put("A", moved);
                expected.put("P", moved);
                Map<String, Set<Integer>> had = views(g, expected);
                Map<String, String> craft = fixed(g, a);
                Map<String, double[]> states = things(g, tags, region);
                double[] at = g.entity(a).pos();
                double[] to = {at[0] + away[0], at[1] + away[1], at[2] + away[2]};
                double[] player = Space.toSpace(g.region(region), to, new double[3]);
                g.mark();
                g.tp("F", to);
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), at) > 1);
                s.ticks(20);
                assertEquals(region, g.regionOf(a));
                double[] mine = g.entity(a).pos();
                double[] theirs = g.player("F").pos();
                double[] mean = Space.scale(Space.add(mine, theirs), 0.5);
                // R3: the mean becomes the origin, and the anchor may be anywhere within 1 block of the centre.
                anchor = g.region(region).numbers("anchor", 3);
                assertArrayEquals(anchor, mean, 0.02, "the mean of craft and floating players is at the anchor");
                assertArrayEquals(new double[] {100_000.0 * Game.cell(anchor[0]), 128, 100_000.0 * Game.cell(anchor[2])},
                        anchor, 1.0, "anchored within 1 block of the centre of its cell at y 128");
                assertEquals(craft, fixed(g, a));
                g.assertPlaced(a);
                assertArrayEquals(Space.pos(player), Space.pos(g.stateOfPlayer("F", Space.EARTH)), 0.01);
                assertStates(states, things(g, tags, region));
                assertEquals(g.thing("pig").uuid(), g.thing("pigc").vehicle());
                g.assertSeated("A", a, 0);
                g.assertSeated("P", a, 1);
                assertNothingRemoved(g, had);
                // Back to the others, and past the interval, for the next direction.
                double[] beside = g.entity(a).pos();
                g.tp("F", beside[0] + 8, beside[1], beside[2]);
                g.advance(60);
                s.ticks(20);
            }
        }
    }
}
