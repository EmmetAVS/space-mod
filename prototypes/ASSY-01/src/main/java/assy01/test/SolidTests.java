package assy01.test;

import assy01.Assy01;
import assy01.Choice;
import assy01.Crafts;
import assy01.HeldCraft;
import assy01.Operation;
import assy01.Solid;
import assy01.Walls;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** What a held craft is solid with (R13): the shapes, at right angles and at others. */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SolidTests {
    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** A floor with blocks of many shapes on it. */
    private static void shaped(ServerLevel level, BlockPos at) {
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 5; z++) {
                set(level, at.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        BlockState[] row = {Blocks.OAK_SLAB.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState(),
                Blocks.OAK_FENCE.defaultBlockState().setValue(BlockStateProperties.EAST, true),
                Blocks.GLASS_PANE.defaultBlockState(),
                Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true),
                Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 3), Blocks.HOPPER.defaultBlockState()};
        for (int x = 0; x < row.length; x++) {
            set(level, at.offset(x, 1, 1), row[x]);
        }
        BlockState[] more = {Blocks.CHEST.defaultBlockState(), Blocks.WHITE_CARPET.defaultBlockState(),
                Blocks.CAULDRON.defaultBlockState(), Blocks.COBBLESTONE_WALL.defaultBlockState(),
                Blocks.CHAIN.defaultBlockState(), Blocks.ANVIL.defaultBlockState(), Blocks.LANTERN.defaultBlockState()};
        for (int x = 0; x < more.length; x++) {
            set(level, at.offset(x, 1, 3), more[x]);
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true);
        set(level, at.offset(3, 1, 4), door);
        set(level, at.offset(3, 2, 4), door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
    }

    /** The world's own shapes there, relative to {@code at}: what the held craft has to match. */
    private static List<AABB> world(ServerLevel level, BlockPos at, BlockPos far) {
        List<AABB> out = new ArrayList<>();
        BlockPos.betweenClosedStream(at, far).forEach(pos -> level.getBlockState(pos).getCollisionShape(level, pos)
                .toAabbs().forEach(box -> out.add(box.move(pos.subtract(at)))));
        return out;
    }

    private static HeldCraft take(ServerLevel level, BlockPos from, BlockPos to) {
        Crafts crafts = Crafts.of(level.getServer());
        Operation.Result result = Operation.assemble(level, Choice.box(level, from, to).positions());
        Check.that(result.done(), result.message());
        return crafts.get(result.craft());
    }

    private static boolean in(List<AABB> boxes, double x, double y, double z) {
        for (AABB box : boxes) {
            if (box.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private static List<AABB> everything(ServerLevel level, HeldCraft craft) {
        Vec3 at = craft.place();
        double reach = craft.solid().radius();
        return Walls.boxes(level, new AABB(at, at).inflate(reach));
    }

    private static Vec3 toWorld(HeldCraft craft, Vector3d middle, double x, double y, double z) {
        Vector3d p = craft.attitude.transform(new Vector3d(x, y, z).sub(middle)).add(craft.center);
        return new Vec3(p.x, p.y, p.z);
    }

    @GameTest(template = "empty", batch = "solidshapes", timeoutTicks = 400)
    public static void rightAngles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = Plots.plot(level, 100).offset(20, 10, 20);
        helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            shaped(level, at);
            List<AABB> expected = world(level, at, at.offset(6, 2, 4));
            HeldCraft craft = take(level, at, at.offset(6, 2, 4));
            Vector3d middle = new Vector3d(3.5, 1.5, 2.5);
            Crafts crafts = Crafts.of(level.getServer());
            double[][] turns = {{0, 0, 1, 0}, {90, 0, 1, 0}, {180, 0, 1, 0}, {270, 0, 1, 0}, {90, 0, 0, 1},
                    {180, 1, 0, 0}, {90, 1, 0, 0}};
            for (double[] turn : turns) {
                craft.attitude.identity();
                crafts.tilt(craft, turn[0], turn[1], turn[2], turn[3]);
                List<AABB> found = everything(level, craft);
                int wrong = 0;
                int solid = 0;
                // Off every block face, where "inside" would be a matter of rounding.
                for (double x = 0.0137; x < 7; x += 1 / 16.0) {
                    for (double y = 0.0137; y < 4; y += 1 / 16.0) {
                        for (double z = 0.0137; z < 5; z += 1 / 16.0) {
                            boolean is = in(expected, x, y, z);
                            Vec3 p = toWorld(craft, middle, x, y, z);
                            wrong += in(found, p.x, p.y, p.z) != is ? 1 : 0;
                            solid += is ? 1 : 0;
                        }
                    }
                }
                Check.that(wrong == 0 && solid > 10000, "turned " + turn[0] + " about " + turn[1] + turn[2] + turn[3]
                        + ": " + wrong + " points of " + solid + " differ from the world's shapes");
            }
            crafts.discard(craft);
        }).thenSucceed();
    }

    /** At other attitudes the solid surface is within 1/8 of a block of the true one. */
    @GameTest(template = "empty", batch = "solidshapes", timeoutTicks = 400)
    public static void otherAngles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = Plots.plot(level, 101).offset(20, 10, 20);
        helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            shaped(level, at);
            List<AABB> expected = world(level, at, at.offset(6, 2, 4));
            HeldCraft craft = take(level, at, at.offset(6, 2, 4));
            Vector3d middle = new Vector3d(3.5, 1.5, 2.5);
            Random random = new Random(7);
            double farthest = 0;
            for (Quaterniond attitude : List.of(new Quaterniond().rotationZ(Math.toRadians(30)).rotateX(0.35),
                    new Quaterniond().rotationX(Math.toRadians(45)), new Quaterniond().rotationY(0.6),
                    new Quaterniond().rotationZ(Math.toRadians(1)), new Quaterniond().rotationXYZ(2.1, 0.7, -1.3))) {
                craft.attitude.set(attitude);
                List<AABB> found = everything(level, craft);
                int differing = 0;
                for (int i = 0; i < 150_000; i++) {
                    Vector3d local = new Vector3d(random.nextDouble() * 7, random.nextDouble() * 4,
                            random.nextDouble() * 5);
                    Vec3 p = toWorld(craft, middle, local.x, local.y, local.z);
                    boolean is = in(expected, local.x, local.y, local.z);
                    if (in(found, p.x, p.y, p.z) == is) {
                        continue;
                    }
                    differing++;
                    double near = Double.MAX_VALUE;
                    if (!is) {
                        // Solid where the blocks are not: how far from the nearest block.
                        for (AABB box : expected) {
                            near = Math.min(near, Math.sqrt(box.distanceToSqr(new Vec3(local.x, local.y, local.z))));
                        }
                    } else {
                        // Open where a block is: how far from somewhere no block is.
                        for (int tries = 0; tries < 4000; tries++) {
                            Vector3d by = new Vector3d(random.nextDouble() - 0.5, random.nextDouble() - 0.5,
                                    random.nextDouble() - 0.5).mul(0.25);
                            if (by.length() < near && !in(expected, local.x + by.x, local.y + by.y, local.z + by.z)) {
                                near = by.length();
                            }
                        }
                    }
                    farthest = Math.max(farthest, Math.min(near, 1));
                }
                Check.that(differing > 0, "nothing differs at " + attitude + ": the comparison compares nothing");
            }
            Check.LOG.info("ASSY01 solid: farthest point wrongly solid or open, {} blocks", farthest);
            Check.that(farthest <= 0.125, "a point " + farthest + " from the true surface is wrong");
            Crafts.of(level.getServer()).discard(craft);
        }).thenSucceed();
    }

    /** Over every vanilla state: whoever the world would hold out, the craft holds out. */
    @GameTest(template = "empty", batch = "solidshapes", timeoutTicks = 400)
    public static void neverMoreOpen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = Players.join(level, Plots.plot(level, 102), "shapes");
        ItemStack boots = new ItemStack(Items.LEATHER_BOOTS);
        List<String> open = new ArrayList<>();
        List<String> more = new ArrayList<>();
        int states = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) {
                continue;
            }
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                states++;
                VoxelShape held = Shapes.empty();
                for (AABB box : Solid.of(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, BlockPos.ZERO, state)) {
                    held = Shapes.or(held, Shapes.create(box));
                }
                // Above, level with, below; sneaking; falling; in boots that walk on snow.
                for (double y : new double[] {3, 0.6, 0, -2}) {
                    for (int how = 0; how < 8; how++) {
                        player.setPos(0.5, y, 0.5);
                        player.setShiftKeyDown((how & 1) != 0);
                        player.fallDistance = (how & 2) != 0 ? 3 : 0;
                        player.setItemSlot(EquipmentSlot.FEET, (how & 4) != 0 ? boots : ItemStack.EMPTY);
                        VoxelShape world = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO,
                                CollisionContext.of(player));
                        if (Shapes.joinIsNotEmpty(world, held, BooleanOp.ONLY_FIRST)) {
                            open.add(state.toString());
                        }
                    }
                }
                VoxelShape plain = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                if (!state.hasOffsetFunction() && Shapes.joinIsNotEmpty(held, plain, BooleanOp.ONLY_FIRST)) {
                    more.add(BuiltInRegistries.BLOCK.getKey(block).getPath());
                }
            }
        }
        Players.leave(player);
        Check.LOG.info("ASSY01 solid: {} vanilla states; solid beyond their plain shape: {}", states,
                more.stream().distinct().toList());
        Check.none(open.stream().distinct().toList(), "states where the craft lets in whom the world holds out");
        helper.succeed();
    }

    private SolidTests() {}
}
