package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import p01.Nbt.Compound;

/** Acceptance item 3: unload and reload, commands on unloaded craft, extra entities (R1, R2, R3, R6). */
class UnloadTest {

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

    private static final double[][] PLACES = {{8, 100, 8}, {408, 90, 8}, {8, 120, -392}};

    private static List<String> three(Game g) {
        List<String> out = new ArrayList<>();
        double[] yaw = {15, -100, 77};
        for (int i = 0; i < 3; i++) {
            out.add(g.spawn(PLACES[i][0], PLACES[i][1], PLACES[i][2], yaw[i]));
        }
        g.orbit(out.get(0), "earth circular 400");
        g.orbit(out.get(1), "moon circular 100");
        return out;
    }

    private static void awaitAllUnloaded(Game g, List<String> crafts) {
        g.unforceAll();
        crafts.forEach(g::awaitUnloaded);
    }

    /** The two records are of the same moment in Minecraft: both in the world alike, or both not. */
    private static void assertSameRecord(Rec a, Rec b) {
        if (a.orbiting() && !a.region().equals("none")) {
            assertEquals(a.region(), b.region(), "region");
            assertArrayEquals(a.position(), b.position(), Game.PLACE);
        } else {
            assertEquals(a.region(), b.region(), "region");
            assertEquals(a.values().get("position"), b.values().get("position"), "position");
        }
        assertSameSaved(a, b);
    }

    /** What the record saves, whether or not the craft is in the world. */
    private static void assertSameSaved(Rec a, Rec b) {
        Game.assertSameAttitude(a.rotation(), b.rotation(), 1e-12);
        assertEquals(a.fuel(), b.fuel(), 0.0);
        assertEquals(a.infiniteFuel(), b.infiniteFuel(), "infinite fuel");
        assertEquals(a.orbiting(), b.orbiting());
        if (a.orbiting()) {
            assertEquals(a.anchorTime(), b.anchorTime());
            assertArrayEquals(a.anchorState(), b.anchorState(), 0.0);
        }
    }

    @Test
    void repeatedUnloadAndReload() {
        with("reload", (g, dir) -> {
            List<String> crafts = three(g);
            // REGION-04 R1: an orbiting craft is in the world only with a player, so each has one, who
            // leaves and returns.
            String[] crew = {"Alice", "Bob"};
            for (int i = 0; i < 2; i++) {
                g.join(crew[i]);
                g.seatUnloaded(crew[i], crafts.get(i), 0);
                g.leave(crew[i]);
            }
            awaitAllUnloaded(g, crafts);
            List<Rec> first = crafts.stream().map(g::record).toList();
            first.subList(0, 2).forEach(Rec::assertNowhere);
            for (int cycle = 0; cycle < 4; cycle++) {
                for (int i = 0; i < 3; i++) {
                    assertFalse(g.record(crafts.get(i)).loaded());
                }
                g.forceload(PLACES[2][0], PLACES[2][2]);
                for (int i = 0; i < 2; i++) {
                    String name = crew[i];
                    String craft = crafts.get(i);
                    g.join(name);
                    g.await(name + " back aboard", 100, () -> craft.equals(g.player(name).craft()));
                }
                g.s.ticks(24);
                assertEquals(3, g.entities().size(), "cycle " + cycle + ": " + g.entities());
                for (int i = 0; i < 3; i++) {
                    Game.Entity e = g.entity(crafts.get(i));
                    Rec r = g.record(crafts.get(i));
                    assertTrue(r.loaded());
                    assertEquals(Game.SPACE, e.dimension());
                    if (r.orbiting()) {
                        g.assertInRegion(crafts.get(i));
                    } else {
                        assertArrayEquals(first.get(i).position(), e.pos(), 0.0);
                    }
                    Game.assertSameAttitude(first.get(i).rotation(), e.rotation(), 1e-6);
                    if (r.orbiting()) {
                        assertSameSaved(first.get(i), r);
                    } else {
                        assertSameRecord(first.get(i), r);
                    }
                    if (r.orbiting()) {
                        Coast.assertCoasting(first.get(i).anchor(), r);
                    }
                }
                g.assertListed(crafts);
                for (String name : crew) {
                    g.leave(name);
                }
                g.unforceAll();
                awaitAllUnloaded(g, crafts);
                crafts.subList(0, 2).forEach(c -> g.record(c).assertNowhere());
                g.assertListed(crafts);
            }
        });
    }

