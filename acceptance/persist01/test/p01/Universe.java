package p01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import p01.Nbt.Compound;
import p01.Nbt.ListTag;

/** The universe file (R9) and its neighbours in {@code <world>/data}. */
public final class Universe {
    private Universe() {}

    public static final String NAME = "spacemod_universe.dat";
    public static final String OLD = "spacemod_universe.dat_old";
    public static final String CORRUPTED = "spacemod_universe.dat_corrupted_";
    public static final String CLOCK = "spacemod_clock.dat";
    public static final String MIGRATED = "spacemod_clock.dat.migrated";

    /** R9 as replaced by CORE-14 R7: the highest clock value, at which the clock stops. */
    public static final long MAX_CLOCK = 1L << 62;

    /** R9: a trajectory's time may be this much later than the clock. */
    public static final long TIME_AHEAD = 50_000L;

    public static Path data(Path serverDir) {
        return serverDir.resolve("world/data");
    }

    public static Path file(Path serverDir) {
        return data(serverDir).resolve(NAME);
    }

    public static Path old(Path serverDir) {
        return data(serverDir).resolve(OLD);
    }

    public static byte[] bytes(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A universe file that the candidate wrote: valid, and {@code Format} 2 (REGION-04 R10). */
    public static Compound read(Path serverDir) {
        Compound root = readAny(serverDir);
        assertEquals(2, format(root), "Format");
        return root;
    }

    /** A valid universe file of either format: one of an earlier build, or one the suite wrote. */
    public static Compound readAny(Path serverDir) {
        Compound root = Nbt.read(file(serverDir));
        check(root);
        return root;
    }

    public static int format(Compound root) {
        return (Integer) dataOf(root).get("Format");
    }

    public static Compound dataOf(Compound root) {
        return root.compound("data");
    }

    public static Map<UUID, Compound> craft(Compound root) {
        Map<UUID, Compound> out = new LinkedHashMap<>();
        for (Object o : dataOf(root).list("Craft")) {
            Compound c = (Compound) o;
            assertTrue(out.put(Nbt.uuid(c.get("Id")), c) == null, "a craft ID twice in Craft");
        }
        return out;
    }

    public static Set<UUID> retired(Compound root) {
        Set<UUID> out = new HashSet<>();
        for (Object o : dataOf(root).list("Retired")) {
            out.add(Nbt.uuid(o));
        }
        return out;
    }

    public static long clock(Compound root) {
        return dataOf(root).longValue("Clock");
    }

    private static <T> T typed(Compound c, String key, Class<T> type, String where) {
        Object v = c.get(key);
        assertTrue(type.isInstance(v), "R9: " + where + "." + key + " should be " + type.getSimpleName()
                + " but is " + (v == null ? "missing" : v.getClass().getSimpleName()));
        return type.cast(v);
    }

    private static List<Object> list(Compound c, String key, Class<?> element, String where) {
        ListTag list = typed(c, key, ListTag.class, where);
        for (Object o : list) {
            assertTrue(element.isInstance(o), "R9: element type of " + where + "." + key);
        }
        return new ArrayList<>(list);
    }

    private static void uuidTag(Object value, String where) {
        assertTrue(value instanceof int[] a && a.length == 4, "R9: " + where + " is not a UUID int array");
    }

    /** R9, with REGION-04 R10: a file of {@code Format} 1 or 2 is valid. */
    public static void check(Compound root) {
        typed(root, "DataVersion", Integer.class, "root");
        Compound data = typed(root, "data", Compound.class, "root");
        int format = typed(data, "Format", Integer.class, "data");
        assertTrue(format == 1 || format == 2, "Format " + format);
        if (format == 2) {
            list(data, "Structures", Compound.class, "data");
            list(data, "Players", Compound.class, "data");
            list(data, "Left", Compound.class, "data");
            list(data, "Taken", int[].class, "data");
        }
        long clock = typed(data, "Clock", Long.class, "data");
        assertTrue(clock >= 0 && clock <= MAX_CLOCK, "Clock " + clock);
        for (Object r : list(data, "Retired", int[].class, "data")) {
            uuidTag(r, "Retired");
        }
        Set<UUID> ids = new HashSet<>();
        Set<UUID> players = new HashSet<>();
        for (Object o : list(data, "Craft", Compound.class, "data")) {
            Compound c = (Compound) o;
            uuidTag(c.get("Id"), "Id");
            assertTrue(ids.add(Nbt.uuid(c.get("Id"))), "duplicate craft ID");
            assertEquals("spacemod:placeholder", typed(c, "Representation", String.class, "craft"));
            if (format == 2 && c.containsKey("Trajectory")) {
                // REGION-04 R10: an orbit, and neither of the two.
                assertTrue(!c.containsKey("Dimension") && !c.containsKey("Position"),
                        "R10: a craft on an orbit with a Dimension or Position: " + c.keySet());
            } else {
                assertEquals("spacemod:space", typed(c, "Dimension", String.class, "craft"));
                List<Object> position = list(c, "Position", Double.class, "craft");
                assertEquals(3, position.size());
                position.forEach(v -> assertTrue(Double.isFinite((Double) v), "Position"));
            }
            List<Object> q = list(c, "Rotation", Double.class, "craft");
            assertEquals(4, q.size());
            double norm = 0;
            for (Object v : q) {
                norm += (Double) v * (Double) v;
            }
            assertEquals(1, Math.sqrt(norm), 1e-6, "Rotation length");
            double fuel = typed(c, "Fuel", Double.class, "craft");
            assertTrue(fuel >= 0 && fuel <= 200, "Fuel " + fuel);
            if (c.containsKey("InfiniteFuel")) {
                byte infinite = typed(c, "InfiniteFuel", Byte.class, "craft");
                assertTrue(infinite == 0 || infinite == 1, "InfiniteFuel " + infinite);
            }
            for (Object a : list(c, "Aboard", Compound.class, "craft")) {
                Compound p = (Compound) a;
                uuidTag(p.get("Player"), "Player");
                assertTrue(players.add(Nbt.uuid(p.get("Player"))), "player aboard twice");
                int seat = typed(p, "Seat", Integer.class, "aboard");
                assertTrue(seat >= 0 && seat <= 3, "Seat " + seat);
            }
            if (c.containsKey("Trajectory")) {
                Compound t = typed(c, "Trajectory", Compound.class, "craft");
                assertEquals(1, typed(t, "Version", Integer.class, "trajectory").intValue());
                assertEquals("spacemod:kepler-coast", typed(t, "Model", String.class, "trajectory"));
                assertTrue(List.of("spacemod:sun", "spacemod:earth", "spacemod:moon")
                        .contains(typed(t, "Body", String.class, "trajectory")));
                long time = typed(t, "Time", Long.class, "trajectory");
                assertTrue(time >= 0 && time <= clock + TIME_AHEAD, "Time " + time + " with Clock " + clock);
                for (String key : List.of("X", "Y", "Z", "VX", "VY", "VZ")) {
                    assertTrue(Double.isFinite(typed(t, key, Double.class, "trajectory")), key);
                }
                byte lost = typed(t, "AccuracyLost", Byte.class, "trajectory");
                assertTrue(lost == 0 || lost == 1, "AccuracyLost " + lost);
            }
        }
        for (Object r : data.list("Retired")) {
            assertTrue(!ids.contains(Nbt.uuid(r)), "an ID both in Craft and in Retired");
        }
    }

    /** R9: the optional key, absent meaning off. */
    public static boolean infiniteFuel(Compound craft) {
        Object v = craft.get("InfiniteFuel");
        return v != null && (Byte) v == 1;
    }

    public static UUID offline(String player) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + player).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static Compound aboard(UUID player, int seat) {
        return new Compound().with("Player", Nbt.uuid(player)).with("Seat", seat);
    }

    /** A valid record written by the suite, for worlds it constructs. */
    public static Compound record(UUID id, double x, double y, double z) {
        return new Compound()
                .with("Id", Nbt.uuid(id))
                .with("Representation", "spacemod:placeholder")
                .with("Dimension", "spacemod:space")
                .with("Position", Nbt.doubles(x, y, z))
                .with("Rotation", Nbt.doubles(0, 0, 0, 1))
                .with("Fuel", 200.0)
                .with("Aboard", new ListTag(10));
    }

    public static Compound trajectory(String body, long time, double[] s) {
        return new Compound()
                .with("Version", 1)
                .with("Model", "spacemod:kepler-coast")
                .with("Body", body)
                .with("Time", time)
                .with("X", s[0]).with("Y", s[1]).with("Z", s[2])
                .with("VX", s[3]).with("VY", s[4]).with("VZ", s[5])
                .with("AccuracyLost", (byte) 0);
    }
}
