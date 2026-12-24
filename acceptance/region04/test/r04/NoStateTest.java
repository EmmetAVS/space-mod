package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import r04.Nbt.Compound;

/** Acceptance item 8, no state: what {@code core} cannot compute (R12). */
class NoStateTest {

    static final double[] RADIAL = {Space.R, 0, 0, 1000, 0, 0};
    /** Falls almost straight: it has a state for a while, and none once the path nears the centre. */
    static final double[] PLUNGE = {Space.R, 0, 0, -5000, 0.001, 0};
    /** Passes through the Earth without nearing its centre. */
    static final double[] THROUGH = {Space.R, 0, 0, 0, 3000, 0};

    private static final UUID LOST = UUID.fromString("11111111-2222-4333-8444-555555555555");
    private static final UUID FALLING = UUID.fromString("66666666-7777-4888-9999-aaaaaaaaaaaa");
    private static final UUID STATION = UUID.fromString("bbbbbbbb-cccc-4ddd-8eee-ffffffffffff");

    /** A world in which the players have data in the space dimension. */
    private static Path world(String name, List<String> players) {
        Path dir = Env.freshDir(name);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            for (String player : players) {
                g.arrive(player, 20.5, 64, 20.5);
                g.leave(player);
            }
            s.ticks(30);
            s.stop();
        }
        return dir;
    }

    private static void assertAtEntry(Game g, String name) {
        Game.Player p = g.player(name);
        assertEquals(Game.SPACE, p.dimension());
        assertArrayEquals(new double[] {0.5, 64, 0.5}, p.pos(), 0.5, name + " at the entry point");
        assertArrayEquals(new double[3], p.velocity(), 1e-3, "at rest");
        assertTrue(p.alive() && p.health() == 20.0 && !p.passenger(), "alive and unharmed: " + p);
        assertEquals("none", g.regionOfPlayer(name));
    }

    @Test
    void returningAndUnloadedWithoutAState() {
        Path dir = world("nostate-return", List.of("ABOARD", "ADRIFT"));
        Compound root = Universe.read(dir);
        Compound data = Universe.dataOf(root);
        // A radial path has a state only at its anchor time itself.
        long clock = data.longValue("Clock") - 1_000_000;
        Compound lost = Universe.orbiting(LOST, Space.EARTH, clock, RADIAL);
        lost.put("Aboard", Nbt.compounds(Universe.aboard("ABOARD", 0)));
        data.put("Craft", Nbt.compounds(lost));
        data.put("Players", Nbt.compounds(Universe.playerOrbit("ADRIFT",
                Universe.trajectory(Space.EARTH, clock, RADIAL))));
        data.put("Structures", Nbt.compounds(Universe.structure(STATION,
                Universe.trajectory(Space.EARTH, clock, RADIAL), 100_000.5, 128.5, 0.5)));
        data.put("Left", Nbt.compounds(new Compound()
                .with("Trajectory", Universe.trajectory(Space.EARTH, clock, RADIAL))
                .with("Things", Nbt.compounds(Universe.thing("minecraft:armor_stand", "lostthing")))));
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.join("ABOARD");
            g.join("ADRIFT");
            s.ticks(100);
            assertAtEntry(g, "ABOARD");
            assertAtEntry(g, "ADRIFT");
            Out record = g.craft(LOST.toString());
            assertEquals("none", record.get("position"));
            assertEquals("none", record.get("region"));
            assertEquals("none", record.get("absent"), "no longer aboard");
            assertEquals("free", record.get("seat0"));
            assertTrue(g.entitiesOf(LOST.toString()).isEmpty());
            assertEquals(1, g.structures().size(), "the structure stays");
            Compound written = g.save();
            assertTrue(Universe.craft(written, LOST) != null, "the record stays");
            assertEquals(1, Universe.list(written, "Structures").size());
            assertEquals(1, Universe.countTag(written, "lostthing"), "the left group stays");
            // And orbit places the craft again.
            g.orbit(LOST.toString(), Space.base());
            s.ticks(10);
            assertEquals("spacemod:kepler-coast", g.craft(LOST.toString()).get("trajectory"));
            assertTrue(!g.craft(LOST.toString()).get("state").startsWith("unavailable"));
        }
    }

    private static Path aboard(String name, double[] path) {
        Path dir = world(name, List.of("A"));
        Compound root = Universe.read(dir);
        Compound data = Universe.dataOf(root);
        Compound craft = Universe.orbiting(FALLING, Space.EARTH, data.longValue("Clock"), path);
        craft.put("Aboard", Nbt.compounds(Universe.aboard("A", 0)));
        data.put("Craft", Nbt.compounds(craft));
        Nbt.write(Universe.file(dir), root);
        return dir;
    }

    @Test
    void aConnectedPlayersCraftLosesItsState() {
        Path dir = aboard("nostate-connected", PLUNGE);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            g.join("A");
            g.await("A is aboard", 100, () -> g.player("A").passenger());
            g.settle(FALLING.toString());
            g.advance(20_000);
            g.await("no state: the craft leaves the world", 100,
                    () -> g.entitiesOf(FALLING.toString()).isEmpty() && !g.player("A").passenger());
            s.ticks(100);
            assertAtEntry(g, "A");
            Out record = g.craft(FALLING.toString());
            assertEquals("none", record.get("position"));
            assertEquals("none", record.get("region"));
            assertEquals("free", record.get("seat0"));
            assertEquals("none", record.get("absent"));
            assertTrue(record.get("state").startsWith("unavailable"));
        }
    }

    @Test
    void aPathThroughABodyHasAStateAndNothingHappens() {
        Path dir = aboard("nostate-through", THROUGH);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            g.join("A");
            g.await("A is aboard", 100, () -> g.player("A").passenger());
            g.settle(FALLING.toString());
            for (int i = 0; i < 4; i++) {
                g.advance(8000);
                s.ticks(20);
                g.assertSeated("A", FALLING.toString(), 0);
                g.assertPlaced(FALLING.toString());
            }
        }
    }
}