    /** R2: debug motion and controls are not kept; a craft that appears is still. */
    @Test
    void aReappearingCraftIsStill() {
        with("still", (g, dir) -> {
            g.forceload(8, 8);
            String c = g.spawn(8, 100, 8, 30);
            g.s.ok("spacemod craft move " + c + " 2 0.5 -1");
            g.s.ok("spacemod craft spin " + c + " yaw 20");
            g.s.ticks(10);
            g.unforceAll();
            g.awaitUnloaded(c);
            Rec r = g.record(c);
            g.forceload(r.position()[0], r.position()[2]);
            g.s.ticks(24);
            Game.Entity e = g.entity(c);
            g.s.ticks(20);
            Game.Entity later = g.entity(c);
            assertArrayEquals(e.pos(), later.pos(), 0.0, "still");
            assertArrayEquals(e.rotation(), later.rotation(), 0.0, "not spinning");
            assertArrayEquals(r.position(), later.pos(), 0.0);
        });
    }

    /** R2: orbit and fuel of the reappeared entity are the record's, including changes made while away. */
    @Test
    void reappearsWithOrbitAndFuelOfTheRecord() {
        with("fuel", (g, dir) -> {
            g.forceload(8, 8);
            String c = g.spawn(8, 100, 8, 0);
            g.orbit(c, "earth circular 400");
            g.joinAndSeat("Alice", c, 0);
            g.burn("Alice", c, 20);
            double fuel = g.record(c).fuel();
            assertTrue(fuel < 200 && fuel > 100, "fuel " + fuel);
            g.getUp("Alice");
            g.tp("Alice", 2000, 100, 2000);
            g.unforceAll();
            g.awaitUnloaded(c);
            assertEquals(fuel, g.record(c).fuel(), 0.0);
            g.orbit(c, "moon circular 200");
            Rec placed = g.record(c);
            g.s.ticks(40);
            placed.assertNowhere();
            // REGION-04 R1, R8: it reappears when a player is seated in it.
            g.seatUnloaded("Alice", c, 0);
            Game.Entity e = g.assertInRegion(c);
            if (e.fuel() != null) {
                assertEquals(fuel, e.fuel(), 0.0, "the entity's fuel");
            }
            Coast.assertCoasting(placed.anchor(), g.record(c));
            // A burn from the reappeared craft starts from that fuel and that orbit.
            g.assertSeated("Alice", c, 0);
            Rec before = g.record(c);
            g.burn("Alice", c, 10);
            Rec after = g.record(c);
            assertEquals("spacemod:moon", after.body());
            assertTrue(after.fuel() < fuel && after.fuel() > fuel - 20, "fuel " + after.fuel() + " from " + fuel);
            double[] coast = Coast.six(Coast.stateAt(before.anchor(), after.time()).state());
            double[] flown = after.state();
            double miss = Math.hypot(Math.hypot(flown[0] - coast[0], flown[1] - coast[1]), flown[2] - coast[2]);
            assertTrue(miss < 100, "the burn started from the record's orbit: " + miss + " m away");
        });
    }

    @Test
    void commandsOnUnloadedCraftLoadNothing() {
        with("unloaded-commands", (g, dir) -> {
            List<String> crafts = three(g);
            awaitAllUnloaded(g, crafts);
            g.s.ticks(100);
            g.join("Alice");
            g.tp("Alice", 3000, 100, 3000);
            g.s.ticks(40);
            g.s.request("chunksReset");
            List<String> list = g.list();
            for (String c : crafts) {
                assertTrue(Game.lineOf(list, c).contains("unloaded"), list.toString());
            }
            String c = crafts.get(0);
            Rec r = g.record(c);
            assertSameRecord(r, g.record(Game.shortId(c)));
            // REGION-04 R8 takes seat on an orbiting craft out of the refusals; it stays for any other.
            String parked = crafts.get(2);
            for (String command : List.of("move " + c + " 1 0 0", "spin " + c + " yaw 5", "stop " + c,
                    "seat Alice " + parked + " 0")) {
                Rec before = g.record(command.contains(parked) ? parked : c);
                Server.Result result = g.s.run("spacemod craft " + command);
                assertFalse(result.success(), "refused for an unloaded craft: " + command);
                assertTrue(result.text().toLowerCase().contains("loaded"),
                        "the refusal says it is not loaded: " + command + " -> " + result.text());
                assertSameRecord(before, g.record(before.id()));
            }
            g.assertNotSeated("Alice");
            g.orbit(c, "earth circular 600");
            assertEquals(1, Math.round((Coast.six(g.record(c).anchor())[0] - 6_371_000) / 600_000));
            g.orbit(c, "earth state 8000000 0 0 0 7058.7 100");
            assertArrayEquals(new double[] {8000000, 0, 0, 0, 7058.7, 100}, g.record(c).anchorState(), 0.0);
            g.s.ok("spacemod craft orbit " + c + " info");
            g.orbit(crafts.get(2), "earth circular 700");
            g.s.ok("spacemod craft remove " + crafts.get(1));
            g.s.ticks(40);
            assertEquals("", String.join(";", g.s.request("chunks").getAsJsonArray("loads").asList().stream()
                    .map(x -> x.getAsString()).filter(UnloadTest::nearACraft).toList()),
                    "no chunk loaded because of a craft");
            for (double[] p : PLACES) {
                assertFalse(g.chunkLoaded(p[0], p[1], p[2]));
            }
            assertEquals(0, g.entities().size());
            g.assertListed(List.of(crafts.get(0), crafts.get(2)));
            // REGION-04 R8: clear puts the craft in the parking area with no block inside its hull, so it needs
            // the chunks there ("load no chunk" is superseded). Every other command is checked above.
            g.s.request("chunksReset");
            g.orbit(crafts.get(2), "clear");
            Rec cleared = g.record(crafts.get(2));
            assertFalse(cleared.orbiting());
            assertEquals("none", cleared.region());
            assertEquals(64, cleared.position()[1], 0.0, "the parking height: " + cleared.values());
            g.s.ticks(40);
            assertEquals("", String.join(";", g.s.request("chunks").getAsJsonArray("loads").asList().stream()
                    .map(x -> x.getAsString()).filter(x -> nearACraft(x) && !near(x, PLACES[0])).toList()),
                    "nothing loaded where the other craft were");
            // REGION-04 R8, last because it loads chunks: seat works on the unloaded orbiting craft.
            g.seatUnloaded("Alice", c, 0);
        });
    }

