package spacemod.client.craft;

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
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** Draws every craft the client knows of: solid layers after entities, translucent ones after the world's. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CraftDrawing {
    private static CraftMesh mesh;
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
            if (!translucent) {
                emitEffects(level, craft, pose, event.getModelViewMatrix(), event.getProjectionMatrix());
            }
        }
    }

    private static void emitEffects(ClientLevel level, CraftEntity craft, CraftPose pose,
                                    Matrix4f modelView, Matrix4f projection) {
        craft.flightTelemetry().ifPresent(telemetry -> {
            CraftEffects.EffectState state = CraftEffects.from(telemetry.thrusting(), telemetry.appliedSteering());
            CraftEffects.EffectEmitter mainLocal = CraftEffects.MAIN_EXHAUST;
            java.util.List<CraftEffects.EffectEmitter> directionalLocal = state.directional();
            ThermalState thermal = THERMAL.computeIfAbsent(craft, unused -> new ThermalState());
            long now = System.nanoTime();
            float dt = thermal.lastNanos == 0 ? 0.0f
                    : Math.min(0.25f, (now - thermal.lastNanos) / 1_000_000_000.0f);
            thermal.lastNanos = now;
            float target = state.mainExhaust()
                    ? (float) Math.max(0.0, Math.min(1.0, telemetry.throttle())) : 0.0f;
            if (state.mainExhaust()) {
                thermal.heat += (target - thermal.heat) * Math.min(1.0f, dt * 8.0f);
            } else {
                thermal.heat += (0.55f - thermal.heat) * Math.min(1.0f, dt * 1.25f);
                thermal.heat *= (float) Math.max(0.0, 1.0 - dt * 0.18);
                if (thermal.heat < 0.03f) thermal.heat = 0.0f;
            }
            CraftEffectMesh.draw(modelView, projection,
                    Minecraft.getInstance().gameRenderer.getMainCamera(), pose,
                    telemetry.throttle(), state, mainLocal, directionalLocal, thermal.heat);
        });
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
