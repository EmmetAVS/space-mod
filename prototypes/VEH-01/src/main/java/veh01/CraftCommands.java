package veh01;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.joml.Vector3d;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The debug commands under {@code /veh01}. */
public final class CraftCommands {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private CraftCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("veh01")
                .requires(source -> source.hasPermission(2))
                .then(literal("build").then(size().executes(c -> {
                    BlockPos[] box = build(c.getSource().getLevel(), origin(c), IntegerArgumentType.getInteger(c, "size"));
                    say(c, "Built. Capture with: /veh01 capture " + box[0].toShortString().replace(",", "")
                            + " " + box[1].toShortString().replace(",", ""));
                    return 1;
                })))
                .then(literal("spawn").then(size().executes(c -> {
                    ServerLevel level = c.getSource().getLevel();
                    BlockPos[] box = build(level, origin(c), IntegerArgumentType.getInteger(c, "size"));
                    CraftEntity craft = capture(c, box[0], box[1]);
                    say(c, "Craft " + craft.number() + " with " + craft.blocks().count() + " blocks");
                    return craft.number();
                })))
                .then(literal("capture").then(argument("from", BlockPosArgument.blockPos())
                        .then(argument("to", BlockPosArgument.blockPos()).executes(c -> {
                            CraftEntity craft = capture(c, BlockPosArgument.getLoadedBlockPos(c, "from"),
                                    BlockPosArgument.getLoadedBlockPos(c, "to"));
                            say(c, "Craft " + craft.number() + " with " + craft.blocks().count() + " blocks and "
                                    + craft.seatCount() + " seats");
                            return craft.number();
                        }))))
                .then(literal("list").executes(c -> {
                    for (CraftEntity craft : all(c.getSource())) {
                        say(c, "Craft " + craft.number() + ": " + craft.blocks().count() + " blocks, "
                                + craft.seatCount() + " seats, " + craft.getPassengers().size() + " riders, at "
                                + craft.blockPosition().toShortString() + ", sync " + (craft.described() ? "s2" : "s1"));
                    }
                    return all(c.getSource()).size();
                }))
                .then(literal("board").then(argument("player", EntityArgument.player())
                        .then(craftArgument().then(argument("seat", IntegerArgumentType.integer(0)).executes(c -> {
                            CraftEntity craft = one(c);
                            Entity player = EntityArgument.getPlayer(c, "player");
                            int seat = IntegerArgumentType.getInteger(c, "seat");
                            if (!craft.board(player, seat)) {
                                throw fail("Seat " + seat + " is taken or does not exist");
                            }
                            return 1;
                        })))))
                .then(literal("leave").then(argument("player", EntityArgument.player()).executes(c -> {
                    EntityArgument.getPlayer(c, "player").stopRiding();
                    return 1;
                })))
                .then(literal("move").then(craftArgument()
                        .then(literal("linear").then(number("vx").then(number("vy").then(number("vz")
                                .executes(c -> each(c, craft -> craft.setVelocity(vector(c, "vx", "vy", "vz"))))))))
                        .then(literal("spin").then(number("ax").then(number("ay").then(number("az")
                                .then(number("degreesPerSecond").executes(c -> each(c, craft -> craft.setSpin(
                                        vector(c, "ax", "ay", "az"), value(c, "degreesPerSecond"))))))))) 
                        .then(literal("orient").then(number("yaw").then(number("pitch").then(number("roll")
                                .executes(c -> each(c, craft -> craft.orient(CraftPose.orientation(
                                        value(c, "yaw"), value(c, "pitch"), value(c, "roll")))))))))
                        .then(literal("stop").executes(c -> each(c, CraftEntity::stopMoving)))))
                .then(literal("sync").then(craftArgument()
                        .then(literal("s1").executes(c -> each(c, craft -> craft.setDescribed(false))))
                        .then(literal("s2").executes(c -> each(c, craft -> craft.setDescribed(true))))))
                .then(literal("demo").then(craftArgument().executes(c -> each(c, CraftEntity::startDemo))))
                .then(literal("remove").then(craftArgument().executes(c -> each(c, Entity::discard))))
                .then(literal("perf").then(argument("label", StringArgumentType.word()).executes(c -> {
                    PerfMeter.measure(StringArgumentType.getString(c, "label"));
                    say(c, "Measuring server tick time for 30 seconds");
                    return 1;
                })))
                .then(literal("displays").then(size().executes(c -> {
                    int count = DisplayCraft.spawn(c.getSource().getLevel(), origin(c), IntegerArgumentType.getInteger(c, "size"));
                    say(c, "Spawned " + count + " block displays");
                    return count;
                })).then(literal("spin").then(number("degreesPerSecond").executes(c -> {
                    DisplayCraft.setSpin(value(c, "degreesPerSecond"));
                    return 1;
                }))).then(literal("remove").executes(c -> {
                    DisplayCraft.remove();
                    return 1;
                }))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> size() {
        return argument("size", IntegerArgumentType.integer(1));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> craftArgument() {
        return argument("craft", StringArgumentType.word());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Double> number(String name) {
        return argument(name, DoubleArgumentType.doubleArg());
    }

    private static double value(CommandContext<CommandSourceStack> c, String name) {
        return DoubleArgumentType.getDouble(c, name);
    }

    private static Vector3d vector(CommandContext<CommandSourceStack> c, String x, String y, String z) {
        return new Vector3d(value(c, x), value(c, y), value(c, z));
    }

    private static BlockPos origin(CommandContext<CommandSourceStack> c) {
        return BlockPos.containing(c.getSource().getPosition()).offset(2, 0, 2);
    }

    private static void say(CommandContext<CommandSourceStack> c, String message) {
        c.getSource().sendSuccess(() -> Component.literal(message), false);
    }

    private static CommandSyntaxException fail(String message) {
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }

    static List<CraftEntity> all(CommandSourceStack source) {
        List<CraftEntity> crafts = new ArrayList<>();
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof CraftEntity craft) {
                    crafts.add(craft);
                }
            }
        }
        crafts.sort((a, b) -> Integer.compare(a.number(), b.number()));
        return crafts;
    }

