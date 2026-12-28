package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import r04.Nbt.Compound;

/** Acceptance item 4: floating players (R5). */
class PlayerTest {

    private static final double[] REST = new double[3];

    private static Compound placeOf(Compound root, String name) {
        UUID id = Universe.offline(name);
        return Universe.list(root, "Players").stream().filter(p -> Nbt.uuid(p.get("Player")).equals(id))
                .findFirst().orElse(null);
    }

    private static double[] offsetOf(Compound place) {
        List<Object> o = place.list("Offset");
        return new double[] {(Double) o.get(0), (Double) o.get(1), (Double) o.get(2)};
    }

    private static void awaitAt(Game g, String name, String craft, double[] offset) {
        g.await(name + " is back at their place in the craft", 100, () -> {
            List<Game.Craft> found = g.entitiesOf(craft);
            return found.size() == 1 && !g.regionOfPlayer(name).equals("none")
                    && Space.distance(Space.sub(g.player(name).pos(), found.get(0).pos()), offset) < 0.05;
        });
    }

    /** The player's state is the craft's, shifted by their place in it: at rest beside it. */
    private static void assertRidingAlong(Game g, String name, String craft, double[] offset) {
        double[] own = g.stateOfPlayer(name, Space.EARTH);
        double[] its = g.craft(craft).numbers("state", 6);
        assertArrayEquals(Space.add(Space.pos(its), Space.mt(offset)), Space.pos(own), 0.1);
        assertArrayEquals(Space.vel(its), Space.vel(own), 0.01);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void inACraftsHullWhileTheCraftMoves(boolean restart) {
        Path dir = Env.freshDir("player-hull-" + restart);
        String craft;
        double[] offset;
        double[] moved = Space.offset(Space.base(), 0, 0, 200_000);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            craft = g.launch("A", Space.base());
            g.getUp("A");
            assertEquals(g.regionOf(craft), g.regionOfPlayer("A"), "who gets up floats in the craft's region");
            assertTrue(g.playerRecord("A").has("state"));
            offset = Space.sub(g.player("A").pos(), g.entity(craft).pos());
            Compound place = placeOf(g.save(), "A");
            assertEquals(Game.uuid(craft), Nbt.uuid(place.get("With")), "recorded in the craft: " + place);
            assertArrayEquals(offset, offsetOf(place), 0.05, "the place in the craft's own axes");
            g.leave("A");
            g.orbit(craft, moved);
            s.ticks(10);
            if (restart) {
                s.stop();
            } else {
                g.join("A");
                awaitAt(g, "A", craft, offset);
                s.ticks(10);
                assertRidingAlong(g, "A", craft, offset);
                assertTrue(!g.player("A").passenger());
                assertArrayEquals(REST, g.player("A").velocity(), 1e-3, "at rest relative to the craft");
            }
        }
        if (restart) {
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                g.freeze();
                g.join("A");
                awaitAt(g, "A", craft, offset);
                s.ticks(10);
                assertRidingAlong(g, "A", craft, offset);
            }
        }
    }

    /** R5: whoever joins again is at their place within 100 ticks. Repeated, as it need not fail each time. */
    @Test
    void joiningAgainWorksEveryTime() {
        List<Integer> without = new ArrayList<>();
        for (int round = 0; round < 20; round++) {
            try (Server s = Server.start(Env.freshDir("player-again-" + round))) {
                Game g = new Game(s);
                g.freeze();
                String craft = g.launch("A", Space.base());
                s.ticks(5);
                // Another moment, in each round, of the 20 ticks in which a still client reports its position.
                while (s.request("ping").get("tick").getAsLong() % 20 != round) {
                    s.ticks(1);
                }
                g.getUp("A");
                assertTrue(g.playerRecord("A").has("state"), "floating beside the craft");
                g.leave("A");
                g.remove(craft);
                g.advance(100);
                g.join("A");
                s.ticks(110);
                if (!g.playerRecord("A").has("state")) {
                    without.add(round);
                }
            }
        }
        assertEquals(List.of(), without, "rounds of 20 in which A joined again and had no state after 110 ticks");
    }

    @Test
    void theCraftDestroyedWhileAway() {
        try (Server s = Server.start(Env.freshDir("player-destroyed"))) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.launch("A", Space.base());
            double[] at = g.entity(craft).pos();
            g.arrive("S", at[0], at[1] + 4, at[2]);
            g.seat("S", craft, 1);
            s.ticks(10);
            g.getUp("A");
            double[] offset = Space.sub(g.player("A").pos(), g.entity(craft).pos());
            double[] its = g.craft(craft).numbers("state", 6);
            long removedAt = g.clock();
            g.leave("A");
            g.leave("S");
            g.remove(craft);
            g.advance(400);
            long now = g.clock();
            g.join("A");
            g.join("S");
            s.ticks(100);
            double[] floating = Space.state(Space.add(Space.pos(its), Space.mt(offset)), Space.vel(its));
            double[] expected = Space.at(Space.EARTH, removedAt, floating, now);
            double[] own = g.stateOfPlayer("A", Space.EARTH);
            assertArrayEquals(Space.pos(expected), Space.pos(own), 0.1, "A coasts from their place in the craft");
            assertArrayEquals(Space.vel(expected), Space.vel(own), 0.01);
            // The player who was aboard: from the craft's position.
            double[] seated = Space.at(Space.EARTH, removedAt, its, now);
            double[] theirs = g.stateOfPlayer("S", Space.EARTH);
            assertArrayEquals(Space.pos(seated), Space.pos(theirs), 2.0, "S coasts from the craft's position");
            assertArrayEquals(Space.vel(seated), Space.vel(theirs), 0.01);
            for (String name : List.of("A", "S")) {
                Game.Player p = g.player(name);
                assertTrue(p.alive() && !p.passenger() && p.health() == 20.0, name + " is unharmed: " + p);
            }
        }
    }

    @Test
    void inTheOpenTheStateCoastsOnAcrossARestart() {
        Path dir = Env.freshDir("player-open");
        double[] state;
        long left;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.launch("A", Space.base());
            double[] at = g.entity(craft).pos();
            g.arrive("F", at[0] + 50, at[1], at[2]);
            g.await("F joins", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(craft)));
            state = g.stateOfPlayer("F", Space.EARTH);
            left = g.clock();
            Compound place = placeOf(g.save(), "F");
            assertTrue(place.containsKey("Trajectory"), "in the open the state is recorded: " + place);
            g.leave("F");
            g.advance(2000);
            g.leave("A");
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            long now = g.clock();
            g.join("F");
            g.await("F has a region", 100, () -> !g.regionOfPlayer("F").equals("none"));
            s.ticks(20);
            double[] expected = Space.at(Space.EARTH, left, state, now);
            double[] own = g.stateOfPlayer("F", Space.EARTH);
            assertArrayEquals(Space.pos(expected), Space.pos(own), 0.05, "coasted");
            assertArrayEquals(Space.vel(expected), Space.vel(own), 0.01, "with the coasted velocity");
        }
    }

    @Test
    void theRecordedPlaceOverridesMinecraftsPlayerData() throws Exception {
        Path dir = Env.freshDir("player-data");
        String craft;
        double[] offset;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            craft = g.launch("A", Space.base());
            double[] at = g.entity(craft).pos();
            g.arrive("B", at[0], at[1] + 4, at[2]);
            g.seat("B", craft, 1);
            s.ticks(10);
            g.getUp("B");
            offset = Space.sub(g.player("B").pos(), g.entity(craft).pos());
            g.getUp("A");
            g.leave("A");
            g.leave("B");
            s.stop();
        }
        // A's data says another place in space, B's says the overworld.
        editPlayerData(dir, "A", null, Nbt.doubles(31_000, 90, -12_000));
        editPlayerData(dir, "B", "minecraft:overworld", Nbt.doubles(0, -60, 0));
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            g.join("B");
            s.ticks(120);
            assertEquals("minecraft:overworld", g.player("B").dimension());
            assertTrue(placeOf(g.save(), "B") == null, "the record is dropped");
            // B is gone from the craft, so A alone holds a place in it.
            g.join("A");
            g.await("A is in a region", 100, () -> !g.regionOfPlayer("A").equals("none"));
            s.ticks(20);
            Game.Player a = g.player("A");
            assertEquals(Game.SPACE, a.dimension());
            double[] mine = g.stateOfPlayer("A", Space.EARTH);
            double[] its = g.craft(craft).numbers("state", 6);
            assertTrue(Space.distance(Space.pos(mine), Space.pos(its)) < 6, "at their place in the craft, not "
                    + Space.distance(Space.pos(mine), Space.pos(its)) + " m from it");
            assertNotEquals(31_000, Math.round(a.pos()[0]));
        }
    }

    private static void editPlayerData(Path dir, String name, String dimension, Nbt.ListTag pos) throws Exception {
        Path file = dir.resolve("world/playerdata/" + Universe.offline(name) + ".dat");
        Compound root = Nbt.parse(Files.readAllBytes(file));
        if (dimension != null) {
            root.put("Dimension", dimension);
        }
        root.put("Pos", pos);
        Nbt.write(file, root);
    }

    @Test
    void atAStructureAndJustOutside() {
        Path dir = Env.freshDir("player-structure");
        double[][] places = new double[3][];
        double[] open;
        long left;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.launch("A", Space.base());
            double[] anchor = g.region(g.regionOf(craft)).numbers("anchor", 3);
            // A platform within one chunk, clear of the craft.
            int x = (Math.floorDiv((int) anchor[0], 16) + 1) * 16 + 2;
            int y = (int) Math.floor(anchor[1]);
            int z = Math.floorDiv((int) anchor[2], 16) * 16 + 2;
            s.ok("execute in spacemod:space run fill " + x + " " + y + " " + z + " " + (x + 5) + " " + y + " "
                    + (z + 3) + " minecraft:stone");
            s.ticks(30);
            String structure = g.structures().get(0);
            // Standing on it, 3.5 m beyond its box, and 6.5 m beyond.
            double[][] stand = {{x + 3, y + 1, z + 2}, {x + 6 + 3.5, y + 0.5, z + 2}, {x + 6 + 6.5, y + 0.5, z + 2}};
            String[] names = {"ON", "NEAR", "FAR"};
            for (int i = 0; i < 3; i++) {
                String name = names[i];
                g.arrive(name, stand[i][0], stand[i][1], stand[i][2]);
                g.await(name + " is in the structure's region", 100,
                        () -> Game.shared(g.regionOfPlayer(name), g.structure(structure).get("region")));
                places[i] = g.player(name).pos();
            }
            open = g.stateOfPlayer("FAR", Space.EARTH);
            left = g.clock();
            Compound root = g.save();
            Out record = g.structure(structure);
            for (int i = 0; i < 2; i++) {
                Compound place = placeOf(root, names[i]);
                assertEquals(Nbt.uuid(Universe.list(root, "Structures").get(0).get("Id")), Nbt.uuid(place.get("With")),
                        names[i] + " is at the structure: " + place);
                assertArrayEquals(Space.sub(places[i], record.numbers("anchor", 3)), offsetOf(place), 0.01);
            }
            assertTrue(placeOf(root, "FAR").containsKey("Trajectory"), "6.5 m from the box is in the open");
            for (String name : names) {
                g.leave(name);
            }
            g.leave("A");
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            g.advance(2000);
            long now = g.clock();
            for (int i = 0; i < 2; i++) {
                String name = i == 0 ? "ON" : "NEAR";
                double[] place = places[i];
                g.join(name);
                g.await(name + " is back at the structure", 100,
                        () -> Space.distance(g.player(name).pos(), place) < 0.05
                                && !g.regionOfPlayer(name).equals("none"));
                s.ticks(10);
                assertArrayEquals(place, g.player(name).pos(), 0.05, name + " stays");
                assertArrayEquals(REST, g.player(name).velocity(), 1e-3);
            }
            g.leave("ON");
            g.leave("NEAR");
            g.join("FAR");
            g.await("FAR has a region", 100, () -> !g.regionOfPlayer("FAR").equals("none"));
            s.ticks(20);
            double[] expected = Space.at(Space.EARTH, left, open, now);
            assertArrayEquals(Space.pos(expected), Space.pos(g.stateOfPlayer("FAR", Space.EARTH)), 0.05,
                    "FAR coasted on their own");
        }
    }

    @Test
    void theStructureEndedWhileAway() {
        try (Server s = Server.start(Env.freshDir("player-structure-ended"))) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.launch("A", Space.base());
            double[] at = g.entity(craft).pos();
            int x = (int) Math.floor(at[0]) + 20;
            int y = (int) Math.floor(at[1]);
            int z = (int) Math.floor(at[2]);
            g.block(x, y, z, "minecraft:stone");
            s.ticks(20);
            String structure = g.structures().get(0);
            g.arrive("P", x + 0.5, y + 1, z + 0.5);
            g.await("P at the structure", 100,
                    () -> Game.shared(g.regionOfPlayer("P"), g.structure(structure).get("region")));
            double[] offset = Space.sub(g.player("P").pos(), g.structure(structure).numbers("anchor", 3));
            g.leave("P");
            double[] its = g.structure(structure).numbers("state", 6);
            long ended = g.clock();
            g.forceload(x, z);
            s.ticks(10);
            g.block(x, y, z, "minecraft:air");
            g.await("the structure ends", 20, () -> g.structures().isEmpty());
            g.unforceAll();
            g.advance(1200);
            long now = g.clock();
            g.join("P");
            g.await("P has a region", 100, () -> !g.regionOfPlayer("P").equals("none"));
            s.ticks(20);
            double[] start = Space.state(Space.add(Space.pos(its), Space.mt(offset)), Space.vel(its));
            double[] expected = Space.at(Space.EARTH, ended, start, now);
            assertArrayEquals(Space.pos(expected), Space.pos(g.stateOfPlayer("P", Space.EARTH)), 0.05,
                    "coasting from their place when the structure ended");
        }
    }

    @Test
    void whoHasNoStateIsInPlainMinecraft() {
        try (Server s = Server.start(Env.freshDir("player-plain"))) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.launch("A", Space.base());
            double[] at = g.entity(craft).pos();
            // In space, far from anything: not moved, no region.
            g.arrive("P", 3000.5, 70, 3000.5);
            s.ticks(150);
            assertArrayEquals(new double[] {3000.5, 70, 3000.5}, g.player("P").pos(), 1e-6);
            assertEquals("none", g.regionOfPlayer("P"));
            assertTrue(!g.playerRecord("P").has("state"));
            // Joining again with no recorded place, outside the parking area: the entry point.
            g.tp("P", 250_000, 70, 3000);
            s.ticks(10);
            g.leave("P");
            g.join("P");
            s.ticks(100);
            assertArrayEquals(new double[] {0.5, 64, 0.5}, g.player("P").pos(), 0.5, "SPACE-01 R5 entry point");
            assertEquals("none", g.regionOfPlayer("P"));
            // Teleported near a craft in a region: a member.
            g.tp("P", at[0] + 30, at[1], at[2]);
            g.await("P is a member", 100, () -> g.regionOfPlayer("P").equals(g.regionOf(craft)));
            // Moving within the cell keeps the state; leaving the cell loses it.
            g.tp("P", at[0] + 30, at[1] + 40, at[2]);
            s.ticks(30);
            assertTrue(g.playerRecord("P").has("state"));
            g.tp("P", 3000.5, 70, 3000.5);
            s.ticks(30);
            assertEquals("none", g.regionOfPlayer("P"));
            assertTrue(!g.playerRecord("P").has("state"));
            assertArrayEquals(new double[] {3000.5, 70, 3000.5}, g.player("P").pos(), 1e-6);
        }
    }

    @Test
    void seatWorksForAnOrbitingCraftThatIsNotLoaded() {
        try (Server s = Server.start(Env.freshDir("player-seat-unloaded"))) {
            Game g = new Game(s);
            g.freeze();
            String craft = g.unmanned(Space.offset(Space.base(), apart(5000), 0, 0));
            g.arrive("A", 0.5, 64, 0.5);
            assertTrue(g.entitiesOf(craft).isEmpty());
            g.seat("A", craft, 2);
            assertTrue(g.craft(craft).get("seat2").equals(Universe.offline("A").toString())
                    || g.craft(craft).get("absent").startsWith(Universe.offline("A") + ":2"),
                    "aboard at once: " + g.craft(craft).values());
            g.await("seated", 100, () -> g.player("A").passenger());
            g.assertSeated("A", craft, 2);
            assertNotEquals("none", g.regionOf(craft));
            g.assertPlaced(craft);
        }
    }
}
