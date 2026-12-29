package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Acceptance item 3: a server ended at every kind and step of transfer, and at other moments, with
 * things and blocks; everything exists exactly once afterwards (R6, R7, R11, R13).
 */
class KillTest {

    private static final List<String> TAGS = List.of("ia", "ib", "pb", "pbc");
    private static final List<String> PLAYERS = List.of("A", "F", "B", "G");

    /** A saved world: two regions' worth of craft, players and things, and its expectations. */
    private record World(Path dir, List<String> crafts, int[] block) {}

    private static final Map<String, World> WORLDS = new HashMap<>();

    private static World world(boolean structure, double apartGap, boolean extra) {
        String name = "kill-base-" + structure + "-" + (int) apartGap + "-" + extra;
        return WORLDS.computeIfAbsent(name, n -> build(n, structure, apartGap, extra));
    }

    private static World build(String name, boolean structure, double gap, boolean extra) {
        Path dir = Env.freshDir(name);
        List<String> crafts = new ArrayList<>();
        int[] block = null;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            String b = g.launch("B", Space.offset(Space.base(), apart(gap), 0, 0));
            crafts.add(a);
            crafts.add(b);
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] - 9, at[1], at[2]);
            if (structure) {
                block = new int[] {(int) Math.floor(at[0]) - 18, (int) Math.floor(at[1]), (int) Math.floor(at[2])};
                g.block(block[0], block[1], block[2], "minecraft:stone");
            }
            g.summonItem("ia", new double[] {at[0] - 6, at[1] + 2, at[2] + 9});
            double[] bt = g.entity(b).pos();
            g.arrive("G", bt[0] + 9, bt[1], bt[2]);
            g.summonItem("ib", new double[] {bt[0] + 6, bt[1] + 2, bt[2] + 9});
            g.summonRidden("pb", new double[] {bt[0] + 10, bt[1], bt[2] - 6});
            if (extra) {
                crafts.add(g.unmanned(Space.offset(Space.base(), 0, apart(250), 0)));
            }
            s.ticks(30);
            g.save();
            s.stop();
        }
        return new World(dir, crafts, block);
    }

    private static Path copy(World world, String name) {
        Path dir = Env.freshDir(name);
        Env.copyTree(world.dir().resolve("world"), dir.resolve("world"));
        return dir;
    }

    private static void rejoin(Game g) {
        PLAYERS.forEach(g::join);
        g.await("everyone is back with their things", 600, () -> TAGS.stream().allMatch(t -> g.tagged(t).size() == 1)
                && PLAYERS.stream().noneMatch(p -> g.regionOfPlayer(p).equals("none")));
        g.s.ticks(20);
    }

    /** After the server has ended: everything once. */
    private static void verify(World world, Path dir, boolean allInWorld) {
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            PLAYERS.forEach(g::join);
            if (allInWorld) {
                g.await("the things are back", 600, () -> TAGS.stream().allMatch(t -> g.tagged(t).size() >= 1));
            }
            s.ticks(200);
            Nbt.Compound root = g.save();
            for (String tag : TAGS) {
                assertEquals(1, Universe.countTag(root, tag), tag + " in the universe file");
                int here = g.tagged(tag).size();
                assertTrue(here == 1 || !allInWorld && here == 0, tag + " in the world " + here + " times");
            }
            assertEquals(world.crafts().size(), g.s.ok("spacemod craft list").lines().size(), "each craft once");
            for (String craft : world.crafts()) {
                g.craft(craft);
                assertTrue(g.entitiesOf(craft).size() <= 1, "one entity at most");
            }
            int[] b = world.block();
            if (b != null) {
                g.forceload(b[0], b[2]);
                s.ticks(30);
                if (g.isBlock(b[0], b[1], b[2], "minecraft:stone")) {
                    assertEquals(1, g.structures().size(), "a block in a chunk file belongs to a structure");
                } else {
                    assertTrue(g.structures().size() <= 1);
                }
            }
        }
    }

    private enum Kind { merge, split, join, leave, recentre, back, command, anchor, end }

    private static boolean required(Kind kind, String step) {
        return switch (step) {
            case "done" -> true;
            case "asked" -> List.of(Kind.merge, Kind.split, Kind.recentre, Kind.back, Kind.command).contains(kind);
            default -> List.of(Kind.merge, Kind.split, Kind.recentre, Kind.command).contains(kind);
        };
    }

    /** The mean of the present states of two craft about the Earth. */
    private static double[] midway(Game g, String a, String b) {
        double[] from = g.craft(a).numbers("state", 6);
        double[] to = g.craft(b).numbers("state", 6);
        double[] mean = new double[6];
        for (int i = 0; i < 6; i++) {
            mean[i] = (from[i] + to[i]) / 2;
        }
        return mean;
    }

    private static void scenario(Kind kind, String step) {
        boolean structure = kind != Kind.recentre && kind != Kind.anchor;
        double gap = kind == Kind.split ? 260 : 150;
        World world = world(structure, gap, kind == Kind.leave);
        String halt = (kind == Kind.back ? "return" : kind.name()) + ":" + step;
        Path dir = copy(world, "kill-" + halt.replace(':', '-'));
        int view = kind == Kind.split || kind == Kind.leave ? 32 : 4;
        Server.Options options = Server.options().view(view).property("spacemod.region.haltAt", halt);
        boolean halted = false;
        int[] block = null;
        try (Server s = Server.start(dir, options)) {
            Game g = new Game(s);
            try {
                g.freeze();
                rejoin(g);
                g.save();
                String a = world.crafts().get(0);
                switch (kind) {
                    // A restarted server runs before the clock is stopped, and the first craft coasts on: the
                    // added craft is placed from where the others are now, not from where they were.
                    case merge -> g.unmanned(midway(g, a, world.crafts().get(1)));
                    case split, leave -> g.viewDistance(4);
                    case join -> g.unmanned(Space.offset(g.craft(a).numbers("state", 6), 0, 40, 0));
                    case recentre -> {
                        g.advance(60);
                        double[] f = g.player("F").pos();
                        g.tp("F", f[0] - 170, f[1], f[2]);
                    }
                    case command -> g.orbit(a, Space.offset(Space.base(), 0, 0, 300_000));
                    case anchor -> {
                        double[] at = g.entity(a).pos();
                        block = new int[] {(int) at[0] - 18, (int) at[1], (int) at[2]};
                        g.block(block[0], block[1], block[2], "minecraft:stone");
                    }
                    case end -> g.block(world.block()[0], world.block()[1], world.block()[2], "minecraft:air");
                    case back -> {
                        // Rejoining was the transfer.
                    }
                }
                halted = s.awaitExit(15);
            } catch (AssertionError | java.io.UncheckedIOException e) {
                // A request that finds the server gone is the switch working.
                if (!s.awaitExit(15)) {
                    throw e;
                }
                halted = true;
            }
            if (!halted) {
                s.kill();
            }
        }
        assertTrue(halted || !required(kind, step), "the server did not end at " + halt);
        World expected = block == null ? world : new World(world.dir(), world.crafts(), block);
        if (kind == Kind.join || kind == Kind.merge) {
            // The craft added to cause it may or may not be in the completed write.
            List<String> crafts = new ArrayList<>(world.crafts());
            try (Server s = Server.start(dir)) {
                for (String line : s.ok("spacemod craft list").lines()) {
                    if (crafts.stream().noneMatch(c -> line.startsWith(c.substring(0, 8)))) {
                        crafts.add(line.substring(0, 8));
                    }
                }
                s.stop();
            }
            expected = new World(world.dir(), crafts, world.block());
        }
        verify(expected, dir, kind != Kind.command);
    }

    @TestFactory
    Stream<DynamicTest> atEveryKindAndStep() {
        return Stream.of(Kind.values()).flatMap(kind -> Stream.of("asked", "moving", "done")
                .map(step -> DynamicTest.dynamicTest((kind == Kind.back ? "return" : kind.name()) + ":" + step,
                        () -> scenario(kind, step))));
    }

    /** R11 begins with "after a stop": the server has to finish one. Repeated, as it need not fail each time. */
    @Test
    void aStopFinishesAfterPlayersCameAndWent() {
        List<Integer> hung = new ArrayList<>();
        for (int round = 0; round < 20; round++) {
            try (Server s = Server.start(Env.freshDir("stop-" + round))) {
                Game g = new Game(s);
                for (String player : List.of("P", "Q")) {
                    g.arrive(player, 20.5, 64, 20.5);
                    g.leave(player);
                }
                s.ticks(30);
                s.console("stop");
                if (!s.awaitExit(30)) {
                    hung.add(round);
                }
            }
        }
        assertEquals(List.of(), hung, "rounds of 20 in which the server had not stopped after 30 s");
    }

    @Test
    void atOtherMomentsBetweenSaves() throws InterruptedException {
        World world = world(true, 150, false);
        Random random = new Random(20261223);
        for (int round = 0; round < 12; round++) {
            Path dir = copy(world, "kill-random-" + round);
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                g.freeze();
                rejoin(g);
                g.save();
                String a = world.crafts().get(0);
                int moves = 1 + random.nextInt(3);
                for (int i = 0; i < moves; i++) {
                    switch (random.nextInt(4)) {
                        case 0 -> s.request("viewDistance", 10);
                        case 1 -> s.request("viewDistance", 2);
                        case 2 -> g.orbit(a, Space.offset(Space.base(), 0, 0, 1000 * (i + 1)));
                        default -> s.console("save-all");
                    }
                    s.ticks(random.nextInt(15));
                }
                s.console(random.nextBoolean() ? "save-all flush" : "save-all");
                Thread.sleep(random.nextInt(250));
                s.kill();
            }
            verify(world, dir, false);
        }
    }
}