    private static List<CraftEntity> selected(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String which = StringArgumentType.getString(c, "craft");
        List<CraftEntity> found = all(c.getSource()).stream()
                .filter(craft -> which.equals("all") || which.equals(Integer.toString(craft.number())))
                .toList();
        if (found.isEmpty()) {
            throw fail("No craft " + which + "; see /veh01 list");
        }
        return found;
    }

    private static CraftEntity one(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        List<CraftEntity> found = selected(c);
        if (found.size() != 1) {
            throw fail("Name one craft");
        }
        return found.getFirst();
    }

    private static int each(CommandContext<CommandSourceStack> c, Consumer<CraftEntity> action) throws CommandSyntaxException {
        List<CraftEntity> found = selected(c);
        found.forEach(action);
        return found.size();
    }

    /** Places a hull with its lowest corner at {@code origin}; returns the two corners. */
    public static BlockPos[] build(ServerLevel level, BlockPos origin, int count) throws CommandSyntaxException {
        Map<BlockPos, BlockState> hull;
        int[] d;
        try {
            hull = HullGenerator.hull(count);
            d = HullGenerator.dimensions(count);
        } catch (IllegalArgumentException e) {
            throw fail(e.getMessage());
        }
        BlockPos far = origin.offset(d[0] - 1, d[1] - 1, d[2] - 1);
        if (level.isOutsideBuildHeight(origin) || level.isOutsideBuildHeight(far)) {
            throw fail("The hull would reach outside the build height");
        }
        // Clear the box first, so that the count captured is the count asked for.
        BlockPos.betweenClosed(origin, far).forEach(p -> {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        });
        hull.forEach((local, state) -> level.setBlock(origin.offset(local), state, FLAGS));
        return new BlockPos[] {origin, far};
    }

    private static CraftEntity capture(CommandContext<CommandSourceStack> c, BlockPos from, BlockPos to)
            throws CommandSyntaxException {
        int number = all(c.getSource()).stream().mapToInt(CraftEntity::number).max().orElse(0) + 1;
        try {
            return capture(c.getSource().getLevel(), from, to, number);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw fail(e.getMessage());
        }
    }

    /** Turns the non-air blocks of a box into a craft in the same place and removes them. */
    public static CraftEntity capture(ServerLevel level, BlockPos from, BlockPos to, int number) {
        BoundingBox box = BoundingBox.fromCorners(from, to);
        CraftBlocks.Builder builder = new CraftBlocks.Builder();
        List<BlockPos> taken = new ArrayList<>();
        // The craft's local origin is the lowest corner of the blocks found, not of the box.
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        for (int y = box.minY(); y <= box.maxY(); y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    if (!level.getBlockState(p.set(x, y, z)).isAir()) {
                        taken.add(p.immutable());
                        minX = Math.min(minX, x);
                        minY = Math.min(minY, y);
                        minZ = Math.min(minZ, z);
                    }
                }
            }
        }
        for (BlockPos pos : taken) {
            builder.add(pos.getX() - minX, pos.getY() - minY, pos.getZ() - minZ, level.getBlockState(pos));
        }
        CraftBlocks blocks = builder.build();
        Vector3d position = blocks.ref().add(minX, minY, minZ);
        CraftEntity craft = CraftEntity.create(level, blocks, position, number);
        for (BlockPos pos : taken) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        level.addFreshEntity(craft);
        return craft;
    }
}
