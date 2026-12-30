package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import p01.Nbt.Compound;
import p01.Nbt.ListTag;
import spacemod.frames.AstroState;

/**
 * CORE-14 acceptance criteria 4 and 6 on real servers, with PERSIST-01's harness: R4, R7 and R8.
 * PERSIST-01's own suite, amended by CORE-14, holds the limits of single values and "accuracy lost".
 */
class Core14Test {
    private static final String EARTH = "spacemod:earth";
    private static final String MOON = "spacemod:moon";
    private static final String SUN = "spacemod:sun";
    private static final long MAX = Universe.MAX_CLOCK;
    private static final long YEAR = 31_557_600_000_000L;
    private static final String[] KEYS = {"X", "Y", "Z", "VX", "VY", "VZ"};

    /** A world without craft, and the DataVersion of its files. */
    private static Path emptyWorld(String name) {
        Path dir = Env.freshDir(name);
        try (Server s = Server.start(dir)) {
            s.ok("save-all flush");
            s.stop();
        }
        return dir;
    }

    private static void write(Path dir, long clock, List<Compound> craft) {
        Compound root = Universe.read(dir);
        Compound data = Universe.dataOf(root);
        data.put("Clock", clock);
        // REGION-04 R10: a craft on an orbit has neither Dimension nor Position.
        craft.stream().filter(x -> x.containsKey("Trajectory")).forEach(x -> {
            x.remove("Dimension");
            x.remove("Position");
        });
        data.put("Craft", Nbt.compounds(craft.toArray(Compound[]::new)));
        data.put("Retired", new ListTag(11));
        Nbt.write(Universe.file(dir), root);
    }

    /** A hundred craft: low, elongated, escaping, falling, radial and not supported, about each body. */
    private static Map<String, Compound> hundred(long time) {
        Map<String, Compound> out = new LinkedHashMap<>();
        for (int i = 0; i < 100; i++) {
            String body = new String[] {EARTH, MOON, SUN}[i % 3];
            double mu = Coast.mu(body);
            double r = new double[] {7e6, 2e6, 1.5e11}[i % 3] * (1 + i * 0.05);
            double circular = Math.sqrt(mu / r);
            double[] s = switch (i % 10) {
                case 0, 1, 2 -> new double[] {r, 0, 0, 0, circular * Math.cos(i), circular * Math.sin(i)};
                case 3 -> new double[] {r, 0, 0, 10, circular * 1.2, 3};
                case 4 -> new double[] {0, r, 0, circular * 0.1, 0, circular * 1.38};
                case 5 -> new double[] {r, 0, 0, 0, circular * 1.6, 0};
                case 6 -> new double[] {r, r, 0, -circular * 0.4, -circular * 0.4 * (1 + 1e-12), 0};
                case 7 -> new double[] {r, 0, 0, -100, 0, 0};
                case 8 -> new double[] {r, 0, 0, 0, circular * 5, 0};
                default -> new double[] {r, 0, 0, 0, circular * 0.05, 0};
            };
            UUID id = new UUID(0x1111_1111_1111_4111L + ((long) i << 40), 0x8000_0000_0000_0000L | i);
            // Far apart and far from the spawn chunks: none of them is loaded.
            out.put(id.toString(), Universe.record(id, 5000 + 200 * i, 100, 5000)
                    .with("Trajectory", Universe.trajectory(body, time, s)));
        }
        return out;
    }

    private static double[] stored(Compound craft) {
        Compound t = craft.compound("Trajectory");
        double[] out = new double[6];
        for (int i = 0; i < 6; i++) {
            out[i] = (Double) t.get(KEYS[i]);
        }
        return out;
    }

    /** Everything a tag holds, doubles in full, whatever the order of a compound's keys. */
    private static String text(Object tag) {
        if (tag instanceof Compound c) {
            var out = new java.util.TreeMap<String, String>();
            c.forEach((k, v) -> out.put(k, text(v)));
            return out.toString();
        }
        if (tag instanceof List<?> list) {
            return list.stream().map(Core14Test::text).toList().toString();
        }
        if (tag instanceof int[] a) {
            return java.util.Arrays.toString(a);
        }
        return tag instanceof Double d ? Double.toHexString(d) : tag.getClass().getSimpleName() + " " + tag;
    }

    private static double[] rotation(Compound craft) {
        return craft.list("Rotation").stream().mapToDouble(v -> (Double) v).toArray();
    }

    private static void assertKept(Compound before, Compound after, String id) {
        assertEquals(text(before.compound("Trajectory")), text(after.compound("Trajectory")), "the saved trajectory of " + id);
    }

    private static long millis(Runnable r) {
        long start = System.nanoTime();
        r.run();
        return (System.nanoTime() - start) / 1_000_000;
    }

