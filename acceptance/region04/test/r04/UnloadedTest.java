package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Things that come into being where nothing is loaded (R4, R6): everything that is a thing counts. */
class UnloadedTest {

    private static void assertSaved(Game g, String when, List<String> tags) {
        Nbt.Compound root = g.save();
        for (String tag : tags) {
            assertEquals(1, Universe.countTag(root, tag), tag + " in the universe file " + when);
        }
        assertEquals(List.of(), ChunkFiles.entities(g.s.dir), "no thing in a chunk file " + when);
    }

    /** The state it was made with. The region's record is read before it is made: a transfer may follow at once. */
    private static double[] state(Out region, Game.Made made) {
        return Space.toSpace(region, made.pos(), Space.scale(made.velocity(), 20));
    }

    /** A craft with A aboard and F floating beside it, past the recentring interval; returns the craft. */
    private static String scene(Game g) {
        g.freeze();
        String a = g.launch("A", Space.base());
        double[] at = g.entity(a).pos();
        g.arrive("F", at[0] + 10, at[1], at[2]);
        g.await("F floats", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(a)));
        g.advance(60);
        g.s.ticks(10);
        return a;
    }

    /** The region is recentred while the chunk of the item is still on its way. */
    @Test
    void thrownRightAfterATeleport() {
        try (Server s = Server.start(Env.freshDir("unloaded-thrown"))) {
            Game g = new Game(s);
            String a = scene(g);
            // Horizontal means beyond 64 blocks, and all within the split distance of the craft.
            double[][] ways = {{200, 0, 0}, {0, 0, 200}, {-200, 0, 0}, {0, 0, -200}, {120, 90, 120}, {-120, 90, 120}};
            List<String> tags = new ArrayList<>();
            for (int i = 0; i < ways.length; i++) {
                String tag = "thrown" + i;
                tags.add(tag);
                String region = g.regionOf(a);
                double[] at = g.entity(a).pos();
                Out before = g.region(region);
                Game.Made made = g.throwAt("F", tag, Space.add(at, ways[i]));
                assertFalse(made.loaded(), "the case needs a place that is not loaded");
                double[] state = state(before, made);
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), at) > 1);
                g.await(tag + " is in the world", 100, () -> g.tagged(tag).size() == 1);
                s.ticks(20);
                assertEquals(region, g.regionOf(a));
                assertArrayEquals(Space.pos(state), Space.pos(g.stateOfThing(tag, region)), 0.01,
                        tag + " keeps its place in space");
                assertArrayEquals(Space.vel(state), Space.vel(g.stateOfThing(tag, region)), 0.01);
                assertSaved(g, "after the transfer", tags);
                // Past the interval, back beside the craft, which moves the region again, and past it once more.
                g.advance(60);
                double[] beside = g.entity(a).pos();
                g.tp("F", beside[0] + 10, beside[1], beside[2]);
                g.await("recentred on the way back", 150, () -> Space.distance(g.entity(a).pos(), beside) > 1);
                g.advance(60);
                s.ticks(20);
            }
        }
    }

    /** The region is moved twice while nothing near the items is loaded; then a player goes there. */
    @Test
    void movedWhileNotLoaded() {
        try (Server s = Server.start(Env.freshDir("unloaded-moved"))) {
            Game g = new Game(s);
            String a = scene(g);
            Out before = g.region(g.regionOf(a));
            double[] at = g.entity(a).pos();
            List<String> tags = List.of("near", "far");
            Game.Made near = g.create("near", new double[] {at[0], at[1] + 5, at[2] + 200});
            Game.Made far = g.create("far", new double[] {at[0] + 3, at[1] - 40, at[2] - 700});
            assertTrue(!near.loaded() && !far.loaded(), "the case needs places that are not loaded");
            List<double[]> states = List.of(state(before, near), state(before, far));
            long made = before.time();
            for (int x : new int[] {200, 10}) {
                double[] craft = g.entity(a).pos();
                g.tp("F", craft[0] + x, craft[1], craft[2]);
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 1);
                g.advance(60);
            }
            for (int i = 0; i < tags.size(); i++) {
                String tag = tags.get(i);
                double[] now = Space.at(Space.EARTH, made, states.get(i), g.clock());
                double[] place = Space.pos(Space.toNative(g.region(g.regionOfPlayer("F")), now, Space.EARTH));
                g.tp("F", place[0] + 6, place[1], place[2]);
                g.await(tag + " is in the world", 200, () -> g.tagged(tag).size() == 1);
                s.ticks(60);
                double[] there = g.stateOfThing(tag, g.regionOfPlayer("F"));
                assertArrayEquals(Space.pos(now), Space.pos(there), 0.1, tag + " is where it was, coasted on");
                assertArrayEquals(Space.vel(now), Space.vel(there), 0.01);
            }
            assertSaved(g, "at the end", tags);
        }
    }

    /** Nobody comes near the items until the server has been killed or stopped and started again. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void savedMovedAndThereAfterARestart(boolean kill) {
        Path dir = Env.freshDir("unloaded-restart-" + kill);
        List<String> tags = List.of("far", "parked");
        double[] state;
        long made;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            String a = scene(g);
            String region = g.regionOf(a);
            double[] at = g.entity(a).pos();
            Out before = g.region(region);
            Game.Made far = g.create("far", new double[] {at[0], at[1] + 5, at[2] + 400});
            Game.Made parked = g.create("parked", new double[] {600.5, 70, 600.5});
            assertTrue(!far.loaded() && !parked.loaded(), "the case needs places that are not loaded");
            state = state(before, far);
            made = g.clock();
            assertSaved(g, "at once", tags);
            // The region is moved, and with it everything that is in it.
            g.tp("F", at[0] + 200, at[1], at[2]);
            g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), at) > 1);
            s.ticks(20);
            assertSaved(g, "after a transfer", tags);
            g.leave("F");
            g.leave("A");
            g.await("the region ends", 40, () -> g.regions().isEmpty());
            s.ticks(20);
            assertSaved(g, "when nobody is there", tags);
            if (kill) {
                s.kill();
            } else {
                s.stop();
            }
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            assertSaved(g, "after the restart", tags);
            g.join("F");
            g.await("F is in a region", 100, () -> !g.regionOfPlayer("F").equals("none"));
            s.ticks(20);
            String region = g.regionOfPlayer("F");
            double[] now = Space.at(Space.EARTH, made, state, g.clock());
            double[] place = Space.pos(Space.toNative(g.region(region), now, Space.EARTH));
            g.tp("F", place[0] + 6, place[1], place[2]);
            g.await("far is in the world", 200, () -> g.tagged("far").size() == 1);
            s.ticks(60);
            String there = g.regionOfPlayer("F");
            now = Space.at(Space.EARTH, made, state, g.clock());
            assertArrayEquals(Space.pos(now), Space.pos(g.stateOfThing("far", there)), 0.1, "where it was, coasted on");
            g.forceload(600, 600);
            g.await("parked is in the world", 200, () -> g.tagged("parked").size() == 1);
            s.ticks(20);
            assertArrayEquals(new double[] {600.5, 70, 600.5}, g.thing("parked").pos(), 0.05);
            assertSaved(g, "at the end", tags);
        }
    }
}
