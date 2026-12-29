package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import r04.Nbt.Compound;

/**
 * Long coasts, as CORE-14 (in force) changes PERSIST-01 R3 and R9: craft, structures, absent players and
 * left groups follow the orbit they were saved with, however long ago, and time alone never replaces it.
 */
class CoastTest {

    static final long DAY = 86_400_000_000L;
    static final long SAVED = 1_000_000;
    static final double[] CRAFT = Space.base();
    static final double[] DECK = Space.offset(Space.base(), 0, 0, 400_000);
    static final double[] ADRIFT = Space.offset(Space.base(), 0, 0, 900_000);

    private static Compound of(Compound root, String list, int i) {
        return Universe.list(root, list).get(i).compound("Trajectory");
    }

    private static Compound saved(double[] state) {
        return Universe.trajectory(Space.EARTH, SAVED, state);
    }

    /** Every key that PERSIST-01 R9 lists, with its type and bits. */
    private static void assertSaved(double[] state, Compound written, String whose) {
        saved(state).forEach((key, value) -> assertEquals(value, written.get(key), whose + " orbit in the file: " + key));
    }

    private static void assertCoasts(Out record, double[] from) {
        assertEquals(SAVED, Long.parseLong(record.get("anchor_time")), "the saved state is not replaced");
        assertArrayEquals(from, record.numbers("anchor_state", 6), 0.0);
        assertArrayEquals(Space.at(Space.EARTH, SAVED, from, record.time()), record.numbers("state", 6), 0.0,
                "bit for bit what Coast gives");
        assertEquals("false", record.get("accuracy_lost"));
        assertEquals("true", record.get("state_guaranteed"));
    }

    /** 400 days, about 1,000 years, which no build before CORE-14 accepted, and the clock limit. */
    @ParameterizedTest
    @ValueSource(longs = {400 * DAY, 365_250 * DAY, 1L << 62})
    void theSavedOrbitIsNeverReplaced(long clock) {
        Path dir = NoStateTest.world("coast-" + clock, List.of("ABOARD", "ADRIFT"));
        Compound root = Universe.read(dir);
        Compound data = Universe.dataOf(root);
        UUID craft = FileTest.ORBITING;
        UUID station = FileTest.STATION;
        data.put("Clock", clock);
        Compound orbiting = Universe.orbiting(craft, Space.EARTH, SAVED, CRAFT);
        orbiting.put("Aboard", Nbt.compounds(Universe.aboard("ABOARD", 0)));
        data.put("Craft", Nbt.compounds(orbiting));
        data.put("Structures", Nbt.compounds(Universe.structure(station, saved(DECK), 100_000.5, 128.5, 0.5)));
        data.put("Players", Nbt.compounds(Universe.playerOrbit("ADRIFT", saved(ADRIFT))));
        // On the absent player's own orbit, 10 blocks from them.
        Compound stand = Universe.thing("minecraft:armor_stand", "stand");
        stand.put("Offset", Nbt.doubles(10, 0, 0));
        data.put("Left", Nbt.compounds(new Compound().with("Trajectory", saved(ADRIFT))
                .with("Things", Nbt.compounds(stand))));
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(60);
            assertCoasts(g.craft(craft.toString()), CRAFT);
            assertCoasts(g.structure(station.toString().substring(0, 8)), DECK);
            Compound written = g.save();
            assertSaved(CRAFT, of(written, "Craft", 0), "the craft's");
            assertSaved(DECK, of(written, "Structures", 0), "the structure's");
            assertSaved(ADRIFT, of(written, "Players", 0), "the absent player's");
            assertSaved(ADRIFT, of(written, "Left", 0), "the left group's");
            long now = g.clock();
            assertTrue(clock == Universe.CLOCK_LIMIT ? now == clock : now > clock, "clock " + now);

            g.freeze();
            now = g.clock();
            g.join("ABOARD");
            g.await("ABOARD is seated", 100, () -> g.player("ABOARD").passenger());
            g.settle(craft.toString());
            g.assertSeated("ABOARD", craft.toString(), 0);
            g.assertPlaced(craft.toString());
            assertCoasts(g.craft(craft.toString()), CRAFT);
            g.join("ADRIFT");
            g.await("ADRIFT has a region", 100, () -> !g.regionOfPlayer("ADRIFT").equals("none"));
            g.await("the stand is in the world again", 200, () -> g.tagged("stand").size() == 1);
            s.ticks(20);
            double[] expected = Space.at(Space.EARTH, SAVED, ADRIFT, now);
            double[] own = g.stateOfPlayer("ADRIFT", Space.EARTH);
            assertArrayEquals(Space.pos(expected), Space.pos(own), 0.05, "the absent player coasted");
            assertArrayEquals(Space.vel(expected), Space.vel(own), 0.01);
            double[] thing = g.stateOfThing("stand", g.regionOfPlayer("ADRIFT"));
            assertArrayEquals(Space.pos(Space.offset(expected, 10, 0, 0)), Space.pos(thing), 0.05,
                    "and the left group with them");
            assertArrayEquals(Space.vel(expected), Space.vel(thing), 0.01);
            s.stop();
        }
        // Loaded, in a region and stopped: still the orbit it was saved with.
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            s.ticks(20);
            assertCoasts(g.craft(craft.toString()), CRAFT);
            assertCoasts(g.structure(station.toString().substring(0, 8)), DECK);
        }
    }
}