    /**
     * R7: the clock at its limit with Time 0 on 100 craft. The same hundred craft saved at the clock
     * itself are the comparison, so that the time measured is only what the distance in time costs.
     */
    @Test
    void aHundredCraftAnAgeFromTheClock() {
        Path world = emptyWorld("core14-hundred");
        Map<String, long[]> times = new LinkedHashMap<>();
        for (String kind : List.of("fresh", "old", "nearly")) {
            Path dir = Env.freshDir("core14-hundred-" + kind);
            Env.copyTree(world.resolve("world"), dir.resolve("world"));
            long clock = kind.equals("nearly") ? MAX - 100 * Coast.SECOND : MAX;
            long time = kind.equals("fresh") ? MAX : 0;
            Map<String, Compound> craft = hundred(time);
            write(dir, clock, new ArrayList<>(craft.values()));
            Server[] server = new Server[1];
            long start = millis(() -> server[0] = Server.start(dir));
            try (Server s = server[0]) {
                Game g = new Game(s);
                s.ticks(20);
                long ticking = millis(() -> s.ticks(200));
                long query = millis(() -> g.assertListed(List.copyOf(craft.keySet())));
                int unavailable = 0;
                for (Map.Entry<String, Compound> e : craft.entrySet()) {
                    AstroState origin = Coast.state((String) e.getValue().compound("Trajectory").get("Body"), time,
                            stored(e.getValue()));
                    Rec r = g.record(e.getKey());
                    r.assertNowhere();
                    assertEquals(time, r.anchorTime(), "Time of " + e.getKey());
                    assertArrayEquals(stored(e.getValue()), r.anchorState(), 0.0);
                    assertFalse(r.accuracyLost());
                    if (r.stateUnavailable()) {
                        unavailable++;
                        assertTrue(spacemod.motion.Coast.of(origin, Coast.mu(origin.body())).at(r.time())
                                instanceof spacemod.motion.CoastResult.Failure, "a state exists: " + r.values());
                    } else {
                        Coast.assertCoasting(origin, r);
                    }
                }
                assertTrue(kind.equals("fresh") ? unavailable == 0 : unavailable >= 10, "suite defect: " + unavailable);
                long save = millis(() -> s.ok("save-all flush"));
                assertTrue(g.clock() > MAX - 100 * Coast.SECOND && g.clock() <= MAX, "clock " + g.clock());
                assertEquals(kind.equals("nearly"), g.clock() < MAX);
                times.put(kind, new long[] {start, ticking, query, save});
                s.stop();
            }
            Compound after = Universe.read(dir);
            assertEquals(100, Universe.craft(after).size());
            Universe.craft(after).forEach((id, c) -> assertKept(craft.get(id.toString()), c, id.toString()));
        }
        times.forEach((k, v) -> System.out.println("core14 " + k + ": start " + v[0] + " ms, 200 ticks " + v[1]
                + " ms, list " + v[2] + " ms, save " + v[3] + " ms"));
        long[] fresh = times.get("fresh");
        for (String kind : List.of("old", "nearly")) {
            long[] v = times.get(kind);
            // 200 ticks take 10 s at the normal rate; the rest allows for a busy machine.
            assertTrue(v[1] < 12_000, kind + ": 200 ticks took " + v[1] + " ms");
            assertTrue(v[0] < fresh[0] * 2 + 10_000, kind + ": start took " + v[0] + " ms, " + fresh[0] + " ms when fresh");
            assertTrue(v[2] < fresh[2] + 2000 && v[3] < fresh[3] + 5000, kind + ": list or save was slow");
        }
    }

