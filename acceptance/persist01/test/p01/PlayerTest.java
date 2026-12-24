package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import p01.Nbt.Compound;

/** Acceptance item 4: disconnection and reconnection (R5). */
class PlayerTest {

    private interface Case {
        void run(Game g, Path dir);
    }

    private static void with(String name, Case body) {
        Path dir = Env.freshDir(name);
        try (Server s = Server.start(dir)) {
            body.run(new Game(s), dir);
            s.stop();
        }
    }

    private static String uuid(String name) {
        return Universe.offline(name).toString();
    }

    /** A loaded craft at a forceloaded place. */
    private static String craft(Game g, double x, double z) {
        g.forceload(x, z);
        return g.spawn(x, 100, z, 25);
    }

    private static void rejoin(Game g, String name) {
        g.join(name);
        g.s.ticks(100);
    }

    /** The player is aboard the craft in the seat, connected and seated, everywhere it shows. */
    private static void assertBack(Game g, String name, String craft, int seat) {
        g.assertSeated(name, craft, seat);
        assertEquals(Game.SPACE, g.player(name).dimension());
        Rec r = g.record(craft);
        assertEquals("seat" + seat, Game.aboard(r, name), r.values().toString());
        Game.Entity e = g.entity(craft);
        assertEquals(seat, e.riders().get(name), "riders " + e.riders());
        assertEquals(uuid(name), e.occupants().get(seat));
    }

