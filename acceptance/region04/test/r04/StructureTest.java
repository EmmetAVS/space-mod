package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import r04.Nbt.Compound;

/** Acceptance item 5: structures (R7). */
class StructureTest {

    private static int[] block(double[] p) {
        return new int[] {(int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2])};
    }

    private static double[] centre(int[] b) {
        return new double[] {b[0] + 0.5, b[1] + 0.5, b[2] + 0.5};
    }

    private static void awaitBox(Game g, String structure, double... box) {
        g.await("the box is " + java.util.Arrays.toString(box), 20,
                () -> java.util.Arrays.equals(box, g.structure(structure).numbers("box", 6)));
    }

    @Test
    void theFirstBlockStartsAStructureAndNothingMoves() {
        try (Server s = Server.start(Env.freshDir("structure-first"))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            // A second craft, moving at 0.3 m/s; the block is placed beside that one.
            String c = g.unmanned(Space.offset(Space.base(), new double[] {apart(60), 0, 0},
                    new double[] {0, 0.3, 0}));
            g.awaitSameRegion(a, c, 100);
            double[] atA = g.entity(a).pos();
            g.arrive("F", atA[0] + 10, atA[1], atA[2]);
            g.summonItem("item", new double[] {atA[0] + 6, atA[1] + 2, atA[2] + 9});
            s.ticks(20);
            assertEquals(List.of(), g.structures());
            String region = g.regionOf(a);
            Out before = g.region(region);
            double[] atC = g.entity(c).pos();
            int[] b = block(new double[] {atC[0] + 15, atC[1], atC[2]});
            double[] pa = g.entity(a).pos();
            double[] pf = g.player("F").pos();
            double[] pi = g.thing("item").pos();
            g.block(b[0], b[1], b[2], "minecraft:stone");
            List<String> structures = g.structures();
            assertEquals(1, structures.size(), "a structure in the same tick");
            Out r = g.structure(structures.get(0));
            UUID id = UUID.fromString(r.get("id"));
            assertEquals(4, id.version(), "a random UUID");
            assertNotEquals(a, r.get("id"));
            assertEquals(region, r.get("region"));
            assertArrayEquals(centre(b), r.numbers("anchor", 3), 1e-9, "the block's centre is the anchor");
            assertArrayEquals(new double[] {b[0], b[1], b[2], b[0], b[1], b[2]}, r.numbers("box", 6), 0.0);
            assertEquals("spacemod:kepler-coast", r.get("trajectory"));
            Out after = g.region(region);
            assertEquals(r.get("id"), after.get("structure"));
            assertArrayEquals(centre(b), after.numbers("anchor", 3), 1e-9);
            double[] point = Space.toSpace(before, centre(b), new double[3]);
            assertArrayEquals(Space.pos(point), Space.pos(r.numbers("state", 6)), 0.001, "the state of that point");
            assertArrayEquals(Space.vel(g.craft(c).numbers("state", 6)), Space.vel(r.numbers("state", 6)), 1e-6,
                    "with the velocity of the craft within 32 m");
            assertArrayEquals(Space.vel(r.numbers("state", 6)), Space.vel(after.numbers("origin", 6)), 1e-9);
            assertArrayEquals(pa, g.entity(a).pos(), 1e-3, "no craft moves");
            assertArrayEquals(pf, g.player("F").pos(), 1e-3, "no player moves");
            assertArrayEquals(pi, g.thing("item").pos(), 1e-3, "no thing moves");
        }
    }

    /**
     * R4: the beginning of a structure changes a region's anchor and origin, so it is a transfer, and a thing's
     * state changes by at most 1 cm and 1 cm/s. The block is placed beside a craft that moves at 1.6 m/s, whose
     * velocity the origin takes: while the game is frozen; by the harness, which runs commands between two
     * ticks; and by a line typed at the server's console, which Minecraft runs within a tick, after entities
     * have moved. All else is the same, so the first two are controls of the third.
     */
    @ParameterizedTest
    @ValueSource(strings = {"frozen", "between", "console"})
    void aThingKeepsItsStateWhenAStructureBegins(String how) {
        boolean frozen = how.equals("frozen");
        try (Server s = Server.start(Env.freshDir("structure-begins-" + how))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            String c = g.unmanned(Space.offset(Space.base(), new double[] {apart(60), 0, 0},
                    new double[] {0, 1.6, 0}));
            g.awaitSameRegion(a, c, 100);
            g.await("the other craft's entity", 100, () -> g.entitiesOf(c).size() == 1);
            double[] at = g.entity(a).pos();
            g.summonItem("item", new double[] {at[0] + 6, at[1] + 2, at[2] + 9});
            s.ticks(20);
            String region = g.regionOf(a);
            double[] before = g.stateOfThing("item", region);
            double[] originBefore = g.region(region).numbers("origin", 6);
            long from = g.clock();

            s.ok("tick unfreeze");
            s.ticks(10);
            if (frozen) {
                g.freeze();
                s.ticks(5);
            }
            double[] beside = g.entity(c).pos();
            int[] b = block(new double[] {beside[0] + 15, beside[1], beside[2]});
            if (how.equals("console")) {
                s.console("execute in spacemod:space run setblock " + b[0] + " " + b[1] + " " + b[2]
                        + " minecraft:stone");
            } else {
                g.block(b[0], b[1], b[2], "minecraft:stone");
            }
            if (frozen) {
                s.ticks(5);
                s.ok("tick unfreeze");
            }
            s.ticks(10);
            g.freeze();
            s.ticks(5);

            assertEquals(1, g.structures().size());
            assertEquals(region, g.regionOf(a));
            long to = g.clock();
            assertTrue(to > from, "the game ran");
            double[] after = g.stateOfThing("item", region);
            double[] expected = Space.at(Space.EARTH, from, before, to);
            double[] origin = Space.at(Space.EARTH, from, originBefore, to);
            double change = Space.distance(Space.vel(origin), Space.vel(g.region(region).numbers("origin", 6)));
            double place = Space.distance(Space.pos(expected), Space.pos(after));
            double speed = Space.distance(Space.vel(expected), Space.vel(after));
            System.out.printf("MEASURED a structure begins, %s: item %.4f m %.4f m/s, origin %.4f m/s, %d ticks%n",
                    how, place, speed, change, (to - from) / 50_000);
            assertTrue(change > 0.5, "the origin's velocity changed: " + change);
            assertTrue(place <= 0.01, "the thing's place in space changed by " + place + " m");
            assertTrue(speed <= 0.01, "the thing's velocity in space changed by " + speed + " m/s");
        }
    }

    /**
     * The same for a floating player, with the block typed at the console. A mock player stays at its Minecraft
     * place, where a client would go on in space, so its state is good only in the tick in which the structure
     * begins: the console freezes the game in that same tick. Without the block it is the control.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aFloatingPlayerKeepsTheirStateWhenAStructureBegins(boolean begins) {
        try (Server s = Server.start(Env.freshDir("structure-begins-player-" + begins))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            String c = g.unmanned(Space.offset(Space.base(), new double[] {apart(60), 0, 0},
                    new double[] {0, 1.6, 0}));
            g.awaitSameRegion(a, c, 100);
            g.await("the other craft's entity", 100, () -> g.entitiesOf(c).size() == 1);
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 10, at[1], at[2]);
            String region = g.regionOf(a);
            g.await("F is in the region", 100, () -> g.regionOfPlayer("F").equals(region));
            s.ticks(20);
            double[] before = g.stateOfPlayer("F", Space.EARTH);
            double[] originBefore = g.region(region).numbers("origin", 6);
            double[] stood = g.player("F").pos();
            long from = g.clock();

            s.ok("tick unfreeze");
            s.ticks(10);
            double[] beside = g.entity(c).pos();
            int[] b = block(new double[] {beside[0] + 15, beside[1], beside[2]});
            s.request("console", (begins ? "execute in spacemod:space run setblock " + b[0] + " " + b[1] + " " + b[2]
                    + " minecraft:stone ;; " : "") + "tick freeze");
            s.ticks(5);

            assertEquals(begins ? 1 : 0, g.structures().size());
            assertEquals(region, g.regionOfPlayer("F"));
            long to = g.clock();
            s.ticks(5);
            assertEquals(to, g.clock(), "the game stands still");
            assertTrue(to > from, "the game ran");
            assertArrayEquals(stood, g.player("F").pos(), 1e-3, "no player moves in Minecraft (R7)");
            double[] after = g.stateOfPlayer("F", Space.EARTH);
            double[] expected = Space.at(Space.EARTH, from, before, to);
            double[] origin = Space.at(Space.EARTH, from, originBefore, to);
            double change = Space.distance(Space.vel(origin), Space.vel(g.region(region).numbers("origin", 6)));
            double place = Space.distance(Space.pos(expected), Space.pos(after));
            System.out.printf("MEASURED a structure begins, %s: floating player %.4f m, reported velocity %.4f m/s, "
                    + "origin %.4f m/s, %d ticks%n", begins, place,
                    Space.distance(Space.vel(expected), Space.vel(after)), change, (to - from) / 50_000);
            assertEquals(begins, change > 0.5, "the origin's velocity changed: " + change);
            assertTrue(place <= 0.01, "the player's place in space changed by " + place + " m");
        }
    }

    @Test
    void theStructureCoastsKeepsItsBlocksAndEndsWithTheLast() {
        try (Server s = Server.start(Env.freshDir("structure-life"))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            int[] b = block(new double[] {at[0] + 20, at[1], at[2]});
            g.block(b[0], b[1], b[2], "minecraft:stone");
            String structure = g.structures().get(0);
            Out first = g.structure(structure);
            g.advance(1200);
            Out later = g.structure(structure);
            double[] expected = Space.at(first.get("body"), Long.parseLong(first.get("anchor_time")),
                    first.numbers("anchor_state", 6), later.time());
            assertArrayEquals(expected, later.numbers("state", 6), 0.0, "coasts as PERSIST-01 R3 says");
            assertArrayEquals(first.numbers("anchor", 3), later.numbers("anchor", 3), 0.0);

            // Far-reaching blocks in several chunks; all in the cell belong to it.
            g.block(b[0] + 30, b[1] + 3, b[2] - 25, "minecraft:stone");
            awaitBox(g, structure, b[0], b[1], b[2] - 25, b[0] + 30, b[1] + 3, b[2]);
            g.forceload(b[0] + 2000, b[2] + 1000);
            s.ticks(20);
            g.block(b[0] + 2000, b[1], b[2] + 1000, "minecraft:stone");
            awaitBox(g, structure, b[0], b[1], b[2] - 25, b[0] + 2000, b[1] + 3, b[2] + 1000);
            assertEquals(1, g.structures().size());
            g.block(b[0] + 2000, b[1], b[2] + 1000, "minecraft:air");
            g.block(b[0] + 30, b[1] + 3, b[2] - 25, "minecraft:air");
            awaitBox(g, structure, b[0], b[1], b[2], b[0], b[1], b[2]);
            g.unforceAll();

            // A region with a structure is not recentred, wherever its members go.
            String region = g.regionOf(a);
            assertEquals(structure, g.region(region).get("structure").substring(0, 8));
            g.arrive("F", at[0] + 90, at[1], at[2]);
            g.await("F joins", 100, () -> g.regionOfPlayer("F").equals(region));
            g.advance(100);
            double[] craft = g.entity(a).pos();
            double[] player = g.player("F").pos();
            g.tp("F", player[0] + 110, player[1] + 90, player[2]);
            g.advance(100);
            s.ticks(60);
            assertArrayEquals(first.numbers("anchor", 3), g.region(region).numbers("anchor", 3), 0.0);
            assertArrayEquals(g.structure(structure).numbers("state", 6), g.region(region).numbers("origin", 6),
                    1e-6, "the structure's trajectory is the origin");
            g.assertPlaced(a);
            assertTrue(Space.distance(craft, g.entity(a).pos()) < 5, "the craft was not shifted by a recentring");

            // The last block goes.
            g.summonItem("item", new double[] {at[0] + 6, at[1] + 2, at[2] + 9});
            s.ticks(20);
            java.util.Map<String, String> before = PreservationTest.fixed(g, a);
            double[] item = g.stateOfThing("item", region);
            double[] floating = g.stateOfPlayer("F", Space.EARTH);
            g.block(b[0], b[1], b[2], "minecraft:air");
            g.await("the structure ends", 20, () -> g.structures().isEmpty());
            s.ticks(100);
            assertEquals(region, g.regionOf(a), "the region goes on");
            assertEquals("none", g.region(region).get("structure"));
            assertEquals(before, PreservationTest.fixed(g, a));
            assertArrayEquals(Space.pos(item), Space.pos(g.stateOfThing("item", region)), 0.01);
            assertArrayEquals(Space.pos(floating), Space.pos(g.stateOfPlayer("F", Space.EARTH)), 0.01);
            g.assertSeated("A", a, 0);
        }
    }

    @Test
    void visitorsAreBroughtToItAndTheBlocksStay() {
        try (Server s = Server.start(Env.freshDir("structure-visit"))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            int[] b = block(new double[] {at[0] + 20, at[1], at[2]});
            g.block(b[0], b[1], b[2], "minecraft:stone");
            String structure = g.structures().get(0);
            String region = g.regionOf(a);
            String visitor = g.launch("B", Space.offset(Space.base(), 100_000, 0, 0));
            double[] anchor = g.structure(structure).numbers("anchor", 3);
            g.orbit(visitor, Space.offset(g.structure(structure).numbers("state", 6), 0, 60, 0));
            g.await("the visitor is in the structure's region", 100,
                    () -> g.regionOf(visitor).equals(region));
            s.ticks(10);
            g.assertPlaced(visitor);
            g.assertPlaced(a);
            g.assertSeated("B", visitor, 0);
            assertArrayEquals(anchor, g.structure(structure).numbers("anchor", 3), 0.0);
            assertTrue(g.isBlock(b[0], b[1], b[2], "minecraft:stone"), "the blocks are not moved");
            assertEquals(1, g.regions().size());
        }
    }

    /** Places a block at the native place of {@code point} in a region, returning the structure. */
    private static String found(Game g, String region, double[] point, List<String> already) {
        double[] n = Space.pos(Space.toNative(g.region(region), point, Space.EARTH));
        int[] b = block(n);
        g.forceload(b[0], b[2]);
        g.s.ticks(20);
        g.block(b[0], b[1], b[2], "minecraft:stone");
        g.unforceAll();
        List<String> now = new java.util.ArrayList<>(g.structures());
        now.removeAll(already);
        assertEquals(1, now.size(), "one new structure");
        return now.get(0);
    }

    private static double[] nativeOfX(Game g, String region, double astroX, double[] base) {
        return Space.pos(Space.toNative(g.region(region), Space.offset(base, astroX, 0, 0), Space.EARTH));
    }

    @Test
    void twoStructuresNearEachOtherStayApartAndVisitorsBelongToTheNearer() {
        try (Server s = Server.start(Env.freshDir("structure-pair"))) {
            Game g = new Game(s);
            g.freeze();
            double[] base = Space.base();
            String a = g.launch("A", base);
            String b = g.launch("B", Space.offset(base, 300, 0, 0));
            g.assertDifferentRegions(a, b);
            // Two structures 40 m apart, at x = 20 and x = 60 of the line between the craft.
            String one = found(g, g.regionOf(a), Space.offset(base, 20, 0, 0), List.of());
            String two = found(g, g.regionOf(b), Space.offset(base, 60, 0, 0), List.of(one));
            g.await("B is beyond the split distance of the second structure", 100,
                    () -> !g.regionOf(b).equals(g.structure(two).get("region")));
            g.orbit(b, Space.offset(base, 90, 0, 0));
            g.await("B is with the nearer structure", 100,
                    () -> Game.shared(g.regionOf(b), g.structure(two).get("region")));
            String first = g.structure(one).get("region");
            String second = g.structure(two).get("region");
            assertNotEquals("none", first);
            assertNotEquals("none", second);
            s.ticks(200);
            assertNotEquals(g.structure(one).get("region"), g.structure(two).get("region"),
                    "two regions with structures never merge");
            assertEquals(first, g.regionOf(a));

            // Nearer the first (5 m against 35 m).
            g.arrive("F", 0.5, 64, 0.5);
            g.tp("F", nativeOfX(g, first, 25, base));
            g.await("F belongs to the first", 100, () -> g.regionOfPlayer("F").equals(first));
            double[] state = g.stateOfPlayer("F", Space.EARTH);
            // Now the second is nearer by 30 m.
            g.tp("F", nativeOfX(g, first, 55, base));
            double[] moved = Space.offset(state, 30, 0, 0);
            g.await("F changes to the second", 100,
                    () -> Game.shared(g.regionOfPlayer("F"), g.structure(two).get("region")));
            s.ticks(10);
            assertArrayEquals(Space.pos(moved), Space.pos(g.stateOfPlayer("F", Space.EARTH)), 0.05,
                    "the change moves nothing in space");
            // The first is nearer by only 10 m: F stays.
            String now = g.regionOfPlayer("F");
            g.tp("F", nativeOfX(g, now, 35, base));
            s.ticks(150);
            assertEquals(now, g.regionOfPlayer("F"), "not nearer by 16 m");
            // Nearer by 20 m: F changes back.
            g.tp("F", nativeOfX(g, now, 30, base));
            g.await("F changes back", 100,
                    () -> Game.shared(g.regionOfPlayer("F"), g.structure(one).get("region")));
        }
    }

    @Test
    void aWeekWithoutAnyone() {
        Path dir = Env.freshDir("structure-week");
        String structure;
        Out before;
        double[] anchor;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            int[] b = block(new double[] {at[0] + 20, at[1], at[2]});
            g.block(b[0], b[1], b[2], "minecraft:stone");
            structure = g.structures().get(0);
            anchor = g.structure(structure).numbers("anchor", 3);
            g.leave("A");
            s.ticks(30);
            assertEquals(List.of(), g.regions(), "nobody there: no region");
            before = g.structure(structure);
            assertEquals("none", before.get("region"));
            s.ticks(20);
            s.stop();
        }
        Compound root = Universe.read(dir);
        Universe.dataOf(root).put("Clock", Universe.dataOf(root).longValue("Clock") + 7L * 86_400_000_000L);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            Out now = g.structure(structure);
            double[] expected = Space.at(before.get("body"), Long.parseLong(before.get("anchor_time")),
                    before.numbers("anchor_state", 6), now.time());
            assertArrayEquals(expected, now.numbers("state", 6), 0.0, "coasted for a week");
            assertArrayEquals(anchor, now.numbers("anchor", 3), 0.0);
            String b = g.launch("B", Space.offset(now.numbers("state", 6), 0, 60, 0));
            g.await("the visitor shares its region", 100,
                    () -> Game.shared(g.structure(structure).get("region"), g.regionOf(b)));
            assertTrue(g.isBlock((int) Math.floor(anchor[0]), (int) Math.floor(anchor[1]),
                    (int) Math.floor(anchor[2]), "minecraft:stone"), "the block is where it was");
            g.assertPlaced(b);
        }
    }
    /** R7: after a kill the chunk files may be newer than the universe file; loading puts the box right. */
    @Test
    void theBoxIsPutRightAsEachChunkLoads() {
        Path dir = Env.freshDir("structure-box");
        String structure;
        int[] b;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            b = block(new double[] {at[0] + 20, at[1], at[2]});
            g.block(b[0], b[1], b[2], "minecraft:stone");
            g.block(b[0] + 40, b[1], b[2], "minecraft:stone");
            structure = g.structures().get(0);
            awaitBox(g, structure, b[0], b[1], b[2], b[0] + 40, b[1], b[2]);
            s.ticks(20);
            s.stop();
        }
        // The file as it would be had it been written before the second block, with a block since gone.
        Compound root = Universe.read(dir);
        Universe.list(root, "Structures").get(0).put("Blocks", Nbt.compounds(
                Universe.box(b[0], b[1], b[2], b[0], b[1], b[2]),
                Universe.box(b[0], b[1], b[2] - 48, b[0], b[1], b[2] - 48)));
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(b[0], b[2]);
            g.forceload(b[0] + 40, b[2]);
            g.forceload(b[0], b[2] - 48);
            awaitBox(g, structure, b[0], b[1], b[2], b[0] + 40, b[1], b[2]);
        }
    }
}
