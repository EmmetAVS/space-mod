package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the cases do in a running server. */
public final class Game {
    public final Server s;
    private int parkingSlot;
    /** How long a launch may take to move into its region; longer only where chunks are held back. */
    public int settleTicks = 100;

    public Game(Server s) {
        this.s = s;
    }

    /** A craft's bounding radius is taken to lie between these; no case depends on where. */
    public static final double RADIUS = 7.8;

    public static final String SPACE = "spacemod:space";

    public static double merge(int view) {
        return Math.max(16 * view + 32, 96);
    }

    public static double split(int view) {
        return merge(view) + 128;
    }

    /** The centre distance of two craft whose gap is {@code gap}. */
    public static double apart(double gap) {
        return gap + 2 * RADIUS;
    }

    public static int cell(double coordinate) {
        return (int) Math.floor((coordinate + 50_000) / 100_000);
    }

    /** R1: a region without a structure is anchored within 1 block of the centre of its cell at y 128. */
    static void assertAnchoredAtTheCentre(Out region) {
        double[] anchor = region.numbers("anchor", 3);
        double[] centre = {100_000.0 * cell(anchor[0]), 128, 100_000.0 * cell(anchor[2])};
        double distance = Space.distance(centre, anchor);
        System.out.printf("MEASURED anchor %.4f blocks from the centre%n", distance);
        assertTrue(distance <= 1 + 1e-6, "anchored " + distance + " blocks from the centre of its cell: "
                + java.util.Arrays.toString(anchor));
    }

    // ---- entities ----

    public record Craft(String craft, int entityId, double[] pos, double[] rotation, List<String> riders,
            List<String> occupants) {}

    public record Player(boolean connected, String dimension, double[] pos, double[] velocity, double health,
            boolean alive, boolean passenger, String craft, int seat, int entityId) {}

    public record Thing(int entityId, String uuid, String type, double[] pos, double[] velocity, List<String> tags,
            String vehicle) {}

