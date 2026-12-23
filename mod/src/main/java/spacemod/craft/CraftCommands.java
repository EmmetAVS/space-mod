package spacemod.craft;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import spacemod.SpaceMod;
import spacemod.craft.math.CraftMotion;
import spacemod.craft.math.CraftMotion.Axis;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.space.SpaceDimension;

/**
 * Debug commands under {@code /spacemod craft}. The permission level is checked when a command runs
 * rather than with {@code requires}, so that a player without it is told why they were refused.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class CraftCommands {
    private static final double MAX_SPEED = 40;
    private static final double MAX_SPIN = 45;

    /** A reason a command is refused; thrown before anything has been changed. */
    static final class Refused extends Exception {
        Refused(String reason) {
            super(reason, null, false, false);
        }
    }

    interface Body {
        String run(CommandContext<CommandSourceStack> context) throws Refused, CommandSyntaxException;
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> spin = Commands.literal("spin");
        RequiredArgumentBuilder<CommandSourceStack, String> spun = craftArgument();
        for (Axis axis : Axis.values()) {
            spun.then(Commands.literal(axis.name().toLowerCase(Locale.ROOT))
                    .then(Commands.argument("degrees-per-second", number())
                            .executes(c -> execute(c, context -> spin(context, axis)))));
        }
        spin.then(spun);

        event.getDispatcher().register(Commands.literal(SpaceMod.MOD_ID).then(Commands.literal("craft")
                .then(Commands.literal("spawn")
                        .executes(c -> execute(c, context -> spawn(
                                context.getSource(), context.getSource().getPosition(),
                                context.getSource().getRotation().y)))
                        .then(Commands.argument("position", Vec3Argument.vec3(false))
                                .executes(c -> execute(c, context -> spawn(
                                        context.getSource(), Vec3Argument.getVec3(context, "position"), 0)))
                                .then(Commands.argument("yaw", number())
                                        .executes(c -> execute(c, context -> spawn(
                                                context.getSource(), Vec3Argument.getVec3(context, "position"),
                                                DoubleArgumentType.getDouble(context, "yaw")))))))
                .then(Commands.literal("list")
                        .executes(c -> execute(c, CraftCommands::list)))
                .then(Commands.literal("remove")
                        .then(craftArgument().executes(c -> execute(c, CraftCommands::remove))))
                .then(Commands.literal("seat")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(craftArgument()
                                        .then(Commands.argument("seat", IntegerArgumentType.integer())
                                                .executes(c -> execute(c, CraftCommands::seat))))))
                .then(Commands.literal("unseat")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> execute(c, CraftCommands::unseat))))
                .then(Commands.literal("move")
                        .then(craftArgument()
                                .then(Commands.argument("vx", number())
                                        .then(Commands.argument("vy", number())
                                                .then(Commands.argument("vz", number())
                                                        .executes(c -> execute(c, CraftCommands::move)))))))
                .then(spin)
                .then(OrbitCommands.build())
                .then(Commands.literal("set")
                        .then(craftArgument()
                                .then(Commands.literal("fuel")
                                        .then(Commands.literal("full")
                                                .executes(c -> execute(c, context ->
                                                        setFuel(context, FlightTelemetry.CAPACITY_KG))))
                                        .then(Commands.argument("kg", number())
                                                .executes(c -> execute(c, context ->
                                                        setFuel(context, DoubleArgumentType.getDouble(context, "kg"))))))
                                .then(Commands.literal("infinite-fuel")
                                        .then(Commands.literal("on")
                                                .executes(c -> execute(c, context -> setInfiniteFuel(context, true))))
                                        .then(Commands.literal("off")
                                                .executes(c -> execute(c, context -> setInfiniteFuel(context, false)))))))
                .then(Commands.literal("stop")
                        .then(craftArgument().executes(c -> execute(c, CraftCommands::stop))))));
    }

    /** Any double, so that infinities reach the commands' own checks and get their messages. */
    static DoubleArgumentType number() {
        return DoubleArgumentType.doubleArg(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    static RequiredArgumentBuilder<CommandSourceStack, String> craftArgument() {
        return Commands.argument("craft", StringArgumentType.word())
                .suggests((context, builder) -> context.getSource().hasPermission(Commands.LEVEL_GAMEMASTERS)
                        ? SharedSuggestionProvider.suggest(
                                loaded(context.getSource().getServer()).stream().map(CraftEntity::shortId), builder)
                        : builder.buildFuture());
    }

    static int execute(CommandContext<CommandSourceStack> context, Body body)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        try {
            if (!source.hasPermission(Commands.LEVEL_GAMEMASTERS)) {
                throw new Refused("craft commands need permission level 2");
            }
            String report = body.run(context);
            source.sendSuccess(() -> Component.literal(report), true);
            return 1;
        } catch (Refused refused) {
            source.sendFailure(Component.literal("Refused: " + refused.getMessage()));
            return 0;
        }
    }

    private static List<CraftEntity> loaded(MinecraftServer server) {
        List<CraftEntity> all = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            all.addAll(level.getEntities(CraftEntities.CRAFT.get(), craft -> !craft.isRemoved()));
        }
        return all;
    }

    static CraftEntity find(CommandContext<CommandSourceStack> context) throws Refused {
        String prefix = StringArgumentType.getString(context, "craft").toLowerCase(Locale.ROOT);
        List<CraftEntity> matches = loaded(context.getSource().getServer()).stream()
                .filter(craft -> craft.craftId().toString().startsWith(prefix))
                .toList();
        if (matches.isEmpty()) {
            throw new Refused("no loaded craft has an ID starting with " + prefix);
        }
        if (matches.size() > 1) {
            throw new Refused(matches.size() + " loaded craft have an ID starting with " + prefix);
        }
        return matches.get(0);
    }

    private static String spawn(CommandSourceStack source, Vec3 at, double yaw) throws Refused {
        ServerLevel level = source.getLevel();
        if (level.dimension() != SpaceDimension.KEY) {
            throw new Refused("craft can only be spawned in " + SpaceDimension.KEY.location());
        }
        if (!Double.isFinite(yaw)) {
            throw new Refused("the yaw is not a finite number");
        }
        BlockPos block = BlockPos.containing(at);
        if (!Level.isInSpawnableBounds(block)) {
            throw new Refused("that position is outside the world");
        }
        level.getChunkAt(block);
        CraftEntity craft = CraftEntity.create(level, new CraftPose(new Vec(at.x, at.y, at.z), Quat.ofYaw(yaw)));
        if (!level.addFreshEntity(craft)) {
            throw new Refused("the game did not accept the new craft");
        }
        return "Spawned craft " + craft.shortId();
    }

    private static String list(CommandContext<CommandSourceStack> context) {
        List<CraftEntity> all = loaded(context.getSource().getServer());
        if (all.isEmpty()) {
            return "No craft are loaded";
        }
        StringBuilder out = new StringBuilder();
        for (CraftEntity craft : all) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            CraftMotion motion = craft.motion();
            Vec v = motion.velocity();
            out.append(String.format(Locale.ROOT,
                    "%s in %s at %.2f %.2f %.2f, velocity %.2f %.2f %.2f m/s, spin ",
                    craft.shortId(), craft.level().dimension().location(),
                    craft.getX(), craft.getY(), craft.getZ(), v.x(), v.y(), v.z()));
            out.append(motion.degreesPerSecond() == 0 ? "none" : String.format(Locale.ROOT, "%s %.2f deg/s",
                    motion.axis().name().toLowerCase(Locale.ROOT), motion.degreesPerSecond()));
            craft.orbit().ifPresent(orbit ->
                    out.append(", orbiting ").append(OrbitCommands.name(orbit.anchor().body())));
            out.append(", seats");
            for (int seat = 0; seat < CraftDesign.SEATS.size(); seat++) {
                out.append(' ').append(seat).append('=');
                ServerPlayer player = craft.occupant(seat) == null ? null
                        : context.getSource().getServer().getPlayerList().getPlayer(craft.occupant(seat));
                out.append(player != null ? player.getScoreboardName()
                        : craft.occupant(seat) != null ? craft.occupant(seat).toString() : "free");
            }
        }
        return out.toString();
    }

    private static String remove(CommandContext<CommandSourceStack> context) throws Refused {
        CraftEntity craft = find(context);
        craft.discard();
        return "Removed craft " + craft.shortId();
    }

    private static String seat(CommandContext<CommandSourceStack> context)
            throws Refused, CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        CraftEntity craft = find(context);
        int seat = IntegerArgumentType.getInteger(context, "seat");
        String refusal = craft.board(player, seat);
        if (refusal != null) {
            throw new Refused(refusal);
        }
        return "Seated " + player.getScoreboardName() + " in seat " + seat + " of craft " + craft.shortId();
    }

    private static String unseat(CommandContext<CommandSourceStack> context)
            throws Refused, CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        if (!CraftEvents.unseat(player)) {
            throw new Refused(player.getScoreboardName() + " is not seated in a craft");
        }
        return "Unseated " + player.getScoreboardName();
    }

    private static String move(CommandContext<CommandSourceStack> context) throws Refused {
        Vec velocity = new Vec(
                DoubleArgumentType.getDouble(context, "vx"),
                DoubleArgumentType.getDouble(context, "vy"),
                DoubleArgumentType.getDouble(context, "vz"));
        if (!velocity.isFinite() || velocity.length() > MAX_SPEED) {
            throw new Refused("the speed must be a finite number of at most 40 m/s");
        }
        CraftEntity craft = find(context);
        if (craft.orbit().isPresent()) {
            throw new Refused("craft " + craft.shortId() + " is orbiting; clear its orbit first");
        }
        craft.setVelocity(velocity);
        return "Craft " + craft.shortId() + " moves at " + velocity.length() + " m/s";
    }

    private static String spin(CommandContext<CommandSourceStack> context, Axis axis) throws Refused {
        double rate = DoubleArgumentType.getDouble(context, "degrees-per-second");
        if (!Double.isFinite(rate) || Math.abs(rate) > MAX_SPIN) {
            throw new Refused("the spin rate must be a finite number from -45 to 45 degrees per second");
        }
        CraftEntity craft = find(context);
        craft.setSpin(axis, rate);
        return "Craft " + craft.shortId() + " spins in " + axis.name().toLowerCase(Locale.ROOT)
                + " at " + rate + " deg/s";
    }

    private static String setFuel(CommandContext<CommandSourceStack> context, double kg) throws Refused {
        if (!(kg >= 0 && kg <= FlightTelemetry.CAPACITY_KG)) {
            throw new Refused(String.format(Locale.ROOT, "the fuel must be a finite number from 0 to %.0f kg",
                    FlightTelemetry.CAPACITY_KG));
        }
        CraftEntity craft = find(context);
        craft.setFuelKg(kg);
        return "Set fuel of craft " + craft.shortId() + " to " + (kg + 0.0) + " kg";
    }

    private static String setInfiniteFuel(CommandContext<CommandSourceStack> context, boolean on) throws Refused {
        CraftEntity craft = find(context);
        craft.setInfiniteFuel(on);
        return "Craft " + craft.shortId() + " infinite fuel " + (on ? "on" : "off");
    }

    private static String stop(CommandContext<CommandSourceStack> context) throws Refused {
        CraftEntity craft = find(context);
        craft.stopMoving();
        return "Craft " + craft.shortId() + " stopped";
    }

    private CraftCommands() {}
}
