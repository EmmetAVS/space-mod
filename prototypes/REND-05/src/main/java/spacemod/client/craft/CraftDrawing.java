// REND-05 prototype copy of mod/src/main/java/spacemod/client/craft/CraftDrawing.java. Each frame it draws
// what rend05.client.ClientCraft plans: craft as the product draws their entities, or from their state,
// shrunk inside the far plane, as a point when too small for a hull, and not at all behind a body.
package spacemod.client.craft;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import rend05.client.ClientCraft;
import rend05.view.Chooser;
import rend05.view.FramePlan;
import rend05.view.Placement;
import spacemod.SpaceMod;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** Draws every craft the client knows of: solid layers after entities, translucent ones after the world's. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CraftDrawing {
    private static final double EFFECT_REACH = 14;
    private static CraftMesh mesh;
    /** The synchronized readings effects are drawn from; {@link EffectCapture} alone replaces it. */
    static Function<CraftEntity, Optional<FlightTelemetry>> readings = CraftEntity::flightTelemetry;
    /** By craft, so that a hand-over keeps a bell's heat. */
    private static final java.util.Map<UUID, ThermalState> THERMAL = new java.util.HashMap<>();
    private static VertexBuffer point;
    private static long drawNanos;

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
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return;
        }
        long started = System.nanoTime();
        Vec3 camera = event.getCamera().getPosition();
        ClientCraft.Picture picture = translucent ? ClientCraft.picture() : ClientCraft.plan(
                event.getPartialTick().getGameTimeDeltaPartialTick(true), new Vec(camera.x, camera.y, camera.z),
                minecraft.gameRenderer.getDepthFar(), pixelsPerRadian(event.getProjectionMatrix()));
        if (picture == null) {
            return;
        }
        // For the picture check the other craft are drawn in the marking colour, hulls and points alone,
        // and the viewer's own hull, which would be in the way, not at all.
        boolean marking = ClientCraft.control().picture();
        for (FramePlan.Drawn drawn : picture.drawn()) {
            if (!visible(event, picture, drawn, 2) || (marking && drawn.id().equals(picture.own()))) {
                continue;
            }
            picture.inView().add(drawn.id());
            if (marking) {
                RenderSystem.setShaderColor(1, 0, 1, 1);
            }
            if (drawn.hullShare() > 0) {
                if (mesh == null) {
                    mesh = new CraftMesh(level);
                }
                Vec centre = CraftDesign.CENTRE;
                Matrix4f modelView = local(event, drawn, camera)
                        .translate((float) -centre.x(), (float) -centre.y(), (float) -centre.z());
                mesh.draw(modelView, event.getProjectionMatrix(), translucent);
            }
            if (!translucent && drawn.hullShare() < 1) {
                drawPoint(event, drawn, camera);
            }
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
        if (!translucent && !marking) {
            drawEffects(event, picture);
        }
        drawNanos += System.nanoTime() - started;
    }

    /** The time spent drawing craft since this was last asked for. */
    public static long takeDrawNanos() {
        long spent = drawNanos;
        drawNanos = 0;
        return spent;
    }

    public static double pixelsPerRadian(Matrix4f projection) {
        return Minecraft.getInstance().getMainRenderTarget().height / 2.0 * projection.m11();
    }

    /** Whether the view can contain any of the drawing, {@code reach} about the hull included. */
    private static boolean visible(RenderLevelStageEvent event, ClientCraft.Picture picture, FramePlan.Drawn drawn,
            double reach) {
        if (drawn.hidden()) {
            return false;
        }
        CraftEntity entity = drawn.source() == Chooser.Source.ENTITY ? picture.entities().get(drawn.id()) : null;
        if (entity != null) {
            return event.getFrustum().isVisible(entity.getBoundingBoxForCulling().inflate(reach));
        }
        Vec3 camera = event.getCamera().getPosition();
        Vec at = drawn.centre().sub(new Vec(camera.x, camera.y, camera.z)).scale(drawn.scale());
        double half = (Placement.HULL_LENGTH / 2 + reach) * drawn.scale();
        return event.getFrustum().isVisible(new AABB(camera.add(at.x(), at.y(), at.z()),
                camera.add(at.x(), at.y(), at.z())).inflate(half));
    }

    /**
     * Nozzles and exhaust: an entity's from its synchronized flight readings alone, a state drawing's from
     * the record. A pass of its own after every hull, and with a wider culling box: the plume reaches well
     * beyond the craft.
     */
    private static void drawEffects(RenderLevelStageEvent event, ClientCraft.Picture picture) {
        Vec3 camera = event.getCamera().getPosition();
        float seconds = (float) (System.nanoTime() % 600_000_000_000L / 1e9);
        List<FramePlan.Drawn> shown = new ArrayList<>();
        for (FramePlan.Drawn drawn : picture.drawn()) {
            if (drawn.hullShare() > 0 && visible(event, picture, drawn, EFFECT_REACH)) {
                shown.add(drawn);
            }
        }
        // Every nozzle first: they are opaque, and the exhaust is added over them.
        // REND-05: the throat of the bell lies 3 cm off the rear of the hull, which the depth buffer cannot
        // tell apart from about 150 m on, so hull showed through it in flashes. The nozzles win that tie.
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        for (FramePlan.Drawn drawn : shown) {
            Engine engine = engine(picture, drawn);
            CraftEffectRenderer.drawNozzles(local(event, drawn, camera), event.getProjectionMatrix(),
                    heat(drawn.id(), engine));
        }
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        for (FramePlan.Drawn drawn : shown) {
            Engine engine = engine(picture, drawn);
            if (engine != null) {
                CraftEffectRenderer.drawExhaust(local(event, drawn, camera), event.getProjectionMatrix(), seconds,
                        CraftEffects.from(engine.thrusting(), engine.steering()), engine.throttle());
            }
        }
    }

    private record Engine(boolean thrusting, Vec steering, double throttle) {}

    private static Engine engine(ClientCraft.Picture picture, FramePlan.Drawn drawn) {
        if (drawn.engine() != null) {
            return new Engine(drawn.engine().thrusting(), drawn.engine().steering(), drawn.engine().throttle());
        }
        CraftEntity entity = picture.entities().get(drawn.id());
        return entity == null ? null : readings.apply(entity)
                .map(t -> new Engine(t.thrusting(), t.appliedSteering(), t.throttle())).orElse(null);
    }

    /**
     * From craft-local coordinates about the craft's centre to view space. A distant craft's drawing is
     * shrunk about the eye, which leaves the picture as it is and keeps it inside the far plane.
     */
    private static Matrix4f local(RenderLevelStageEvent event, FramePlan.Drawn drawn, Vec3 camera) {
        Vec p = drawn.centre();
        Quat q = drawn.rotation();
        double s = drawn.scale();
        // Camera-relative before narrowing to float, so craft far from the origin do not jitter.
        return new Matrix4f(event.getModelViewMatrix())
                .translate((float) ((p.x() - camera.x) * s), (float) ((p.y() - camera.y) * s),
                        (float) ((p.z() - camera.z) * s))
                .rotate(new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()))
                .scale((float) s);
    }

    /** A craft too far off to be seen as a hull: a square of a fixed size on the screen. */
    private static void drawPoint(RenderLevelStageEvent event, FramePlan.Drawn drawn, Vec3 camera) {
        if (point == null) {
            BufferBuilder builder = Tesselator.getInstance()
                    .begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            builder.addVertex(-0.5f, -0.5f, 0).setColor(230, 235, 245, 255);
            builder.addVertex(0.5f, -0.5f, 0).setColor(230, 235, 245, 255);
            builder.addVertex(0.5f, 0.5f, 0).setColor(230, 235, 245, 255);
            builder.addVertex(-0.5f, 0.5f, 0).setColor(230, 235, 245, 255);
            point = new VertexBuffer(VertexBuffer.Usage.STATIC);
            point.bind();
            point.upload(builder.buildOrThrow());
        }
        Vec rel = drawn.centre().sub(new Vec(camera.x, camera.y, camera.z)).scale(drawn.scale());
        double side = Placement.POINT_ALONE * drawn.distance() * drawn.scale()
                / pixelsPerRadian(event.getProjectionMatrix());
        Matrix4f modelView = new Matrix4f(event.getModelViewMatrix())
                .translate((float) rel.x(), (float) rel.y(), (float) rel.z())
                .rotate(event.getCamera().rotation())
                .scale((float) side);
        float light = (float) Placement.pointBrightness(drawn.distance());
        float[] tint = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(tint[0] * light, tint[1] * light, tint[2] * light,
                (float) (1 - drawn.hullShare()));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        point.bind();
        point.drawWithShader(modelView, event.getProjectionMatrix(), GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
    }

    // Looks only: the bell's lining heats while the engine fires and cools after it stops.
    private static float heat(UUID craft, Engine engine) {
        ThermalState thermal = THERMAL.computeIfAbsent(craft, unused -> new ThermalState());
        long now = System.nanoTime();
        float dt = thermal.lastNanos == 0 ? 0.0f
                : Math.min(0.25f, (now - thermal.lastNanos) / 1_000_000_000.0f);
        thermal.lastNanos = now;
        if (engine != null && engine.thrusting()) {
            float target = 0.45f + 0.55f * (float) Math.max(0.0, Math.min(1.0, engine.throttle()));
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
        THERMAL.clear();
        forget();
    }

    private CraftDrawing() {}
}
