package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import r04.Nbt.Compound;
import r04.Nbt.ListTag;

/** The universe file in {@code Format} 2 (R10, with PERSIST-01 R9). */
public final class Universe {
    private Universe() {}

    public static final String NAME = "spacemod_universe.dat";
    public static final String OLD = "spacemod_universe.dat_old";
    public static final String CORRUPTED = "spacemod_universe.dat_corrupted_";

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

    /** Reads the current universe file and checks that it is a valid Format 2 file. */
    public static Compound read(Path serverDir) {
        Compound root = Nbt.read(file(serverDir));
        check(root);
        return root;
    }

    public static Compound dataOf(Compound root) {
        return root.compound("data");
    }

    public static List<Compound> list(Compound root, String key) {
        List<Compound> out = new ArrayList<>();
        ListTag list = dataOf(root).list(key);
        if (list != null) {
            list.forEach(o -> out.add((Compound) o));
        }
        return out;
    }

    public static Compound craft(Compound root, UUID id) {
        return list(root, "Craft").stream().filter(c -> Nbt.uuid(c.get("Id")).equals(id)).findFirst().orElse(null);
    }

    public static UUID offline(String player) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + player).getBytes(StandardCharsets.UTF_8));
    }

    // ---- things ----

    private static int tagged(Compound entity, String tag) {
        int n = 0;
        Object tags = entity.get("Tags");
        if (tags instanceof ListTag list && list.contains(tag)) {
            n++;
        }
        if (entity.get("Passengers") instanceof ListTag passengers) {
            for (Object p : passengers) {
                n += tagged((Compound) p, tag);
            }
        }
        return n;
    }

    /** How many saved things carry the tag, riders included. */
    public static int countTag(Compound root, String tag) {
        int n = 0;
        for (Compound left : list(root, "Left")) {
            for (Object thing : left.list("Things")) {
                n += tagged(((Compound) thing).compound("Entity"), tag);
            }
        }
        return n;
    }

    // ---- validity ----

    private static <T> T typed(Compound c, String key, Class<T> type, String where) {
        Object v = c.get(key);
        assertTrue(type.isInstance(v), "R10: " + where + "." + key + " should be " + type.getSimpleName()
                + " but is " + (v == null ? "missing" : v.getClass().getSimpleName()));
        return type.cast(v);
    }

    private static List<Object> elements(Compound c, String key, Class<?> element, String where) {
        ListTag list = typed(c, key, ListTag.class, where);
        for (Object o : list) {
            assertTrue(element.isInstance(o), "R10: element type of " + where + "." + key);
        }
        return new ArrayList<>(list);
    }

    private static void uuidTag(Object value, String where) {
        assertTrue(value instanceof int[] a && a.length == 4, "R10: " + where + " is not a UUID int array");
    }

    private static void finite(Compound c, String key, int n, String where) {
        List<Object> list = elements(c, key, Double.class, where);
        assertEquals(n, list.size(), "R10: length of " + where + "." + key);
        list.forEach(v -> assertTrue(Double.isFinite((Double) v), "R10: finite " + where + "." + key));
    }

    /** CORE-14 R7: universe time ends here, in microseconds. */
    public static final long CLOCK_LIMIT = 1L << 62;

    private static void trajectory(Compound t, long clock, String where) {
        assertEquals(1, typed(t, "Version", Integer.class, where).intValue());
        assertEquals("spacemod:kepler-coast", typed(t, "Model", String.class, where));
        assertTrue(List.of("spacemod:sun", "spacemod:earth", "spacemod:moon")
                .contains(typed(t, "Body", String.class, where)), where + " body");
        long time = typed(t, "Time", Long.class, where);
        assertTrue(time >= 0 && time - 50_000 <= clock, "R10: " + where + ".Time " + time + " at clock " + clock);
        for (String key : List.of("X", "Y", "Z", "VX", "VY", "VZ")) {
            assertTrue(Double.isFinite(typed(t, key, Double.class, where)), where + "." + key);
        }
        typed(t, "AccuracyLost", Byte.class, where);
    }

    /** Exactly one of Trajectory, With (and Offset unless in Left), or in Left only Position. */
    private static void place(Compound c, boolean left, Set<UUID> anchors, long clock, String where) {
        int kinds = 0;
        if (c.containsKey("Trajectory")) {
            kinds++;
            trajectory(typed(c, "Trajectory", Compound.class, where), clock, where);
        }
        if (c.containsKey("With")) {
            kinds++;
            uuidTag(c.get("With"), where + ".With");
            assertTrue(anchors.contains(Nbt.uuid(c.get("With"))), "R10: " + where + " is with nothing in the file");
            if (!left) {
                finite(c, "Offset", 3, where);
            }
        }
        if (c.containsKey("Position")) {
            kinds++;
            assertTrue(left, "R10: a Position place outside Left");
            finite(c, "Position", 3, where);
        }
        assertEquals(1, kinds, "R10: " + where + " must have exactly one kind of place: " + c.keySet());
    }

    /** R10: a file the mod wrote is a valid Format 2 file. */
    public static void check(Compound root) {
        typed(root, "DataVersion", Integer.class, "root");
        Compound data = typed(root, "data", Compound.class, "root");
        assertEquals(2, typed(data, "Format", Integer.class, "data").intValue(), "Format");
        long clock = typed(data, "Clock", Long.class, "data");
        assertTrue(clock >= 0 && clock <= CLOCK_LIMIT, "R10: Clock " + clock);
        Set<UUID> ids = new HashSet<>();
        Set<UUID> players = new HashSet<>();
        for (Object r : elements(data, "Retired", int[].class, "data")) {
            uuidTag(r, "Retired");
            ids.add(Nbt.uuid(r));
        }
        Set<UUID> anchors = new HashSet<>();
        for (Object o : elements(data, "Craft", Compound.class, "data")) {
            Compound c = (Compound) o;
            uuidTag(c.get("Id"), "Id");
            assertTrue(ids.add(Nbt.uuid(c.get("Id"))), "duplicate craft ID");
            anchors.add(Nbt.uuid(c.get("Id")));
            typed(c, "Representation", String.class, "craft");
            if (c.containsKey("Trajectory")) {
                assertTrue(!c.containsKey("Dimension") && !c.containsKey("Position"),
                        "R10: a craft in orbit has neither Dimension nor Position: " + c.keySet());
                trajectory(c.compound("Trajectory"), clock, "craft");
            } else {
                assertEquals("spacemod:space", typed(c, "Dimension", String.class, "craft"));
                finite(c, "Position", 3, "craft");
            }
            finite(c, "Rotation", 4, "craft");
            typed(c, "Fuel", Double.class, "craft");
            for (Object a : elements(c, "Aboard", Compound.class, "craft")) {
                assertTrue(players.add(Nbt.uuid(((Compound) a).get("Player"))), "player aboard twice");
            }
        }
        Set<String> cells = new HashSet<>();
        for (Object o : elements(data, "Structures", Compound.class, "data")) {
            Compound s = (Compound) o;
            uuidTag(s.get("Id"), "structure Id");
            assertTrue(ids.add(Nbt.uuid(s.get("Id"))), "R10: structure with another's ID");
            anchors.add(Nbt.uuid(s.get("Id")));
            trajectory(typed(s, "Trajectory", Compound.class, "structure"), clock, "structure");
            finite(s, "Anchor", 3, "structure");
            ListTag anchor = s.list("Anchor");
            String cell = Game.cell((Double) anchor.get(0)) + "," + Game.cell((Double) anchor.get(2));
            assertTrue(!cell.equals("0,0"), "R10: a structure in the parking cell");
            assertTrue(cells.add(cell), "R10: two structures in one cell");
            List<Object> blocks = elements(s, "Blocks", Compound.class, "structure");
            assertTrue(!blocks.isEmpty(), "R10: a structure without blocks");
            Set<String> chunks = new HashSet<>();
            for (Object b : blocks) {
                int[] min = typed((Compound) b, "Min", int[].class, "block box");
                int[] max = typed((Compound) b, "Max", int[].class, "block box");
                assertTrue(min.length == 3 && max.length == 3, "R10: box corners");
                for (int i = 0; i < 3; i++) {
                    assertTrue(min[i] <= max[i], "R10: Min exceeds Max");
                }
                assertTrue(min[0] >> 4 == max[0] >> 4 && min[2] >> 4 == max[2] >> 4, "R10: box spans chunks");
                assertTrue(chunks.add((min[0] >> 4) + "," + (min[2] >> 4)), "R10: a chunk twice");
            }
        }
        Set<UUID> placed = new HashSet<>();
        for (Object o : elements(data, "Players", Compound.class, "data")) {
            Compound p = (Compound) o;
            uuidTag(p.get("Player"), "Players.Player");
            UUID id = Nbt.uuid(p.get("Player"));
            assertTrue(placed.add(id), "R10: a player twice in Players");
            assertTrue(!players.contains(id), "R10: a player in Players and aboard");
            place(p, false, anchors, clock, "player");
        }
        for (Object o : elements(data, "Left", Compound.class, "data")) {
            Compound left = (Compound) o;
            place(left, true, anchors, clock, "left");
            List<Object> things = elements(left, "Things", Compound.class, "left");
            assertTrue(!things.isEmpty(), "R10: an empty left group");
            for (Object t : things) {
                finite((Compound) t, "Offset", 3, "thing");
                Compound entity = typed((Compound) t, "Entity", Compound.class, "thing");
                typed(entity, "id", String.class, "entity");
            }
        }
        for (Object t : elements(data, "Taken", int[].class, "data")) {
            uuidTag(t, "Taken");
        }
    }

    // ---- files the suite writes ----

    public static ListTag empty(int type) {
        return new ListTag(type);
    }

    public static Compound trajectory(String body, long time, double[] s) {
        return new Compound()
                .with("Version", 1).with("Model", "spacemod:kepler-coast").with("Body", body).with("Time", time)
                .with("X", s[0]).with("Y", s[1]).with("Z", s[2])
                .with("VX", s[3]).with("VY", s[4]).with("VZ", s[5])
                .with("AccuracyLost", (byte) 0);
    }

    private static Compound craftBase(UUID id) {
        return new Compound()
                .with("Id", Nbt.uuid(id))
                .with("Representation", "spacemod:placeholder")
                .with("Rotation", Nbt.doubles(0, 0, 0, 1))
                .with("Fuel", 200.0)
                .with("Aboard", new ListTag(10));
    }

    public static Compound parked(UUID id, double x, double y, double z) {
        return craftBase(id).with("Dimension", "spacemod:space").with("Position", Nbt.doubles(x, y, z));
    }

    public static Compound orbiting(UUID id, String body, long time, double[] state) {
        return craftBase(id).with("Trajectory", trajectory(body, time, state));
    }

    public static Compound aboard(String player, int seat) {
        return new Compound().with("Player", Nbt.uuid(offline(player))).with("Seat", seat);
    }

    public static Compound box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new Compound().with("Min", new int[] {x0, y0, z0}).with("Max", new int[] {x1, y1, z1});
    }

    public static Compound structure(UUID id, Compound trajectory, double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        return new Compound()
                .with("Id", Nbt.uuid(id))
                .with("Trajectory", trajectory)
                .with("Anchor", Nbt.doubles(x, y, z))
                .with("Blocks", Nbt.compounds(box(bx, by, bz, bx, by, bz)));
    }

    public static Compound playerWith(String name, UUID with, double x, double y, double z) {
        return new Compound().with("Player", Nbt.uuid(offline(name))).with("With", Nbt.uuid(with))
                .with("Offset", Nbt.doubles(x, y, z));
    }

    public static Compound playerOrbit(String name, Compound trajectory) {
        return new Compound().with("Player", Nbt.uuid(offline(name))).with("Trajectory", trajectory);
    }

    public static Compound thing(String type, String tag) {
        ListTag tags = new ListTag(8);
        tags.add(tag);
        return new Compound().with("Offset", Nbt.doubles(0, 0, 0))
                .with("Entity", new Compound().with("id", type).with("Tags", tags));
    }

    public static Compound leftAt(double x, double y, double z, Compound... things) {
        return new Compound().with("Position", Nbt.doubles(x, y, z)).with("Things", Nbt.compounds(things));
    }

    public static Compound root(int dataVersion, long clock, List<Compound> craft) {
        return new Compound()
                .with("DataVersion", dataVersion)
                .with("data", new Compound()
                        .with("Format", 2)
                        .with("Clock", clock)
                        .with("Craft", Nbt.compounds(craft.toArray(Compound[]::new)))
                        .with("Retired", new ListTag(11))
                        .with("Structures", new ListTag(10))
                        .with("Players", new ListTag(10))
                        .with("Left", new ListTag(10))
                        .with("Taken", new ListTag(11)));
    }
}
