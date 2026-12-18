package spacemod.client.craft;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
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
                emitEffects(level, craft, pose);
            }
        }
    }

    private static void emitEffects(ClientLevel level, CraftEntity craft, CraftPose pose) {
        craft.flightTelemetry().ifPresent(telemetry -> {
            CraftEffects.EffectState state = CraftEffects.from(telemetry.thrusting(), telemetry.appliedSteering());
            if (state.mainExhaust()) {
                CraftEffects.EffectEmitter main = CraftEffects.transform(CraftEffects.MAIN_EXHAUST, pose);
                addParticle(level, ParticleTypes.SMOKE, main, 0.0, 0.12);
                addParticle(level, ParticleTypes.FLAME, main, 0.02, 0.05);
            }
            for (CraftEffects.EffectEmitter local : state.directional()) {
                CraftEffects.EffectEmitter emitter = CraftEffects.transform(local, pose);
                addParticle(level, ParticleTypes.END_ROD, emitter, 0.01, 0.08);
            }
        });
    }

    private static void addParticle(ClientLevel level, net.minecraft.core.particles.ParticleOptions type,
                                    CraftEffects.EffectEmitter emitter, double spread, double speed) {
        Vec o = emitter.origin();
        Vec d = emitter.direction();
        level.addParticle(type,
                o.x(), o.y(), o.z(),
                d.x() * speed + (Math.random() - 0.5) * spread,
                d.y() * speed + (Math.random() - 0.5) * spread,
                d.z() * speed + (Math.random() - 0.5) * spread);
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
