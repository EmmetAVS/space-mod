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
import spacemod.sky.SkyVector;

/**
 * Client command {@code /spacemodsky}, permission level 2 (R7): choose the viewer position the sky
 * is drawn from and report where each body should appear. It has its own root because client
 * commands run before server ones, so sharing {@code /spacemod} would invite clashes.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyCommands {
    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> viewer = Commands.literal("viewer");
        for (String preset : SkyScene.PRESETS.keySet()) {
            viewer.then(Commands.literal(preset).executes(context -> {
                SkyState.set(SkyScene.preset(preset));
                return say(context, "Viewer set to " + preset);
            }));
        }
        viewer.then(Commands.literal("at")
                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                        .executes(SkyCommands::viewerAt)))));
        event.getDispatcher().register(Commands.literal("spacemodsky")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(viewer)
                .then(Commands.literal("report").executes(context -> {
                    for (String line : report(SkyState.scene())) {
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
            SkyState.set(SkyState.scene().withViewer(metres));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal("Rejected: " + e.getMessage()));
            return 0;
        }
        return say(context, "Viewer set to " + metres.x() / 1000.0 + " " + metres.y() / 1000.0
                + " " + metres.z() / 1000.0 + " km");
    }

    /** One line per body: yaw and pitch to look at its centre, angular diameter and distance. */
    public static java.util.List<String> report(SkyScene scene) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (BodyView v : scene.view()) {
            double diameter = v.angularDiameterDegrees();
            lines.add(String.format(Locale.ROOT, "%s: yaw %.1f, pitch %.1f, %s deg across, %.0f km",
                    v.body().id(), clean(v.yawDegrees()), clean(v.pitchDegrees()),
                    diameter >= 10 ? String.format(Locale.ROOT, "%.1f", diameter)
                            : String.format(Locale.ROOT, "%.2f", diameter),
                    v.distance() / 1000.0));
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