    /** R6: the set commands of CTRL-02 work the same on a craft that is not loaded, and load no chunk. */
    @Test
    void setCommandsOnUnloadedCraft() {
        with("unloaded-set", (g, dir) -> {
            List<String> crafts = three(g);
            awaitAllUnloaded(g, crafts);
            g.s.ticks(100);
            g.s.request("chunksReset");
            String c = crafts.get(0);
            Rec start = g.record(c);
            assertFalse(start.infiniteFuel(), "off by default");

            assertSet(g, c, "fuel 55.5", 55.5, false, start);
            assertSet(g, c, "fuel full", 200, false, start);
            assertSet(g, c, "fuel 0", 0, false, start);
            assertSet(g, c, "infinite-fuel on", 200, true, start); // fills an empty tank
            assertSet(g, c, "fuel 80", 80, true, start);
            assertSet(g, c, "infinite-fuel off", 80, false, start); // keeps the amount
            assertSet(g, c, "infinite-fuel on", 80, true, start); // and so does switching it on
            assertSet(g, c, "fuel 0", 0, true, start); // does not refill
            assertSet(g, c, "fuel 200", 200, true, start);
            assertSet(g, Game.shortId(c), "fuel 40", 40, true, start);

            for (String amount : List.of("-1", "200.5", "NaN", "Infinity")) {
                Server.Result result = g.s.run("spacemod craft set " + c + " fuel " + amount);
                assertFalse(result.success(), "refused: " + amount);
                if (amount.matches("-?[0-9.]+")) {
                    assertTrue(result.text().contains("from 0 to 200"), "names the range: " + result.text());
                }
                assertEquals(40, g.record(c).fuel(), 0.0, "a refused command changes nothing");
                assertTrue(g.record(c).infiniteFuel());
            }
            for (String other : crafts.subList(1, 3)) {
                assertEquals(200, g.record(other).fuel(), 0.0, "other craft are untouched");
                assertFalse(g.record(other).infiniteFuel());
            }
            g.s.ticks(40);
            assertEquals("", String.join(";", g.s.request("chunks").getAsJsonArray("loads").asList().stream()
                    .map(x -> x.getAsString()).filter(UnloadTest::nearACraft).toList()),
                    "no chunk loaded because of a craft");
            assertEquals(0, g.entities().size());

            // R2: the entity that appears has the record's fuel and infinite fuel.
            g.join("Alice");
            g.seatUnloaded("Alice", c, 0);
            g.assertInRegion(c);
            Rec before = g.record(c);
            g.burn("Alice", c, 10);
            Rec after = g.record(c);
            assertTrue(after.anchorTime() > before.anchorTime(), "the engine ran");
            assertEquals(40, after.fuel(), 0.0, "infinite fuel: none used");

            // Off again while not loaded: the next burn drains the tank.
            g.getUp("Alice");
            g.tp("Alice", 2000, 100, 2000);
            g.unforceAll();
            g.awaitUnloaded(c);
            g.set(c, "infinite-fuel off");
            g.seatUnloaded("Alice", c, 0);
            g.burn("Alice", c, 10);
            Rec drained = g.record(c);
            assertFalse(drained.infiniteFuel());
            assertTrue(drained.fuel() < 40, "fuel " + drained.fuel());
        });
    }

