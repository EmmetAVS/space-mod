package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * R4's first bullet for things of many kinds: 1 cm and 1 cm/s, but for its exceptions (CR-1, CR-2, CR-3):
 * a thing that its type keeps on the block grid, with whatever rides it, and a boat that a player drives.
 * The game is frozen while a transfer is measured, so nothing moves by itself.
 */
class KindsTest {

    /** What holds for everything, and for everything at a recentring and at a split into a new region. */
    private static final double KEPT = 0.01;

    /** Into a region that was already there: a shulker that rides nothing, half a block along each axis. */
    private static final double HALF_A_BLOCK = 0.5 + KEPT;

    /** The same for a thing that hangs on a block. */
    private static final double A_BLOCK = 1 + KEPT;

    /** Of the two regions that merge, m/s: a thing at rest in the one then moves in the other. */
    private static final double[] RELATIVE = {0.3, -0.4, 0.5};

    /** Lone shulkers, and who rides one: they move with their region. */
    private static final Set<String> LONE = Set.of("grid", "mount", "perched", "seat");

    private static final Set<String> HANGING = Set.of("frame", "glow", "painting", "knot");

    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    /** Without a block to hang on, Minecraft removes these at their 101st tick: for short cases only. */
    private static final Map<String, String> BRIEF = new LinkedHashMap<>();

    static {
        KINDS.put("pig", "pig {NoAI:1b,PersistenceRequired:1b,");
        KINDS.put("bee", "bee {NoAI:1b,PersistenceRequired:1b,");
        KINDS.put("stand", "armor_stand {");
        KINDS.put("boat", "boat {");
        KINDS.put("cart", "minecart {");
        KINDS.put("crystal", "end_crystal {ShowBottom:0b,");
        KINDS.put("orb", "experience_orb {Value:3,Age:-32768,");
        KINDS.put("arrow", "arrow {pickup:0b,");
        KINDS.put("tnt", "tnt {fuse:32000,");
        KINDS.put("sand", "falling_block {BlockState:{Name:\"minecraft:sand\"},Time:1,DropItem:0b,");
        KINDS.put("grid", "shulker {NoAI:1b,PersistenceRequired:1b,");
        KINDS.put("carrier", "minecart {Passengers:[{id:\"minecraft:shulker\",NoAI:1b,PersistenceRequired:1b,"
                + "Tags:[\"rider\"]}],");
        KINDS.put("mount", "shulker {NoAI:1b,PersistenceRequired:1b,Passengers:[{id:\"minecraft:chicken\","
                + "PersistenceRequired:1b,Tags:[\"perched\"]}],");
        // A command can make a frame that hangs on nothing and lasts.
        KINDS.put("frame", "item_frame {Fixed:1b,Facing:3b,");
        KINDS.put("glow", "glow_item_frame {Fixed:1b,Facing:1b,");
        BRIEF.put("painting", "painting {variant:\"minecraft:kebab\",facing:1b,");
        BRIEF.put("knot", "leash_knot {");
    }

    /** The tags of {@code kinds}, the shulker that rides the "carrier" and the chicken on the "mount". */
    private static List<String> tags(Map<String, String> kinds) {
        List<String> all = new ArrayList<>(kinds.keySet());
        all.add("rider");
        all.add("perched");
        return all;
    }

    /** One of each of {@code kinds}, 3 blocks apart, 14 blocks from the place and so out of an orb's reach. */
    private static void summon(Game g, double[] at, Map<String, String> kinds) {
        double x = at[0] - 3 * (kinds.size() - 1) / 2.0;
        for (Map.Entry<String, String> kind : kinds.entrySet()) {
            g.s.ok("execute in spacemod:space run summon minecraft:" + kind.getValue().replaceFirst(" ",
                    " " + Game.num(x) + " " + Game.num(at[1]) + " " + Game.num(at[2] + 14) + " ")
                    + "Tags:[\"" + kind.getKey() + "\"]}");
            x += 3;
        }
        // Minecraft puts a summoned rider on its vehicle in the next tick that is not frozen.
        g.advance(2);
        g.s.ticks(30);
    }

    private static void summonAll(Game g, double[] at, Map<String, String> kinds) {
        summon(g, at, kinds);
        assertRidden(g);
    }

    private static void assertRidden(Game g) {
        assertEquals(g.thing("carrier").uuid(), g.thing("rider").vehicle(), "whoever rides something still rides it");
        assertEquals(g.thing("mount").uuid(), g.thing("perched").vehicle(), "whoever rides something still rides it");
    }

