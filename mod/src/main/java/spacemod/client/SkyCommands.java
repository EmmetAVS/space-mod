package spacemod.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import spacemod.SpaceMod;
import spacemod.sky.SkyScene;
import spacemod.sky.SkyScene.BodyView;
import spacemod.sky.SkyScene.SurfaceCoordinates;
import spacemod.sky.SkyVector;

/**
 * Client command {@code /spacemodsky}, permission level 2: choose a viewer position for the sky or
 * return to the automatic one (FLY-01 R6), and report where each body should appear. It has its own root because client
 * commands run before server ones, so sharing {@code /spacemod} would invite clashes.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyCommands {
    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> viewer = Commands.literal("viewer");
        for (String preset : SkyScene.PRESETS.keySet()) {
            viewer.then(Commands.literal(preset).executes(context -> {
                SkyState.setManual(SkyScene.preset(preset));
                return say(context, "Viewer set to " + preset);
            }));
        }
        viewer.then(Commands.literal("auto").executes(context -> {
            SkyState.setManual(null);
            return say(context, "Viewer set to auto");
        }));
        viewer.then(Commands.literal("at")
                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                        .executes(SkyCommands::viewerAt)))));
        event.getDispatcher().register(Commands.literal("spacemodsky")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(viewer)
                .then(Commands.literal("report").executes(context -> {
                    SkyState.Drawn drawn = SkyState.drawn();
                    say(context, drawn.source());
                    for (String line : report(drawn.scene())) {
                        say(context, line);
                    }
                    return 1;
                })));
    }

    private static int viewerAt(CommandContext<CommandSourceStack> context) {
        // Kilometres in the scene's frame; a position the scene refuses leaves the viewer as it was.
        SkyVector metres = new SkyVector(
                DoubleArgumentType.getDouble(context, "x") * 1000.0,
                DoubleArgumentType.getDouble(context, "y") * 1000.0,
                DoubleArgumentType.getDouble(context, "z") * 1000.0);
        try {
            SkyState.setManual(SkyScene.defaultScene().withViewer(metres));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal("Rejected: " + e.getMessage()));
            return 0;
        }
        return say(context, "Viewer set to " + metres.x() / 1000.0 + " " + metres.y() / 1000.0
                + " " + metres.z() / 1000.0 + " km");
    }

    /** One line per body: direction, size, distance, and surface coordinates if mapped. */
    public static java.util.List<String> report(SkyScene scene) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (BodyView v : scene.view()) {
            double diameter = v.angularDiameterDegrees();
            String line = String.format(Locale.ROOT, "%s: yaw %.1f, pitch %.1f, %s deg across, %.0f km",
                    v.body().id(), clean(v.yawDegrees()), clean(v.pitchDegrees()),
                    diameter >= 10 ? String.format(Locale.ROOT, "%.1f", diameter)
                            : String.format(Locale.ROOT, "%.2f", diameter),
                    v.distance() / 1000.0);
            if (v.body().hasMap()) {
                SurfaceCoordinates under = scene.under(v.body());
                line += String.format(Locale.ROOT, ", under %.1f, %.1f",
                        clean(under.latitudeDegrees()), clean(under.longitudeDegrees()));
            }
            lines.add(line);
        }
        return lines;
    }

    /** Avoids printing "-0.0". */
    private static double clean(double degrees) {
        return Math.abs(degrees) < 0.05 ? 0.0 : degrees;
    }

    private static int say(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private SkyCommands() {}
}
