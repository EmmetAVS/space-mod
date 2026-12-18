package spacemod.client.craft;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import spacemod.SpaceMod;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** Draws every craft the client knows of: solid layers after entities, translucent ones after the world's. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CraftDrawing {
    private static final double EFFECT_REACH = 14;
    private static CraftMesh mesh;
    /** The synchronized readings effects are drawn from; {@link EffectCapture} alone replaces it. */
    static Function<CraftEntity, Optional<FlightTelemetry>> readings = CraftEntity::flightTelemetry;
    private static final java.util.Map<CraftEntity, ThermalState> THERMAL = new java.util.WeakHashMap<>();

    private static final class ThermalState {
        float heat;
        long lastNanos;
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        boolean translucent;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            translucent = false;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            translucent = true;
        } else {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof CraftEntity craft)
                    || !event.getFrustum().isVisible(craft.getBoundingBoxForCulling().inflate(2))) {
                continue;
            }
            if (mesh == null) {
                mesh = new CraftMesh(level);
            }
            CraftPose pose = craft.pose(partialTick);
            Vec p = pose.position();
            Quat q = pose.rotation();
            Vec centre = CraftDesign.CENTRE;
            // Camera-relative before narrowing to float, so craft far from the origin do not jitter.
            Matrix4f modelView = new Matrix4f(event.getModelViewMatrix())
                    .translate((float) (p.x() - camera.x), (float) (p.y() - camera.y), (float) (p.z() - camera.z))
                    .rotate(new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()))
                    .translate((float) -centre.x(), (float) -centre.y(), (float) -centre.z());
            mesh.draw(modelView, event.getProjectionMatrix(), translucent);
        }
        if (!translucent) {
            drawEffects(level, event, partialTick);
        }
    }

    /**
     * Nozzles and exhaust, from the synchronized flight readings alone. A pass of its own after
     * every hull, and with a wider culling box: the plume reaches well beyond the craft.
     */
    private static void drawEffects(ClientLevel level, RenderLevelStageEvent event, float partialTick) {
        Vec3 camera = event.getCamera().getPosition();
        float seconds = (float) (System.nanoTime() % 600_000_000_000L / 1e9);
        List<CraftEntity> shown = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft
                    && event.getFrustum().isVisible(craft.getBoundingBoxForCulling().inflate(EFFECT_REACH))) {
                shown.add(craft);
            }
        }
        // Every nozzle first: they are opaque, and the exhaust is added over them.
        for (CraftEntity craft : shown) {
            CraftPose pose = craft.pose(partialTick);
            CraftEffectRenderer.drawNozzles(local(event, pose, camera), event.getProjectionMatrix(),
                    heat(craft));
        }
        for (CraftEntity craft : shown) {
            readings.apply(craft).ifPresent(telemetry -> {
                CraftPose pose = craft.pose(partialTick);
                CraftEffectRenderer.drawExhaust(local(event, pose, camera), event.getProjectionMatrix(),
                        seconds, CraftEffects.from(telemetry.thrusting(), telemetry.appliedSteering()),
                        telemetry.throttle());
            });
        }
    }

    /** From craft-local coordinates about the craft's centre to view space. */
    private static Matrix4f local(RenderLevelStageEvent event, CraftPose pose, Vec3 camera) {
        Vec p = pose.position();
        Quat q = pose.rotation();
        // Camera-relative before narrowing to float, so craft far from the origin do not jitter.
        return new Matrix4f(event.getModelViewMatrix())
                .translate((float) (p.x() - camera.x), (float) (p.y() - camera.y), (float) (p.z() - camera.z))
                .rotate(new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()));
    }

    // Looks only: the bell's lining heats while the engine fires and cools after it stops.
    private static float heat(CraftEntity craft) {
        ThermalState thermal = THERMAL.computeIfAbsent(craft, unused -> new ThermalState());
        long now = System.nanoTime();
        float dt = thermal.lastNanos == 0 ? 0.0f
                : Math.min(0.25f, (now - thermal.lastNanos) / 1_000_000_000.0f);
        thermal.lastNanos = now;
        FlightTelemetry telemetry = readings.apply(craft).orElse(null);
        if (telemetry != null && telemetry.thrusting()) {
            float target = 0.45f + 0.55f * (float) Math.max(0.0, Math.min(1.0, telemetry.throttle()));
            thermal.heat += (target - thermal.heat) * Math.min(1.0f, dt * 4.0f);
        } else {
            thermal.heat *= (float) Math.exp(-dt / 2.5f);
        }
        return thermal.heat;
    }

    private static void forget() {
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
    }

    // The mesh holds texture coordinates into the block atlas, which a resource reload moves.
    @SubscribeEvent
    static void onAtlasStitched(TextureAtlasStitchedEvent event) {
        Minecraft.getInstance().execute(CraftDrawing::forget);
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }

    private CraftDrawing() {}
}