    /** The states of things in a region, and the velocity of its origin at the same moment. */
    private record Moment(Map<String, double[]> states, double[] origin) {}

    private static double[] origin(Game g, String region) {
        return Space.vel(g.region(region).numbers("origin", 6));
    }

    private static Moment moment(Game g, List<String> tags, String region) {
        return new Moment(PreservationTest.things(g, tags, region), origin(g, region));
    }

    /** At a recentring, and at a split into a region without a structure. */
    private static void assertKept(Game g, Moment before, String region) {
        assertKept(g, before, region, KEPT, KEPT);
    }

    private static void assertKept(Game g, Moment before, String region, double lonePlace, double hangingPlace) {
        Moment after = moment(g, List.copyOf(before.states().keySet()), region);
        double[] change = Space.sub(after.origin(), before.origin());
        System.out.printf("MEASURED origin %.4f m/s%n", Space.norm(change));
        // For the report: how far each kind was moved.
        before.states().forEach((tag, state) -> System.out.printf("MEASURED %s %.4f m %.4f m/s%n", tag,
                Space.distance(Space.pos(state), Space.pos(after.states().get(tag))),
                Space.distance(Space.vel(state), Space.vel(after.states().get(tag)))));
        before.states().forEach((tag, state) -> {
            boolean lone = LONE.contains(tag);
            double[] now = after.states().get(tag);
            assertArrayEquals(Space.pos(state), Space.pos(now), lone ? lonePlace
                    : HANGING.contains(tag) ? hangingPlace : KEPT, "position of " + tag);
            assertArrayEquals(lone ? Space.add(Space.vel(state), change) : Space.vel(state), Space.vel(now), 0.01,
                    "velocity of " + tag);
        });
    }

    private static Map<String, Set<Integer>> inView(Game g, String player, List<String> tags) {
        List<Integer> ids = tags.stream().map(t -> g.thing(t).entityId()).toList();
        return PreservationTest.views(g, Map.of(player, ids));
    }

    /**
     * The mean of craft and players never moves by a whole number of blocks here. What is on the block grid
     * has to stay in place all the same (CR-3), each time and so without falling behind.
     */
    @Test
    void recentringKeepsEveryKind() {
        List<String> tags = tags(KINDS);
        try (Server s = Server.start(Env.freshDir("kinds-recentre"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 8, at[1], at[2]);
            summonAll(g, at, KINDS);
            String region = g.regionOf(a);
            assertEquals(region, g.regionOfPlayer("F"));
            for (double[] away : new double[][] {{180.8, 0, 0.6}, {0.7, 110.9, 0}, {0.3, 1.1, -170.9}}) {
                g.advance(60);
                s.ticks(20);
                Map<String, Set<Integer>> had = inView(g, "A", tags);
                Moment before = moment(g, tags, region);
                double[] craft = g.entity(a).pos();
                g.mark();
                g.tp("F", Space.add(craft, away));
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 1);
                s.ticks(20);
                assertEquals(region, g.regionOf(a));
                assertKept(g, before, region);
                assertRidden(g);
                PreservationTest.assertNothingRemoved(g, had);
                g.tp("F", Space.add(g.entity(a).pos(), new double[] {8, 0, 0}));
            }
            g.save();
            Nbt.Compound root = Universe.read(s.dir);
            tags.forEach(t -> assertEquals(1, Universe.countTag(root, t), t + " in the universe file"));
        }
    }

