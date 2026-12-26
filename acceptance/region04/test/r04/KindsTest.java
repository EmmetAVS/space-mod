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
 * R4's first bullet for things of many kinds: 1 cm and 1 cm/s, but for its two exceptions, a shulker
 * that rides nothing and a boat that a player drives (CR-1). The game is frozen while a transfer is
 * measured, so nothing moves by itself.
 */
class KindsTest {

    /** A shulker that rides nothing: half a block along each axis, and the 1 cm of everything. */
    private static final double ON_THE_GRID = 0.51;

    /** Of the two regions that merge, m/s: a thing at rest in the one then moves in the other. */
    private static final double[] RELATIVE = {0.3, -0.4, 0.5};

    private static final Map<String, String> KINDS = new LinkedHashMap<>();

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
    }

    /** Every tag: those of KINDS, and the shulker that rides the "carrier". */
    private static List<String> tags() {
        List<String> all = new ArrayList<>(KINDS.keySet());
        all.add("rider");
        return all;
    }

    /** One of each kind, 3 blocks apart, 14 blocks from the place and so out of an orb's reach. */
    private static void summonAll(Game g, double[] at) {
        double x = at[0] - 3 * (KINDS.size() - 1) / 2.0;
        for (Map.Entry<String, String> kind : KINDS.entrySet()) {
            g.s.ok("execute in spacemod:space run summon minecraft:" + kind.getValue().replaceFirst(" ",
                    " " + Game.num(x) + " " + Game.num(at[1]) + " " + Game.num(at[2] + 14) + " ")
                    + "Tags:[\"" + kind.getKey() + "\"]}");
            x += 3;
        }
        // Minecraft puts a summoned rider on its vehicle in the next tick that is not frozen.
        g.advance(2);
        g.s.ticks(30);
        assertEquals(g.thing("carrier").uuid(), g.thing("rider").vehicle(), "the second shulker rides");
    }

    private static void assertKept(Game g, Map<String, double[]> before, String region) {
        Map<String, double[]> after = PreservationTest.things(g, tags(), region);
        // For the report: how far each kind was moved.
        before.forEach((tag, state) -> System.out.printf("MEASURED %s %.4f m %.4f m/s%n", tag,
                Space.distance(Space.pos(state), Space.pos(after.get(tag))),
                Space.distance(Space.vel(state), Space.vel(after.get(tag)))));
        before.forEach((tag, state) -> {
            assertArrayEquals(Space.pos(state), Space.pos(after.get(tag)), tag.equals("grid") ? ON_THE_GRID : 0.01,
                    "position of " + tag);
            // Not the lone shulker's: Minecraft gives a shulker no velocity at all. See "Known and not decided"
            // in suite.md.
            if (!tag.equals("grid")) {
                assertArrayEquals(Space.vel(state), Space.vel(after.get(tag)), 0.01, "velocity of " + tag);
            }
        });
        assertEquals(g.thing("carrier").uuid(), g.thing("rider").vehicle(), "whoever rides something still rides it");
    }

    private static Map<String, Set<Integer>> inView(Game g, String player) {
        List<Integer> ids = tags().stream().map(t -> g.thing(t).entityId()).toList();
        return PreservationTest.views(g, Map.of(player, ids));
    }

    /** None of the ways a region is recentred by is a whole number of blocks. */
    @Test
    void recentringKeepsEveryKind() {
        try (Server s = Server.start(Env.freshDir("kinds-recentre"), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 8, at[1], at[2]);
            summonAll(g, at);
            String region = g.regionOf(a);
            assertEquals(region, g.regionOfPlayer("F"));
            for (double[] away : new double[][] {{180.8, 0, 0.6}, {0.7, 110.9, 0}, {0.3, 1.1, -170.9}}) {
                g.advance(60);
                s.ticks(20);
                Map<String, Set<Integer>> had = inView(g, "A");
                Map<String, double[]> before = PreservationTest.things(g, tags(), region);
                double[] craft = g.entity(a).pos();
                g.mark();
                g.tp("F", Space.add(craft, away));
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 1);
                s.ticks(20);
                assertEquals(region, g.regionOf(a));
                assertKept(g, before, region);
                PreservationTest.assertNothingRemoved(g, had);
                g.tp("F", Space.add(g.entity(a).pos(), new double[] {8, 0, 0}));
            }
            g.save();
            Nbt.Compound root = Universe.read(s.dir);
            tags().forEach(t -> assertEquals(1, Universe.countTag(root, t), t + " in the universe file"));
        }
    }

    @Test
    void mergingAndSplittingKeepEveryKind() {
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
            summonAll(g, g.entity(b).pos());
            Map<String, Set<Integer>> had = inView(g, "B");
            Map<String, double[]> before = PreservationTest.things(g, tags(), g.regionOf(b));
            g.mark();
            g.viewDistance(32);
            g.await("merged", 400, () -> Game.shared(g.regionOf(b), home));
            s.ticks(40);
            assertTrue(Space.norm(g.thing("cart").velocity()) * 20 > 0.2, "the transfer changed what is at rest: "
                    + g.thing("cart"));
            assertKept(g, before, home);
            PreservationTest.assertNothingRemoved(g, had);

            before = PreservationTest.things(g, tags(), home);
            g.mark();
            g.viewDistance(2);
            g.await("split", 400, () -> !g.regionOf(b).equals(g.regionOf(a)));
            s.ticks(40);
            assertEquals(home, g.regionOf(a), "the side with more players stays");
            assertNotEquals("none", g.regionOf(b));
            assertKept(g, before, g.regionOf(b));
            PreservationTest.assertNothingRemoved(g, had);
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