    /** R4 at 1,000 years: ticks, saves, restarts, loading and unloading; then a burn starts a new arc. */
    @Test
    void savedStatesStayAThousandYearsOut() {
        Path dir = Env.freshDir("core14-stay");
        Map<String, AstroState> origin = new LinkedHashMap<>();
        String first;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            first = g.spawn(8, 100, 8, 0);
            String second = g.spawn(40, 100, 8, 0);
            String third = g.spawn(72, 100, 8, 0);
            g.orbit(first, "earth circular 400");
            g.orbit(second, "moon state 2500000 0 0 100 1900 7");
            g.orbit(third, "sun circular 150000000 7");
            for (String c : List.of(first, second, third)) {
                origin.put(c, g.record(c).anchor());
            }
            g.unforceAll();
            s.stop();
        }
        Compound root = Universe.read(dir);
        Map<UUID, Compound> saved = Universe.craft(root);
        for (long years : new long[] {1, 1000, 100_000}) {
            root = Universe.read(dir);
            Universe.dataOf(root).put("Clock", years * YEAR + 13);
            Nbt.write(Universe.file(dir), root);
            for (int restart = 0; restart < 2; restart++) {
                try (Server s = Server.start(dir)) {
                    Game g = new Game(s);
                    s.ticks(20);
                    // REGION-04 R1: an orbiting craft is loaded with a player and unloaded without one.
                    List<String> crafts = List.copyOf(origin.keySet());
                    for (int i = 0; i < crafts.size(); i++) {
                        g.join("Visitor" + i);
                        g.seatUnloaded("Visitor" + i, crafts.get(i), 1);
                    }
                    s.ticks(20);
                    g.entity(first);
                    origin.forEach((c, a) -> Coast.assertCoasting(a, g.record(c)));
                    s.ok("save-all flush");
                    for (int i = 0; i < crafts.size(); i++) {
                        g.leave("Visitor" + i);
                    }
                    g.unforceAll();
                    g.awaitUnloaded(first);
                    origin.forEach((c, a) -> {
                        Rec r = g.record(c);
                        r.assertNowhere();
                        Coast.assertCoasting(a, r);
                        assertTrue(r.stateGuaranteed(), "R3 after " + years + " years: " + r.values());
                    });
                    s.stop();
                }
                Universe.craft(Universe.read(dir)).forEach((id, c) -> assertKept(saved.get(id), c, id.toString()));
            }
        }
        // A burn is what replaces the saved state: the new one lies on the path from the old one.
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(8, 8);
            s.ticks(20);
            g.joinAndSeat("Alice", first, 0);
            g.burn("Alice", first, 10);
            Rec r = g.record(first);
            assertTrue(r.anchorTime() > 100_000 * YEAR, "the burn moved the anchor");
            assertFalse(r.accuracyLost(), "100,000 guaranteed years before the burn lose nothing: " + r.values());
            assertTrue(r.stateGuaranteed());
            double[] coast = Coast.six(Coast.stateAt(origin.get(first), r.anchorTime()).state());
            double[] now = r.anchorState();
            double off = Math.sqrt(Math.pow(coast[0] - now[0], 2) + Math.pow(coast[1] - now[1], 2)
                    + Math.pow(coast[2] - now[2], 2));
            assertTrue(off < 1000, "the new arc starts " + off + " m from the old one");
            s.stop();
        }
    }

    /** R8: a world written by the build on main at approval opens with every saved number unchanged. */
    @Test
    void aWorldOfTheApprovedBuild() {
        Path jar = Path.of(System.getProperty("core14.approvedJar", ""));
        assertTrue(Files.isRegularFile(jar), "-Pcore14.approvedJar: no build of main at approval at " + jar);
        Path dir = Env.freshDir("core14-approved");
        List<String> crafts;
        try (Server s = Server.start(dir, Server.options().mod(jar))) {
            Game g = new Game(s);
            crafts = RestartTest.fleet(g);
            g.unforceAll();
            s.ticks(40);
            s.stop();
        }
        // The earlier build moves its anchors in 30-day hops: let it do so once, two years in.
        Compound root = Universe.readAny(dir);
        Universe.dataOf(root).put("Clock", 2 * YEAR);
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir, Server.options().mod(jar))) {
            s.ticks(30);
            s.stop();
        }
        Compound before = Universe.readAny(dir);
        assertEquals(1, Universe.format(before), "suite case: the earlier build writes Format 1");
        long clock = Universe.clock(before);
        assertTrue(Universe.craft(before).values().stream().filter(c -> c.containsKey("Trajectory"))
                .allMatch(c -> c.compound("Trajectory").longValue("Time") > YEAR), "suite case: the earlier build hopped");

        for (long later : new long[] {0, 40 * 86_400 * Coast.SECOND, 1000 * YEAR}) {
            // The first time round this is still the earlier build's file.
            root = Universe.readAny(dir);
            Universe.dataOf(root).put("Clock", clock + later);
            Nbt.write(Universe.file(dir), root);
            try (Server s = Server.start(dir, Server.options().freeze())) {
                Game g = new Game(s);
                g.assertListed(crafts);
                for (Map.Entry<UUID, Compound> e : Universe.craft(before).entrySet()) {
                    Rec r = g.record(e.getKey().toString());
                    assertEquals(clock + later, r.time());
                    Compound c = e.getValue();
                    assertEquals((Double) c.get("Fuel"), r.fuel(), 0.0);
                    if (r.orbiting()) {
                        Compound t = c.compound("Trajectory");
                        AstroState saved = Coast.state((String) t.get("Body"), t.longValue("Time"), stored(c));
                        assertFalse(r.accuracyLost());
                        Coast.assertCoasting(saved, r);
                        r.assertNowhere();
                    } else {
                        assertArrayEquals(c.list("Position").stream().mapToDouble(v -> (Double) v).toArray(),
                                r.position(), 0.0);
                    }
                }
                s.ok("save-all flush");
                s.stop();
            }
            Compound after = Universe.read(dir);
            assertEquals(clock + later, Universe.clock(after));
            Map<UUID, Compound> now = Universe.craft(after);
            Universe.craft(before).forEach((id, c) -> {
                // Any attitude within PERSIST-01 R4's tolerance is the same; everything else is bit for bit.
                Game.assertSameAttitude(rotation(c), rotation(now.get(id)), 1e-12);
                Compound same = Nbt.copy(now.get(id));
                same.put("Rotation", c.get("Rotation"));
                // REGION-04 R10: the next write is Format 2, in which a craft on an orbit has neither key.
                Compound expected = Nbt.copy(c);
                if (c.containsKey("Trajectory")) {
                    expected.remove("Dimension");
                    expected.remove("Position");
                }
                assertEquals(text(expected), text(same), "record of " + id);
            });
            assertEquals(Universe.retired(before), Universe.retired(after));
        }
        assertFalse(Files.exists(Universe.data(dir).resolve(Universe.CLOCK)));
    }
}