    @Test
    void mergingAndSplittingKeepEveryKind() {
        Map<String, String> kinds = new LinkedHashMap<>(KINDS);
        kinds.putAll(BRIEF);
        List<String> tags = tags(kinds);
        try (Server s = Server.start(Env.freshDir("kinds-merge"), Server.options().view(2))) {
            Game g = new Game(s);
            g.freeze();
            // Two players against one: B's side is the one that moves.
            String a = g.launch("A", Space.base());
            double[] atA = g.entity(a).pos();
            g.arrive("A1", atA[0], atA[1] + 4, atA[2]);
            g.seat("A1", a, 1);
            String b = g.launch("B", Space.offset(Space.base(),
                    new double[] {apart(300) + 0.37, 20.45, 10.3}, RELATIVE));
            g.assertDifferentRegions(a, b);
            String home = g.regionOf(a);
            summonAll(g, g.entity(b).pos(), kinds);
            Map<String, Set<Integer>> had = inView(g, "B", tags);
            Moment before = moment(g, tags, g.regionOf(b));
            g.mark();
            g.viewDistance(32);
            g.await("merged", 400, () -> Game.shared(g.regionOf(b), home));
            s.ticks(40);
            assertTrue(Space.norm(g.thing("cart").velocity()) * 20 > 0.2, "the transfer changed what is at rest: "
                    + g.thing("cart"));
            assertKept(g, before, home, HALF_A_BLOCK, A_BLOCK);
            assertRidden(g);
            PreservationTest.assertNothingRemoved(g, had);

            // B's side gets a region of its own, without a structure: nothing is moved on the block grid.
            before = moment(g, tags, home);
            g.mark();
            g.viewDistance(2);
            g.await("split", 400, () -> !g.regionOf(b).equals(g.regionOf(a)));
            s.ticks(40);
            assertEquals(home, g.regionOf(a), "the side with more players stays");
            assertNotEquals("none", g.regionOf(b));
            assertKept(g, before, g.regionOf(b));
            Game.assertAnchoredAtTheCentre(g.region(g.regionOf(b)));
            assertRidden(g);
            PreservationTest.assertNothingRemoved(g, had);
        }
    }

