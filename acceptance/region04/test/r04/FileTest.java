package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import r04.Nbt.Compound;
import r04.Nbt.ListTag;

/** Acceptance item 7: the universe file in Format 2 (R10). */
class FileTest {

    private static final long PREVIOUS_CLOCK = 123_456_789_000_000L;
    private static final long MAIN_CLOCK = 222_333_444_000_000L;
    static final UUID ORBITING = UUID.fromString("11111111-2222-4333-8444-555555555555");
    static final UUID PARKED = UUID.fromString("66666666-7777-4888-9999-aaaaaaaaaaaa");
    static final UUID STATION = UUID.fromString("bbbbbbbb-cccc-4ddd-8eee-ffffffffffff");
    static final UUID DEPOT = UUID.fromString("0f0f0f0f-1e1e-4d2d-9c3c-4b4b4b4b4b4b");
    private static final UUID RETIRED = UUID.fromString("12121212-3434-4565-8787-909090909090");
    private static final UUID TAKEN = UUID.fromString("abababab-cdcd-4efe-8a8a-bcbcbcbcbcbc");

    private static Path base;
    private static int dataVersion;

    @BeforeAll
    static void makeBase() {
        base = Env.freshDir("file-base");
        try (Server s = Server.start(base)) {
            s.ticks(30);
            s.stop();
        }
        dataVersion = (Integer) Universe.read(base).get("DataVersion");
        try (Stream<Path> files = Files.walk(base.resolve("world"))) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                if (p.getFileName().toString().startsWith("spacemod_") || p.toString().contains("/spacemod/space/")) {
                    Files.delete(p);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A valid universe with every kind of record and place. */
    static Compound universe(int dataVersion, long clock) {
        double[] orbit = Space.base();
        Compound root = Universe.root(dataVersion, clock, List.of(
                Universe.orbiting(ORBITING, Space.EARTH, 1_000_000, orbit),
                Universe.parked(PARKED, 40, 64, 40)));
        Compound data = root.compound("data");
        ListTag retired = new ListTag(11);
        retired.add(Nbt.uuid(RETIRED));
        data.put("Retired", retired);
        data.put("Structures", Nbt.compounds(
                Universe.structure(STATION,
                        Universe.trajectory(Space.EARTH, 1_000_000, Space.offset(orbit, 0, 0, 400_000)),
                        100_000.5, 128.5, 0.5),
                Universe.structure(DEPOT,
                        Universe.trajectory(Space.EARTH, 1_000_000, Space.offset(orbit, 0, 0, 800_000)),
                        -99_999.5, 128.5, 0.5)));
        data.put("Players", Nbt.compounds(
                Universe.playerWith("InCraft", ORBITING, 0, 0, 0),
                Universe.playerWith("OnStation", STATION, 0, 1, 0),
                Universe.playerOrbit("Adrift",
                        Universe.trajectory(Space.EARTH, 1_000_000, Space.offset(orbit, 0, 0, 900_000)))));
        Compound withCraft = new Compound().with("With", Nbt.uuid(PARKED))
                .with("Things", Nbt.compounds(Universe.thing("minecraft:armor_stand", "beside")));
        Compound adrift = new Compound()
                .with("Trajectory", Universe.trajectory(Space.EARTH, 1_000_000, Space.offset(orbit, 0, 0, 500_000)))
                .with("Things", Nbt.compounds(Universe.thing("minecraft:armor_stand", "adrift")));
        data.put("Left", Nbt.compounds(Universe.leftAt(200.5, 70, 200.5,
                Universe.thing("minecraft:armor_stand", "parked")), withCraft, adrift));
        ListTag taken = new ListTag(11);
        taken.add(Nbt.uuid(TAKEN));
        data.put("Taken", taken);
        return root;
    }

    private static Path world(String name, byte[] main, byte[] previous) {
        Path dir = Env.freshDir("file-" + name);
        Env.copyTree(base.resolve("world"), dir.resolve("world"));
        try {
            Files.createDirectories(Universe.data(dir));
            if (main != null) {
                Files.write(Universe.file(dir), main);
            }
            if (previous != null) {
                Files.write(Universe.old(dir), previous);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return dir;
    }

    private static Compound data(Compound root) {
        return root.compound("data");
    }

    private static Compound entry(Compound root, String key, int i) {
        return (Compound) data(root).list(key).get(i);
    }

    private static Compound trajectory() {
        return Universe.trajectory(Space.EARTH, 1_000_000, Space.base());
    }

    private static Compound box(Compound root, int i) {
        return (Compound) entry(root, "Structures", i).list("Blocks").get(0);
    }

    private static Compound thing(Compound root, int left) {
        return (Compound) entry(root, "Left", left).list("Things").get(0);
    }

    static Map<String, Consumer<Compound>> invalid() {
        Map<String, Consumer<Compound>> m = new LinkedHashMap<>();
        // Where a craft is: exactly one of the two ways.
        m.put("craftBothDimensionAndOrbit", r -> entry(r, "Craft", 0)
                .with("Dimension", "spacemod:space").with("Position", Nbt.doubles(1, 2, 3)));
        m.put("craftOrbitAndDimension", r -> entry(r, "Craft", 0).put("Dimension", "spacemod:space"));
        m.put("craftOrbitAndPosition", r -> entry(r, "Craft", 0).put("Position", Nbt.doubles(1, 2, 3)));
        m.put("craftPositionWithoutDimension", r -> entry(r, "Craft", 1).remove("Dimension"));
        m.put("craftDimensionWithoutPosition", r -> entry(r, "Craft", 1).remove("Position"));
        m.put("craftNowhere", r -> entry(r, "Craft", 0).remove("Trajectory"));
        m.put("dimensionNotAnId", r -> entry(r, "Craft", 1).put("Dimension", "Not A Dimension!"));
        m.put("dimensionWithoutNamespace", r -> entry(r, "Craft", 1).put("Dimension", "space"));
        m.put("dimensionNotAString", r -> entry(r, "Craft", 1).put("Dimension", 3));
        for (String key : List.of("Structures", "Players", "Left", "Taken")) {
            m.put("no" + key, r -> data(r).remove(key));
        }
        for (String key : List.of("Id", "Trajectory", "Anchor", "Blocks")) {
            m.put("noStructure" + key, r -> entry(r, "Structures", 0).remove(key));
        }
        m.put("structureIdsTwice", r -> entry(r, "Structures", 1).put("Id", Nbt.uuid(STATION)));
        m.put("structureWithACraftsId", r -> entry(r, "Structures", 1).put("Id", Nbt.uuid(PARKED)));
        m.put("structureWithARetiredId", r -> entry(r, "Structures", 1).put("Id", Nbt.uuid(RETIRED)));
        m.put("twoAnchorsInOneCell", r -> entry(r, "Structures", 1)
                .put("Anchor", Nbt.doubles(100_500.5, 128.5, 30_000.5)));
        m.put("anchorInTheParkingCell", r -> entry(r, "Structures", 1).put("Anchor", Nbt.doubles(300.5, 128.5, 0.5)));
        m.put("anchorTwoNumbers", r -> entry(r, "Structures", 1).put("Anchor", Nbt.doubles(100_000.5, 128.5)));
        m.put("anchorNotFinite", r -> entry(r, "Structures", 1)
                .put("Anchor", Nbt.doubles(-99_999.5, Double.NaN, 0.5)));
        m.put("noBlocks", r -> entry(r, "Structures", 0).put("Blocks", new ListTag(10)));
        m.put("noBlocksMin", r -> box(r, 0).remove("Min"));
        m.put("minExceedsMax", r -> box(r, 0).put("Min", new int[] {100_000, 130, 0}));
        m.put("boxAcrossChunks", r -> box(r, 0).put("Max", new int[] {100_000 + 16, 128, 0}));
        m.put("minTwoNumbers", r -> box(r, 0).put("Min", new int[] {100_000, 128}));
        m.put("aChunkTwice", r -> entry(r, "Structures", 0).list("Blocks")
                .add(Universe.box(100_001, 128, 1, 100_001, 128, 1)));
        m.put("playerTwice", r -> data(r).list("Players")
                .add(Universe.playerWith("InCraft", STATION, 0, 0, 0)));
        m.put("playerAlsoAboard", r -> entry(r, "Craft", 1).put("Aboard",
                Nbt.compounds(Universe.aboard("Adrift", 0))));
        m.put("noPlayerId", r -> entry(r, "Players", 0).remove("Player"));
        m.put("playerNoPlace", r -> entry(r, "Players", 2).remove("Trajectory"));
        m.put("playerTwoPlaces", r -> entry(r, "Players", 0).put("Trajectory", trajectory()));
        m.put("playerWithoutOffset", r -> entry(r, "Players", 0).remove("Offset"));
        m.put("playerAtAPosition", r -> {
            entry(r, "Players", 2).remove("Trajectory");
            entry(r, "Players", 2).put("Position", Nbt.doubles(1, 2, 3));
        });
        m.put("playerWithNothing", r -> entry(r, "Players", 0).put("With", Nbt.uuid(TAKEN)));
        m.put("playerOffsetNotFinite", r -> entry(r, "Players", 0)
                .put("Offset", Nbt.doubles(0, Double.POSITIVE_INFINITY, 0)));
        m.put("leftNoPlace", r -> entry(r, "Left", 0).remove("Position"));
        m.put("leftTwoPlaces", r -> entry(r, "Left", 0).put("With", Nbt.uuid(PARKED)));
        m.put("leftPositionNotFinite", r -> entry(r, "Left", 0).put("Position", Nbt.doubles(1, 2, Double.NaN)));
        m.put("leftNoThings", r -> entry(r, "Left", 0).put("Things", new ListTag(10)));
        m.put("thingNoOffset", r -> thing(r, 0).remove("Offset"));
        m.put("thingOffsetTwoNumbers", r -> thing(r, 0).put("Offset", Nbt.doubles(0, 0)));
        m.put("thingNoEntity", r -> thing(r, 0).remove("Entity"));
        m.put("entityWithoutId", r -> thing(r, 0).compound("Entity").remove("id"));
        m.put("entityIdNotAString", r -> thing(r, 0).compound("Entity").put("id", 5));
        // The clock and the times of this node's own trajectories (PERSIST-01 R9, CORE-14 R7).
        m.put("clockNegative", r -> data(r).put("Clock", -1L));
        m.put("clockAboveTheLimit", r -> data(r).put("Clock", Universe.CLOCK_LIMIT + 1));
        m.put("structureTimeAfterTheClock", r -> entry(r, "Structures", 0).compound("Trajectory")
                .put("Time", MAIN_CLOCK + 50_001));
        m.put("playerTimeAfterTheClock", r -> entry(r, "Players", 2).compound("Trajectory")
                .put("Time", MAIN_CLOCK + 50_001));
        m.put("leftTimeAfterTheClock", r -> entry(r, "Left", 2).compound("Trajectory")
                .put("Time", MAIN_CLOCK + 50_001));
        m.put("takenNotUuids", r -> {
            ListTag list = new ListTag(8);
            list.add("x");
            data(r).put("Taken", list);
        });
        return m;
    }

    private static List<String> corrupted(Path dir) {
        try (Stream<Path> files = Files.list(Universe.data(dir))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.startsWith(Universe.CORRUPTED)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @TestFactory
    Stream<DynamicTest> anInvalidFileFallsBackToThePreviousCopy() {
        return invalid().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            Compound bad = universe(dataVersion, MAIN_CLOCK);
            e.getValue().accept(bad);
            byte[] bytes = Nbt.bytes(bad);
            byte[] previous = Nbt.bytes(universe(dataVersion, PREVIOUS_CLOCK));
            Path dir = world("invalid-" + e.getKey(), bytes, previous);
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                assertEquals(PREVIOUS_CLOCK, g.clock(), "loaded from the previous copy");
                List<String> corrupted = corrupted(dir);
                assertEquals(1, corrupted.size(), "the invalid bytes are kept: " + corrupted);
                assertArrayEquals(bytes, Universe.bytes(Universe.data(dir).resolve(corrupted.get(0))));
                s.stop();
            }
        }));
    }

    private static void assertRefused(Path dir) {
        byte[] main = Universe.bytes(Universe.file(dir));
        byte[] previous = Files.exists(Universe.old(dir)) ? Universe.bytes(Universe.old(dir)) : null;
        try (Server s = Server.launch(dir, Server.options())) {
            assertTrue(s.awaitExit(90), "the server should not run\n" + s.tail(30));
            assertTrue(!s.hasTicked(), "no game tick");
        }
        assertArrayEquals(main, Universe.bytes(Universe.file(dir)), "the file is left as it was");
        if (previous != null) {
            assertArrayEquals(previous, Universe.bytes(Universe.old(dir)), "the previous copy too");
        }
    }

    @TestFactory
    Stream<DynamicTest> withNoValidFileTheServerDoesNotRun() {
        List<String> some = List.of("craftBothDimensionAndOrbit", "craftNowhere", "twoAnchorsInOneCell",
                "playerTwoPlaces");
        return some.stream().map(name -> DynamicTest.dynamicTest(name, () -> {
            Compound bad = universe(dataVersion, MAIN_CLOCK);
            invalid().get(name).accept(bad);
            assertRefused(world("alone-" + name, Nbt.bytes(bad), null));
        }));
    }

    @Test
    void aDimensionOfALaterBuildStopsTheServerWhateverThePreviousCopyHolds() {
        Compound later = universe(dataVersion, MAIN_CLOCK);
        entry(later, "Craft", 1).put("Dimension", "othermod:planet");
        assertRefused(world("later-dimension", Nbt.bytes(later),
                Nbt.bytes(universe(dataVersion, PREVIOUS_CLOCK))));
        Compound overworld = universe(dataVersion, MAIN_CLOCK);
        entry(overworld, "Craft", 1).put("Dimension", "minecraft:overworld");
        assertRefused(world("later-overworld", Nbt.bytes(overworld),
                Nbt.bytes(universe(dataVersion, PREVIOUS_CLOCK))));
    }

    @Test
    void aLaterFormatStopsTheServer() {
        Compound later = universe(dataVersion, MAIN_CLOCK);
        data(later).put("Format", 3);
        assertRefused(world("later-format", Nbt.bytes(later), Nbt.bytes(universe(dataVersion, PREVIOUS_CLOCK))));
    }

    @Test
    void aValidFileLoadsAsWritten() {
        Path dir = world("valid", Nbt.bytes(universe(dataVersion, MAIN_CLOCK)), null);
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            assertEquals(MAIN_CLOCK, g.clock());
            assertEquals(2, g.structures().size());
            Out station = g.structure(STATION.toString().substring(0, 8));
            assertEquals(STATION.toString(), station.get("id"));
            assertArrayEquals(new double[] {100_000.5, 128.5, 0.5}, station.numbers("anchor", 3), 0.0);
            assertEquals("spacemod:kepler-coast", g.craft(ORBITING.toString()).get("trajectory"));
            assertEquals("none", g.craft(PARKED.toString()).get("trajectory"));
            assertArrayEquals(new double[] {40, 64, 40}, g.craft(PARKED.toString()).numbers("position", 3), 0.0);
            Compound written = g.save();
            assertEquals(3, Universe.list(written, "Players").size(), "players keep their places");
            for (String tag : List.of("parked", "beside", "adrift")) {
                assertEquals(1, Universe.countTag(written, tag), tag);
            }
            // Each craft is saved in its own way.
            Compound orbiting = Universe.craft(written, ORBITING);
            assertTrue(orbiting.containsKey("Trajectory") && !orbiting.containsKey("Dimension")
                    && !orbiting.containsKey("Position"), "" + orbiting.keySet());
            Compound parked = Universe.craft(written, PARKED);
            assertEquals("spacemod:space", parked.get("Dimension"));
            assertTrue(parked.containsKey("Position") && !parked.containsKey("Trajectory"));
        }
    }

    @Test
    void aFormat1FileIsReadAndWrittenAsFormat2() {
        Compound old = Universe.root(dataVersion, MAIN_CLOCK, List.of());
        data(old).put("Format", 1);
        for (String key : List.of("Structures", "Players", "Left", "Taken")) {
            data(old).remove(key);
        }
        Compound orbiting = Universe.orbiting(ORBITING, Space.EARTH, 1_000_000, Space.base())
                .with("Dimension", "spacemod:space").with("Position", Nbt.doubles(12, 99, -7));
        data(old).put("Craft", Nbt.compounds(orbiting, Universe.parked(PARKED, 40, 64, 40)));
        Path dir = world("format1", Nbt.bytes(old), null);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertEquals("none", g.craft(ORBITING.toString()).get("position"), "the Position is ignored");
            assertArrayEquals(new double[] {40, 64, 40}, g.craft(PARKED.toString()).numbers("position", 3), 0.0);
            assertEquals(List.of(), g.structures());
            s.ticks(30);
            s.stop();
        }
        Compound written = Universe.read(dir);
        Compound craft = Universe.craft(written, ORBITING);
        assertTrue(!craft.containsKey("Position") && !craft.containsKey("Dimension"));
        assertEquals(List.of(), new ArrayList<>(data(written).list("Structures")));
    }
}
