package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the cases do in a running server. */
public final class Game {
    public final Server s;

    public Game(Server s) {
        this.s = s;
    }

    public static final String SPACE = "spacemod:space";

    public record Entity(String craft, String uuid, String type, String dimension, double[] pos,
            double[] rotation, Double fuel, Map<String, Integer> riders, List<String> occupants, String nbt) {}

    public record Player(boolean connected, String dimension, double[] pos, double[] velocity, double health,
            boolean alive, boolean passenger, String craft, int seat, List<double[]> motion) {}

    static double[] doubles(JsonElement array) {
        JsonArray a = array.getAsJsonArray();
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    public List<Entity> entities() {
        List<Entity> out = new ArrayList<>();
        for (JsonElement element : s.request("entities").getAsJsonArray("entities")) {
            JsonObject o = element.getAsJsonObject();
            Map<String, Integer> riders = new LinkedHashMap<>();
            o.getAsJsonObject("riders").entrySet().forEach(e -> riders.put(e.getKey(), e.getValue().getAsInt()));
            List<String> occupants = new ArrayList<>();
            o.getAsJsonArray("occupants").forEach(e -> occupants.add(e.getAsString()));
            out.add(new Entity(o.get("craft").getAsString(), o.get("uuid").getAsString(), o.get("type").getAsString(),
                    o.get("dimension").getAsString(), doubles(o.get("pos")), doubles(o.get("rotation")),
                    o.has("fuel") && !o.get("fuel").isJsonNull() ? o.get("fuel").getAsDouble() : null,
                    riders, occupants, o.get("nbt").getAsString()));
        }
        return out;
    }

    public List<Entity> entitiesOf(String craft) {
        return entities().stream().filter(e -> e.craft().equals(craft)).toList();
    }

    /** The one craft entity of a craft; fails if there is none or more than one. */
    public Entity entity(String craft) {
        List<Entity> found = entitiesOf(craft);
        assertEquals(1, found.size(), "craft entities of " + craft + ": " + found);
        return found.get(0);
    }

    /** Spawns a craft and returns its full ID: the entity whose ID begins as the command reports. */
    public String spawn(double x, double y, double z, double yaw) {
        // Without this the chunk of a new craft is unloaded again within a few ticks.
        forceload(x, z);
        Server.Result r = s.ok("execute in spacemod:space run spacemod craft spawn " + x + " " + y + " " + z
                + " " + yaw);
        Matcher shortId = Pattern.compile("\\b[0-9a-f]{8}\\b").matcher(r.text());
        assertTrue(shortId.find(), "spawn reports the first 8 characters of the ID: " + r.text());
        String prefix = shortId.group();
        List<String> found = new ArrayList<>();
        await("the spawned craft's entity", 40, () -> {
            found.clear();
            entities().stream().map(Entity::craft).filter(c -> c.startsWith(prefix)).forEach(found::add);
            return !found.isEmpty();
        });
        assertEquals(1, found.size(), "one entity for the new craft");
        return found.get(0);
    }

    public static String chunkPos(double x, double z) {
        return (int) Math.floor(x) + " " + (int) Math.floor(z);
    }

    public void forceload(double x, double z) {
        Server.Result added = s.run("execute in spacemod:space run forceload add " + chunkPos(x, z));
        assertTrue(added.success() || added.text().contains("No chunks were marked"), added.text());
    }

    public void unforceAll() {
        s.run("execute in spacemod:space run forceload remove all");
    }

    public boolean chunkLoaded(double x, double y, double z) {
        return s.run("execute in spacemod:space if loaded " + (int) Math.floor(x) + " " + (int) Math.floor(y)
                + " " + (int) Math.floor(z)).success();
    }

    /** Waits, in ticks, until the condition holds. */
    public void await(String what, int ticks, BooleanSupplier condition) {
        for (int waited = 0; !condition.getAsBoolean(); waited += 2) {
            assertTrue(waited <= ticks, "not within " + ticks + " ticks: " + what);
            s.ticks(2);
        }
    }

    public void awaitUnloaded(String craft) {
        await("craft " + craft + " unloaded", 1200, () -> entitiesOf(craft).isEmpty());
    }

    public Rec record(String craft) {
        Server.Result r = s.run("spacemod craft record " + craft);
        assertTrue(r.success(), "record " + craft + " failed: " + r.text());
        return Rec.parse(r.lines());
    }

    public List<String> list() {
        return s.ok("spacemod craft list").lines();
    }

    /** The list line of a craft; fails unless exactly one line starts with its short ID. */
    public static String lineOf(List<String> list, String craft) {
        List<String> lines = list.stream().filter(l -> l.startsWith(craft.substring(0, 8))).toList();
        assertEquals(1, lines.size(), "list lines of " + craft + " in " + list);
        return lines.get(0);
    }

    public void assertListed(List<String> crafts) {
        List<String> list = list();
        for (String craft : crafts) {
            lineOf(list, craft);
        }
        if (crafts.isEmpty()) {
            // With no record there is nothing to list; a message saying so is allowed.
            assertTrue(list.stream().noneMatch(l -> l.matches("^[0-9a-f]{8}.*")), "a record is listed: " + list);
        } else {
            assertEquals(crafts.size(), list.size(), "one list line per record: " + list);
        }
    }

    public static String shortId(String craft) {
        return craft.substring(0, 8);
    }

    /** How far a craft in a region may be from where its state puts it (REGION-04 R3). */
    public static final double PLACE = 1e-3;

    /**
     * Gives an orbit command. REGION-04 R8: it takes effect in Minecraft within 100 ticks, in a region if a
     * connected player is aboard or taken along, else in the record only. An earlier build has no regions.
     */
    public void orbit(String craft, String arguments) {
        s.ok("spacemod craft orbit " + craft + " " + arguments);
        if (arguments.equals("clear") || arguments.equals("info") || region(craft) == null) {
            return;
        }
        await("the orbit of " + craft + " in Minecraft", 100, () -> {
            Rec r = record(craft);
            boolean crewed = java.util.stream.IntStream.range(0, 4).anyMatch(i -> !r.seat(i).equals("free"));
            if (crewed && r.region().equals("none")) {
                return false;
            }
            return r.region().equals("none") ? entitiesOf(craft).isEmpty() : inPlace(craft, r);
        });
    }

    /** The region line of a craft's record, or null from a build that prints none. */
    private String region(String craft) {
        // A build from before PERSIST-01 has no record command either.
        return s.run("spacemod craft record " + craft).lines().stream().filter(l -> l.startsWith("region="))
                .map(l -> l.substring(7)).findFirst().orElse(null);
    }

    private boolean inPlace(String craft, Rec r) {
        List<Entity> found = entitiesOf(craft);
        return found.size() == 1 && distance(found.get(0).pos(), r.position()) <= PLACE;
    }

    private static double distance(double[] a, double[] b) {
        return Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
    }

    /** REGION-04 R3: the one craft entity of a craft in a region is where its record says, within 1 mm. */
    public Entity assertInRegion(String craft) {
        Rec r = record(craft);
        assertTrue(!r.region().equals("none"), "no region: " + r.values());
        Entity e = entity(craft);
        assertArrayEquals(r.position(), e.pos(), PLACE, "the entity is where the state puts it");
        return e;
    }

    /** The universe time, from {@code /spacemod clock}. */
    public long clock() {
        return clockIn(s.ok("spacemod clock"));
    }

    private static long clockIn(Server.Result clock) {
        Matcher m = Pattern.compile("Universe time: (\\d+) ").matcher(clock.text());
        assertTrue(m.find(), clock.text());
        return Long.parseLong(m.group(1));
    }

    /** CTRL-02 R1, which R6 extends to craft that are not loaded. */
    public void set(String craft, String arguments) {
        s.ok("spacemod craft set " + craft + " " + arguments);
    }

    private static Player player(JsonObject o) {
        if (!o.get("connected").getAsBoolean()) {
            return new Player(false, null, null, null, 0, false, false, null, -1, List.of());
        }
        List<double[]> motion = new ArrayList<>();
        o.getAsJsonArray("motion").forEach(e -> motion.add(doubles(e)));
        return new Player(true, o.get("dimension").getAsString(), doubles(o.get("pos")), doubles(o.get("velocity")),
                o.get("health").getAsDouble(), o.get("alive").getAsBoolean(), o.get("passenger").getAsBoolean(),
                o.has("craft") ? o.get("craft").getAsString() : null,
                o.has("seat") ? o.get("seat").getAsInt() : -1, motion);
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
        s.ok("execute in spacemod:space run tp " + name + " " + x + " " + y + " " + z);
    }

    /** Joins a player and puts them in a seat of a loaded craft by command. */
    public void joinAndSeat(String name, String craft, int seat) {
        join(name);
        seat(name, craft, seat);
    }

    public void seat(String name, String craft, int seat) {
        if (entitiesOf(craft).isEmpty()) {
            seatUnloaded(name, craft, seat);
            return;
        }
        double[] p = entity(craft).pos();
        tp(name, p[0], p[1] + 1, p[2]);
        s.ticks(2);
        s.ok("spacemod craft seat " + name + " " + craft + " " + seat);
        s.ticks(2);
        assertSeated(name, craft, seat);
    }

    /**
     * REGION-04 R8: seat works for an orbiting craft that is not loaded; the player is aboard at once and
     * seated within 100 ticks. This is how such a craft is brought into the world.
     */
    public void seatUnloaded(String name, String craft, int seat) {
        seatByCommand(name, craft, seat);
        await("craft " + craft + " in its region", 20, () -> inPlace(craft, record(craft)));
    }

    /**
     * {@link #seatUnloaded}, with the place in the region judged as REGION-04 R3 states it (CORE-18 R1): at a
     * clock value no more than one tick old. {@code record} and the entity, read one tick apart, can differ by
     * millimetres far from the Sun though the mod is right at each.
     */
    public void seatUnloadedPlacedWithinOneTick(String name, String craft, int seat) {
        seatByCommand(name, craft, seat);
        awaitPlacedWithinOneTick(craft);
    }

    private void seatByCommand(String name, String craft, int seat) {
        // VEH-02 R2: seat is refused for a player outside the craft's dimension. Far from every craft.
        if (!SPACE.equals(player(name).dimension())) {
            tp(name, 3000, 300, 3000);
            s.ticks(2);
        }
        s.ok("spacemod craft seat " + name + " " + craft + " " + seat);
        assertEquals("seat" + seat, aboard(record(craft), name), "aboard at once");
        await(name + " seated in " + craft, 100, () -> craft.equals(player(name).craft()));
        assertSeated(name, craft, seat);
    }

    /** One server tick: the universe time advances by this many microseconds (PLAT-03 R4). */
    private static final long TICK_MICROS = 50_000;

    /**
     * At some server tick within 20, the one craft entity, read at clock value c, is within 1 mm of the position
     * that record gives at c, or of the one it gives at c less one tick.
     */
    private void awaitPlacedWithinOneTick(String craft) {
        List<Server.Reading> readings = s.trace(craft, 21);
        List<String> seen = new ArrayList<>();
        Rec before = null;
        for (Server.Reading reading : readings) {
            long clock = clockIn(reading.clock());
            assertTrue(reading.record().success(), "record " + craft + " failed: " + reading.record().text());
            Rec now = Rec.parse(reading.record().lines());
            double current = Double.NaN;
            double previous = Double.NaN;
            if (reading.entities().size() == 1) {
                double[] entity = reading.entities().get(0);
                current = distanceAt(entity, now, clock);
                previous = distanceAt(entity, before, clock - TICK_MICROS);
                if (current <= PLACE || previous <= PLACE) {
                    return;
                }
            }
            seen.add("clock " + clock + ": " + reading.entities().size() + " entities, " + current + " m from "
                    + "record at this clock value, " + previous + " m from record one tick before");
            before = now;
        }
        throw new AssertionError("not within 20 ticks: craft " + craft + " in its region\n" + String.join("\n", seen));
    }

    /** How far the entity is from the record's position, if it has one and is of that clock value; else NaN. */
    private static double distanceAt(double[] entity, Rec record, long clock) {
        if (record == null || record.time() != clock || record.values().get("position").equals("none")) {
            return Double.NaN;
        }
        return distance(entity, record.position());
    }

    public void assertSeated(String name, String craft, int seat) {
        Player p = player(name);
        assertTrue(p.passenger(), name + " is not seated");
        assertEquals(craft, p.craft(), name + "'s craft");
        assertEquals(seat, p.seat(), name + "'s seat");
    }

    public void assertNotSeated(String name) {
        Player p = player(name);
        assertFalse(p.passenger(), name + " is seated in " + p.craft() + " seat " + p.seat());
    }

    /** The player gets up by sneaking, as with the dismount key. */
    public void getUp(String name) {
        s.request("sneak", name, true);
        s.ticks(3);
        s.request("sneak", name, false);
        s.ticks(2);
        assertNotSeated(name);
    }

    public void assertStill(String name) {
        Player p = player(name);
        assertArrayEquals(new double[3], p.velocity(), 1e-9, name + "'s velocity");
        for (double[] m : p.motion()) {
            assertArrayEquals(new double[3], m, 1e-9, "velocity sent to " + name);
        }
        double[] before = p.pos();
        s.ticks(20);
        Player after = player(name);
        assertArrayEquals(before, after.pos(), 1e-6, name + " drifted");
        assertArrayEquals(new double[3], after.velocity(), 1e-9, name + "'s velocity");
    }

    /** Whether the record shows this player as connected in that seat, absent, or not aboard. */
    public static String aboard(Rec record, String player) {
        String uuid = Universe.offline(player).toString();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            if (record.seat(i).equals(uuid)) {
                found.add("seat" + i);
            }
        }
        if (record.absent().containsKey(uuid)) {
            found.add("absent" + record.absent().get(uuid));
        }
        assertTrue(found.size() <= 1, player + " is aboard more than once: " + record.values());
        return found.isEmpty() ? "no" : found.get(0);
    }

