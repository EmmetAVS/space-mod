package world01.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import world01.ScenarioRun;
import world01.Way;
import world01.math.Rule;
import world01.math.Scenarios;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** {@code /world01}: plays a scenario for the players there are, and sets what applies to the next crossings. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
final class Commands {
    private static final Logger LOG = LogUtils.getLogger();
    private static ScenarioRun run;

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(literal("world01").requires(s -> s.hasPermission(2))
                .then(literal("scenario").then(argument("name", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Scenarios.NAMES, b))
                        .executes(c -> scenario(c, Scenarios.defaultSpeed(name(c))))
                        .then(argument("speed", DoubleArgumentType.doubleArg(0, 250))
                                .executes(c -> scenario(c, DoubleArgumentType.getDouble(c, "speed"))))))
                .then(literal("way").then(argument("name", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                Arrays.stream(Way.values()).map(w -> w.name().toLowerCase(Locale.ROOT)), b))
                        .executes(c -> {
                            try {
                                flight(c).way = Way.valueOf(name(c).toUpperCase(Locale.ROOT));
                            } catch (IllegalArgumentException e) {
                                return fail(c, "vanilla, clear or hold");
                            }
                            return say(c, "Next crossings: " + flight(c).way);
                        })))
                .then(literal("lean").then(argument("on", BoolArgumentType.bool()).executes(c -> {
                    flight(c).lean = BoolArgumentType.getBool(c, "on");
                    return say(c, "Graphics buffers only when needed: " + flight(c).lean);
                })))
                .then(literal("limits").then(argument("up", DoubleArgumentType.doubleArg())
                        .then(argument("early", DoubleArgumentType.doubleArg())
                                .then(argument("along", DoubleArgumentType.doubleArg())
                                        .then(argument("down", DoubleArgumentType.doubleArg())
                                                .executes(Commands::limits)))))));
    }

    private static int limits(CommandContext<CommandSourceStack> c) {
        flight(c).limits = new Rule.Limits(DoubleArgumentType.getDouble(c, "up"),
                DoubleArgumentType.getDouble(c, "early"), DoubleArgumentType.getDouble(c, "along"),
                DoubleArgumentType.getDouble(c, "down"));
        return say(c, "Limits: " + flight(c).limits);
    }

    private static int scenario(CommandContext<CommandSourceStack> c, double speed) {
        if (!Scenarios.NAMES.contains(name(c))) {
            return fail(c, "One of " + Scenarios.NAMES);
        }
        List<UUID> players = c.getSource().getServer().getPlayerList().getPlayers().stream()
                .map(ServerPlayer::getUUID).limit(2).toList();
        if (players.isEmpty()) {
            return fail(c, "Nobody to fly");
        }
        Rule.Limits limits = flight(c).limits;
        run = new ScenarioRun(c.getSource().getServer(), name(c), speed, players, 100);
        flight(c).limits = limits;
        return say(c, name(c) + " at " + speed + " m/s");
    }

    private static String name(CommandContext<CommandSourceStack> c) {
        return StringArgumentType.getString(c, "name");
    }

    private static Flight flight(CommandContext<CommandSourceStack> c) {
        return Flight.of(c.getSource().getServer());
    }

    private static int say(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendFailure(Component.literal(text));
        return 0;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeTick(ServerTickEvent.Pre event) {
        if (run == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        try {
            run.tick();
        } catch (IllegalStateException e) {
            LOG.warn("The scenario ended: {}", e.getMessage());
            run = null;
            return;
        }
        if (run.done() || run.flight().server != server) {
            run = null;
        }
    }

    private Commands() {}
}
