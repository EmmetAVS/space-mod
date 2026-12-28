package spacemod.craft;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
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
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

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
                .then(Commands.literal("record")
                        .then(craftArgument().executes(c -> execute(c, CraftCommands::record))))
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
                                universe(context).crafts().stream().map(CraftCommands::shortId), builder)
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

    private static Universe universe(CommandContext<CommandSourceStack> context) {
        return Universe.of(context.getSource().getServer());
    }

    static String shortId(CraftRecord record) {
        return record.id().toString().substring(0, 8);
    }

    /** The one craft, loaded or not, that the argument names. */
    static CraftRecord find(CommandContext<CommandSourceStack> context) throws Refused {
        String prefix = StringArgumentType.getString(context, "craft").toLowerCase(Locale.ROOT);
        List<CraftRecord> matches = universe(context).crafts().stream()
                .filter(craft -> craft.id().toString().startsWith(prefix))
                .toList();
        if (matches.isEmpty()) {
            throw new Refused("no craft has an ID starting with " + prefix);
        }
        if (matches.size() > 1) {
            throw new Refused(matches.size() + " craft have an ID starting with " + prefix);
        }
        return matches.get(0);
    }

    private static CraftEntity findLoaded(CommandContext<CommandSourceStack> context) throws Refused {
        CraftRecord record = find(context);
        CraftEntity craft = CraftPresence.loaded(record);
        if (craft == null) {
            throw new Refused("craft " + shortId(record) + " is unloaded");
        }
        return craft;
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
        RegionManager regions = RegionManager.of(source.getServer());
        AstroState state = regions.stateAt(at);
        if (state != null) {
            craft.placeInOrbit(state);
        }
        if (!level.addFreshEntity(craft)) {
            throw new Refused("the game did not accept the new craft");
        }
        if (state != null) {
            regions.spawned(craft.craftId(), at);
        }
        return "Spawned craft " + craft.shortId();
    }

    private static String list(CommandContext<CommandSourceStack> context) {
        Universe universe = universe(context);
        if (universe.crafts().isEmpty()) {
            return "There are no craft";
        }
        StringBuilder out = new StringBuilder();
        for (CraftRecord record : universe.crafts()) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            CraftEntity craft = CraftPresence.loaded(record);
            Vec p = RegionManager.of(context.getSource().getServer()).position(record);
            out.append(shortId(record)).append(craft == null ? " unloaded," : "")
                    .append(" in ").append(SpaceDimension.KEY.location())
                    .append(p == null ? ", in no region"
                            : String.format(Locale.ROOT, " at %.2f %.2f %.2f", p.x(), p.y(), p.z()));
            if (craft != null) {
                CraftMotion motion = craft.motion();
                Vec v = motion.velocity();
                out.append(String.format(Locale.ROOT, ", velocity %.2f %.2f %.2f m/s, spin ", v.x(), v.y(), v.z()));
                out.append(motion.degreesPerSecond() == 0 ? "none" : String.format(Locale.ROOT, "%s %.2f deg/s",
                        motion.axis().name().toLowerCase(Locale.ROOT), motion.degreesPerSecond()));
            }
            if (record.orbit() != null) {
                out.append(", orbiting ").append(OrbitCommands.name(record.orbit().anchor().body()));
            }
            out.append(", seats");
            for (int seat = 0; seat < CraftRecord.SEATS; seat++) {
                ServerPlayer player = inSeat(context.getSource().getServer(), record, seat);
                out.append(' ').append(seat).append('=')
                        .append(player == null ? "free" : player.getScoreboardName());
            }
        }
        return out.toString();
    }

    /** The connected player aboard in a seat: the one sitting there, or one still on their way. */
    private static ServerPlayer inSeat(MinecraftServer server, CraftRecord record, int seat) {
        CraftEntity craft = CraftPresence.loaded(record);
        if (craft != null && craft.occupant(seat) != null) {
            return server.getPlayerList().getPlayer(craft.occupant(seat));
        }
        for (Map.Entry<UUID, Integer> entry : record.aboard().entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            boolean seatedElsewhere = craft != null && player != null && player.getVehicle() == craft;
            if (entry.getValue() == seat && player != null && !CraftEvents.isLeaving(player) && !seatedElsewhere) {
                return player;
            }
        }
        return null;
    }

    private static String record(CommandContext<CommandSourceStack> context) throws Refused {
        CraftRecord record = find(context);
        MinecraftServer server = context.getSource().getServer();
        long now = universe(context).micros();
        RegionManager regions = RegionManager.of(server);
        Vec p = regions.position(record);
        Region region = regions.regionOf(record);
        Quat q = record.rotation();
        StringBuilder out = new StringBuilder();
        line(out, "id", record.id());
        line(out, "representation", "spacemod:placeholder");
        line(out, "dimension", SpaceDimension.KEY.location());
        line(out, "loaded", CraftPresence.loaded(record) != null);
        line(out, "position", p == null ? "none" : p.x() + " " + p.y() + " " + p.z());
        line(out, "region", region == null ? "none" : region.id());
        line(out, "rotation", q.x() + " " + q.y() + " " + q.z() + " " + q.w());
        line(out, "fuel_kg", record.fuelKg());
        line(out, "infinite_fuel", record.infiniteFuel());
        for (int seat = 0; seat < CraftRecord.SEATS; seat++) {
            ServerPlayer player = inSeat(server, record, seat);
            line(out, "seat" + seat, player == null ? "free" : player.getUUID());
        }
        String absent = record.aboard().entrySet().stream()
                .filter(entry -> {
                    ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                    return player == null || CraftEvents.isLeaving(player);
                })
                .map(entry -> entry.getKey() + ":" + entry.getValue())
                .collect(Collectors.joining(" "));
        line(out, "absent", absent.isEmpty() ? "none" : absent);
        line(out, "time", now);
        trajectory(out, record.orbit(), now);
        return out.substring(0, out.length() - 1);
    }

    static void trajectory(StringBuilder out, CoastingOrbit orbit, long now) {
        line(out, "trajectory", orbit == null ? "none" : "spacemod:kepler-coast");
        if (orbit != null) {
            AstroState anchor = orbit.anchor();
            line(out, "body", anchor.body());
            line(out, "anchor_time", anchor.t());
            line(out, "anchor_state", numbers(anchor.state()));
            line(out, "accuracy_lost", orbit.accuracyLost());
            boolean guaranteed = false;
            if (orbit.stateAt(now) instanceof CoastingOrbit.At at) {
                line(out, "state", numbers(at.state().state()));
                guaranteed = !orbit.accuracyLost() && at.accuracyGuaranteed();
            } else {
                CoastingOrbit.Failed failed = (CoastingOrbit.Failed) orbit.stateAt(now);
                line(out, "state", "unavailable " + failed.reason() + ", " + failed.message());
            }
            line(out, "state_guaranteed", guaranteed);
        }
    }

    static void line(StringBuilder out, String name, Object value) {
        out.append(name).append('=').append(value).append('\n');
    }

    static String numbers(StateVector state) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        return r.x() + " " + r.y() + " " + r.z() + " " + v.x() + " " + v.y() + " " + v.z();
    }

    private static String remove(CommandContext<CommandSourceStack> context) throws Refused {
        CraftRecord record = find(context);
        RegionManager.of(context.getSource().getServer()).destroy(record);
        if (record.entity() != null && !record.entity().isRemoved()) {
            record.entity().discard();
        }
        return "Removed craft " + shortId(record);
    }

    private static String seat(CommandContext<CommandSourceStack> context)
            throws Refused, CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        CraftRecord record = find(context);
        CraftEntity craft = record.orbit() == null ? findLoaded(context) : CraftPresence.loaded(record);
        int seat = IntegerArgumentType.getInteger(context, "seat");
        String refusal = craft != null ? craft.board(player, seat) : await(context, record, player, seat);
        if (refusal != null) {
            throw new Refused(refusal);
        }
        return "Seated " + player.getScoreboardName() + " in seat " + seat + " of craft " + shortId(record);
    }

    /**
     * Puts a player aboard an orbiting craft that is not in the world, to be seated as one who
     * returns is (REGION-04 R8). Refuses what {@link CraftEntity#board} refuses.
     */
    private static String await(CommandContext<CommandSourceStack> context, CraftRecord record, ServerPlayer player,
            int seat) {
        if (seat < 0 || seat >= CraftRecord.SEATS) {
            return "there is no seat " + seat;
        }
        if (player.level().dimension() != SpaceDimension.KEY) {
            return player.getScoreboardName() + " is not in the craft's dimension";
        }
        if (player.isRemoved() || !player.isAlive()) {
            return player.getScoreboardName() + " is not alive";
        }
        ServerPlayer there = inSeat(context.getSource().getServer(), record, seat);
        if (there != null && there != player) {
            return "seat " + seat + " is occupied";
        }
        if (record.orbit().stateAt(universe(context).micros()) instanceof CoastingOrbit.Failed failed) {
            return "the state of craft " + shortId(record) + " cannot be computed: " + failed.message();
        }
        CraftEvents.release(player);
        record.aboard().put(player.getUUID(), seat);
        return null;
    }

    private static String unseat(CommandContext<CommandSourceStack> context)
            throws Refused, CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        if (!CraftEvents.release(player)) {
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
        CraftEntity craft = findLoaded(context);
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
        CraftEntity craft = findLoaded(context);
        craft.setSpin(axis, rate);
        return "Craft " + craft.shortId() + " spins in " + axis.name().toLowerCase(Locale.ROOT)
                + " at " + rate + " deg/s";
    }

    private static String setFuel(CommandContext<CommandSourceStack> context, double kg) throws Refused {
        if (!(kg >= 0 && kg <= FlightTelemetry.CAPACITY_KG)) {
            throw new Refused(String.format(Locale.ROOT, "the fuel must be a finite number from 0 to %.0f kg",
                    FlightTelemetry.CAPACITY_KG));
        }
        CraftRecord record = find(context);
        CraftEntity craft = CraftPresence.loaded(record);
        if (craft != null) {
            craft.setFuelKg(kg); // Also stops an emptied engine and tells the clients.
        } else {
            record.setFuelKg(kg);
        }
        return "Set fuel of craft " + shortId(record) + " to " + (kg + 0.0) + " kg";
    }

    private static String setInfiniteFuel(CommandContext<CommandSourceStack> context, boolean on) throws Refused {
        CraftRecord record = find(context);
        CraftEntity craft = CraftPresence.loaded(record);
        if (craft != null) {
            craft.setInfiniteFuel(on);
        } else {
            record.switchInfiniteFuel(on);
        }
        return "Craft " + shortId(record) + " infinite fuel " + (on ? "on" : "off");
    }

    private static String stop(CommandContext<CommandSourceStack> context) throws Refused {
        CraftEntity craft = findLoaded(context);
        craft.stopMoving();
        return "Craft " + craft.shortId() + " stopped";
    }

    private CraftCommands() {}
}