    @Test
    void absentPlayerLeavesSeatFreeAndReturnsToALoadedCraft() {
        with("absent-loaded", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 1);
            g.joinAndSeat("Bob", c, 3);
            g.leave("Alice");
            Rec r = g.record(c);
            assertEquals(Map.of(uuid("Alice"), 1), r.absent());
            assertEquals("free", r.seat(1), "an absent player does not block the seat");
            assertEquals(uuid("Bob"), r.seat(3));
            assertEquals("free", g.entity(c).occupants().get(1), "shown as free");
            g.assertSeated("Bob", c, 3);
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 1);
            assertBack(g, "Bob", c, 3);
            assertTrue(g.record(c).absent().isEmpty());
            g.assertStill("Alice");
            // Getting up behaves as before, and ends being aboard.
            g.getUp("Alice");
            g.assertStill("Alice");
            assertEquals("no", Game.aboard(g.record(c), "Alice"));
            g.leave("Alice");
            rejoin(g, "Alice");
            g.assertNotSeated("Alice");
            assertEquals("no", Game.aboard(g.record(c), "Alice"));
        });
    }

    @Test
    void returnsToAnUnloadedCraftWhereverItHasGot() {
        with("absent-unloaded", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 0);
            g.orbit(c, "earth circular 400");
            g.leave("Alice");
            g.unforceAll();
            g.awaitUnloaded(c);
            Rec away = g.record(c);
            assertFalse(away.loaded());
            assertEquals(Map.of(uuid("Alice"), 0), away.absent());
            double[] state = away.state();
            g.s.ticks(100);
            Rec later = g.record(c);
            Coast.assertCoasting(away.anchor(), later);
            assertTrue(later.state()[1] != state[1], "it keeps moving");
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 0);
            assertTrue(g.record(c).loaded());
            g.assertStill("Alice");
            assertArrayEquals(away.position(), g.entity(c).pos(), 0.0);
        });
    }

    @Test
    void broughtToACraftThatMovedFarAway() {
        with("absent-moved", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.join("Bob");
            g.joinAndSeat("Alice", c, 2);
            g.leave("Alice");
            // Ride it far from where Alice left it.
            g.seat("Bob", c, 0);
            g.s.ok("spacemod craft move " + c + " 40 0 0");
            g.s.ticks(200);
            g.s.ok("spacemod craft stop " + c);
            g.s.ticks(5);
            double[] there = g.entity(c).pos();
            assertTrue(there[0] > 350, "moved: " + there[0]);
            g.leave("Bob");
            g.unforceAll();
            g.awaitUnloaded(c);
            assertArrayEquals(there, g.record(c).position(), 1e-9);
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 2);
            assertTrue(Math.abs(g.player("Alice").pos()[0] - there[0]) < 8, "with the craft");
            g.assertStill("Alice");
        });
    }

    /** Player data newer than the universe file, or stale: the record decides where they go. */
    @Test
    void broughtBackWhateverThePlayerDataSays() {
        Path dir = Env.freshDir("playerdata");
        String c;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 2);
            g.unforceAll();
            s.stop();
        }
        Path file = dir.resolve("world/playerdata/" + uuid("Alice") + ".dat");
        Compound player = Nbt.read(file);
        player.put("Dimension", "minecraft:overworld");
        player.put("Pos", Nbt.doubles(1000.5, 80, -900.5));
        player.put("Motion", Nbt.doubles(1.5, 0.4, -0.75));
        player.remove("RootVehicle");
        Nbt.write(file, player);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 2);
            g.assertStill("Alice");
            g.getUp("Alice");
            g.assertStill("Alice");
            s.stop();
        }
    }

    @Test
    void aCrashKeepsPlayersAboard() {
        Path dir = Env.freshDir("crash-aboard");
        String c;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 0);
            g.joinAndSeat("Bob", c, 2);
            g.unforceAll();
            s.ok("save-all flush");
            s.ticks(5);
            s.kill();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertEquals(Map.of(uuid("Alice"), 0, uuid("Bob"), 2), g.record(c).absent());
            rejoin(g, "Alice");
            rejoin(g, "Bob");
            assertBack(g, "Alice", c, 0);
            assertBack(g, "Bob", c, 2);
            g.assertStill("Alice");
            g.assertStill("Bob");
            s.stop();
        }
    }

    @Test
    void anotherPlayerTakesTheSeatByCommandAndAnotherByClick() {
        with("seat-taken", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 2);
            g.leave("Alice");
            g.joinAndSeat("Bob", c, 2);
            assertEquals(Map.of(uuid("Alice"), 2), g.record(c).absent(), "taking the seat does not end it");
            assertEquals(uuid("Bob"), g.record(c).seat(2));
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 0);
            assertBack(g, "Bob", c, 2);

            // The same by clicking, with seat 0 occupied, so that the lowest free seat is 1.
            g.getUp("Alice");
            g.getUp("Bob");
            g.seat("Alice", c, 3);
            double[] p = g.player("Alice").pos();
            g.leave("Alice");
            g.join("Carol");
            g.tp("Carol", p[0], p[1], p[2]);
            g.s.ticks(3);
            assertTrue(g.s.request("click", "Carol", g.entity(c).craft(), 3).get("accepted").getAsBoolean(),
                    "the absent player's seat can be clicked");
            g.s.ticks(3);
            g.assertSeated("Carol", c, 3);
            g.seat("Bob", c, 0);
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 1);
            assertBack(g, "Carol", c, 3);
        });
    }

    @Test
    void severalAbsentPlayersWithOneSeatNumber() {
        with("same-seat", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 1);
            g.leave("Alice");
            g.joinAndSeat("Bob", c, 1);
            g.leave("Bob");
            g.joinAndSeat("Carol", c, 1);
            g.leave("Carol");
            assertEquals(Map.of(uuid("Alice"), 1, uuid("Bob"), 1, uuid("Carol"), 1), g.record(c).absent());
            assertEquals("free", g.record(c).seat(1));
            rejoin(g, "Bob");
            assertBack(g, "Bob", c, 1);
            rejoin(g, "Carol");
            assertBack(g, "Carol", c, 0);
            rejoin(g, "Alice");
            assertBack(g, "Alice", c, 2);
        });
    }

    @Test
    void allSeatsTakenPlacesTheReturningPlayerInTheCabin() {
        with("full", (g, dir) -> {
            String c = craft(g, 8, 8);
            // Where getting up from seat 2 of this craft puts a player.
            g.joinAndSeat("Alice", c, 2);
            g.getUp("Alice");
            g.s.ticks(5);
            double[] beside = g.player("Alice").pos();
            g.seat("Alice", c, 2);
            g.leave("Alice");
            String[] others = {"Bob", "Carol", "Dave", "Erin"};
            for (int seat = 0; seat < 4; seat++) {
                g.joinAndSeat(others[seat], c, seat);
            }
            rejoin(g, "Alice");
            g.assertNotSeated("Alice");
            Game.Player alice = g.player("Alice");
            assertEquals(Game.SPACE, alice.dimension());
            assertArrayEquals(beside, alice.pos(), 0.5, "beside the old seat, as when getting up");
            Rec r = g.record(c);
            assertEquals("no", Game.aboard(r, "Alice"));
            assertTrue(r.absent().isEmpty());
            for (int seat = 0; seat < 4; seat++) {
                assertBack(g, others[seat], c, seat);
            }
            g.assertStill("Alice");
            // No longer aboard: nothing brings her back when she next joins.
            g.leave("Alice");
            g.getUp("Dave");
            rejoin(g, "Alice");
            g.assertNotSeated("Alice");
        });
    }

    @Test
    void craftDestroyedWhileAway() {
        with("destroyed", (g, dir) -> {
            String removed = craft(g, 8, 8);
            String killed = craft(g, 40, 8);
            String unloaded = craft(g, 8, 40);
            g.joinAndSeat("Alice", removed, 0);
            g.joinAndSeat("Bob", killed, 1);
            g.joinAndSeat("Carol", unloaded, 2);
            g.leave("Alice");
            g.leave("Bob");
            g.leave("Carol");
            double[] alice = savedPosition(dir, "Alice");
            double[] bob = savedPosition(dir, "Bob");
            double[] carol = savedPosition(dir, "Carol");
            g.s.ok("spacemod craft remove " + removed);
            g.s.ok("kill " + g.entity(killed).uuid());
            g.unforceAll();
            g.awaitUnloaded(unloaded);
            g.s.ok("spacemod craft remove " + unloaded);
            g.s.ticks(3);
            assertTrue(g.list().stream().noneMatch(l -> l.startsWith(Game.shortId(killed))));
            Map<String, double[]> saved = Map.of("Alice", alice, "Bob", bob, "Carol", carol);
            for (String name : List.of("Alice", "Bob", "Carol")) {
                rejoin(g, name);
                Game.Player p = g.player(name);
                assertFalse(p.passenger(), name);
                assertEquals(Game.SPACE, p.dimension());
                assertArrayEquals(saved.get(name), p.pos(), 0.01, name + " at the saved position");
                assertTrue(p.alive());
                assertEquals(20, p.health(), 0, name + " unharmed");
                g.assertStill(name);
            }
            assertEquals(0, g.entities().size(), () -> "removed " + removed + ", killed " + killed
                    + ", removed while unloaded " + unloaded + ": " + g.entities());
        });
    }

    private static double[] savedPosition(Path dir, String name) {
        Nbt.ListTag pos = Nbt.read(dir.resolve("world/playerdata/" + uuid(name) + ".dat")).list("Pos");
        return new double[] {(Double) pos.get(0), (Double) pos.get(1), (Double) pos.get(2)};
    }

    /** R5: everything that ends being aboard, and nothing else. */
    @TestFactory
    List<DynamicTest> waysOfCeasingToBeAboard() {
        Map<String, java.util.function.BiConsumer<Game, String>> ways = new java.util.LinkedHashMap<>();
        ways.put("sneaking", (g, c) -> g.getUp("Alice"));
        ways.put("unseatCommand", (g, c) -> g.s.ok("spacemod craft unseat Alice"));
        ways.put("death", (g, c) -> {
            g.s.ok("kill Alice");
            g.s.ticks(30);
            g.s.request("respawn", "Alice");
        });
        ways.put("leaveCommand", (g, c) -> g.s.ok("execute as Alice at @s run spacemod space leave Alice"));
        ways.put("dimensionChange", (g, c) -> g.s.ok("execute in minecraft:overworld run tp Alice 0 90 0"));
        ways.put("teleportedAway", (g, c) -> g.tp("Alice", 300, 100, 300));
        ways.put("dismountedByAnotherMod", (g, c) -> g.s.request("stopRiding", "Alice"));
        ways.put("spectator", (g, c) -> g.s.ok("gamemode spectator Alice"));
        ways.put("removed", (g, c) -> g.s.ok("spacemod craft remove " + c));
        ways.put("entityKilled", (g, c) -> g.s.ok("kill " + g.entity(c).uuid()));
        return ways.entrySet().stream().map(way -> DynamicTest.dynamicTest(way.getKey(), () ->
                with("ceasing-" + way.getKey(), (g, dir) -> {
                    String c = craft(g, 8, 8);
                    g.joinAndSeat("Alice", c, 1);
                    way.getValue().accept(g, c);
                    g.s.ticks(10);
                    g.assertNotSeated("Alice");
                    boolean destroyed = way.getKey().equals("removed") || way.getKey().equals("entityKilled");
                    if (destroyed) {
                        g.assertListed(List.of());
                    } else {
                        assertEquals("no", Game.aboard(g.record(c), "Alice"));
                    }
                    g.leave("Alice");
                    rejoin(g, "Alice");
                    g.assertNotSeated("Alice");
                    if (!destroyed) {
                        assertEquals("no", Game.aboard(g.record(c), "Alice"));
                    }
                }))).toList();
    }

    @Test
    void movingSeatOrCraftMovesTheAboardPlayer() {
        with("moving", (g, dir) -> {
            String a = craft(g, 8, 8);
            String b = craft(g, 40, 8);
            g.joinAndSeat("Alice", a, 0);
            g.seat("Alice", b, 2);
            assertEquals("no", Game.aboard(g.record(a), "Alice"));
            assertEquals("seat2", Game.aboard(g.record(b), "Alice"));
            g.s.ok("spacemod craft seat Alice " + b + " 3");
            g.s.ticks(3);
            assertEquals("seat3", Game.aboard(g.record(b), "Alice"));
            double[] p = g.entity(b).pos();
            g.s.request("click", "Alice", b, 1);
            g.s.ticks(3);
            assertArrayEquals(p, g.entity(b).pos(), 0.0);
            assertEquals("seat1", Game.aboard(g.record(b), "Alice"));
            g.leave("Alice");
            assertEquals(Map.of(uuid("Alice"), 1), g.record(b).absent());
            assertTrue(g.record(a).absent().isEmpty());
            // Back aboard, then moved on to the other craft: aboard that one only.
            rejoin(g, "Alice");
            g.seat("Alice", a, 2);
            assertEquals("seat2", Game.aboard(g.record(a), "Alice"));
            assertEquals("no", Game.aboard(g.record(b), "Alice"));
        });
    }

    /** R1, R5: a craft entity that disappears without the craft being destroyed. */
    @Test
    void entityDiscardedUnderASeatedPlayer() {
        with("discarded", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 3);
            g.joinAndSeat("Bob", c, 0);
            Rec before = g.record(c);
            String entity = g.entity(c).uuid();
            g.s.request("discard", c);
            g.s.ticks(20);
            assertBack(g, "Alice", c, 3);
            assertBack(g, "Bob", c, 0);
            assertArrayEquals(before.position(), g.record(c).position(), 0.0);
            assertTrue(g.entity(c).pos()[1] == before.position()[1], "the same craft, " + entity);
        });
    }

    /** R3: a craft with only absent players aboard is like any other. */
    @Test
    void craftWithAbsentPlayersCanBePlacedClearedAndDestroyed() {
        with("absent-commands", (g, dir) -> {
            String c = craft(g, 8, 8);
            g.joinAndSeat("Alice", c, 0);
            g.leave("Alice");
            g.unforceAll();
            g.awaitUnloaded(c);
            g.orbit(c, "moon circular 100");
            assertEquals("spacemod:moon", g.record(c).body());
            assertEquals(Map.of(uuid("Alice"), 0), g.record(c).absent());
            g.orbit(c, "clear");
            assertFalse(g.record(c).orbiting());
            assertEquals(Map.of(uuid("Alice"), 0), g.record(c).absent());
            g.s.ok("spacemod craft remove " + c);
            g.assertListed(List.of());
            assertTrue(Universe.retired(afterSave(g, dir)).contains(UUID.fromString(c)));
        });
    }

    private static Compound afterSave(Game g, Path dir) {
        g.s.ok("save-all flush");
        g.s.ticks(3);
        return Universe.read(dir);
    }
}
