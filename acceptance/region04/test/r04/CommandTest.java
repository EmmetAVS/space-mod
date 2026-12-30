package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Commands that change orbits and seats (R8) and commands that report (R9). */
class CommandTest {

    private static final double[] REST = new double[3];

    @Test
    void orbitTakesTheFloatingPlayersWithinHundredTwentyEightBlocks() {
        try (Server s = Server.start(Env.freshDir("command-orbit"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("NEAR", at[0] + 60, at[1], at[2]);
            g.arrive("WIDE", at[0] - 180, at[1], at[2]);
            g.await("both float in the region", 100, () -> g.regionOfPlayer("NEAR").equals(g.regionOf(a))
                    && g.regionOfPlayer("WIDE").equals(g.regionOf(a)));
            s.ticks(20);
            double[] offset = Space.sub(g.player("NEAR").pos(), g.entity(a).pos());
            double[] kept = g.stateOfPlayer("WIDE", Space.EARTH);
            double[] rotation = g.craft(a).numbers("rotation", 4);
            double[] target = Space.offset(Space.base(), 0, 0, 300_000);
            g.orbit(a, target);
            assertArrayEquals(target, g.craft(a).numbers("state", 6), 1e-6, "in the record at once");
            g.await("moved in Minecraft", 100, () -> {
                double[] n = g.stateOfPlayer("NEAR", Space.EARTH);
                return Space.distance(Space.pos(n), Space.pos(target)) < 200
                        && !g.regionOf(a).equals(g.regionOfPlayer("WIDE"));
            });
            s.ticks(10);
            assertEquals(g.regionOf(a), g.regionOfPlayer("NEAR"), "taken along");
            assertArrayEquals(offset, Space.sub(g.player("NEAR").pos(), g.entity(a).pos()), 0.05, "same offset");
            double[] near = g.stateOfPlayer("NEAR", Space.EARTH);
            assertArrayEquals(Space.vel(target), Space.vel(near), 0.01, "at rest relative to the craft");
            assertArrayEquals(Space.pos(kept), Space.pos(g.stateOfPlayer("WIDE", Space.EARTH)), 0.01,
                    "180 m away: not taken along");
            assertArrayEquals(rotation, g.craft(a).numbers("rotation", 4), 0.0, "attitude kept");
            g.assertSeated("A", a, 0);
            g.assertPlaced(a);
        }
    }

    @Test
    void clearPutsTheCraftAndItsPeopleInTheParkingArea() {
        try (Server s = Server.start(Env.freshDir("command-clear"))) {
            Game g = new Game(s);
            g.freeze();
            // Craft already parked, including at the obvious places near the entry point.
            String one = g.spawn(0.5, 64, 40);
            String two = g.spawn(40, 64, 0.5);
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 30, at[1], at[2]);
            g.await("F floats", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(a)));
            s.ticks(10);
            double[] offset = Space.sub(g.player("F").pos(), g.entity(a).pos());
            s.ok("spacemod craft orbit " + a + " clear");
            assertEquals("none", g.craft(a).get("trajectory"));
            g.await("in the parking area", 100, () -> g.entitiesOf(a).size() == 1
                    && Math.abs(g.entity(a).pos()[0]) < 50_000 && Math.abs(g.entity(a).pos()[2]) < 50_000
                    && Math.abs(g.player("F").pos()[0]) < 50_000);
            s.ticks(20);
            double[] p = g.entity(a).pos();
            assertEquals(64, p[1], 1e-6, "centre at y 64");
            // Hulls are 7 by 5 by 13; at least 16 m between them and to the entry point.
            for (String other : List.of(one, two)) {
                double[] q = g.entity(other).pos();
                double between = Math.hypot(Math.max(0, Math.abs(p[0] - q[0]) - 7),
                        Math.max(0, Math.abs(p[2] - q[2]) - 13));
                assertTrue(between >= 16 - 1e-6 || Math.abs(p[1] - q[1]) >= 16 + 5,
                        "16 m between hulls: " + p[0] + " " + p[2] + " and " + q[0] + " " + q[2]);
            }
            double dx = Math.max(0, Math.abs(p[0] - 0.5) - 3.5);
            double dz = Math.max(0, Math.abs(p[2] - 0.5) - 6.5);
            assertTrue(Math.hypot(dx, dz) >= 16 - 1e-6, "16 m from the entry point: " + p[0] + " " + p[2]);
            assertArrayEquals(p, g.craft(a).numbers("position", 3), 1e-9);
            assertEquals("none", g.regionOf(a));
            g.assertSeated("A", a, 0);
            assertArrayEquals(offset, Space.sub(g.player("F").pos(), p), 0.05, "F at the same offset");
            assertArrayEquals(REST, g.player("F").velocity(), 1e-3);
            assertEquals("none", g.regionOfPlayer("F"));
        }
    }

