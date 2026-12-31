package spacemod.client;

import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import spacemod.SpaceMod;
import spacemod.client.craft.PilotKeys;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;
import spacemod.instruments.ScreenMarker;
import spacemod.instruments.TargetReadout;
import spacemod.instruments.TargetText;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.target.TargetUpdate;

/** The pilot's panel and marker for their target (UI-05 R2), from what the server last sent. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class TargetHud {
    private static final int MARGIN = 8;
    private static final int PADDING = 8;
    private static final int ROW_HEIGHT = 11;
    private static final int EDGE = 16;
    private static final int BACKGROUND = 0xE517222E;
    private static final int BORDER = 0xFF354858;
    private static final int ACCENT = 0xFF83D8E7;
    private static final int LABEL = 0xFFB3C3D1;
    private static final int VALUE = 0xFFF4F8FB;
    private static final int MARK = 0xFFFFC857;
    /** How far the advance of a value by its velocity is trusted. */
    private static final double MOST_SECONDS = 0.5;
    /** A drawn entity this near to where the server says the target is, is the target. */
    private static final double DRAWN_WITHIN = 32;
    /** Seconds by which drawn entities may trail behind, at the target's speed. */
    private static final double DRAWN_LAG = 0.3;

    private static TargetUpdate.Content target;
    private static Matrix4f projection;
    private static Vec3 camera;

    static {
        TargetUpdate.onReceived = message -> target = message.content().orElse(null);
    }

    static boolean isTarget(UUID id) {
        return target != null && target.id().equals(id);
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.level.dimension() != SpaceDimension.KEY) {
            target = null;
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        target = null;
    }

    // The view of the frame being drawn, for the layer that follows.
    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            projection = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
            camera = event.getCamera().getPosition();
        }
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "target"), TargetHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        CraftEntity craft = PilotKeys.pilotedCraft(player);
        if (target == null || craft == null || !SkyState.hasTime() || minecraft.options.hideGui
                || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
        double seconds = Math.clamp((SkyState.timeAt(partial) - target.t()) / 1e6, -MOST_SECONDS, MOST_SECONDS);
        Vector3 separation = target.separation().plus(target.relativeVelocity().scale(seconds));
        // One set of numbers for the panel and the marker.
        TargetText text = TargetText.of(target.name(), TargetReadout.of(separation, target.relativeVelocity()));
        drawCard(graphics, minecraft.font, text);
        if (minecraft.screen == null && projection != null) {
            drawMarker(graphics, minecraft.font, towards(craft, separation, partial), text.distance());
        }
    }

    /** From the camera to the target: to what is drawn of it, or else along the separation. */
    private static Vector3 towards(CraftEntity own, Vector3 separation, float partial) {
        Vec3 drawn = drawn(partial);
        if (drawn != null) {
            Vec centre = own.pose(partial).position();
            Vector3 apart = new Vector3(drawn.x - centre.x(), drawn.y - centre.y(), drawn.z - centre.z());
            // The same place in Minecraft can stand for another place in space.
            if (apart.minus(separation).norm()
                    <= DRAWN_WITHIN + DRAWN_LAG * target.relativeVelocity().norm()) {
                return new Vector3(drawn.x - camera.x, drawn.y - camera.y, drawn.z - camera.z);
            }
        }
        return separation;
    }

    /** Where the client draws the middle of the target, or null if it does not have it. */
    private static Vec3 drawn(float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        if (target.player()) {
            Player player = minecraft.level.getPlayerByUUID(target.id());
            return player == null ? null : player.getPosition(partial).add(0, player.getBbHeight() / 2, 0);
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft && craft.craftId().equals(target.id())) {
                Vec at = craft.pose(partial).position();
                return new Vec3(at.x(), at.y(), at.z());
            }
        }
        return null;
    }

    private static void drawCard(GuiGraphics graphics, Font font, TargetText text) {
        String distance = TargetText.DISTANCE + "  " + text.distance();
        int width = 112;
        for (String line : new String[] {text.name(), distance, text.closing()}) {
            width = Math.max(width, font.width(line) + 2 * PADDING);
        }
        int height = 56;
        // Beside UI-02's card, however narrow the window.
        int room = graphics.guiWidth() - NavigationHud.cardRight() - 2 * MARGIN;
        float scale = Math.min(1, (float) room / width);
        graphics.pose().pushPose();
        graphics.pose().translate(graphics.guiWidth() - MARGIN - width * scale, MARGIN, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.fill(0, 0, width, height, BACKGROUND);
        graphics.fill(0, 0, width, 1, ACCENT);
        graphics.fill(0, 1, 1, height, BORDER);
        graphics.fill(width - 1, 1, width, height, BORDER);
        graphics.fill(0, height - 1, width, height, BORDER);
        graphics.drawString(font, TargetText.TITLE, PADDING, 8, ACCENT, false);
        graphics.drawString(font, text.name(), PADDING, 20, LABEL, false);
        graphics.drawString(font, distance, PADDING, 20 + ROW_HEIGHT, VALUE, false);
        graphics.drawString(font, text.closing(), PADDING, 20 + 2 * ROW_HEIGHT, VALUE, false);
        graphics.pose().popPose();
    }

    private static void drawMarker(GuiGraphics graphics, Font font, Vector3 towards, String distance) {
        double length = towards.norm();
        if (length == 0) {
            return;
        }
        // Only the direction matters; at a fixed length neither the far plane nor float has a say.
        Vector3 at = towards.scale(100 / length);
        Vector4f clip = projection.transform(new Vector4f((float) at.x(), (float) at.y(), (float) at.z(), 1));
        ScreenMarker marker = ScreenMarker.of(clip.x, clip.y, clip.w, graphics.guiWidth(), graphics.guiHeight(), EDGE);
        graphics.pose().pushPose();
        graphics.pose().translate(marker.x(), marker.y(), 0);
        if (marker.onScreen()) {
            // A diamond outline, so that the target shows through it.
            int size = 6;
            for (int row = -size; row <= size; row++) {
                int half = size - Math.abs(row);
                graphics.fill(-half - 1, row, -half + 1, row + 1, MARK);
                graphics.fill(half - 1, row, half + 1, row + 1, MARK);
            }
        } else {
            graphics.pose().pushPose();
            graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) marker.angle()));
            for (int column = 0; column <= 9; column++) {
                int half = (9 - column) / 2;
                graphics.fill(column - 2, -half - 1, column - 1, half + 1, MARK);
            }
            graphics.pose().popPose();
        }
        // Beside the marker, on whichever side has room.
        int width = font.width(distance);
        int x = marker.x() + 11 + width < graphics.guiWidth() ? 11 : -11 - width;
        graphics.drawString(font, distance, x, -4, VALUE);
        graphics.pose().popPose();
    }

    private TargetHud() {}
}