    private static void assertSet(Game g, String craft, String arguments, double fuel, boolean infinite,
            Rec start) {
        g.set(craft, arguments);
        Rec r = g.record(craft);
        assertEquals(fuel, r.fuel(), 0.0, "set " + arguments);
        assertEquals(infinite, r.infiniteFuel(), "set " + arguments);
        assertFalse(r.loaded());
        r.assertNowhere();
        assertEquals(start.values().get("position"), r.values().get("position"));
        assertArrayEquals(start.anchorState(), r.anchorState(), 0.0, "the orbit is not changed");
        assertEquals(start.anchorTime(), r.anchorTime());
    }

    private static boolean near(String chunk, double[] place) {
        String[] p = chunk.split(",");
        double x = Integer.parseInt(p[0]) * 16 + 8;
        double z = Integer.parseInt(p[1]) * 16 + 8;
        return Math.abs(place[0] - x) < 48 && Math.abs(place[2] - z) < 48;
    }

    private static boolean nearACraft(String chunk) {
        for (double[] place : PLACES) {
            if (near(chunk, place)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void unloadedCraftKeepCoasting() {
        with("coasting", (g, dir) -> {
            List<String> crafts = three(g);
            awaitAllUnloaded(g, crafts);
            Rec a = g.record(crafts.get(0));
            g.s.ok("tick sprint 3000");
            g.await("sprint", 6000, () -> g.record(crafts.get(0)).time() >= a.time() + 3000 * Coast.TICK);
            Rec b = g.record(crafts.get(0));
            Coast.assertCoasting(a.anchor(), b);
            assertFalse(b.loaded());
            // REGION-04 R1: in no region, it has no place in Minecraft to move.
            a.assertNowhere();
            b.assertNowhere();
        });
    }

    /** R2: a second entity with the ID does not stay and changes nothing. */
    @Test
    void copiedEntities() {
        with("copies", (g, dir) -> {
            g.forceload(8, 8);
            g.forceload(48, 8);
            String c = g.spawn(8, 100, 8, 30);
            g.orbit(c, "earth circular 400");
            g.join("Alice");
            g.seatUnloaded("Alice", c, 0);
            g.s.ticks(5);
            g.s.request("snapshot", c, "copy");
            // The copy has a full tank and infinite fuel off; the record no longer does.
            g.set(c, "fuel 150");
            g.set(c, "infinite-fuel on");
            Rec before = g.record(c);
            for (String uuid : List.of("new", "same")) {
                g.s.request("spawnSnapshot", "copy", Game.SPACE, 48, 101, 8, uuid);
                g.s.ticks(3);
                Game.Entity e = g.entity(c);
                assertArrayEquals(before.position(), e.pos(), Game.PLACE, "the original stays, " + uuid);
                assertSameRecord(before, g.record(c));
                g.assertListed(List.of(c));
            }
            g.s.request("spawnSnapshot", "copy", "minecraft:overworld", 0, -40, 0, "new");
            g.s.ticks(3);
            assertArrayEquals(before.position(), g.entity(c).pos(), Game.PLACE);
            assertEquals(Game.SPACE, g.entity(c).dimension());

            // A copy that turns up while the craft is not loaded changes nothing either.
            g.leave("Alice");
            g.unforceAll();
            g.awaitUnloaded(c);
            Rec away = g.record(c);
            away.assertNowhere();
            assertSameSaved(before, away);
            g.forceload(200, 200);
            g.s.ticks(5);
            g.s.request("spawnSnapshot", "copy", Game.SPACE, 200, 100, 200, "new");
            g.s.ticks(5);
            assertSameRecord(away, g.record(c));
            assertTrue(g.entitiesOf(c).isEmpty(), "the copy does not stay: " + g.entities());
            g.join("Alice");
            g.await("Alice back aboard", 100, () -> c.equals(g.player("Alice").craft()));
            g.s.ticks(24);
            g.assertInRegion(c);
            assertSameSaved(before, g.record(c));
            g.assertListed(List.of(c));
        });
    }

    /** R1: a destroyed craft's ID is retired. */
    @Test
    void retiredIdsStayRetired() {
        Path dir = Env.freshDir("retired");
        String removed;
        String killed;
        String stored;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(8, 8);
            g.forceload(48, 8);
            removed = g.spawn(8, 100, 8, 0);
            killed = g.spawn(48, 100, 8, 0);
            stored = g.spawn(408, 100, 8, 0);
            s.request("snapshot", removed, "removed");
            s.request("snapshot", killed, "killed");
            s.ok("spacemod craft remove " + removed);
            s.ok("kill " + g.entity(killed).uuid());
            s.ticks(5);
            g.assertListed(List.of(stored));
            assertEquals(0, g.entitiesOf(removed).size() + g.entitiesOf(killed).size());
            for (String key : List.of("removed", "killed")) {
                s.request("spawnSnapshot", key, Game.SPACE, 8, 100, 8, "new");
                s.ticks(5);
                assertEquals(0, g.entitiesOf(removed).size() + g.entitiesOf(killed).size(), "a copy brought it back");
                g.assertListed(List.of(stored));
            }
            // Removed while its entity is saved in an unloaded chunk.
            g.unforceAll();
            g.awaitUnloaded(stored);
            s.ok("spacemod craft remove " + stored);
            g.forceload(408, 8);
            s.ticks(30);
            assertEquals(0, g.entities().size(), "the saved entity brought it back: " + g.entities());
            g.assertListed(List.of());
            g.unforceAll();
            s.ok("save-all flush");
            s.ticks(3);
            Compound root = Universe.read(dir);
            assertTrue(Universe.craft(root).isEmpty());
            for (String id : List.of(removed, killed, stored)) {
                assertTrue(Universe.retired(root).contains(UUID.fromString(id)), "retired: " + id);
            }
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            for (double[] p : new double[][] {{8, 8}, {48, 8}, {408, 8}}) {
                g.forceload(p[0], p[1]);
            }
            s.ticks(30);
            assertEquals(0, g.entities().size());
            g.assertListed(List.of());
            s.stop();
        }
    }

    @Test
    void discardedEntityComesBack() {
        with("discard", (g, dir) -> {
            g.forceload(8, 8);
            String c = g.spawn(8, 100, 8, 45);
            g.orbit(c, "earth circular 400");
            g.join("Alice");
            g.seatUnloaded("Alice", c, 0);
            g.s.ticks(5);
            Rec before = g.record(c);
            for (int i = 0; i < 3; i++) {
                g.s.request("discard", c);
                g.s.ticks(20);
                assertArrayEquals(before.position(), g.entity(c).pos(), Game.PLACE);
                assertSameRecord(before, g.record(c));
                g.assertListed(List.of(c));
            }
        });
    }

    /** R2: a craft does not change dimension. */
    @Test
    void attemptedDimensionChange() {
        with("dimension", (g, dir) -> {
            g.forceload(8, 8);
            String c = g.spawn(8, 100, 8, 45);
            g.s.ticks(5);
            Rec before = g.record(c);
            g.s.request("changeDim", c, "minecraft:overworld");
            g.s.ticks(20);
            assertEquals(Game.SPACE, g.entity(c).dimension());
            assertSameRecord(before, g.record(c));
            g.s.run("execute in minecraft:overworld run tp " + g.entity(c).uuid() + " 0 100 0");
            g.s.ticks(20);
            assertEquals(Game.SPACE, g.entity(c).dimension());
            assertSameRecord(before, g.record(c));
            g.assertListed(List.of(c));
        });
    }

    /** R1: any new craft entity in space gets a record; none exists elsewhere. */
    @Test
    void summonedCraft() {
        with("summon", (g, dir) -> {
            g.forceload(8, 8);
            String first = g.spawn(8, 100, 8, 0);
            String type = g.entity(first).type();
            g.s.ok("execute in spacemod:space run summon " + type + " 8.5 120 8.5");
            g.s.ticks(10);
            assertEquals(2, g.entities().size(), g.entities().toString());
            String second = g.entities().stream().map(Game.Entity::craft).filter(c -> !c.equals(first))
                    .findFirst().orElseThrow();
            g.assertListed(List.of(first, second));
            assertArrayEquals(new double[] {8.5, 120, 8.5}, g.record(second).position(), 0.0);
            g.unforceAll();
            g.awaitUnloaded(second);
            g.assertListed(List.of(first, second));

            g.join("Alice");
            g.s.run("execute in minecraft:overworld run summon " + type + " ~ ~10 ~");
            g.s.run("execute as Alice at @s run summon " + type + " ~ ~5 ~");
            g.s.ticks(10);
            assertEquals(0, g.entities().size(), "no craft entity stays outside space: " + g.entities());
            g.assertListed(List.of(first, second));
        });
    }
}