    static double[] doubles(JsonElement array) {
        JsonArray a = array.getAsJsonArray();
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    public List<Craft> crafts() {
        List<Craft> out = new ArrayList<>();
        for (JsonElement element : s.request("entities").getAsJsonArray("entities")) {
            JsonObject o = element.getAsJsonObject();
            List<String> riders = new ArrayList<>(o.getAsJsonObject("riders").keySet());
            List<String> occupants = new ArrayList<>();
            o.getAsJsonArray("occupants").forEach(e -> occupants.add(e.getAsString()));
            out.add(new Craft(o.get("craft").getAsString(), o.get("entityId").getAsInt(), doubles(o.get("pos")),
                    doubles(o.get("rotation")), riders, occupants));
        }
        return out;
    }

    public List<Craft> entitiesOf(String craft) {
        return crafts().stream().filter(c -> c.craft().equals(craft)).toList();
    }

    public Craft entity(String craft) {
        List<Craft> found = entitiesOf(craft);
        assertEquals(1, found.size(), "craft entities of " + craft + ": " + found);
        return found.get(0);
    }

    public List<Thing> things() {
        List<Thing> out = new ArrayList<>();
        for (JsonElement element : s.request("things").getAsJsonArray("things")) {
            JsonObject o = element.getAsJsonObject();
            List<String> tags = new ArrayList<>();
            o.getAsJsonArray("tags").forEach(t -> tags.add(t.getAsString()));
            out.add(new Thing(o.get("entityId").getAsInt(), o.get("uuid").getAsString(), o.get("type").getAsString(),
                    doubles(o.get("pos")), doubles(o.get("velocity")), tags, o.get("vehicle").getAsString()));
        }
        return out;
    }

    public List<Thing> tagged(String tag) {
        return things().stream().filter(t -> t.tags().contains(tag)).toList();
    }

    public Thing thing(String tag) {
        List<Thing> found = tagged(tag);
        assertEquals(1, found.size(), "things tagged " + tag + " in the world: " + found);
        return found.get(0);
    }

    // ---- players ----

    private static Player player(JsonObject o) {
        if (!o.get("connected").getAsBoolean()) {
            return new Player(false, null, null, null, 0, false, false, null, -1, -1);
        }
        return new Player(true, o.get("dimension").getAsString(), doubles(o.get("pos")), doubles(o.get("velocity")),
                o.get("health").getAsDouble(), o.get("alive").getAsBoolean(), o.get("passenger").getAsBoolean(),
                o.has("craft") ? o.get("craft").getAsString() : null,
                o.has("seat") ? o.get("seat").getAsInt() : -1, o.get("entityId").getAsInt());
    }

    public Player player(String name) {
        return player(s.request("player", name).getAsJsonObject());
    }

    public Player join(String name) {
        Player p = player(s.request("join", name).getAsJsonObject());
        assertTrue(p.connected(), name + " could not join");
        return p;
    }

    public void leave(String name) {
        s.request("leave", name);
        s.ticks(3);
    }

    public void tp(String name, double x, double y, double z) {
        s.ok("execute in spacemod:space run tp " + name + " " + num(x) + " " + num(y) + " " + num(z));
    }

    public void tp(String name, double[] p) {
        tp(name, p[0], p[1], p[2]);
    }

    /** Joins a player and brings them into the space dimension at a place. */
    public void arrive(String name, double x, double y, double z) {
        join(name);
        tp(name, x, y, z);
        s.ticks(5);
    }

    public void assertSeated(String name, String craft, int seat) {
        Player p = player(name);
        assertTrue(p.passenger(), name + " is not seated");
        assertEquals(craft, p.craft(), name + "'s craft");
        assertEquals(seat, p.seat(), name + "'s seat");
    }

    public void getUp(String name) {
        s.request("sneak", name, true);
        s.ticks(3);
        s.request("sneak", name, false);
        s.ticks(2);
        assertTrue(!player(name).passenger(), name + " could not get up");
    }

    /** A number as the command parser reads it: never in exponent form. */
    public static String num(double v) {
        return java.math.BigDecimal.valueOf(v).toPlainString();
    }

    // ---- waiting ----

    /** Waits, in ticks, until the condition holds. */
    public void await(String what, int ticks, BooleanSupplier condition) {
        for (int waited = 0; !condition.getAsBoolean(); waited += 2) {
            assertTrue(waited <= ticks, "not within " + ticks + " ticks: " + what);
            s.ticks(2);
        }
    }

    public void forceload(double x, double z) {
        s.run("execute in spacemod:space run forceload add " + (int) Math.floor(x) + " " + (int) Math.floor(z));
    }

    public void unforceAll() {
        s.run("execute in spacemod:space run forceload remove all");
    }

    public void freeze() {
        s.ok("tick freeze");
    }

    /** Advances universe time by that many ticks, leaving the clock stopped. */
    public void advance(int ticks) {
        long end = clock() + ticks * 50_000L;
        s.ok("tick sprint " + ticks);
        await("the sprint of " + ticks + " ticks", ticks + 2400, () -> clock() >= end);
        s.ticks(3);
    }

    public long clock() {
        Matcher m = Pattern.compile("Universe time: (\\d+) ").matcher(s.ok("spacemod clock").text());
        assertTrue(m.find());
        return Long.parseLong(m.group(1));
    }

    public boolean chunkLoaded(int x, int y, int z) {
        return s.run("execute in spacemod:space if loaded " + x + " " + y + " " + z).success();
    }

    // ---- craft ----

    /** Spawns a craft and returns its full ID. */
    public String spawn(double x, double y, double z) {
        forceload(x, z);
        Server.Result r = s.ok("execute in spacemod:space run spacemod craft spawn " + num(x) + " " + num(y) + " "
                + num(z) + " 0");
        Matcher shortId = Pattern.compile("\\b[0-9a-f]{8}\\b").matcher(r.text());
        assertTrue(shortId.find(), "spawn reports the short ID: " + r.text());
        String prefix = shortId.group();
        List<String> found = new ArrayList<>();
        await("the spawned craft's entity", 100, () -> {
            found.clear();
            crafts().stream().map(Craft::craft).filter(c -> c.startsWith(prefix)).forEach(found::add);
            return !found.isEmpty();
        });
        return found.get(0);
    }

    /** A craft parked in the parking area, away from the entry point and from earlier ones. */
    public String park() {
        int i = parkingSlot++;
        return spawn(40 + 40 * (i % 8), 64, 40 + 40 * (i / 8));
    }

    public void orbit(String craft, String body, double[] state) {
        StringBuilder b = new StringBuilder("spacemod craft orbit " + craft + " " + body.substring(9) + " state");
        for (double v : state) {
            b.append(' ').append(num(v));
        }
        s.ok(b.toString());
    }

    public void orbit(String craft, double[] state) {
        orbit(craft, Space.EARTH, state);
    }

    public void seat(String name, String craft, int seat) {
        s.ok("spacemod craft seat " + name + " " + craft + " " + seat);
    }

    /**
     * A player joins, boards a new parked craft and that craft is put on an orbit, with nobody else
     * taken along. Returns the craft, which is then in a region with the player in seat 0.
     */
    public String launch(String name, double[] state) {
        String craft = park();
        double[] p = entity(craft).pos();
        arrive(name, p[0], p[1] + 1, p[2]);
        seat(name, craft, 0);
        s.ticks(3);
        assertSeated(name, craft, 0);
        orbit(craft, state);
        settle(craft);
        assertSeated(name, craft, 0);
        unforceAll();
        return craft;
    }

    /** Waits until a craft with someone aboard is in a region with its entity (R8: 100 ticks). */
    public void settle(String craft) {
        await("craft " + craft + " in a region with its entity", settleTicks,
                () -> !regionOf(craft).equals("none") && entitiesOf(craft).size() == 1);
        s.ticks(5);
    }

    /** A craft with nobody aboard, on an orbit: in the record only until a region takes it. */
    public String unmanned(double[] state) {
        return unmanned(Space.EARTH, state);
    }

    public String unmanned(String body, double[] state) {
        String craft = park();
        orbit(craft, body, state);
        unforceAll();
        return craft;
    }

    public void remove(String craft) {
        s.ok("spacemod craft remove " + craft);
    }

    // ---- records ----

    public Out craft(String id) {
        Server.Result r = s.run("spacemod craft record " + id);
        assertTrue(r.success(), "craft record " + id + ": " + r.text());
        return Out.craft(r.lines());
    }

    public String regionOf(String craft) {
        return craft(craft).get("region");
    }

    /** Whether both are in one region. Two that are in none share none. */
    public static boolean shared(String region, String other) {
        return !region.equals("none") && region.equals(other);
    }

    private List<String> idLines(String command) {
        return s.ok(command).lines().stream().filter(l -> l.matches("^[0-9a-f]{8}.*"))
                .map(l -> l.substring(0, 8)).toList();
    }

    public List<String> regions() {
        return idLines("spacemod region list");
    }

    public List<String> structures() {
        return idLines("spacemod structure list");
    }

    public Out region(String id) {
        return Out.region(s.ok("spacemod region record " + id).lines());
    }

    public Out structure(String id) {
        return Out.structure(s.ok("spacemod structure record " + id).lines());
    }

    public Out playerRecord(String name) {
        Out out = Out.player(s.ok("spacemod region player " + name).lines());
        assertEquals(Universe.offline(name).toString(), out.get("player"), "region player: player");
        return out;
    }

    public String regionOfPlayer(String name) {
        return playerRecord(name).get("region");
    }

    public void awaitSameRegion(String a, String b, int ticks) {
        await("craft " + a + " and " + b + " in one region", ticks, () -> {
            String r = regionOf(a);
            return !r.equals("none") && r.equals(regionOf(b));
        });
    }

    public void assertSameRegion(String a, String b) {
        String r = regionOf(a);
        assertNotEquals("none", r, "craft " + a + " has no region");
        assertEquals(r, regionOf(b), "not in one region");
    }

    public void assertDifferentRegions(String a, String b) {
        assertNotEquals(regionOf(a), regionOf(b), "in one region");
    }

    /** What was read from a region that did not change meanwhile. */
    private record Still<T>(Out region, T read) {}

    /**
     * Each command runs in a tick of its own, and a region may be recentred between two of them, also while the
     * game is frozen. What is compared with a region is therefore read again if its anchor or origin has changed.
     */
    private <T> Still<T> whileStill(String region, java.util.function.Supplier<T> reading) {
        for (int i = 0; i < 5; i++) {
            Out before = region(region);
            T read = reading.get();
            Out after = region(region);
            if (before.get("anchor").equals(after.get("anchor")) && (!before.get("time").equals(after.get("time"))
                    || before.get("origin").equals(after.get("origin")))) {
                return new Still<>(after, read);
            }
        }
        throw new AssertionError("region " + region + " changed its anchor or origin during each of 5 readings");
    }

    private record Seen(Out record, List<Craft> entities) {}

    /** R3: a loaded craft in a region is where its state corresponds to, within 1 mm. */
    public void assertPlaced(String craft) {
        String region = regionOf(craft);
        assertNotEquals("none", region, "no region: " + craft(craft).values());
        Still<Seen> still = whileStill(region, () -> new Seen(craft(craft), entitiesOf(craft)));
        Out record = still.read().record();
        assertEquals(region, record.get("region"), "the region of " + craft);
        Out r = still.region();
        assertEquals(record.time(), r.time(), "records of one moment");
        double[] mapped = Space.toNative(r, record.numbers("state", 6), record.get("body"));
        double[] expected = Space.pos(mapped);
        assertArrayEquals(expected, record.numbers("position", 3), 1e-3, "position of " + craft + " in its region");
        // The entity may show a clock value one tick old.
        double[] before = Space.sub(expected, Space.scale(Space.vel(mapped), 0.05));
        for (Craft c : still.read().entities()) {
            assertTrue(Space.distance(expected, c.pos()) <= 1e-3 || Space.distance(before, c.pos()) <= 1e-3,
                    "entity of " + craft + " is at " + java.util.Arrays.toString(c.pos()) + ", not "
                            + java.util.Arrays.toString(expected));
        }
    }

    /** The state of a floating player as the report gives it, about {@code body}. */
    public double[] stateOfPlayer(String name, String body) {
        Out p = playerRecord(name);
        return Space.convert(p.numbers("state", 6), p.get("body"), body, p.time());
    }

    /** The state of a thing in a region, from its position and movement. */
    public double[] stateOfThing(String tag, String region) {
        Still<Thing> still = whileStill(region, () -> thing(tag));
        Thing t = still.read();
        return Space.toSpace(still.region(), t.pos(), Space.scale(t.velocity(), 20));
    }

    // ---- things and blocks ----

    public void summonItem(String tag, double[] p, double[] motion) {
        s.ok("execute in spacemod:space run summon minecraft:item " + num(p[0]) + " " + num(p[1]) + " " + num(p[2])
                + " {Item:{id:\"minecraft:diamond\",count:1},Tags:[\"" + tag + "\"],PickupDelay:32767,Age:-32768,"
                + "Motion:[" + motion[0] + "d," + motion[1] + "d," + motion[2] + "d]}");
    }

    public void summonItem(String tag, double[] p) {
        summonItem(tag, p, new double[3]);
    }

    /** A pig with a chicken riding it, tagged {@code tag} and {@code tag}c. */
    public void summonRidden(String tag, double[] p) {
        s.ok("execute in spacemod:space run summon minecraft:pig " + num(p[0]) + " " + num(p[1]) + " " + num(p[2])
                + " {Tags:[\"" + tag + "\"],NoAI:1b,PersistenceRequired:1b,Passengers:[{id:\"minecraft:chicken\","
                + "Tags:[\"" + tag + "c\"],PersistenceRequired:1b}]}");
    }

    /** An item as it was made, and whether the entities of its chunk were loaded then. */
    public record Made(double[] pos, double[] velocity, boolean loaded) {}

    private static Made made(JsonObject o) {
        return new Made(doubles(o.get("pos")), doubles(o.get("velocity")), o.get("loaded").getAsBoolean());
    }

    /** A player teleports and throws an item in the same tick. */
    public Made throwAt(String name, String tag, double[] p) {
        return made(s.request("throwAt", name, num(p[0]), num(p[1]), num(p[2]), tag));
    }

    /** An item is created at a place that need not be loaded, which /summon refuses. */
    public Made create(String tag, double[] p) {
        return made(s.request("create", num(p[0]), num(p[1]), num(p[2]), tag));
    }

    public void block(int x, int y, int z, String block) {
        s.ok("execute in spacemod:space run setblock " + x + " " + y + " " + z + " " + block);
    }

    public boolean isBlock(int x, int y, int z, String block) {
        return s.run("execute in spacemod:space if block " + x + " " + y + " " + z + " " + block).success();
    }

    // ---- what a client sees ----

    private static Set<Integer> ints(JsonObject o, String key) {
        Set<Integer> out = new LinkedHashSet<>();
        o.getAsJsonArray(key).forEach(e -> out.add(e.getAsInt()));
        return out;
    }

    public Set<Integer> known(String name) {
        return ints(s.request("seen", name), "known");
    }

    public Set<Integer> removedFrom(String name) {
        return ints(s.request("seen", name), "removed");
    }

    public void mark() {
        s.request("mark");
    }

    public void viewDistance(int chunks) {
        s.request("viewDistance", chunks);
        s.ticks(5);
    }

    public int loadedChunks() {
        return s.request("loaded").get("chunks").getAsInt();
    }

    /** Writes the universe file from the present moment and returns it. */
    public Nbt.Compound save() {
        s.ok("save-all flush");
        return Universe.read(s.dir);
    }

    public static UUID uuid(String id) {
        return UUID.fromString(id);
    }
}
