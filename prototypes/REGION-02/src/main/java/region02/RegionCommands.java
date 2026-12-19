package region02;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import region02.math.Thresholds;
import spacemod.SpaceMod;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.Placement;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/** The {@code /region02} debug commands. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RegionCommands {
    private interface Action {
        String run(RegionManager manager, CommandContext<CommandSourceStack> context);
    }

    private static int run(CommandContext<CommandSourceStack> context, Action action) {
        try {
            String reply = action.run(RegionManager.of(context.getSource().getServer()), context);
            context.getSource().sendSuccess(() -> Component.literal(reply), false);
            return 1;
        } catch (Refused | IllegalArgumentException refused) {
            context.getSource().sendFailure(Component.literal(refused.getMessage()));
            return 0;
        }
    }

    public static CraftEntity craft(MinecraftServer server, String prefix) {
        String wanted = prefix.toLowerCase(Locale.ROOT);
        List<? extends CraftEntity> matches = server.getLevel(SpaceDimension.KEY).getEntities(CraftEntities.CRAFT.get(),
                c -> !c.isRemoved() && c.craftId().toString().startsWith(wanted));
        if (matches.size() != 1) {
            throw new Refused(matches.size() + " loaded craft in space have an ID starting with " + wanted);
        }
        return matches.get(0);
    }

    private static CraftEntity craft(CommandContext<CommandSourceStack> c) {
        return craft(c.getSource().getServer(), StringArgumentType.getString(c, "craft"));
    }

    private static double number(CommandContext<CommandSourceStack> c, String name) {
        return DoubleArgumentType.getDouble(c, name);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> onOff(String name,
            java.util.function.BiConsumer<RegionManager, Boolean> set) {
        LiteralArgumentBuilder<CommandSourceStack> literal = Commands.literal(name);
        for (String value : new String[] {"on", "off"}) {
            literal.then(Commands.literal(value).executes(c -> run(c, (m, x) -> {
                set.accept(m, value.equals("on"));
                return name + " " + value;
            })));
        }
        return literal;
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("region02").requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS));
        root.then(Commands.literal("regions").executes(c -> run(c, (m, x) -> m.describe())));
        root.then(Commands.literal("orbit").then(Commands.argument("craft", StringArgumentType.word())
                .then(Commands.literal("earth").then(Commands.literal("circular")
                        .then(Commands.argument("km", DoubleArgumentType.doubleArg(100, 100_000))
                                .executes(c -> run(c, (m, x) -> {
                                    Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
                                    Region region = m.orbit(craft(x), new AstroState(earth.id(), m.now(),
                                            Placement.circular(earth, number(x, "km") * 1000, 0)));
                                    return "In region " + region.id();
                                })))))));
        root.then(Commands.literal("kick").then(Commands.argument("craft", StringArgumentType.word())
                .then(Commands.argument("vx", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("vy", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("vz", DoubleArgumentType.doubleArg())
                                        .executes(c -> run(c, (m, x) -> {
                                            m.kick(craft(x), new Vector3(number(x, "vx"), number(x, "vy"),
                                                    number(x, "vz")));
                                            return "Kicked";
                                        })))))));
        root.then(Commands.literal("sit").then(Commands.argument("craft", StringArgumentType.word())
                .executes(c -> run(c, (m, x) -> {
                    ServerPlayer player = x.getSource().getPlayer();
                    if (player == null) {
                        throw new Refused("only a player can sit");
                    }
                    CraftEntity craft = craft(x);
                    player.stopRiding();
                    player.teleportTo(m.space(), craft.getX(), craft.getY() + 3, craft.getZ(), 0, 0);
                    for (int seat = 0; seat < 2; seat++) {
                        String refusal = craft.board(player, seat);
                        if (refusal == null) {
                            return "Seated in seat " + seat;
                        }
                    }
                    throw new Refused("no free seat");
                }))));
        var scenario = Commands.literal("scenario");
        for (String name : region02.math.Scenarios.NAMES) {
            scenario.then(Commands.literal(name).executes(c -> run(c, (m, x) -> {
                m.auto(true);
                return "Started " + name + " with craft " + ScenarioRun.start(m, name).craft();
            })));
        }
        root.then(scenario);
        for (String procedure : new String[] {"near", "distant"}) {
            root.then(Commands.literal("procedure").then(Commands.literal(procedure).executes(c -> run(c, (m, x) -> {
                m.procedure(procedure);
                return "procedure " + procedure;
            }))));
        }
        root.then(onOff("mitigation", RegionManager::mitigation));
        root.then(onOff("auto", RegionManager::auto));
        root.then(onOff("projected", (m, on) -> m.thresholds(m.thresholds().withProjected(on))));
        root.then(Commands.literal("thresholds").then(Commands.argument("mergeH", DoubleArgumentType.doubleArg(1))
                .then(Commands.argument("mergeV", DoubleArgumentType.doubleArg(1))
                        .then(Commands.argument("splitH", DoubleArgumentType.doubleArg(1))
                                .then(Commands.argument("splitV", DoubleArgumentType.doubleArg(1))
                                        .executes(c -> run(c, (m, x) -> {
                                            Thresholds old = m.thresholds();
                                            m.thresholds(new Thresholds(number(x, "mergeH"), number(x, "mergeV"),
                                                    number(x, "splitH"), number(x, "splitV"), old.projected(),
                                                    old.minSeconds()));
                                            return "thresholds set";
                                        })))))));
        root.then(Commands.literal("log")
                .then(Commands.literal("start").then(Commands.argument("label", StringArgumentType.word())
                        .executes(c -> run(c, (m, x) -> {
                            m.log().start(x.getSource().getServer(), StringArgumentType.getString(x, "label"));
                            return "recording";
                        }))))
                .then(Commands.literal("stop").executes(c -> run(c, (m, x) -> {
                    m.log().stop();
                    return "stopped";
                }))));
        event.getDispatcher().register(root);
    }
}
