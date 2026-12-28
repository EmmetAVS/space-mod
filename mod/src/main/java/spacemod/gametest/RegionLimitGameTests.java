package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.server;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftPresence;
import spacemod.frames.AstroState;
import spacemod.gametest.RegionGameTests.Orbiters;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Coordinates;
import spacemod.region.Region;
import spacemod.space.SpaceDimension;
import spacemod.universe.Location;

/** Game tests for REGION-04 at its limits: time, distance, numbers and missing states. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionLimitGameTests {
    private static final Logger LOG = LogUtils.getLogger();

    // R3: under steady thrust the origin follows, but not more often than every 40 ticks.
    @GameTest(template = "empty", batch = "regionInterval40", timeoutTicks = 3000)
    public static void recentringKeepsItsInterval(GameTestHelper helper) {
        recentre(helper, 20, 40, 40, 330);
    }

    // R13: 64 blocks take about 30 ticks, so a shorter interval than that does not show itself.
    @GameTest(template = "empty", batch = "regionInterval10", timeoutTicks = 3000)
    public static void recentringKeepsAShorterInterval(GameTestHelper helper) {
        System.setProperty(INTERVAL, "10");
        recentre(helper, 25, 10, 25, 200);
    }

    @GameTest(template = "empty", batch = "regionInterval90", timeoutTicks = 3000)
    public static void recentringKeepsALongerInterval(GameTestHelper helper) {
        System.setProperty(INTERVAL, "90");
        recentre(helper, 26, 90, 90, 480);
    }

    /**
     * R11: chunks that are wanted again while they are being unloaded do not keep the server from
     * stopping, which works through its unloading without a time limit. In a batch of its own because
     * it has the dimension's chunk code tick several times in one tick. Waits at the pace of a real
     * server: 1200 ticks can be over in 0.4 s here, before the first chunk is made.
     */
    @GameTest(template = "empty", batch = "regionUnloading", timeoutTicks = 1200)
    public static void chunksWantedAgainDoNotHoldUpAStop(GameTestHelper helper) {
        ServerChunkCache chunks = TestSupport.space(helper).getChunkSource();
        ChunkPos first = new ChunkPos(2500, 2500);
        ChunkPos second = new ChunkPos(2505, 2500); // Needs chunks around it that the first had too.
        int limit = 1_000_000;
        int[] asked = {0};
        chunks.addRegionTicket(WANTED, first, 0, first);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    TestClient.awaitRealTick(helper);
                    check(helper, chunks.getChunkNow(first.x, first.z) != null, "not loaded");
                })
                .thenExecuteAfter(20, () -> {
                    chunks.removeRegionTicket(WANTED, first, 0, first);
                    // No time left in any of these: chunks are dropped, 200 at a time, and stay in the queue.
                    for (int i = 0; i < 4; i++) {
                        chunks.tick(() -> false, false);
                    }
                    check(helper, chunks.getChunkNow(first.x, first.z) == null, "the first chunk is still there");
                    chunks.addRegionTicket(WANTED, second, 0, second);
                    chunks.tick(() -> false, false);
                    // As a stop does, but it would have no limit. The second chunk needs this thread.
                    chunks.tick(() -> ++asked[0] < limit, false);
                    check(helper, asked[0] < limit, "unloading does not come to an end");
                })
                .thenWaitUntil(() -> {
                    TestClient.awaitRealTick(helper);
                    check(helper, chunks.getChunkNow(second.x, second.z) != null, "not loaded again");
                })
                .thenExecute(() -> chunks.removeRegionTicket(WANTED, second, 0, second))
                .thenWaitUntil(() -> {
                    TestClient.awaitRealTick(helper);
                    check(helper, !chunks.hasChunk(second.x, second.z), "not unloaded");
                })
                .thenSucceed();
    }

    private static final TicketType<ChunkPos> WANTED =
            TicketType.create("spacemod_test", Comparator.comparingLong(ChunkPos::toLong));

    private static final String INTERVAL = "spacemod.region.recentreTicks";

    /** @param usual about how many ticks there are between two if the chunks are there */
    private static void recentre(GameTestHelper helper, int number, int interval, int usual, int ticks) {
        Orbiters o = new Orbiters(helper, number);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        List<Long> times = new ArrayList<>();
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    System.clearProperty(INTERVAL); // The region has it now.
                    AstroState[] origin = {o.regions.regionOf(o.record(a)).origin().anchor()};
                    o.watch(() -> {
                        Region region = o.regions.regionOf(o.record(a));
                        if (region.origin().anchor() != origin[0]) {
                            origin[0] = region.origin().anchor();
                            times.add(o.now());
                        }
                        // 60 m/s² along the orbit: 64 blocks are covered in less than the interval.
                        o.push(a, 0, 0, -3);
                    });
                }))
                .thenIdle(ticks)
                .thenExecute(o.step(() -> {
                    // The first one waits for the distance, the others for the interval, and at 480 m/s
                    // chunks may come late.
                    check(helper, times.size() >= 4, "recentred only at " + times);
                    for (int i = 1; i < times.size(); i++) {
                        check(helper, times.get(i) - times.get(i - 1) >= interval * 50_000L, "recentred at " + times);
                    }
                    long mean = (times.getLast() - times.getFirst()) / (times.size() - 1) / 50_000;
                    check(helper, mean >= usual && mean < usual + 30, "recentred every " + mean + " ticks");
                    check(helper, o.seated(pilot[0], a), "the pilot fell out");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R1, R2: a craft without players joins one that has some, and is dropped again; and nothing
    // stays loaded when the last player has gone.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void anUnmannedCraftIsLeftBehind(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 21);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(0, 0, 60), Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        AstroState[] anchor = new AstroState[1];
        Region[] region = new Region[1];
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.until(() -> check(helper, o.seated(pilot[0], a)
                        && CraftPresence.loaded(o.record(b)) != null, "not both there")))
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(a)) == o.regions.regionOf(o.record(b)), "not one region");
                    o.push(b, 0, 0, 40);
                    anchor[0] = o.record(b).orbit().anchor();
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(o.record(b)) == null, "still together")))
                .thenExecute(o.step(() -> {
                    double gap = o.gap(a, b);
                    check(helper, gap > 240 && gap < 260, "dropped at a gap of " + gap);
                    check(helper, CraftPresence.loaded(o.record(b)) == null, "it still has an entity");
                    check(helper, o.record(b).orbit().anchor() == anchor[0], "its orbit was changed");
                    region[0] = o.regions.regionOf(o.record(a));
                    o.s.leave(pilot[0]);
                }))
                .thenWaitUntil(o.until(() -> {
                    // The cell is free, and another test's region may have it by now.
                    BlockPos centre = Coordinates.block(region[0].anchor());
                    check(helper, o.regions.regions().stream().anyMatch(r -> r != region[0]
                                    && r.cell().equals(region[0].cell()))
                            || !o.level.getChunkSource().hasChunk(centre.getX() >> 4, centre.getZ() >> 4),
                            "a chunk stays loaded");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R7: between two structures.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aVisitorBelongsToTheNearerStructure(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 22);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(0, 0, -200), Vector3.ZERO);
        UUID[] visitor = new UUID[1];
        ServerPlayer[] pilots = new ServerPlayer[2];
        Region[] built = new Region[2];
        double[] offset = new double[1];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    pilots[0] = o.pilot(a);
                    pilots[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilots[0], a) && o.seated(pilots[1], b),
                        "not seated")))
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 2; i++) {
                        built[i] = o.regions.regionOf(pilots[i]);
                        o.level.setBlockAndUpdate(BlockPos.containing(pilots[i].getVehicle().position().add(10, 0, 0)),
                                Blocks.STONE.defaultBlockState());
                    }
                    check(helper, built[0] != built[1] && built[0].structure() != null && built[1].structure() != null,
                            "not two structures");
                    visitor[0] = o.craft(new Vector3(10, 0, -60), Vector3.ZERO);
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(o.record(visitor[0])) != null, "alone")))
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(visitor[0])) == built[0], "with the farther one");
                    o.push(visitor[0], 0, 0, -10);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(visitor[0])) == built[1],
                        "not with the other")))
                .thenExecute(o.step(() -> {
                    offset[0] = o.gap(visitor[0], a) - o.gap(visitor[0], b);
                    check(helper, offset[0] > 14 && offset[0] < 20, "changed when nearer by " + offset[0]);
                }))
                // Both are linked to it all the while, and never become one.
                .thenIdle(40)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(pilots[0]) == built[0] && o.regions.regionOf(pilots[1]) == built[1],
                            "the structures' regions changed");
                    for (Region region : built) {
                        o.level.removeBlock(BlockPos.containing(region.anchor().x(), region.anchor().y(),
                                region.anchor().z()), false);
                    }
                }))
                .thenIdle(5)
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R3: below and above the blocks' limits.
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void heightHarmsNobody(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 23);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[3];
        List<Entity> things = new ArrayList<>();
        float[] health = new float[1];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    who[0] = o.pilot(a);
                    who[1] = o.player();
                    who[2] = o.player();
                    who[1].teleportTo(o.level, o.s.x, -900, o.s.z, 0, 0);
                    who[2].teleportTo(o.level, o.s.x, 3000, o.s.z, 0, 0);
                    who[1].setGameMode(GameType.SURVIVAL);
                    who[2].setGameMode(GameType.SURVIVAL);
                    health[0] = who[1].getHealth();
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    for (double y : new double[] {-900, -5000, 3000}) {
                        things.add(o.item(new Vec3(o.s.x + 6, y, o.s.z), 1));
                        things.add(o.add(EntityType.COW, new Vec3(o.s.x - 6, y, o.s.z)));
                    }
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenIdle(150)
                .thenExecute(o.step(() -> {
                    for (int i = 1; i < 3; i++) {
                        check(helper, who[i].isAlive() && who[i].getHealth() == health[0], "a player was harmed");
                        check(helper, Math.abs(who[i].getY() - (i == 1 ? -900 : 3000)) < 0.01, "a player moved");
                    }
                    for (Entity thing : things) {
                        check(helper, thing.isAlive() && o.copies(thing.getUUID()) == 1, thing + " is gone");
                    }
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R12.
    @GameTest(template = "empty", batch = "regionEntry", timeoutTicks = 4000)
    public static void whoHasNoStateStartsAtTheEntryPoint(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 24);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(0, 0, 40), Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[2];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    who[0] = o.pilot(a);
                    who[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a) && o.seated(who[1], b), "not seated")))
                .thenExecute(o.step(() -> o.record(a).setLocation(new Location.Orbiting(new CoastingOrbit(
                        new AstroState(BodyCatalog.EARTH, o.now(),
                                new StateVector(new Vector3(9e6, 0, 0), new Vector3(100, 0, 0))), Bodies.CATALOG)))))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(a)) == null && CraftPresence.loaded(o.record(a)) == null,
                            "the craft is somewhere");
                    check(helper, !who[0].isPassenger() && who[0].isAlive() && o.record(a).aboard().isEmpty()
                            && who[0].level() == o.level && who[0].position().distanceTo(SpaceDimension.ENTRY) < 0.01,
                            "the pilot is at " + who[0].position());
                    check(helper, o.regions.regionOf(who[0]) == null, "the pilot has a region");
                    check(helper, o.seated(who[1], b) && o.regions.regionOf(who[1]) != null, "the other is not fine");
                    o.s.ok(o.s.operator(), "orbit " + a + " earth circular 2400 10");
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> check(helper,
                        o.record(a).orbit().stateAt(o.now()) instanceof CoastingOrbit.At, "it cannot be placed again")))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R4, in the view distances that the spec names. Each in a batch of its own, as the view distance
    // is the server's.
    @GameTest(template = "empty", batch = "regionView2", timeoutTicks = 1500)
    public static void unseenAtViewDistance2(GameTestHelper helper) {
        meetUnseen(helper, 30, 2);
    }

    @GameTest(template = "empty", batch = "regionView5", timeoutTicks = 1500)
    public static void unseenAtViewDistance5(GameTestHelper helper) {
        meetUnseen(helper, 31, 5);
    }

    @GameTest(template = "empty", batch = "regionView10", timeoutTicks = 1500)
    public static void unseenAtViewDistance10(GameTestHelper helper) {
        meetUnseen(helper, 32, 10);
    }

    @GameTest(template = "empty", batch = "regionView32", timeoutTicks = 1500)
    public static void unseenAtViewDistance32(GameTestHelper helper) {
        meetUnseen(helper, 33, 32);
    }

    private static void meetUnseen(GameTestHelper helper, int number, int view) {
        Orbiters o = new Orbiters(helper, number);
        PlayerList list = server(helper).getPlayerList();
        int before = list.getViewDistance();
        list.setViewDistance(view);
        double merge = Math.max(16 * view + 32, 96);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(0, 0, -(merge + 25)), Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[4];
        List<Entity> things = new ArrayList<>();
        List<Set<Integer>> seen = new ArrayList<>();
        Vec3[] from = new Vec3[1];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    who[0] = o.pilot(a);
                    who[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a) && o.seated(who[1], b), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 beside = o.entity(b).position();
                    who[2] = o.player();
                    who[2].teleportTo(o.level, beside.x + 10, beside.y, beside.z, 0, 0);
                    things.add(o.item(beside.add(-9, 0, 0), 3));
                    things.add(o.add(EntityType.COW, beside.add(0, 8, 0)));
                    things.add(o.add(EntityType.CHICKEN, beside.add(0, 9, 0)));
                    things.get(2).startRiding(things.get(1), true);
                    Vec3 besideA = o.entity(a).position();
                    who[3] = o.player();
                    who[3].teleportTo(o.level, besideA.x + 10, besideA.y, besideA.z, 0, 0);
                }))
                .thenWaitUntil(o.until(() -> {
                    TestClient pilot = TestClient.of(who[1]);
                    pilot.read();
                    check(helper, things.stream().allMatch(thing -> pilot.visible.contains(thing.getId()))
                            && pilot.visible.contains(who[2].getId()), "B does not see what is beside it");
                    TestClient floating = TestClient.of(who[2]);
                    floating.read();
                    check(helper, floating.visible.contains(o.entity(b).getId())
                            && floating.visible.contains(who[1].getId()), "nor is it seen");
                }))
                .thenExecute(o.step(() -> {
                    // All of them, as nothing says how many of these ticks the chunks take to load.
                    o.push(b, 0, 0, 8);
                    TestClient.of(who[2]).velocity = new Vec3(0, 0, 0.4);
                    things.get(0).setDeltaMovement(0, 0, 0.4);
                    things.get(1).setDeltaMovement(0, 0, 0.4);
                    from[0] = who[1].position();
                    for (ServerPlayer player : who) {
                        TestClient.of(player).read();
                        TestClient.of(player).forgetRemoved();
                        seen.add(new HashSet<>(TestClient.of(player).visible));
                    }
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper,
                        o.regions.regionOf(o.record(a)) == o.regions.regionOf(o.record(b)), "not together")))
                .thenIdle(10)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(who[2]) == o.regions.regionOf(who[3]), "someone is left out");
                    check(helper, who[1].position().distanceTo(from[0]) > 1000 || who[0].position()
                            .distanceTo(from[0]) < 1000, "nobody was moved");
                    for (int i = 0; i < who.length; i++) {
                        List<Integer> gone = TestClient.of(who[i]).removed;
                        check(helper, gone.stream().noneMatch(seen.get(i)::contains),
                                "player " + i + " was told to forget " + TestClient.of(who[i]).how);
                    }
                }))
                .thenExecute(o.step(o::close))
                .thenExecute(() -> list.setViewDistance(before))
                .thenSucceed();
    }

    // R4: eight craft and eight players at view distance 10.
    @GameTest(template = "empty", batch = "regionMany", timeoutTicks = 8000)
    public static void eightCraftMoveWithinATick(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 40);
        PlayerList list = server(helper).getPlayerList();
        int before = list.getViewDistance();
        list.setViewDistance(10);
        List<UUID> craft = new ArrayList<>();
        List<ServerPlayer> who = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            craft.add(o.craft(new Vector3(i % 4 * 20, 0, i < 4 ? 0 : -220), Vector3.ZERO));
        }
        long[] began = new long[1];
        double[] slowest = new double[2];
        Region[] in = new Region[1];
        Consumer<ServerTickEvent.Pre> pre = event -> began[0] = System.nanoTime();
        // The ticks with a transfer apart from the others, in which chunks load and the test waits.
        Runnable post = () -> {
            double took = (System.nanoTime() - began[0]) / 1e6;
            Region now = o.regions.regionOf(who.get(4));
            Region other = o.regions.regionOf(who.get(0));
            int kind = in[0] == now && slowest[0] > 0 || now != other ? 1 : 0;
            in[0] = now;
            slowest[kind] = Math.max(slowest[kind], took);
        };
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ServerTickEvent.Pre.class, pre);
                    craft.forEach(id -> who.add(o.pilot(id)));
                }))
                .thenWaitUntil(o.slowlyUntil(() -> {
                    for (int i = 0; i < 8; i++) {
                        check(helper, o.seated(who.get(i), craft.get(i)), "not seated");
                    }
                }))
                .thenIdle(100)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(who.get(0)) != o.regions.regionOf(who.get(4)), "one region already");
                    for (int i = 4; i < 8; i++) {
                        o.push(craft.get(i), 0, 0, 10);
                    }
                    TestClient.watch(post);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper,
                        o.regions.playersOf(o.regions.regionOf(who.get(0))).size() == 8, "not together")))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    TestClient.unwatch(post);
                    NeoForge.EVENT_BUS.unregister(pre);
                    LOG.info("The tick that brought eight craft and players together took {} ms, the slowest other {} ms",
                            slowest[0], slowest[1]);
                    check(helper, slowest[0] > 0 && slowest[0] <= 100, "the transfer's tick took " + slowest[0] + " ms");
                }))
                .thenExecute(o.step(o::close))
                .thenExecute(() -> list.setViewDistance(before))
                .thenSucceed();
    }

    // R4: in a frozen game. Game tests stand still then too, so the end of each tick drives it.
    @GameTest(template = "empty", batch = "regionFrozen", timeoutTicks = 4000)
    public static void transfersWorkInAFrozenGame(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 41);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(0, 0, -2000), Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[2];
        String[] result = new String[1];
        int[] ticks = new int[1];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    who[0] = o.pilot(a);
                    who[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a) && o.seated(who[1], b), "not seated")))
                .thenExecute(o.step(() -> {
                    server(helper).tickRateManager().setFrozen(true);
                    o.record(b).setLocation(new Location.Orbiting(new CoastingOrbit(
                            o.state(new Vector3(0, 0, -50), Vector3.ZERO), Bodies.CATALOG)));
                    o.watch(() -> {
                        boolean together = o.regions.regionOf(who[0]) == o.regions.regionOf(who[1])
                                && Math.abs(who[0].getVehicle().position()
                                        .distanceTo(who[1].getVehicle().position()) - 50) < 0.01;
                        if (result[0] == null && (together || ++ticks[0] > 3000)) {
                            result[0] = together ? "fine" : "not together after " + ticks[0] + " ticks";
                            server(helper).tickRateManager().setFrozen(false);
                        }
                    });
                }))
                .thenWaitUntil(o.until(() -> check(helper, result[0] != null, "still frozen")))
                .thenExecute(o.step(() -> {
                    check(helper, result[0].equals("fine"), result[0]);
                    check(helper, o.seated(who[0], a) && o.seated(who[1], b), "someone lost their seat");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    private RegionLimitGameTests() {}
}
