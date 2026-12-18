package region01;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import region01.math.Scenarios;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.orbit.Vector3;

/** {@code /region01 …}, permission level 2. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RegionCommands {
    private interface Body {
        String run(CommandContext<CommandSourceStack> context, RegionManager regions) throws CommandSyntaxException;
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("region01")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));

        root.then(Commands.literal("create").then(word("region")
                .then(Commands.argument("anchor", Vec3Argument.vec3(false)).executes(c -> run(c, (context, m) -> {
                    m.create(string(context, "region"), Vec3Argument.getVec3(context, "anchor"));
                    return "Created region " + string(context, "region");
                })))));
        root.then(Commands.literal("remove").then(word("region").executes(c -> run(c, (context, m) -> {
            m.remove(string(context, "region"));
            return "Removed region " + string(context, "region");
        }))));
        root.then(Commands.literal("info").then(word("region").executes(c -> run(c, (context, m) ->
                m.describe(m.region(string(context, "region")))))));
        root.then(Commands.literal("add").then(word("region").then(word("craft").executes(c -> run(c, (context, m) -> {
            CraftEntity craft = craft(context, m, "craft");
            m.add(m.region(string(context, "region")), craft);
            return "Added craft " + craft.shortId();
        })))));

        RequiredArgumentBuilder<CommandSourceStack, String> scenarioRegion = word("region");
        scenarioRegion.then(word("craftA").then(word("craftB").executes(c -> run(c, (context, m) -> {
            String name = string(context, "scenario");
            m.scenario(m.region(string(context, "region")), name, craft(context, m, "craftA"),
                    craft(context, m, "craftB"));
            return "Scenario " + name + " set up";
        }))));
        root.then(Commands.literal("scenario").then(Commands.argument("scenario", StringArgumentType.word())
                .suggests((c, builder) -> {
                    Scenarios.NAMES.forEach(builder::suggest);
                    return builder.buildFuture();
                })
                .then(scenarioRegion)));

        root.then(Commands.literal("origin").then(word("region")
                .then(Commands.literal("coasting").executes(c -> run(c, (context, m) -> {
                    m.request(m.region(string(context, "region")), new RegionManager.Coast(), "command");
                    return "Coasting reference from the next tick";
                })))
                .then(Commands.literal("follow").then(word("craft").executes(c -> run(c, (context, m) -> {
                    CraftEntity craft = craft(context, m, "craft");
                    Region region = m.region(string(context, "region"));
                    if (!region.memberIds().contains(craft.craftId().toString())) {
                        throw new Refused("that craft is not a member");
                    }
                    m.request(region, new RegionManager.Follow(craft.craftId().toString()), "command");
                    return "Following craft " + craft.shortId() + " from the next tick";
                }))))));

        root.then(Commands.literal("kick").then(word("craft").then(number("vx").then(number("vy")
                .then(number("vz").executes(c -> run(c, (context, m) -> {
                    CraftEntity craft = craft(context, m, "craft");
                    m.kick(craft, new Vector3(value(context, "vx"), value(context, "vy"), value(context, "vz")));
                    return "Kicked craft " + craft.shortId();
                })))))));

        LiteralArgumentBuilder<CommandSourceStack> jump = Commands.literal("jump")
                .executes(c -> run(c, (context, m) -> recentre(context, m, new RegionManager.Jump(null, false))))
                .then(number("blocks").executes(c -> run(c, (context, m) -> recentre(context, m,
                        new RegionManager.Jump(value(context, "blocks"), false)))));
        LiteralArgumentBuilder<CommandSourceStack> coordinated = Commands.literal("coordinated")
                .executes(c -> run(c, (context, m) -> recentre(context, m, new RegionManager.Jump(null, true))))
                .then(number("blocks").executes(c -> run(c, (context, m) -> recentre(context, m,
                        new RegionManager.Jump(value(context, "blocks"), true)))));
        LiteralArgumentBuilder<CommandSourceStack> drift = Commands.literal("drift")
                .executes(c -> run(c, (context, m) -> recentre(context, m, new RegionManager.Drift(1))))
                .then(number("speed").executes(c -> run(c, (context, m) -> recentre(context, m,
                        new RegionManager.Drift(value(context, "speed"))))));
        LiteralArgumentBuilder<CommandSourceStack> shift = Commands.literal("shift")
                .then(number("dx").then(number("dy").then(number("dz")
                        .executes(c -> run(c, (context, m) -> recentre(context, m,
                                new RegionManager.Shift(shift(context), false))))
                        .then(Commands.literal("coordinated").executes(c -> run(c, (context, m) -> recentre(context, m,
                                new RegionManager.Shift(shift(context), true))))))));
        root.then(Commands.literal("recentre").then(word("region").then(jump).then(coordinated).then(drift)
                .then(shift)));

        RequiredArgumentBuilder<CommandSourceStack, String> autoRegion = word("region");
        for (Region.Method method : Region.Method.values()) {
            String name = method.name().toLowerCase(Locale.ROOT);
            autoRegion.then(Commands.literal(name)
                    .executes(c -> run(c, (context, m) -> auto(context, m, method, 64, 32)))
                    .then(number("horizontal").then(number("vertical").executes(c -> run(c, (context, m) ->
                            auto(context, m, method, value(context, "horizontal"), value(context, "vertical")))))));
        }
        root.then(Commands.literal("auto").then(autoRegion));

        root.then(Commands.literal("log")
                .then(Commands.literal("start").then(word("label").executes(c -> run(c, (context, m) -> {
                    m.log().start(m.server(), string(context, "label"));
                    return "Logging to " + RegionLog.directory(m.server());
                }))))
                .then(Commands.literal("stop").executes(c -> run(c, (context, m) -> {
                    m.log().stop();
                    return "Log closed";
                }))));

        event.getDispatcher().register(root);
    }

    private static String recentre(CommandContext<CommandSourceStack> context, RegionManager m,
            RegionManager.Request request) {
        Region region = m.region(string(context, "region"));
        m.request(region, request, "command");
        return "Recentring at the start of the next tick";
    }

    private static String auto(CommandContext<CommandSourceStack> context, RegionManager m, Region.Method method,
            double horizontal, double vertical) {
        if (!(horizontal > 0) || !(vertical > 0)) {
            throw new Refused("the distances must be positive");
        }
        m.auto(m.region(string(context, "region")), method, horizontal, vertical);
        return "Automatic recentring: " + method.name().toLowerCase(Locale.ROOT);
    }

    private static Vector3 shift(CommandContext<CommandSourceStack> context) {
        Vector3 shift = new Vector3(value(context, "dx"), value(context, "dy"), value(context, "dz"));
        if (!shift.isFinite()) {
            throw new Refused("the shift must be finite");
        }
        return shift;
    }

    private static int run(CommandContext<CommandSourceStack> context, Body body) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        try {
            String report = body.run(context, RegionManager.of(source.getServer()));
            source.sendSuccess(() -> Component.literal(report), true);
            return 1;
        } catch (Refused refused) {
            source.sendFailure(Component.literal("Refused: " + refused.getMessage()));
            return 0;
        }
    }

    private static CraftEntity craft(CommandContext<CommandSourceStack> context, RegionManager m, String argument) {
        return Crafts.find(m.server(), string(context, argument));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> word(String name) {
        return Commands.argument(name, StringArgumentType.word());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Double> number(String name) {
        return Commands.argument(name, DoubleArgumentType.doubleArg());
    }

    private static String string(CommandContext<CommandSourceStack> context, String name) {
        return StringArgumentType.getString(context, name);
    }

    private static double value(CommandContext<CommandSourceStack> context, String name) {
        return DoubleArgumentType.getDouble(context, name);
    }

    private RegionCommands() {}
}
