package assy01;

import assy01.census.Census;
import assy01.session.Marks;
import assy01.test.Fixture;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /assy01}: what a person or the session's script does with the prototype. */
public final class Commands {
    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(root()));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root() {
        var from = BlockPosArgument.blockPos();
        return net.minecraft.commands.Commands.literal("assy01").requires(source -> source.hasPermission(2))
                .then(literal("fixture").executes(Commands::fixture))
                .then(literal("assemble")
                        .then(literal("box").then(argument("from", from).then(argument("to", from)
                                .executes(c -> assemble(c, Choice.box(c.getSource().getLevel(),
                                        pos(c, "from"), pos(c, "to")))))))
                        .then(literal("connected").then(argument("start", from).then(argument("from", from)
                                .then(argument("to", from).executes(c -> assemble(c, Choice.connected(
                                        c.getSource().getLevel(), pos(c, "start"), pos(c, "from"), pos(c, "to")))))))))
                .then(literal("move").then(argument("craft", IntegerArgumentType.integer(1))
                        .then(argument("dx", DoubleArgumentType.doubleArg())
                                .then(argument("dy", DoubleArgumentType.doubleArg())
                                        .then(argument("dz", DoubleArgumentType.doubleArg())
                                                .executes(Commands::move))))))
                .then(literal("tilt").then(argument("craft", IntegerArgumentType.integer(1))
                        .then(argument("degrees", DoubleArgumentType.doubleArg(-360, 360))
                                .then(literal("x").executes(c -> tilt(c, 1, 0, 0)))
                                .then(literal("y").executes(c -> tilt(c, 0, 1, 0)))
                                .then(literal("z").executes(c -> tilt(c, 0, 0, 1))))))
                .then(literal("disassemble").then(argument("craft", IntegerArgumentType.integer(1))
                        .executes(c -> disassemble(c, null))
                        .then(literal("upright").executes(c -> disassemble(c, true)))
                        .then(literal("lying").executes(c -> disassemble(c, false)))))
                .then(literal("list").executes(Commands::list))
                .then(literal("census").executes(Commands::census));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
        return net.minecraft.commands.Commands.literal(name);
    }

    private static <T> com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, T> argument(String name,
            com.mojang.brigadier.arguments.ArgumentType<T> type) {
        return net.minecraft.commands.Commands.argument(name, type);
    }

    private static BlockPos pos(CommandContext<CommandSourceStack> context, String name) {
        return context.getArgument(name, net.minecraft.commands.arguments.coordinates.Coordinates.class)
                .getBlockPos(context.getSource());
    }

    private static void say(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
    }

    private static int fail(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendFailure(Component.literal(text));
        return 0;
    }

    private static int fixture(CommandContext<CommandSourceStack> context) {
        BlockPos at = BlockPos.containing(context.getSource().getPosition()).offset(2, 0, 2);
        Fixture.build(context.getSource().getLevel(), at);
        say(context, "a structure at " + at.toShortString() + ", " + Fixture.SIZE + " blocks square");
        return 1;
    }

    private static int assemble(CommandContext<CommandSourceStack> context, Choice.Chosen chosen) {
        if (!chosen.refusals().isEmpty()) {
            return fail(context, "refused: " + String.join("; ", chosen.refusals()));
        }
        Operation.Result result = Operation.assemble(context.getSource().getLevel(), chosen.positions());
        if (!result.done()) {
            return fail(context, result.message());
        }
        say(context, result.message());
        return result.craft();
    }

    private static HeldCraft craft(CommandContext<CommandSourceStack> context) {
        return Crafts.of(context.getSource().getServer()).get(IntegerArgumentType.getInteger(context, "craft"));
    }

    private static int move(CommandContext<CommandSourceStack> context) {
        HeldCraft craft = craft(context);
        if (craft == null) {
            return fail(context, "there is no such craft");
        }
        Crafts.of(context.getSource().getServer()).move(craft, DoubleArgumentType.getDouble(context, "dx"),
                DoubleArgumentType.getDouble(context, "dy"), DoubleArgumentType.getDouble(context, "dz"));
        say(context, "moved craft " + craft.id);
        return 1;
    }

    private static int tilt(CommandContext<CommandSourceStack> context, int x, int y, int z) {
        HeldCraft craft = craft(context);
        if (craft == null) {
            return fail(context, "there is no such craft");
        }
        Crafts.of(context.getSource().getServer()).tilt(craft, DoubleArgumentType.getDouble(context, "degrees"), x, y,
                z);
        say(context, "turned craft " + craft.id);
        return 1;
    }

    private static int disassemble(CommandContext<CommandSourceStack> context, Boolean upright) {
        Crafts crafts = Crafts.of(context.getSource().getServer());
        HeldCraft craft = craft(context);
        ServerLevel level = craft == null ? null : context.getSource().getServer().getLevel(craft.dimension);
        Operation.Result result = Operation.disassemble(crafts, IntegerArgumentType.getInteger(context, "craft"),
                upright);
        if (!result.done()) {
            boolean any = !result.inTheWay().isEmpty();
            if (any) {
                Marks.set(level, result.inTheWay(), 30 * 20);
            }
            return fail(context, result.message() + (any ? "; they are marked for 30 seconds" : ""));
        }
        Marks.set(level, List.of(), 0);
        say(context, result.message());
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        Crafts crafts = Crafts.of(context.getSource().getServer());
        if (crafts.all().isEmpty()) {
            say(context, "no craft are held");
        }
        for (HeldCraft craft : crafts.all()) {
            say(context, "craft " + craft.id + ": " + craft.contents.cells().size() + " blocks at "
                    + String.format("%.1f %.1f %.1f", craft.center.x, craft.center.y, craft.center.z));
        }
        return crafts.all().size();
    }

    /** What is in the chunks around the caller, held craft and the players' inventories included. */
    private static int census(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();
        ServerLevel level = context.getSource().getLevel();
        ChunkPos at = new ChunkPos(BlockPos.containing(context.getSource().getPosition()));
        List<ChunkPos> chunks = new ArrayList<>(ChunkPos
                .rangeClosed(new ChunkPos(at.x - 4, at.z - 4), new ChunkPos(at.x + 4, at.z + 4)).toList());
        chunks.removeIf(c -> !Checks.loaded(level, c.x, c.z));
        Census census = new Census().chunks(level, chunks).entities(level, chunks);
        Census crafts = new Census();
        for (HeldCraft craft : Crafts.of(server).all()) {
            crafts = crafts.plus(new Census().craft(level.registryAccess().lookupOrThrow(
                    net.minecraft.core.registries.Registries.BLOCK), craft.contents.save()));
        }
        Census players = new Census();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            players.player(player);
        }
        say(context, "world: " + census.summary());
        say(context, "held craft: " + crafts.summary());
        say(context, "players: " + players.summary());
        return 1;
    }

    private Commands() {}
}
