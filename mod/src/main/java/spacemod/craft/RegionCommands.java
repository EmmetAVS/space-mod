package spacemod.craft;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import spacemod.SpaceMod;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftCommands.Refused;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.region.RegionRule;
import spacemod.universe.StructureRecord;
import spacemod.universe.Universe;

/**
 * {@code /spacemod region} and {@code /spacemod structure}, which report and change nothing
 * (REGION-04 R9). They share the craft commands' permission, refusals and way of printing.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
final class RegionCommands {
    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(SpaceMod.MOD_ID)
                .then(Commands.literal("region")
                        .then(Commands.literal("list")
                                .executes(c -> CraftCommands.execute(c, RegionCommands::listRegions)))
                        .then(Commands.literal("record").then(id("region",
                                c -> regions(c).regions().stream().map(Region::id).toList())
                                .executes(c -> CraftCommands.execute(c, RegionCommands::region))))
                        .then(Commands.literal("player").then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> CraftCommands.execute(c, RegionCommands::player)))))
                .then(Commands.literal("structure")
                        .then(Commands.literal("list")
                                .executes(c -> CraftCommands.execute(c, RegionCommands::listStructures)))
                        .then(Commands.literal("record").then(id("structure",
                                c -> structures(c).stream().map(StructureRecord::id).toList())
                                .executes(c -> CraftCommands.execute(c, RegionCommands::structure))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> id(String name,
            Function<CommandContext<CommandSourceStack>, List<UUID>> all) {
        return Commands.argument(name, StringArgumentType.word()).suggests((context, builder) ->
                context.getSource().hasPermission(Commands.LEVEL_GAMEMASTERS)
                        ? SharedSuggestionProvider.suggest(all.apply(context).stream().map(RegionCommands::brief), builder)
                        : builder.buildFuture());
    }

    private static String brief(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static RegionManager regions(CommandContext<CommandSourceStack> context) {
        return RegionManager.of(context.getSource().getServer());
    }

    private static List<StructureRecord> structures(CommandContext<CommandSourceStack> context) {
        return Universe.of(context.getSource().getServer()).structures().values().stream()
                .filter(structure -> !structure.ended()).toList();
    }

    /** The one whose ID starts with the argument. */
    private static <T> T find(CommandContext<CommandSourceStack> context, String name, Collection<T> all,
            Function<T, UUID> id) throws Refused {
        String prefix = StringArgumentType.getString(context, name).toLowerCase(Locale.ROOT);
        List<T> matches = all.stream().filter(one -> id.apply(one).toString().startsWith(prefix)).toList();
        if (matches.size() != 1) {
            throw new Refused((matches.isEmpty() ? "no " + name + " has" : matches.size() + " " + name + "s have")
                    + " an ID starting with " + prefix);
        }
        return matches.get(0);
    }

    private static String listRegions(CommandContext<CommandSourceStack> context) {
        RegionManager regions = regions(context);
        if (regions.regions().isEmpty()) {
            return "There are no regions";
        }
        return regions.regions().stream().map(region -> brief(region.id()) + " at " + place(region.anchor())
                + ", about " + OrbitCommands.name(region.origin().anchor().body())
                + ", " + regions.craftOf(region).size() + " craft, " + regions.playersOf(region).size() + " players"
                + (region.structure() == null ? "" : ", structure " + brief(region.structure().id())))
                .collect(Collectors.joining("\n"));
    }

    private static String place(Vector3 p) {
        return String.format(Locale.ROOT, "%.1f %.1f %.1f", p.x(), p.y(), p.z());
    }

    private static String region(CommandContext<CommandSourceStack> context) throws Refused {
        RegionManager regions = regions(context);
        Region region = find(context, "region", regions.regions(), Region::id);
        long now = Universe.of(context.getSource().getServer()).micros();
        StringBuilder out = new StringBuilder();
        CraftCommands.line(out, "id", region.id());
        CraftCommands.line(out, "anchor", numbers(region.anchor()));
        CraftCommands.line(out, "time", now);
        CraftCommands.line(out, "body", region.origin().anchor().body());
        CraftCommands.line(out, "origin", region.origin().stateAt(now) instanceof CoastingOrbit.At at
                ? CraftCommands.numbers(at.state().state())
                : "unavailable " + ((CoastingOrbit.Failed) region.origin().stateAt(now)).reason());
        CraftCommands.line(out, "merge_distance", RegionRule.mergeDistance(regions.viewDistance()));
        CraftCommands.line(out, "split_distance", RegionRule.splitDistance(regions.viewDistance()));
        CraftCommands.line(out, "craft", ids(regions.craftOf(region)));
        CraftCommands.line(out, "players", ids(regions.playersOf(region)));
        CraftCommands.line(out, "structure", region.structure() == null ? "none" : region.structure().id());
        return out.substring(0, out.length() - 1);
    }

    private static String ids(List<UUID> ids) {
        return ids.isEmpty() ? "none" : ids.stream().map(UUID::toString).collect(Collectors.joining(" "));
    }

    private static String numbers(Vector3 v) {
        return v.x() + " " + v.y() + " " + v.z();
    }

    private static String player(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        RegionManager regions = regions(context);
        long now = Universe.of(player.server).micros();
        Region region = regions.regionOf(player);
        AstroState state = regions.floatingState(player);
        if (state == null) {
            // Seated players have the state of the seat they sit in, which moves with the craft.
            state = regions.seatedState(player);
        }
        Vec3 p = player.position();
        StringBuilder out = new StringBuilder();
        CraftCommands.line(out, "player", player.getUUID());
        CraftCommands.line(out, "region", region == null ? "none" : region.id());
        CraftCommands.line(out, "time", now);
        CraftCommands.line(out, "position", p.x + " " + p.y + " " + p.z);
        if (state != null) {
            CraftCommands.line(out, "body", state.body());
            CraftCommands.line(out, "state", CraftCommands.numbers(state.state()));
        }
        return out.substring(0, out.length() - 1);
    }

    private static String listStructures(CommandContext<CommandSourceStack> context) {
        List<StructureRecord> all = structures(context);
        if (all.isEmpty()) {
            return "There are no structures";
        }
        return all.stream().map(structure -> brief(structure.id()) + " at " + place(structure.anchor())
                + ", orbiting " + OrbitCommands.name(structure.orbit().anchor().body()))
                .collect(Collectors.joining("\n"));
    }

    private static String structure(CommandContext<CommandSourceStack> context) throws Refused {
        StructureRecord structure = find(context, "structure", structures(context), StructureRecord::id);
        Region region = regions(context).regionOf(structure);
        long now = Universe.of(context.getSource().getServer()).micros();
        StructureRecord.Box box = structure.box();
        StringBuilder out = new StringBuilder();
        CraftCommands.line(out, "id", structure.id());
        CraftCommands.line(out, "region", region == null ? "none" : region.id());
        CraftCommands.line(out, "anchor", numbers(structure.anchor()));
        CraftCommands.line(out, "box", box.minX() + " " + box.minY() + " " + box.minZ() + " "
                + box.maxX() + " " + box.maxY() + " " + box.maxZ());
        CraftCommands.line(out, "time", now);
        CraftCommands.trajectory(out, structure.orbit(), now);
        return out.substring(0, out.length() - 1);
    }

    private RegionCommands() {}
}
