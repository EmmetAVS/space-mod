package region01.gametest;

import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import region01.Region;
import region01.RegionManager;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/** Game tests of spec R2 and R3. Each region test has its own patch of space. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionGameTests {
    private static final String BATCH = "region01";

    /** The truth, computed here: {@code A + M (r − r_O)} with {@code M (X, Y, Z) = (X, Z, −Y)}. */
    private static Vec3 expected(Scene s, Region region, CraftEntity craft, long t) {
        Vector3 origin = s.regions().origin(region, t).orElseThrow().state().position();
        Vector3 d = craft.astroState(t).orElseThrow().state().position().minus(origin);
        return s.anchor.add(d.x(), d.z(), -d.y());
    }

    private static long now(Scene s) {
        return WorldClock.of(s.server).micros();
    }

    // Test steps run after the levels have ticked and before the clock advances.
    private static long positioned(Scene s) {
        return now(s);
    }

    private static void checkMapped(Scene s, Region region, CraftEntity... members) {
        for (CraftEntity craft : members) {
            double error = craft.position().distanceTo(expected(s, region, craft, positioned(s)));
            s.check(error <= 0.001, "mapping error " + error + " m for " + craft.shortId());
        }
    }

    private static void checkInSeat(Scene s, CraftEntity craft, ServerPlayer player, int seat) {
        s.check(player.getVehicle() == craft && craft.seatOf(player) == seat, "not in the seat");
        Vec eye = craft.pose().toWorld(CraftDesign.eye(seat));
        double off = player.getEyePosition().distanceTo(new Vec3(eye.x(), eye.y(), eye.z()));
        s.check(off <= 0.01, "eyes " + off + " m from the seat's eye point");
    }

    // The first-person flicker of the R5 session: a frame is drawn anywhere between the two places.
    @GameTest(template = "empty", batch = BATCH)
    public static void cullingBoxCoversBothEndsOfATick(GameTestHelper helper) {
        CraftEntity craft = CraftEntities.CRAFT.get().create(helper.getLevel());
        craft.setPos(100, 100, 100);
        craft.setOldPosAndRot();
        AABB before = craft.getBoundingBoxForCulling();
        craft.setPos(115, 100, 100);
        AABB box = craft.getBoundingBoxForCulling();
        helper.assertTrue(box.minX <= before.minX + 1e-6 && box.maxX >= before.maxX + 15 - 1e-6,
                "the box " + box + " misses part of the move from " + before);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void pairMapsTrueRelativePositions(GameTestHelper helper) {
        Scene s = new Scene(helper, 1);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        ServerPlayer[] p = new ServerPlayer[1];
        var sequence = s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
            p[0] = s.player(0, 4, 0);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("pair");
            s.command("region01 scenario pair pair " + c[0].craftId() + " " + c[1].craftId());
            s.check(c[0].board(p[0], 0) == null, "could not sit");
        }).thenIdle(2);
        for (int i = 0; i < 40; i++) {
            sequence = sequence.thenExecuteAfter(1, () -> {
                checkMapped(s, r[0], c);
                checkInSeat(s, c[0], p[0], 0);
            });
        }
        sequence.thenExecute(() -> {
            // B trails A by 50 m, along native +z at the start (A flies towards -z).
            Vec3 d = c[1].position().subtract(c[0].position());
            s.check(Math.abs(d.length() - 50) < 0.001, "separation " + d.length());
            s.check(d.z > 49.9 && Math.abs(d.y) < 0.001, "direction " + d);
            s.check(r[0].largestError() <= 0.001, "largest error " + r[0].largestError());
            s.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void followingAMemberKeepsItAtTheAnchor(GameTestHelper helper) {
        Scene s = new Scene(helper, 2);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("follow");
            s.command("region01 scenario pair follow " + c[0].craftId() + " " + c[1].craftId());
            s.command("region01 origin follow follow " + c[0].craftId());
        }).thenIdle(20).thenExecute(() -> {
            s.check(c[0].position().distanceTo(s.anchor) <= 0.001, "followed member at " + c[0].position());
            double apart = c[1].position().distanceTo(c[0].position());
            s.check(Math.abs(apart - 50) < 0.001, "separation " + apart);
            checkMapped(s, r[0], c);
            s.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void kickMovesTheCraftAtTheKickedSpeed(GameTestHelper helper) {
        Scene s = new Scene(helper, 3);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        Vec3[] from = new Vec3[2];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("kick");
            s.command("region01 scenario kick kick " + c[0].craftId() + " " + c[1].craftId());
        }).thenIdle(2).thenExecute(() -> s.command("region01 kick " + c[1].craftId() + " 10 0 0"))
                .thenIdle(2).thenExecute(() -> {
                    from[0] = c[0].position();
                    from[1] = c[1].position();
                }).thenIdle(40).thenExecute(() -> {
                    // 40 ticks are 2 s. The pair's own motion is about 0.06 m/s.
                    Vec3 moved = c[1].position().subtract(from[1]).subtract(c[0].position().subtract(from[0]));
                    s.check(Math.abs(moved.x - 20) < 0.3 && Math.abs(moved.y) < 0.3 && Math.abs(moved.z) < 0.3,
                            "kicked craft moved " + moved);
                    checkMapped(s, r[0], c);
                    s.close();
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void aSecondRegionFarAwayLeavesTheFirstAlone(GameTestHelper helper) {
        Scene first = new Scene(helper, 4);
        Scene second = new Scene(helper, first.anchor.add(100_000, 0, 100_000), 6);
        CraftEntity[] c = new CraftEntity[3];
        Region[] r = new Region[2];
        first.start().thenExecute(() -> {
            c[0] = first.spawn(0, 0, -25);
            c[1] = first.spawn(0, 0, 25);
            second.start();
        }).thenWaitUntil(() -> first.check(second.level.isPositionEntityTicking(
                net.minecraft.core.BlockPos.containing(second.anchor)), "second area not ticking"))
                .thenExecute(() -> c[2] = second.spawn(3, 0, 0))
                .thenWaitUntil(() -> {
                    first.craftTicking();
                    second.craftTicking();
                }).thenExecute(() -> {
                    r[0] = first.region("first");
                    first.command("region01 scenario pair first " + c[0].craftId() + " " + c[1].craftId());
                    r[1] = second.region("second");
                    second.command("spacemod craft orbit " + c[2].craftId() + " earth circular 500");
                    second.command("region01 add second " + c[2].craftId());
                }).thenIdle(20).thenExecute(() -> {
                    checkMapped(first, r[0], c[0], c[1]);
                    checkMapped(second, r[1], c[2]);
                    first.check(c[2].position().distanceTo(second.anchor) < 0.001, "lone member " + c[2].position());
                    first.check(r[0].memberIds().size() == 2 && !r[0].memberIds().contains(c[2].craftId().toString()),
                            "membership changed");
                    first.check(c[0].position().distanceTo(first.anchor) < 30, "first region moved");
                    second.close();
                    first.close();
                }).thenSucceed();
    }

    private record Before(AstroState a, AstroState b, Vec3 difference, Vec3 floating, Vec3 craft) {}

    /** Members 40 m from the anchor, one player seated and one floating; then one recentring. */
    private static void recentring(GameTestHelper helper, int number, String command, String kind) {
        Scene s = new Scene(helper, number);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        ServerPlayer[] p = new ServerPlayer[2];
        Before[] before = new Before[1];
        String name = "recentre" + number;
        var sequence = s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
            p[0] = s.player(0, 4, 0);
            p[1] = s.player(8, 4, 8);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region(name);
            s.command("region01 scenario pair " + name + " " + c[0].craftId() + " " + c[1].craftId());
            s.check(c[0].board(p[0], 0) == null, "could not sit");
        }).thenIdle(2)
                // Away from the anchor, with everything shifted, so there is something to recentre.
                .thenExecute(() -> s.command("region01 recentre " + name + " shift 40 0 0"))
                .thenIdle(3).thenExecute(() -> {
                    long t = positioned(s);
                    before[0] = new Before(c[0].astroState(t).orElseThrow(), c[1].astroState(t).orElseThrow(),
                            c[1].position().subtract(c[0].position()), p[1].position(), c[0].position());
                    s.check(Math.abs(before[0].craft().x - s.anchor.x - 40) < 0.5, "not shifted " + before[0].craft());
                    s.command("region01 recentre " + name + " " + command);
                }).thenIdle(2).thenExecute(() -> {
                    Region.Result last = r[0].last();
                    s.check(last.statesIdentical(), "astronomical states changed");
                    s.check(last.pairwiseChange() <= 0.001, "pairwise change " + last.pairwiseChange());
                    s.check(last.seatsSame(), "seats changed");
                    long t = before[0].a().t();
                    s.check(c[0].astroState(t).orElseThrow().equals(before[0].a())
                            && c[1].astroState(t).orElseThrow().equals(before[0].b()), "orbits changed");
                    checkInSeat(s, c[0], p[0], 0);
                    checkMapped(s, r[0], c);
                    Vec3 floated = p[1].position().subtract(before[0].floating());
                    Vec3 moved = c[0].position().subtract(before[0].craft());
                    if (kind.equals("jump")) {
                        s.check(last.shift().norm() > 30, "no jump: " + last.shift().norm());
                        Vec3 shift = new Vec3(last.shift().x(), last.shift().y(), last.shift().z());
                        s.check(floated.distanceTo(shift) < 0.001, "floating player moved " + floated + " not " + shift);
                        s.check(moved.distanceTo(shift) < 0.5, "craft moved " + moved + " not " + shift);
                        s.check(Math.abs(c[0].getX() - s.anchor.x) < 26, "not back at the anchor " + c[0].position());
                    } else {
                        s.check(last.shift().norm() == 0, "a drift jumped");
                        s.check(floated.length() < 0.001, "floating player moved " + floated);
                        // At most the two ticks of drifting at 20 m/s, towards the anchor.
                        s.check(moved.x <= 0 && moved.length() < 2.1, "craft jumped " + moved);
                        s.check(r[0].drifting(), "not drifting");
                    }
                    s.check(r[0].largestError() <= 0.001, "largest error " + r[0].largestError());
                });
        if (kind.equals("drift")) {
            // 40 blocks at 20 m/s: about two seconds, then the drift stops by itself near the anchor.
            sequence = sequence.thenWaitUntil(() -> s.check(!r[0].drifting(), "still drifting")).thenIdle(20)
                    .thenExecute(() -> {
                        Vec3 mean = c[0].position().add(c[1].position()).scale(0.5);
                        s.check(mean.distanceTo(s.anchor) < 6, "drift ended " + mean.distanceTo(s.anchor) + " away");
                        checkMapped(s, r[0], c);
                        checkInSeat(s, c[0], p[0], 0);
                    });
        }
        sequence.thenExecute(s::close).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void jumpRecentring(GameTestHelper helper) {
        recentring(helper, 5, "jump", "jump");
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void coordinatedRecentring(GameTestHelper helper) {
        recentring(helper, 6, "coordinated", "jump");
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void driftRecentring(GameTestHelper helper) {
        recentring(helper, 7, "drift 20", "drift");
    }

    /** A jump longer than the region's radius and back: a floating player goes both ways. */
    @GameTest(template = "empty", batch = "region01long", timeoutTicks = 20000)
    public static void floatingPlayerComesBackFromALongJump(GameTestHelper helper) {
        Scene s = new Scene(helper, 10);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        ServerPlayer[] p = new ServerPlayer[1];
        Vec3[] beside = new Vec3[1];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
            p[0] = s.player(6, 1, -22);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("long");
            s.command("region01 scenario pair long " + c[0].craftId() + " " + c[1].craftId());
        }).thenIdle(2).thenExecute(() -> {
            beside[0] = p[0].position().subtract(c[0].position());
            s.command("region01 recentre long shift 1024 0 0");
        }).thenIdle(3).thenExecute(() -> s.command("region01 recentre long shift -1024 0 0"))
                .thenIdle(3).thenExecute(() -> {
                    for (CraftEntity craft : c) {
                        s.check(!craft.isRemoved() && s.level.getEntity(craft.getUUID()) == craft,
                                "craft gone: " + craft.getRemovalReason());
                    }
                    checkMapped(s, r[0], c);
                    Vec3 now = p[0].position().subtract(c[0].position());
                    s.check(now.distanceTo(beside[0]) < 0.5, "was beside the craft at " + beside[0] + ", now " + now);
                    s.close();
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void automaticRecentringWhenTheMeanStrays(GameTestHelper helper) {
        Scene s = new Scene(helper, 8);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("auto");
            s.command("region01 scenario pair auto " + c[0].craftId() + " " + c[1].craftId());
            s.command("region01 auto auto jump 30 30");
            s.command("region01 recentre auto shift 0 0 20");
        }).thenIdle(30).thenExecute(() -> {
            // 20 blocks is within the limit, 40 is not.
            s.check(Math.abs(c[0].getZ() - s.anchor.z + 25 - 20) < 0.5, "recentred too soon " + c[0].position());
            s.command("region01 recentre auto shift 0 0 20");
        }).thenIdle(30).thenExecute(() -> {
            s.check(r[0].last().cause().equals("auto-jump"), "last recentring: " + r[0].last().cause());
            Vec3 mean = c[0].position().add(c[1].position()).scale(0.5);
            s.check(mean.distanceTo(s.anchor) < 1, "mean " + mean.distanceTo(s.anchor) + " from the anchor");
            checkMapped(s, r[0], c);
            s.close();
        }).thenSucceed();
    }

    /**
     * The clock stands still: members stay where they are. The GameTest ticker stops while the game
     * is frozen, so a tick listener drives the frozen part.
     */
    @GameTest(template = "empty", batch = "region01freeze", timeoutTicks = 20000)
    public static void frozenTimeMovesNothing(GameTestHelper helper) {
        Scene s = new Scene(helper, 9);
        CraftEntity[] c = new CraftEntity[2];
        ServerPlayer[] p = new ServerPlayer[1];
        Vec3[] moved = new Vec3[1];
        boolean[] finished = {false};
        Consumer<ServerTickEvent.Pre> driver = new Consumer<>() {
            private Vec3 at;
            private int tick;

            @Override
            public void accept(ServerTickEvent.Pre event) {
                tick++;
                if (tick == 5) {
                    at = c[0].position();
                } else if (tick == 45) {
                    moved[0] = c[0].position().subtract(at);
                    NeoForge.EVENT_BUS.unregister(this);
                    s.server.tickRateManager().setFrozen(false);
                    finished[0] = true;
                }
            }
        };
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
            p[0] = s.player(0, 4, 0);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            s.region("frozen");
            s.command("region01 scenario cross frozen " + c[0].craftId() + " " + c[1].craftId());
            s.check(c[0].board(p[0], 0) == null, "could not sit");
        }).thenIdle(5).thenExecute(() -> {
            s.command("tick freeze");
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, driver);
        }).thenWaitUntil(() -> s.check(finished[0], "still frozen")).thenExecute(() -> {
            s.check(moved[0].length() == 0, "moved while frozen " + moved[0]);
            checkInSeat(s, c[0], p[0], 0);
            s.close();
        }).thenSucceed();
    }
}