    @Test
    void spawnInARegionGivesTheStateOfThatPlace() {
        try (Server s = Server.start(Env.freshDir("command-spawn"))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            Out region = g.region(g.regionOf(a));
            double[] there = {at[0] + 30, at[1] + 2, at[2] - 8};
            String b = g.spawn(there[0], there[1], there[2]);
            g.unforceAll();
            s.ticks(10);
            assertEquals("spacemod:kepler-coast", g.craft(b).get("trajectory"));
            assertArrayEquals(Space.toSpace(region, there, REST), g.craft(b).numbers("state", 6), 0.001,
                    "at rest relative to the region");
            g.assertSameRegion(a, b);
            assertArrayEquals(there, g.entity(b).pos(), 1e-3, "it stays where it appeared");
        }
    }

    @Test
    void teleportDoesNotMoveAnOrbitingCraftAndAnUnmannedOrbitIsOnlyARecord() {
        try (Server s = Server.start(Env.freshDir("command-tp"))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            String uuid = null;
            for (com.google.gson.JsonElement e : s.request("entities").getAsJsonArray("entities")) {
                uuid = e.getAsJsonObject().get("uuid").getAsString();
            }
            double[] state = g.craft(a).numbers("state", 6);
            s.run("execute in spacemod:space run tp " + uuid + " " + Game.num(at[0] + 50) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2]));
            s.ticks(10);
            assertArrayEquals(at, g.entity(a).pos(), 1e-3);
            assertArrayEquals(state, g.craft(a).numbers("state", 6), 0.0);
            String b = g.unmanned(Space.offset(Space.base(), apart(100_000), 0, 0));
            s.ticks(50);
            assertTrue(g.entitiesOf(b).isEmpty(), "record only");
            assertEquals("none", g.regionOf(b));
            assertEquals("none", g.craft(b).get("position"));
        }
    }

    @Test
    void theReportCommands() {
        try (Server s = Server.start(Env.freshDir("command-report"))) {
            Game g = new Game(s);
            g.freeze();
            assertEquals(List.of(), g.regions());
            assertEquals(List.of(), g.structures());
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.block((int) Math.floor(at[0]) + 20, (int) Math.floor(at[1]), (int) Math.floor(at[2]),
                    "minecraft:stone");
            String region = g.regions().get(0);
            String structure = g.structures().get(0);
            Out r = g.region(region);
            assertTrue(r.get("id").startsWith(region));
            r.numbers("anchor", 3);
            r.numbers("origin", 6);
            assertEquals(g.clock(), r.time());
            assertEquals("spacemod:earth", r.get("body"));
            Out t = g.structure(structure);
            assertTrue(t.get("id").startsWith(structure));
            assertEquals(r.get("id"), t.get("region"));
            t.numbers("box", 6);
            t.numbers("anchor_state", 6);
            t.numbers("state", 6);
            assertEquals("false", t.get("accuracy_lost"));
            assertEquals("true", t.get("state_guaranteed"));
            Out p = g.playerRecord("A");
            assertEquals(r.get("id"), p.get("region"));
            // A player who is nowhere in particular.
            g.arrive("P", 0.5, 64, 0.5);
            Out q = g.playerRecord("P");
            assertEquals("none", q.get("region"));
            assertFalse(q.has("state"));
            assertArrayEquals(new double[] {0.5, 64, 0.5}, q.numbers("position", 3), 1e-6);
            for (String command : List.of("spacemod region list", "spacemod region record " + region,
                    "spacemod region player P", "spacemod structure list", "spacemod structure record " + structure)) {
                assertFalse(s.runAs("P", command).success(), "needs permission level 2: " + command);
                assertTrue(s.run(command).success(), command);
            }
            assertFalse(s.run("spacemod region record zzzzzzzz").success(), "no such region");
            assertFalse(s.run("spacemod structure record zzzzzzzz").success(), "no such structure");
            // A structure nobody is at, reported without loading anything.
            g.leave("A");
            g.leave("P");
            g.unforceAll();
            // Minecraft does not let its short-lived chunk tickets run out while the game is frozen.
            s.ok("tick unfreeze");
            s.ticks(400);
            assertEquals(0, g.loadedChunks());
            assertEquals("none", g.structure(structure).get("region"));
            assertEquals(List.of(structure), g.structures());
            assertEquals(List.of(), g.regions());
            g.craft(a);
            s.ticks(2);
            assertEquals(0, g.loadedChunks(), "the report commands load no chunk");
        }
    }
    @Test
    void aRunningSpinIsKeptThroughAnOrbitCommand() {
        try (Server s = Server.start(Env.freshDir("command-spin"))) {
            Game g = new Game(s);
            String a = g.launch("A", Space.base());
            s.ok("spacemod craft spin " + a + " yaw 20");
            s.ticks(10);
            g.orbit(a, Space.offset(Space.base(), 0, 0, 300_000));
            s.ticks(100);
            double[] first = g.entity(a).rotation();
            s.ticks(20);
            double[] second = g.entity(a).rotation();
            assertTrue(Space.distance(first, second) > 0.05, "still spinning");
            g.assertSeated("A", a, 0);
        }
    }
}