    /** R4: each of the craft's axes within 1e-12 of its direction before. */
    public static void assertSameAttitude(double[] before, double[] after, double tolerance) {
        for (double[] axis : new double[][] {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}) {
            assertArrayEquals(rotate(before, axis), rotate(after, axis), tolerance, "attitude, axis direction");
        }
    }

    static double[] rotate(double[] q, double[] v) {
        double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        double x = q[0] / n;
        double y = q[1] / n;
        double z = q[2] / n;
        double w = q[3] / n;
        double tx = 2 * (y * v[2] - z * v[1]);
        double ty = 2 * (z * v[0] - x * v[2]);
        double tz = 2 * (x * v[1] - y * v[0]);
        return new double[] {
            v[0] + w * tx + (y * tz - z * ty),
            v[1] + w * ty + (z * tx - x * tz),
            v[2] + w * tz + (x * ty - y * tx)};
    }

    /** One control message of the pilot; the server must accept it. */
    void press(String pilot, String craft, int throttleStep, boolean toggle) {
        assertTrue(s.request("pilot", pilot, craft, 0, throttleStep, toggle).get("accepted").getAsBoolean(),
                "pilot input");
        s.ticks(1);
    }

    /** Full throttle, engine on for about {@code ticks} ticks, then off. */
    public void burn(String pilot, String craft, int ticks) {
        for (int i = 0; i < 4; i++) {
            press(pilot, craft, 1, false);
        }
        press(pilot, craft, 0, true);
        for (int i = 0; i < ticks; i += 2) {
            s.ticks(1);
            s.request("pilot", pilot, craft, 0, 0, false);
            s.ticks(1);
        }
        // Refused if the tank has run dry and switched the engine off already.
        s.request("pilot", pilot, craft, 0, 0, true);
        s.ticks(2);
    }
}