    /**
     * What a transfer leaves a mob with stays, however slow that is: Minecraft would set each component below
     * 0.06 m/s to zero in the mob's next tick, and CR-2 makes no exception for it.
     */
    @Test
    void aSlowMobKeepsItsVelocityAfterATransfer() {
        Map<String, String> kinds = new LinkedHashMap<>();
        for (String mob : List.of("pig", "chicken", "bee", "cow", "wolf", "villager")) {
            kinds.put(mob, mob + " {PersistenceRequired:1b,Invulnerable:1b,");
        }
        // Minecraft never moves a mob without AI, whatever its velocity is: only the velocity can be asked of it.
        kinds.put("mindless", "pig {NoAI:1b,PersistenceRequired:1b,Invulnerable:1b,");
        kinds.put("stand", "armor_stand {");
        kinds.put("orb", "experience_orb {Value:3,Age:-32768,");
        kinds.put("cart", "minecart {");
        try (Server s = Server.start(Env.freshDir("kinds-slow"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            summon(g, g.entity(a).pos(), kinds);
            List<String> tags = List.copyOf(kinds.keySet());
            String region = g.regionOf(a);
            // At rest beside the craft they stay where they are.
            Map<String, double[]> still = places(g, tags);
            g.advance(60);
            s.ticks(20);
            assertPlaces(still, places(g, tags), "at rest before the transfer");

            // A craft that joins 120 blocks above moves the mean by 60 blocks and by 0.04, -0.03, 0.05 m/s.
            Moment before = moment(g, tags, region);
            double[] craft = g.entity(a).pos();
            g.unmanned(Space.offset(g.craft(a).numbers("state", 6), new double[] {0.7, 120.6, 0.3},
                    new double[] {0.08, -0.06, 0.1}));
            g.await("recentred", 300, () -> Space.distance(g.entity(a).pos(), craft) > 1);
            s.ticks(20);
            assertEquals(region, g.regionOf(a));
            double[] change = Space.m(Space.sub(origin(g, region), before.origin()));
            for (double c : change) {
                assertTrue(Math.abs(c) > 0.02 && Math.abs(c) < 0.058, "each component is one that Minecraft cuts: "
                        + java.util.Arrays.toString(change));
            }
            assertKept(g, before, region);

            // 40 ticks later they move as the transfer left them.
            Map<String, double[]> from = places(g, tags);
            g.advance(40);
            Map<String, double[]> to = places(g, tags);
            from.replaceAll((tag, place) -> Space.sub(place, Space.scale(change, 40 * 0.05)));
            tags.forEach(tag -> System.out.printf("MEASURED %s after 40 ticks %.4f m off, %s m/s%n", tag,
                    Space.distance(from.get(tag), to.get(tag)),
                    java.util.Arrays.toString(Space.scale(g.thing(tag).velocity(), 20))));
            for (String tag : tags) {
                assertArrayEquals(Space.scale(change, -1), Space.scale(g.thing(tag).velocity(), 20), 0.01,
                        "velocity of " + tag + " 40 ticks after the transfer");
            }
            from.remove("mindless");
            // 1 cm/s for 2 s.
            assertPlaces(from, to, "40 ticks after the transfer");
        }
    }

    private static Map<String, double[]> places(Game g, List<String> tags) {
        Map<String, double[]> out = new LinkedHashMap<>();
        tags.forEach(tag -> out.put(tag, g.thing(tag).pos()));
        return out;
    }

    private static void assertPlaces(Map<String, double[]> expected, Map<String, double[]> got, String when) {
        expected.forEach((tag, place) -> assertArrayEquals(place, got.get(tag), 0.02, tag + ", " + when));
    }

    /** CR-2, "with whatever rides it": the rider's velocity changes as the shulker's does, and they still ride. */
    @Test
    void aPlayerOnALoneShulkerMovesWithIt() {
        try (Server s = Server.start(Env.freshDir("kinds-rider"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("R", at[0], at[1], at[2] + 14);
            summon(g, at, Map.of("seat", "shulker {NoAI:1b,PersistenceRequired:1b,"));
            s.ok("ride R mount @e[tag=seat,limit=1]");
            g.advance(60);
            s.ticks(20);
            String region = g.regionOf(a);
            assertEquals(region, g.regionOfPlayer("R"));
            assertTrue(g.player("R").passenger());
            Map<String, Set<Integer>> had = PreservationTest.views(g, Map.of(
                    "A", List.of(g.thing("seat").entityId(), g.player("R").entityId()),
                    "R", List.of(g.thing("seat").entityId(), g.entity(a).entityId())));
            Moment before = moment(g, List.of("seat"), region);
            double[] player = g.stateOfPlayer("R", Space.EARTH);
            double[] craft = g.entity(a).pos();
            // Three members, one of them 120 blocks up and moving at 1.8 m/s: the mean moves by 40 and 0.6 m/s.
            g.unmanned(Space.offset(g.craft(a).numbers("state", 6), new double[] {0.7, 120.6, 0.3},
                    new double[] {1.2, 0.6, -1.2}));
            g.mark();
            g.await("recentred", 300, () -> Space.distance(g.entity(a).pos(), craft) > 1);
            s.ticks(20);
            assertEquals(region, g.regionOf(a));
            double[] change = Space.sub(origin(g, region), before.origin());
            assertTrue(Space.norm(change) > 0.3, "the origin's velocity changed: " + java.util.Arrays.toString(change));
            assertKept(g, before, region);
            assertEquals(region, g.regionOfPlayer("R"));
            assertTrue(g.player("R").passenger(), "still rides");
            double[] now = g.stateOfPlayer("R", Space.EARTH);
            assertArrayEquals(Space.pos(player), Space.pos(now), KEPT, "position of the rider");
            assertArrayEquals(Space.add(Space.vel(player), change), Space.vel(now), 0.01, "velocity of the rider");
            PreservationTest.assertNothingRemoved(g, had);
        }
    }

    /** CR-3: every thing that hangs on a block keeps its place at a recentring, as an armour stand does. */
    @Test
    void whatHangsKeepsItsPlaceWhenRecentred() {
        try (Server s = Server.start(Env.freshDir("kinds-frame"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 8, at[1], at[2]);
            // Past the recentring interval since the region began, and before BRIEF is removed.
            g.advance(60);
            Map<String, String> kinds = new LinkedHashMap<>(BRIEF);
            List.of("frame", "glow", "stand").forEach(tag -> kinds.put(tag, KINDS.get(tag)));
            List<String> tags = List.copyOf(kinds.keySet());
            summon(g, g.entity(a).pos(), kinds);
            s.ticks(20);
            String region = g.regionOf(a);
            Moment before = moment(g, tags, region);
            double[] craft = g.entity(a).pos();
            g.tp("F", Space.add(craft, new double[] {180.8, 0.7, 0.6}));
            g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 1);
            s.ticks(20);
            assertEquals(region, g.regionOf(a));
            assertKept(g, before, region);
        }
    }

    /**
     * A player drives a boat while the region is recentred, with packets that take {@code delay} ticks each
     * way. In space it may go back by what it moved while they were under way, and by nothing else.
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "3, 0", "0, 0.06", "3, 0.06"})
    void aDrivenBoatGoesBackByNoMoreThanWasUnderWay(int delay, double speed) {
        try (Server s = Server.start(Env.freshDir("kinds-boat-" + delay + "-" + speed), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 8, at[1], at[2]);
            g.arrive("D", at[0], at[1], at[2] + 14);
            s.ok("execute in spacemod:space run summon minecraft:boat " + Game.num(at[0]) + " " + Game.num(at[1]) + " "
                    + Game.num(at[2] + 14) + " {Tags:[\"boat\"]}");
            s.ok("execute in spacemod:space run summon minecraft:pig " + Game.num(at[0]) + " " + Game.num(at[1] + 3)
                    + " " + Game.num(at[2] + 14) + " {Tags:[\"mate\"],NoAI:1b,PersistenceRequired:1b}");
            s.ok("ride D mount @e[tag=boat,limit=1]");
            s.ok("ride @e[tag=mate,limit=1] mount @e[tag=boat,limit=1]");
            g.advance(60);
            s.ticks(20);
            s.request("helm", "D", delay);
            s.ticks(10);
            double[] step = {speed * 0.6, speed * 0.48, speed * 0.64};

            // Without a transfer the boat goes where its driver steers it: the harness itself is right.
            String region = g.regionOf(a);
            assertEquals(region, g.regionOfPlayer("D"), "the driver floats in the region");
            double[] start = g.stateOfThing("boat", region);
            drive(g, step, 20);
            finish(g, delay);
            assertLoss(Space.offset(start, Space.scale(step, 20), new double[3]), g.stateOfThing("boat", region), step, 0);

            Map<String, Set<Integer>> had = PreservationTest.views(g,
                    Map.of("A", List.of(g.thing("boat").entityId(), g.thing("mate").entityId())));
            start = g.stateOfThing("boat", region);
            double[] craft = g.entity(a).pos();
            g.mark();
            drive(g, step, 120);
            s.ticks(15);
            g.tp("F", craft[0] + 250.8, craft[1] + 0.6, craft[2]);
            g.await("recentred", 80, () -> Space.distance(g.entity(a).pos(), craft) > 1);
            assertTrue(s.request("driven", "D").get("left").getAsInt() > 0, "recentred during the drive");
            finish(g, delay);
            assertEquals(region, g.regionOf(a));
            // Under way are the packets sent while the last one before the transfer and the first word of it
            // travel. This client hears of it only when its first packet from the old place is refused.
            assertLoss(Space.offset(start, Space.scale(step, 120), new double[3]), g.stateOfThing("boat", region),
                    step, 4 * delay + 4);
            assertTrue(g.player("D").passenger(), "the driver still sits in the boat");
            assertEquals(g.thing("boat").uuid(), g.thing("mate").vehicle(), "and so does the other passenger");
            assertEquals(region, g.regionOfPlayer("D"));
            PreservationTest.assertNothingRemoved(g, had);
        }
    }

    private static void drive(Game g, double[] step, int ticks) {
        g.s.request("drive", "D", Game.num(step[0]), Game.num(step[1]), Game.num(step[2]), ticks);
    }

    /** Until the drive is over and everything that was sent has arrived. */
    private static void finish(Game g, int delay) {
        g.await("the drive ends", 300, () -> g.s.request("driven", "D").get("left").getAsInt() == 0);
        g.s.ticks(4 * delay + 10);
        JsonObject driven = g.s.request("driven", "D");
        assertArrayEquals(Game.doubles(driven.get("client")), g.thing("boat").pos(), 0.01,
                "server and driver agree on where the boat is");
    }

    /** The boat is where it would be, less at most {@code ticks} steps. */
    private static void assertLoss(double[] ideal, double[] got, double[] step, int ticks) {
        double[] behind = Space.m(Space.sub(Space.pos(ideal), Space.pos(got)));
        double speed = Space.norm(step);
        double along = speed == 0 ? 0 : (behind[0] * step[0] + behind[1] * step[1] + behind[2] * step[2]) / speed;
        double[] beside = speed == 0 ? behind : Space.sub(behind, Space.scale(step, along / speed));
        String what = "behind by " + java.util.Arrays.toString(behind) + " with steps of "
                + java.util.Arrays.toString(step);
        System.out.printf("MEASURED boat behind by %.4f m, %.4f m sideways, of at most %.4f m%n", along,
                Space.norm(beside), ticks * speed);
        assertTrue(Space.norm(beside) <= 0.01, "moved sideways: " + what);
        assertTrue(along >= -0.01 && along <= ticks * speed + 0.01, "more than was under way: " + what);
    }
}
