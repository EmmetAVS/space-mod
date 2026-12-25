package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Acceptance item 6: a transfer is put off until its chunks are ready (R4), with {@code holdChunks}. */
class WaitingTest {

    private static final int HOLD = 200;

    private static Server server(String name) {
        return Server.start(Env.freshDir(name), Server.options().property("spacemod.region.holdChunks", HOLD));
    }

    private record Scene(String a, String b, String ra, String rb) {}

    private static Scene scene(Game g) {
        g.settleTicks = 3 * HOLD;
        g.freeze();
        String a = g.launch("A", Space.base());
        String b = g.launch("B", Space.offset(Space.base(), apart(150), 0, 0));
        g.assertDifferentRegions(a, b);
        double[] bt = g.entity(b).pos();
        g.arrive("G", bt[0] + 9, bt[1], bt[2]);
        g.await("G floats beside B", 2 * HOLD, () -> g.regionOfPlayer("G").equals(g.regionOf(b)));
        g.summonItem("ib", new double[] {bt[0] + 6, bt[1] + 2, bt[2] + 9});
        g.s.ticks(30);
        return new Scene(a, b, g.regionOf(a), g.regionOf(b));
    }

    @Test
    void everythingStaysUsableUntilTheChunksAreReady() {
        try (Server s = server("waiting")) {
            Game g = new Game(s);
            Scene sc = scene(g);
            // A is the older region and has one player against two: B's side stays, A moves.
            Map<String, String> craftA = PreservationTest.fixed(g, sc.a());
            double[] atA = g.entity(sc.a()).pos();
            double[] atB = g.entity(sc.b()).pos();
            g.mark();
            s.request("viewDistance", 10);
            s.ticks(60);
            g.assertDifferentRegions(sc.a(), sc.b());
            assertArrayEquals(atA, g.entity(sc.a()).pos(), 1e-6, "nothing moves while waiting");
            assertArrayEquals(atB, g.entity(sc.b()).pos(), 1e-6);
            // Usable meanwhile: get up, move about, sit down again, disconnect and come back.
            g.getUp("A");
            double[] p = g.player("A").pos();
            g.tp("A", p[0], p[1] + 3, p[2]);
            s.ticks(3);
            assertEquals(p[1] + 3, g.player("A").pos()[1], 1e-6);
            g.tp("A", p);
            g.seat("A", sc.a(), 2);
            s.ticks(3);
            g.assertSeated("A", sc.a(), 2);
            g.assertDifferentRegions(sc.a(), sc.b());
            g.await("the merge happens once the chunks are ready", 3 * HOLD,
                    () -> Game.shared(g.regionOf(sc.a()), g.regionOf(sc.b())));
            s.ticks(40);
            assertEquals(sc.rb(), g.regionOf(sc.a()));
            Map<String, String> after = PreservationTest.fixed(g, sc.a());
            // A changed seats meanwhile; nothing else differs.
            for (String key : List.of("state", "rotation", "fuel_kg", "anchor_state")) {
                assertEquals(craftA.get(key), after.get(key), key);
            }
            g.assertPlaced(sc.a());
            g.assertSeated("A", sc.a(), 2);
            g.assertSeated("B", sc.b(), 0);
            assertEquals(1, g.tagged("ib").size());
        }
    }

    @Test
    void itIsDecidedAnewEveryTick() {
        try (Server s = server("waiting-anew")) {
            Game g = new Game(s);
            Scene sc = scene(g);
            double[] atA = g.entity(sc.a()).pos();
            s.request("viewDistance", 10);
            s.ticks(60);
            s.request("viewDistance", 4);
            s.ticks(HOLD + 150);
            assertEquals(sc.ra(), g.regionOf(sc.a()), "the reason went before the chunks came");
            assertEquals(sc.rb(), g.regionOf(sc.b()));
            assertArrayEquals(atA, g.entity(sc.a()).pos(), 1e-6);
        }
    }

    @Test
    void aPlayerDisconnectsAndAnotherSitsWhileItWaits() {
        try (Server s = server("waiting-leave")) {
            Game g = new Game(s);
            Scene sc = scene(g);
            s.request("viewDistance", 10);
            s.ticks(30);
            g.leave("A");
            s.ticks(30);
            g.seat("G", sc.b(), 1);
            s.ticks(HOLD + 200);
            g.assertSeated("G", sc.b(), 1);
            g.join("A");
            g.await("A is back aboard", 3 * HOLD, () -> g.player("A").passenger());
            g.awaitSameRegion(sc.a(), sc.b(), 3 * HOLD);
            s.ticks(40);
            g.assertSeated("A", sc.a(), 0);
            g.assertPlaced(sc.a());
            g.assertPlaced(sc.b());
            assertEquals(1, g.tagged("ib").size());
            assertEquals(1, Universe.countTag(g.save(), "ib"));
            assertNotEquals("none", g.regionOfPlayer("G"));
        }
    }

    @Test
    void aViewKeepsWhatItHadAcrossAHeldTransfer() {
        try (Server s = server("waiting-view")) {
            Game g = new Game(s);
            Scene sc = scene(g);
            // The side that moves here is A's: its player keeps the craft in view.
            Map<String, List<Integer>> expected = new LinkedHashMap<>();
            expected.put("A", List.of(g.entity(sc.a()).entityId()));
            Map<String, Set<Integer>> had = PreservationTest.views(g, expected);
            g.mark();
            s.request("viewDistance", 10);
            g.await("merged", 3 * HOLD, () -> Game.shared(g.regionOf(sc.a()), g.regionOf(sc.b())));
            s.ticks(60);
            PreservationTest.assertNothingRemoved(g, had);
        }
    }
}
