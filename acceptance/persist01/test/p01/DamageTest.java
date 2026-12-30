package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import p01.Nbt.Compound;
import p01.Nbt.ListTag;

/** Acceptance item 6: damaged data (R8, R9). */
class DamageTest {

    private static final long PREVIOUS_CLOCK = 123_456_789_000_000L;
    private static final long MAIN_CLOCK = 222_333_444_000_000L;
    private static final UUID FIRST = UUID.fromString("11111111-2222-4333-8444-555555555555");
    private static final UUID SECOND = UUID.fromString("66666666-7777-4888-9999-aaaaaaaaaaaa");
    private static final UUID ONLY_MAIN = UUID.fromString("bbbbbbbb-cccc-4ddd-8eee-ffffffffffff");
    private static final UUID GONE = UUID.fromString("0f0f0f0f-1e1e-4d2d-9c3c-4b4b4b4b4b4b");

    /** A world the candidate has run in, without its universe files. */
    private static Path base;
    private static int dataVersion;

    @BeforeAll
    static void makeBase() {
        base = Env.freshDir("damage-base");
        try (Server s = Server.start(base)) {
            Game g = new Game(s);
            g.spawn(8, 100, 8, 0);
            s.ticks(30);
            s.stop();
        }
        dataVersion = (Integer) Universe.read(base).get("DataVersion");
        try (Stream<Path> files = Files.walk(base.resolve("world"))) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                String name = p.getFileName().toString();
                // No saved craft entity and no universe or clock file: each case writes its own.
                if (name.startsWith("spacemod_") || p.toString().contains("/spacemod/space/")) {
                    Files.delete(p);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A valid universe: two craft, one with an absent player and a trajectory, and a retired ID. */
    static Compound universe(long clock, boolean main) {
        Compound first = Universe.record(FIRST, 8, 100, 8)
                .with("InfiniteFuel", (byte) 1)
                .with("Aboard", Nbt.compounds(Universe.aboard(Universe.offline("Alice"), 2)))
                .with("Trajectory", Universe.trajectory("spacemod:earth", 1_000_000,
                        Coast.circular(Coast.mu("spacemod:earth"), 6_771_000)));
        Compound second = Universe.record(SECOND, 40, 90, 8).with("Fuel", 17.5);
        List<Compound> craft = new ArrayList<>(List.of(first, second));
        if (main) {
            craft.add(Universe.record(ONLY_MAIN, 72, 80, 8).with("InfiniteFuel", (byte) 0));
        }
        ListTag retired = new ListTag(11);
        retired.add(Nbt.uuid(GONE));
        return new Compound()
                .with("DataVersion", dataVersion)
                .with("data", new Compound()
                        .with("Format", 1)
                        .with("Clock", clock)
                        .with("Craft", Nbt.compounds(craft.toArray(Compound[]::new)))
                        .with("Retired", retired));
    }

    private static Path world(String name, byte[] main, byte[] previous) {
        Path dir = Env.freshDir("damage-" + name);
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

    // ---- ways a file can be invalid ----

    private static byte[] mutate(Consumer<Compound> change) {
        Compound root = universe(MAIN_CLOCK, true);
        change.accept(root);
        return Nbt.bytes(root);
    }

    private static Compound data(Compound root) {
        return root.compound("data");
    }

    private static Compound craft(Compound root, int i) {
        return (Compound) data(root).list("Craft").get(i);
    }

    private static Compound trajectory(Compound root) {
        return craft(root, 0).compound("Trajectory");
    }

    private static Compound aboard(Compound root) {
        return (Compound) craft(root, 0).list("Aboard").get(0);
    }

    static Map<String, byte[]> invalid() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        byte[] good = Nbt.bytes(universe(MAIN_CLOCK, true));
        m.put("empty", new byte[0]);
        m.put("notGzip", "not a universe file".getBytes(StandardCharsets.UTF_8));
        m.put("truncated", java.util.Arrays.copyOf(good, good.length / 2));
        m.put("noData", mutate(r -> r.remove("data")));
        for (String key : List.of("Format", "Clock", "Craft", "Retired")) {
            m.put("no" + key, mutate(r -> data(r).remove(key)));
        }
        for (String key : List.of("Id", "Representation", "Dimension", "Position", "Rotation", "Fuel", "Aboard")) {
            m.put("noCraft" + key, mutate(r -> craft(r, 1).remove(key)));
        }
        for (String key : List.of("Version", "Model", "Body", "Time", "X", "Y", "Z", "VX", "VY", "VZ",
                "AccuracyLost")) {
            m.put("noTrajectory" + key, mutate(r -> trajectory(r).remove(key)));
        }
        m.put("noAboardPlayer", mutate(r -> aboard(r).remove("Player")));
        m.put("noAboardSeat", mutate(r -> aboard(r).remove("Seat")));
        m.put("formatZero", mutate(r -> data(r).put("Format", 0)));
        m.put("formatLong", mutate(r -> data(r).put("Format", 2L)));
        m.put("clockInt", mutate(r -> data(r).put("Clock", 5)));
        m.put("clockNegative", mutate(r -> data(r).put("Clock", -1L)));
        m.put("craftNotCompounds", mutate(r -> {
            ListTag list = new ListTag(8);
            list.add("craft");
            data(r).put("Craft", list);
        }));
        m.put("idString", mutate(r -> craft(r, 1).put("Id", SECOND.toString())));
        m.put("representationUnknown", mutate(r -> craft(r, 1).put("Representation", "spacemod:other")));
        m.put("dimensionUnknown", mutate(r -> craft(r, 1).put("Dimension", "minecraft:overworld")));
        m.put("positionTwo", mutate(r -> craft(r, 1).put("Position", Nbt.doubles(1, 2))));
        m.put("positionNaN", mutate(r -> craft(r, 1).put("Position", Nbt.doubles(1, Double.NaN, 3))));
        m.put("rotationZero", mutate(r -> craft(r, 1).put("Rotation", Nbt.doubles(0, 0, 0, 0))));
        m.put("rotationNotUnit", mutate(r -> craft(r, 1).put("Rotation", Nbt.doubles(0, 0, 0, 1.001))));
        m.put("rotationThree", mutate(r -> craft(r, 1).put("Rotation", Nbt.doubles(0, 0, 1))));
        m.put("fuelNegative", mutate(r -> craft(r, 1).put("Fuel", -0.5)));
        m.put("fuelOverfull", mutate(r -> craft(r, 1).put("Fuel", 200.5)));
        m.put("fuelNaN", mutate(r -> craft(r, 1).put("Fuel", Double.NaN)));
        m.put("fuelFloat", mutate(r -> craft(r, 1).put("Fuel", 5.0f)));
        m.put("seatFour", mutate(r -> aboard(r).put("Seat", 4)));
        m.put("seatNegative", mutate(r -> aboard(r).put("Seat", -1)));
        m.put("trajectoryVersion2", mutate(r -> trajectory(r).put("Version", 2)));
        m.put("modelUnknown", mutate(r -> trajectory(r).put("Model", "spacemod:powered")));
        m.put("bodyUnknown", mutate(r -> trajectory(r).put("Body", "spacemod:mars")));
        m.put("velocityInfinite", mutate(r -> trajectory(r).put("VY", Double.POSITIVE_INFINITY)));
        m.put("timeInt", mutate(r -> trajectory(r).put("Time", 5)));
        m.put("accuracyTwo", mutate(r -> trajectory(r).put("AccuracyLost", (byte) 2)));
        m.put("clockAboveLimit", mutate(r -> data(r).put("Clock", Universe.MAX_CLOCK + 1)));
        m.put("clockHighest", mutate(r -> data(r).put("Clock", Long.MAX_VALUE)));
        m.put("clockLowest", mutate(r -> data(r).put("Clock", Long.MIN_VALUE)));
        m.put("timeNegative", mutate(r -> trajectory(r).put("Time", -1L)));
        m.put("timeLowest", mutate(r -> trajectory(r).put("Time", Long.MIN_VALUE)));
        m.put("timeAheadOfClock", mutate(r -> trajectory(r).put("Time", MAIN_CLOCK + Universe.TIME_AHEAD + 1)));
        m.put("timeHighest", mutate(r -> trajectory(r).put("Time", Long.MAX_VALUE)));
        m.put("infiniteFuelTwo", mutate(r -> craft(r, 0).put("InfiniteFuel", (byte) 2)));
        m.put("infiniteFuelNegative", mutate(r -> craft(r, 1).put("InfiniteFuel", (byte) -1)));
        m.put("infiniteFuelInt", mutate(r -> craft(r, 0).put("InfiniteFuel", 1)));
        m.put("infiniteFuelString", mutate(r -> craft(r, 0).put("InfiniteFuel", "on")));
        m.put("duplicateCraft", mutate(r -> craft(r, 1).put("Id", Nbt.uuid(FIRST))));
        m.put("craftAlsoRetired", mutate(r -> data(r).list("Retired").add(Nbt.uuid(SECOND))));
        m.put("playerTwiceInOneCraft", mutate(r -> craft(r, 0).list("Aboard")
                .add(Universe.aboard(Universe.offline("Alice"), 3))));
        m.put("playerInTwoCraft", mutate(r -> craft(r, 1).put("Aboard",
                Nbt.compounds(Universe.aboard(Universe.offline("Alice"), 0)))));
        return m;
    }

    // ---- what the server does ----

    /** The log as entries: a line that starts with a time stamp, with the lines that follow it. */
    private static List<String> entries(Server s) {
        Pattern start = Pattern.compile("^\\[[0-9:]{8}\\] \\[.*");
        List<String> out = new ArrayList<>();
        for (String line : s.log()) {
            if (start.matcher(line).matches() || out.isEmpty()) {
                out.add(line);
            } else {
                out.set(out.size() - 1, out.get(out.size() - 1) + "\n" + line);
            }
        }
        return out;
    }

    private static boolean logged(Server s, String level, String... texts) {
        return entries(s).stream().anyMatch(e -> {
            String head = e.split("\n", 2)[0];
            return head.contains("/" + level + "]") && Stream.of(texts).allMatch(e::contains);
        });
    }

    private static void assertLoads(Path dir, long clock, List<UUID> craft, boolean fallback, byte[] corrupted) {
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            assertEquals(clock, g.record(FIRST.toString()).time(), "clock");
            g.assertListed(craft.stream().map(UUID::toString).toList());
            Rec r = g.record(FIRST.toString());
            assertEquals(Map.of(Universe.offline("Alice").toString(), 2), r.absent());
            assertEquals("spacemod:earth", r.body());
            assertEquals(17.5, g.record(SECOND.toString()).fuel(), 0.0);
            assertTrue(r.infiniteFuel(), "InfiniteFuel 1");
            assertFalse(g.record(SECOND.toString()).infiniteFuel(), "an absent InfiniteFuel means off");
            if (fallback) {
                assertTrue(logged(s, "WARN", Universe.NAME, Universe.OLD, "123456789"),
                        "a warning naming both files and the clock restored\n" + s.tail(40));
            }
            if (corrupted != null) {
                assertKept(dir, corrupted);
            }
            s.stop();
        }
    }

    private static void assertKept(Path dir, byte[] corrupted) {
        try (Stream<Path> files = Files.list(Universe.data(dir))) {
            List<Path> kept = files.filter(p -> p.getFileName().toString().startsWith(Universe.CORRUPTED)).toList();
            assertEquals(1, kept.size(), "the invalid file's bytes kept: " + kept);
            assertArrayEquals(corrupted, Universe.bytes(kept.get(0)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** R8: the server does not run, says which files, and changes neither. */
    private static void assertRefuses(Path dir, boolean namesMain, boolean namesOld) {
        byte[] main = Files.exists(Universe.file(dir)) ? Universe.bytes(Universe.file(dir)) : null;
        byte[] old = Files.exists(Universe.old(dir)) ? Universe.bytes(Universe.old(dir)) : null;
        Path clock = Universe.data(dir).resolve(Universe.CLOCK);
        byte[] oldClock = Files.exists(clock) ? Universe.bytes(clock) : null;
        try (Server s = Server.launch(dir, Server.options())) {
            boolean exited = s.awaitExit(60);
            assertFalse(s.hasTicked(), "a game tick ran\n" + s.tail(60));
            if (!exited) {
                assertFalse(s.isReady(), "the server is running\n" + s.tail(60));
            }
            if (namesMain) {
                assertTrue(logged(s, "ERROR", Universe.NAME) || logged(s, "FATAL", Universe.NAME),
                        "an error naming the file\n" + s.tail(80));
            }
            if (namesOld) {
                assertTrue(logged(s, "ERROR", Universe.OLD) || logged(s, "FATAL", Universe.OLD),
                        "an error naming the previous copy\n" + s.tail(80));
            }
            if (oldClock != null && main == null && old == null) {
                assertTrue(logged(s, "ERROR", Universe.CLOCK) || logged(s, "FATAL", Universe.CLOCK),
                        "an error naming the clock file\n" + s.tail(80));
            }
        }
        assertUnchanged(Universe.file(dir), main);
        assertUnchanged(Universe.old(dir), old);
        assertUnchanged(clock, oldClock);
    }

    private static void assertUnchanged(Path file, byte[] before) {
        if (before == null) {
            assertFalse(Files.exists(file), "created: " + file);
        } else {
            assertTrue(Files.exists(file), "removed: " + file);
            assertArrayEquals(before, Universe.bytes(file), "changed: " + file);
        }
    }

    private static byte[] previous() {
        return Nbt.bytes(universe(PREVIOUS_CLOCK, false));
    }

    @Test
    void validFileLoadsAsWritten() {
        Path dir = world("valid", Nbt.bytes(universe(MAIN_CLOCK, true)), previous());
        assertLoads(dir, MAIN_CLOCK, List.of(FIRST, SECOND, ONLY_MAIN), false, null);
    }

    @Test
    void invalidPreviousCopyDoesNotMatterWhileTheFileIsValid() {
        Path dir = world("bad-old-only", Nbt.bytes(universe(MAIN_CLOCK, true)), new byte[] {1, 2, 3});
        assertLoads(dir, MAIN_CLOCK, List.of(FIRST, SECOND, ONLY_MAIN), false, null);
    }

    @Test
    void unlistedKeysAreIgnored() {
        byte[] extra = mutate(r -> {
            r.put("Extra", "x");
            data(r).put("Extra", 7L);
            craft(r, 0).put("Extra", new Compound().with("a", 1));
            trajectory(r).put("Extra", 1.0);
            aboard(r).put("Extra", "y");
        });
        assertLoads(world("extra-keys", extra, previous()), MAIN_CLOCK, List.of(FIRST, SECOND, ONLY_MAIN), false,
                null);
    }

    @Test
    void missingFileFallsBackToThePreviousCopy() {
        assertLoads(world("missing-main", null, previous()), PREVIOUS_CLOCK, List.of(FIRST, SECOND), true, null);
    }

    @TestFactory
    Stream<DynamicTest> invalidFileFallsBackToThePreviousCopy() {
        return invalid().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () ->
                assertLoads(world("fallback-" + e.getKey(), e.getValue(), previous()), PREVIOUS_CLOCK,
                        List.of(FIRST, SECOND), true, e.getValue())));
    }

    @TestFactory
    Stream<DynamicTest> bothInvalidTheServerDoesNotRun() {
        Map<String, byte[]> all = invalid();
        return Stream.of("empty", "notGzip", "truncated", "noCraftFuel", "noTrajectoryAccuracyLost",
                        "positionNaN", "modelUnknown", "duplicateCraft", "craftAlsoRetired", "playerInTwoCraft",
                        "clockAboveLimit", "timeNegative", "timeAheadOfClock", "infiniteFuelTwo")
                .map(name -> DynamicTest.dynamicTest(name, () ->
                        assertRefuses(world("refuse-both-" + name, all.get(name), all.get("truncated")), true,
                                true)));
    }

    @TestFactory
    Stream<DynamicTest> invalidWithNoOtherCopyTheServerDoesNotRun() {
        Map<String, byte[]> all = invalid();
        Stream<DynamicTest> noPrevious = Stream.of("empty", "truncated", "clockNegative", "seatFour",
                        "clockHighest", "timeHighest", "infiniteFuelInt")
                .map(name -> DynamicTest.dynamicTest("noPrevious-" + name, () ->
                        assertRefuses(world("refuse-main-" + name, all.get(name), null), true, false)));
        Stream<DynamicTest> noMain = Stream.of("truncated", "noClock")
                .map(name -> DynamicTest.dynamicTest("noFile-" + name, () ->
                        assertRefuses(world("refuse-old-" + name, null, all.get(name)), false, true)));
        return Stream.concat(noPrevious, noMain);
    }

    @TestFactory
    Stream<DynamicTest> laterFormatTheServerDoesNotRun() {
        // REGION-04 R10: 2 is this build's format; a later one is greater.
        byte[] two = mutate(r -> data(r).put("Format", 3));
        byte[] bare = Nbt.bytes(new Compound().with("DataVersion", 4000)
                .with("data", new Compound().with("Format", 1000).with("Something", "new")));
        Map<String, byte[][]> cases = new LinkedHashMap<>();
        cases.put("validPrevious", new byte[][] {two, previous()});
        cases.put("unknownLayoutValidPrevious", new byte[][] {bare, previous()});
        cases.put("noPrevious", new byte[][] {two, null});
        cases.put("invalidPrevious", new byte[][] {two, new byte[0]});
        return cases.entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () ->
                assertRefuses(world("later-" + e.getKey(), e.getValue()[0], e.getValue()[1]), false, false)));
    }

    @TestFactory
    Stream<DynamicTest> unreadableOldClockTheServerDoesNotRun() {
        Map<String, byte[]> clocks = new LinkedHashMap<>();
        clocks.put("notGzip", "clock".getBytes(StandardCharsets.UTF_8));
        clocks.put("empty", new byte[0]);
        clocks.put("noValue", Nbt.bytes(new Compound().with("data", new Compound())
                .with("DataVersion", dataVersion)));
        clocks.put("negative", Nbt.bytes(new Compound().with("data", new Compound().with("micros", -5L))
                .with("DataVersion", dataVersion)));
        clocks.put("string", Nbt.bytes(new Compound().with("data", new Compound().with("micros", "soon"))
                .with("DataVersion", dataVersion)));
        Map<String, Long> outOfRange = Map.of("aboveLimit", Universe.MAX_CLOCK + 1, "highest", Long.MAX_VALUE,
                "lowest", Long.MIN_VALUE);
        outOfRange.forEach((name, micros) -> clocks.put(name, Nbt.bytes(new Compound()
                .with("data", new Compound().with("micros", micros.longValue())).with("DataVersion", dataVersion))));
        return clocks.entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            Path dir = world("clock-" + e.getKey(), null, null);
            Files.write(Universe.data(dir).resolve(Universe.CLOCK), e.getValue());
            assertRefuses(dir, false, false);
        }));
    }

    /** A clock and a trajectory time at the edges of R9's ranges. */
    record Limit(String name, long clock, long time) {}

    static List<Limit> limits() {
        long max = Universe.MAX_CLOCK;
        return List.of(new Limit("clockZeroTimeZero", 0, 0), new Limit("clockZeroTimeAhead", 0, Universe.TIME_AHEAD),
                new Limit("timeAheadOfClock", MAIN_CLOCK, MAIN_CLOCK + Universe.TIME_AHEAD),
                new Limit("clockHighestTimeZero", max, 0),
                new Limit("clockHighestTimeAhead", max, max + Universe.TIME_AHEAD));
    }

    static Compound atLimit(Limit limit) {
        Compound root = universe(MAIN_CLOCK, true);
        data(root).put("Clock", limit.clock());
        trajectory(root).put("Time", limit.time());
        return root;
    }

    /** R9: values just inside the ranges make a valid file, which loads as written. */
    @TestFactory
    Stream<DynamicTest> valuesJustInsideTheRangesLoad() {
        return limits().stream().map(limit -> DynamicTest.dynamicTest(limit.name(), () -> {
            Path dir = world("limit-" + limit.name(), Nbt.bytes(atLimit(limit)), previous());
            double[] written = Coast.circular(Coast.mu("spacemod:earth"), 6_771_000);
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                g.assertListed(Stream.of(FIRST, SECOND, ONLY_MAIN).map(UUID::toString).toList());
                Rec r = g.record(FIRST.toString());
                assertEquals(limit.clock(), r.time(), "clock");
                if (limit.time() >= limit.clock()) {
                    assertFalse(r.accuracyLost());
                    assertEquals(limit.time(), r.anchorTime());
                    assertArrayEquals(written, r.anchorState(), 0.0);
                } else {
                    Coast.assertCoasting(Coast.state("spacemod:earth", limit.time(), written), r);
                }
                s.stop();
            }
            try (Stream<Path> files = Files.list(Universe.data(dir))) {
                assertTrue(files.noneMatch(p -> p.getFileName().toString().startsWith(Universe.CORRUPTED)),
                        "the file was taken to be invalid");
            }
        }));
    }

    @Test
    void noneOfTheThreeFilesStartsAtZeroWithNothing() {
        Path dir = world("nothing", null, null);
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            assertTrue(s.ok("spacemod clock").text().startsWith("Universe time: 0 "));
            g.assertListed(List.of());
            s.stop();
        }
    }

    /** R8: each write keeps the file it replaces; R9: what is written is valid. */
    @Test
    void eachWriteKeepsThePreviousFile() {
        Path dir = Env.freshDir("previous-copy");
        try (Server s = Server.start(dir, Server.options().freeze())) {
            Game g = new Game(s);
            String c = g.spawn(8, 100, 8, 10);
            s.ok("save-off");
            s.ok("save-all flush");
            s.ticks(3);
            for (int i = 0; i < 3; i++) {
                byte[] before = Universe.bytes(Universe.file(dir));
                s.ok("tick step 2");
                s.ticks(5);
                g.orbit(c, "earth circular " + (400 + i));
                s.ok("save-all flush");
                s.ticks(3);
                Compound root = Universe.read(dir);
                // The file replaced. A save that writes more than once replaces its own first write.
                Compound kept = Nbt.read(Universe.old(dir));
                assertTrue(java.util.Arrays.equals(before, Universe.bytes(Universe.old(dir)))
                        || java.util.Arrays.equals(Nbt.bytes(kept), Nbt.bytes(root)),
                        "write " + i + " did not keep the file it replaced");
                assertEquals(g.record(c).time(), Universe.clock(root));
                RestartTest.assertFileMatches(root, g.record(c));
            }
            s.stop();
        }
    }
}
