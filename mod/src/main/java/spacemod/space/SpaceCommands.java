package spacemod.space;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import spacemod.SpaceMod;

/** Debug command {@code /spacemod space enter|leave <players>}; not a gameplay mechanism. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SpaceCommands {
    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(SpaceMod.MOD_ID)
                .then(Commands.literal("space")
                        .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(move("enter", SpaceDimension::enter, "into space"))
                        .then(move("leave", SpaceDimension::leave, "out of space"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> move(
            String name, Predicate<ServerPlayer> action, String where) {
        return Commands.literal(name)
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(context -> run(context, action, where)));
    }

    private static int run(
            CommandContext<CommandSourceStack> context,
            Predicate<ServerPlayer> action,
            String where) throws CommandSyntaxException {
        int moved = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(context, "targets")) {
            if (action.test(player)) {
                moved++;
            }
        }
        String report = "Moved " + moved + (moved == 1 ? " player " : " players ") + where;
        context.getSource().sendSuccess(() -> Component.literal(report), true);
        return moved;
    }

    private SpaceCommands() {}
}
