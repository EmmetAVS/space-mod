package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Acceptance item 7, a world of the build on {@code main} at approval (R6 last item, R10). */
class Format1Test {

    private static final List<String> TAGS = List.of("near", "pig", "pigc", "far");
    private static final double[] PARKED = {200.5, 70, 200.5};
    private static final double[] FAR = {150_000.5, 70, 30_000.5};

    private static Path old;
    private static String orbiting;
    private static String parked;

    @BeforeAll
    static void writeWithTheEarlierBuild() {
        old = Env.freshDir("format1-earlier");
        try (Server s = Server.start(old, Server.options().mod(Env.earlierJar()))) {
            Game g = new Game(s);
            orbiting = g.spawn(8, 100, 8);
            parked = g.spawn(40, 64, 40);
            g.arrive("A", 8, 101, 8);
            g.seat("A", orbiting, 0);
            s.ticks(5);
            g.orbit(orbiting, Space.base());
            g.forceload(PARKED[0], PARKED[2]);
            g.forceload(FAR[0], FAR[2]);
            s.ticks(40);
            g.summonItem("near", PARKED);
            g.summonRidden("pig", new double[] {PARKED[0] + 4, PARKED[1], PARKED[2]});
            g.summonItem("far", FAR);
            s.ticks(40);
            g.leave("A");
            g.unforceAll();
            s.ticks(200);
            s.stop();
        }
        assertEquals(1, ((Integer) Universe.dataOf(Nbt.read(Universe.file(old))).get("Format")).intValue());
        assertEquals(4, ChunkFiles.entities(old).stream().mapToInt(e -> count(e)).sum(),
                "suite case: the things are in chunk files");
    }

    private static int count(Nbt.Compound entity) {
        int n = entity.containsKey("Tags") ? 1 : 0;
        if (entity.get("Passengers") instanceof Nbt.ListTag riders) {
            for (Object r : riders) {
                n += count((Nbt.Compound) r);
            }
        }
        return n;
    }

    private static Path copy(String name) {
        Path dir = Env.freshDir(name);
        Env.copyTree(old.resolve("world"), dir.resolve("world"));
        return dir;
    }

    private static void load(Game g) {
        g.forceload(PARKED[0], PARKED[2]);
        g.forceload(FAR[0], FAR[2]);
    }

    private static void assertOnce(Game g) {
        load(g);
        g.await("the things are there", 200, () -> TAGS.stream().allMatch(t -> g.tagged(t).size() >= 1));
        g.s.ticks(60);
        Nbt.Compound root = g.save();
        for (String tag : TAGS) {
            assertEquals(1, g.tagged(tag).size(), tag + " in the world");
            assertEquals(1, Universe.countTag(root, tag), tag + " in the universe file");
        }
        assertEquals(g.thing("pig").uuid(), g.thing("pigc").vehicle());
    }

    @Test
    void theWorldOpensAndEverythingIsThereOnce() {
        Path dir = copy("format1-open");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            assertEquals("none", g.craft(orbiting).get("position"));
            assertArrayEquals(new double[] {40, 64, 40}, g.craft(parked).numbers("position", 3), 1e-9);
            assertOnce(g);
            assertEquals(2, Universe.list(g.save(), "Craft").size());
            assertArrayEquals(PARKED, g.thing("near").pos(), 0.05);
            assertArrayEquals(FAR, g.thing("far").pos(), 0.05);
            g.join("A");
            g.settle(orbiting);
            g.assertSeated("A", orbiting, 0);
            g.unforceAll();
            s.ticks(400);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            assertOnce(new Game(s));
        }
    }

    @Test
    void killedBeforeBetweenAndAfterTheFirstWrites() throws InterruptedException {
        Random random = new Random(20261223);
        for (int round = 0; round < 10; round++) {
            Path dir = copy("format1-kill-" + round);
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                if (round > 0) {
                    load(g);
                    s.ticks(1 + random.nextInt(30));
                }
                if (round >= 2) {
                    s.console(round % 2 == 0 ? "save-all" : "save-all flush");
                    Thread.sleep(random.nextInt(round < 6 ? 60 : 400));
                }
                s.kill();
            }
            try (Server s = Server.start(dir)) {
                Game g = new Game(s);
                assertOnce(g);
                assertTrue(g.craft(parked).has("position"));
                s.kill();
            }
            try (Server s = Server.start(dir)) {
                assertOnce(new Game(s));
            }
        }
    }
}
