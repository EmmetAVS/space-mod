package veh01.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import veh01.CraftBlocks;
import veh01.CraftCommands;
import veh01.CraftEntity;
import veh01.CraftMotion;
import veh01.CraftPose;
import veh01.HullGenerator;
import veh01.Veh01;

@GameTestHolder(Veh01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CraftGameTests {
    private static final double EPSILON = 1e-6;

    /** Builds and captures a hull well above the test's own plot; {@code height} keeps tests apart. */
    static CraftEntity hull(GameTestHelper helper, int count, int height) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, height, 0));
        try {
            BlockPos[] box = CraftCommands.build(helper.getLevel(), origin, count);
            return CraftCommands.capture(helper.getLevel(), box[0], box[1], height);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            helper.fail(message);
        }
    }

    private static void near(GameTestHelper helper, Vector3d actual, double x, double y, double z, String what) {
        check(helper, actual.distance(x, y, z) < EPSILON, what + " is " + actual + ", expected " + x + " " + y + " " + z);
    }

    private static List<ArmorStand> riders(GameTestHelper helper, CraftEntity craft, int count) {
        List<ArmorStand> riders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, helper.getLevel());
            stand.setPos(craft.getX(), craft.getY(), craft.getZ());
            helper.getLevel().addFreshEntity(stand);
            riders.add(stand);
        }
        return riders;
    }

    private static void sameBlocks(GameTestHelper helper, CraftBlocks blocks, Map<BlockPos, BlockState> expected) {
        check(helper, blocks.count() == expected.size(), "Block count " + blocks.count() + ", expected " + expected.size());
        expected.forEach((p, state) -> check(helper, blocks.state(p.getX(), p.getY(), p.getZ()) == state,
                "State at " + p + " is " + blocks.state(p.getX(), p.getY(), p.getZ()) + ", expected " + state));
    }

    private static void cleanUp(CraftEntity craft, List<? extends Entity> riders) {
        riders.forEach(Entity::discard);
        craft.discard();
    }

    @GameTest(template = "empty")
    public static void captureKeepsBlocksAndLeavesAir(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 10);
        sameBlocks(helper, craft.blocks(), HullGenerator.hull(200));
        check(helper, craft.blocks().count() == 200, "Not 200 blocks");
        check(helper, craft.seatCount() == 4, "Seats: " + craft.seatCount());
        check(helper, craft.blocks().seats().getFirst().equals(new BlockPos(2, 2, 8)), "Pilot seat is not frontmost");
        BlockPos origin = helper.absolutePos(new BlockPos(0, 10, 0));
        BlockPos.betweenClosed(origin, origin.offset(4, 4, 9)).forEach(
                p -> check(helper, helper.getLevel().getBlockState(p).isAir(), "Block left at " + p));
        near(helper, new Vector3d(craft.getX(), craft.getY(), craft.getZ()),
                origin.getX() + 2.5, origin.getY() + 2.5, origin.getZ() + 5, "Craft position");
        cleanUp(craft, List.of());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void allSizesHaveTheirCount(GameTestHelper helper) {
        for (int size : new int[] {200, 2000, 10000, 50000}) {
            check(helper, HullGenerator.hull(size).size() == size, "Hull " + size + " is wrong");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void spawnDataAndSavingKeepTheCraft(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 20);
        craft.orient(CraftPose.orientation(30, 10, 5));
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        craft.writeSpawnData(buffer);
        CraftEntity received = new CraftEntity(Veh01.CRAFT.get(), helper.getLevel());
        received.readSpawnData(buffer);
        check(helper, buffer.readableBytes() == 0, "Spawn data left over");
        check(helper, received.number() == craft.number(), "Number lost");
        sameBlocks(helper, received.blocks(), HullGenerator.hull(200));
        check(helper, received.rotation(1).equals(craft.rotation(1), 1e-12), "Rotation lost");

        CompoundTag saved = new CompoundTag();
        check(helper, craft.saveAsPassenger(saved), "Craft was not saved");
        CraftEntity loaded = new CraftEntity(Veh01.CRAFT.get(), helper.getLevel());
        loaded.load(saved);
        check(helper, loaded.number() == craft.number(), "Number not saved");
        sameBlocks(helper, loaded.blocks(), HullGenerator.hull(200));
        check(helper, loaded.rotation(1).equals(craft.rotation(1), 1e-9), "Rotation not saved");
        cleanUp(craft, List.of());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void seatsAreLimitedAndKeepTheirNumbers(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 30);
        List<ArmorStand> riders = riders(helper, craft, 5);
        for (int seat = 0; seat < 4; seat++) {
            check(helper, craft.board(riders.get(seat), seat), "Could not board seat " + seat);
        }
        ArmorStand fifth = riders.get(4);
        for (int seat = 0; seat < 5; seat++) {
            check(helper, !craft.board(fifth, seat), "A fifth rider got seat " + seat);
        }
        check(helper, !fifth.startRiding(craft), "A fifth rider mounted without a seat");
        check(helper, craft.getPassengers().size() == 4, "Riders: " + craft.getPassengers().size());

        riders.get(1).stopRiding();
        check(helper, craft.seatOf(riders.get(1)) == -1, "Seat not freed");
        check(helper, craft.seatOf(riders.get(2)) == 2 && craft.seatOf(riders.get(3)) == 3, "Seat numbers moved");
        check(helper, craft.board(fifth, 1), "Freed seat refused");
        check(helper, craft.seatOf(fifth) == 1, "Wrong seat");
        fifth.stopRiding();
        check(helper, craft.board(riders.get(1), 1), "Could not take a seat again at once");
        cleanUp(craft, riders);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void motionFollowsTheDescription(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 40);
        Vector3d start = new Vector3d(craft.getX(), craft.getY(), craft.getZ());
        craft.setVelocity(new Vector3d(4, 1, -2));
        craft.setSpin(new Vector3d(1, 1, 0), 30);
        for (int i = 0; i < 40; i++) {
            craft.tick();
        }
        // 40 ticks are 2 seconds: 60 degrees about the normalised axis.
        Quaterniond turned = new Quaterniond().fromAxisAngleDeg(new Vector3d(1, 1, 0).normalize(), 60);
        near(helper, new Vector3d(craft.getX(), craft.getY(), craft.getZ()),
                start.x + 8, start.y + 2, start.z - 4, "Position");
        check(helper, craft.rotation(1).equals(turned, 1e-9), "Rotation is " + craft.rotation(1) + ", expected " + turned);

        CraftMotion motion = craft.motion();
        check(helper, motion.positionAt(40).equals(new Vector3d(start).add(8, 2, -4), EPSILON), "Formula differs");
        check(helper, CraftMotion.fromTag(motion.toTag()).rotationAt(40).equals(turned, 1e-9), "Tag loses motion");

        // Stopping re-anchors where the craft is.
        craft.stopMoving();
        craft.tick();
        near(helper, new Vector3d(craft.getX(), craft.getY(), craft.getZ()),
                start.x + 8, start.y + 2, start.z - 4, "Position after stopping");
        cleanUp(craft, List.of());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void demoEndsWhereItStarted(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 50);
        Vector3d start = new Vector3d(craft.getX(), craft.getY(), craft.getZ());
        craft.startDemo();
        double furthest = 0;
        for (int i = 0; i < 1201; i++) {
            craft.tick();
            furthest = Math.max(furthest, craft.getX() - start.x);
        }
        check(helper, !craft.demoRunning(), "Demo still running");
        check(helper, Math.abs(furthest - 400) < 2.1, "Went " + furthest + " m, expected 400");
        near(helper, new Vector3d(craft.getX(), craft.getY(), craft.getZ()), start.x, start.y, start.z, "End position");
        check(helper, craft.rotation(1).equals(new Quaterniond(), 1e-9), "End rotation " + craft.rotation(1));
        cleanUp(craft, List.of());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void workedExample(GameTestHelper helper) {
        CraftPose pose = new CraftPose(new Vector3d(0, 100, 0), new Quaterniond().rotationY(Math.PI / 2),
                new Vector3d(2.5, 2.5, 5));
        // A local offset (x, y, z) maps to (z, y, -x).
        near(helper, pose.toWorld(2.5 + 1, 2.5 + 2, 5 + 3), 3, 102, -1, "Offset 1 2 3");
        Vector3d eye = pose.toWorld(2.5, 1.5, 8.5);
        near(helper, eye, 3.5, 99, 0, "Seat eye");
        near(helper, new Vector3d(eye.x, eye.y - 1.62, eye.z), 3.5, 97.38, 0, "Rider feet");
        near(helper, pose.toLocal(3.5, 99, 0), 2.5, 1.5, 8.5, "Inverse");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void riderEyesStayOnTheSeat(GameTestHelper helper) {
        CraftEntity craft = hull(helper, 200, 60);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        check(helper, craft.board(player, 2), "Could not board");
        craft.setSpin(new Vector3d(1, 2, 3), 45);
        craft.setVelocity(new Vector3d(10, 0, 0));
        for (int i = 0; i < 25; i++) {
            craft.tick();
            craft.positionRider(player);
            Vector3d eye = craft.pose().toWorld(craft.blocks().seatEye(2));
            near(helper, new Vector3d(player.getX(), player.getEyeY(), player.getZ()), eye.x, eye.y, eye.z, "Eye");
        }
        player.stopRiding();
        check(helper, player.getY() > craft.getBoundingBoxForCulling().maxY, "Dismounted inside the craft");
        cleanUp(craft, List.of(player));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraAnglesCombineCraftAndLook(GameTestHelper helper) {
        float[] plain = CraftPose.cameraAngles(new Quaterniond(), 40, -25);
        check(helper, Math.abs(plain[0] - 40) < 1e-3 && Math.abs(plain[1] + 25) < 1e-3 && Math.abs(plain[2]) < 1e-3,
                "Level craft changes the look: " + plain[0] + " " + plain[1] + " " + plain[2]);
        for (int i = 0; i < 200; i++) {
            Quaterniond craft = CraftPose.orientation(i * 37 % 360, i * 53 % 180 - 90, i * 71 % 360);
            float yaw = i * 29 % 360 - 180;
            float pitch = i * 17 % 179 - 89;
            float[] angles = CraftPose.cameraAngles(craft, yaw, pitch);
            Quaterniond camera = new Quaterniond().rotationYXZ(Math.PI - Math.toRadians(angles[0]),
                    -Math.toRadians(angles[1]), -Math.toRadians(angles[2]));
            Quaterniond expected = new Quaterniond(craft).mul(new Quaterniond()
                    .rotationYXZ(Math.PI - Math.toRadians(yaw), -Math.toRadians(pitch), 0));
            check(helper, Math.abs(camera.dot(expected)) > 1 - 1e-6, "Camera differs for case " + i);
        }
        // Forward and the craft's turn: a craft yawed by 90 turns a straight-ahead look to yaw 90.
        float[] turned = CraftPose.cameraAngles(CraftPose.orientation(90, 0, 0), 0, 0);
        check(helper, Math.abs(turned[0] - 90) < 1e-3, "Yaw " + turned[0]);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lookingStraightUpOrDownDoesNotShakeTheView(GameTestHelper helper) {
        // The game clamps pitch to exactly +-90. There the angles must follow the look smoothly:
        // yaw changes by what the look changed, roll stays 0, and the view is the one asked for.
        for (Quaterniond craft : new Quaterniond[] {new Quaterniond(), CraftPose.orientation(25, 0, 0),
                CraftPose.orientation(-140, 0, 0)}) {
            for (float pitch : new float[] {90f, -90f, 89.9999999f, -89.99999999f}) {
                float previous = Float.NaN;
                for (int i = 0; i < 720; i++) {
                    float yaw = -180 + i * 0.5f;
                    float[] angles = CraftPose.cameraAngles(craft, yaw, pitch);
                    Quaterniond camera = new Quaterniond().rotationYXZ(Math.PI - Math.toRadians(angles[0]),
                            -Math.toRadians(angles[1]), -Math.toRadians(angles[2]));
                    Quaterniond expected = new Quaterniond(craft).mul(new Quaterniond()
                            .rotationYXZ(Math.PI - Math.toRadians(yaw), -Math.toRadians(pitch), 0));
                    check(helper, Math.abs(camera.dot(expected)) > 1 - 1e-9,
                            "View differs at pitch " + pitch + " yaw " + yaw);
                    check(helper, Math.abs(angles[2]) < 1e-3, "Roll " + angles[2] + " at pitch " + pitch);
                    if (!Float.isNaN(previous)) {
                        float step = Math.abs(((angles[0] - previous + 540) % 360) - 180);
                        check(helper, Math.abs(step - 0.5f) < 1e-2,
                                "Yaw jumped by " + step + " for a 0.5 degree look change at pitch " + pitch);
                    }
                    previous = angles[0];
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void exteriorCameraLooksAtTheCraftCentre(GameTestHelper helper) {
        // The craft's centre has to stay straight ahead of the exterior camera whatever the camera angles.
        Vector3d centre = new Vector3d(10, 20, 30);
        Vector3d at = CraftPose.exteriorCamera(centre, 0, 0, -1, 15);
        check(helper, at.distance(new Vector3d(10, 20, 45)) < 1e-9, "Behind the centre: " + at);
        for (int i = 0; i < 200; i++) {
            float yaw = i * 29 % 360 - 180;
            float pitch = i * 17 % 179 - 89;
            Quaterniond camera = new Quaterniond().rotationYXZ(Math.PI - Math.toRadians(yaw), -Math.toRadians(pitch), 0);
            Vector3d look = camera.transform(new Vector3d(0, 0, -1));
            Vector3d placed = CraftPose.exteriorCamera(centre, look.x, look.y, look.z, 40);
            Vector3d ahead = new Vector3d(centre).sub(placed);
            check(helper, Math.abs(ahead.length() - 40) < 1e-9 && ahead.normalize().distance(look) < 1e-9,
                    "Centre is not straight ahead for case " + i);
        }
        helper.succeed();
    }
}
