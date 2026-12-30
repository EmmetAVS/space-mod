package world01.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.ClockSync;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import world01.math.Site;
import world01.math.Veil;

/**
 * The Overworld's sky in the space dimension, near the ground: at the crossing the picture stays as it was, and space
 * and the planet come through with height ({@link Veil}). It is what Minecraft drew last on the surface: the colours,
 * the sun and the moon. Not its stars, nor the glow of a sunrise.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SurfaceSky {
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON =
            ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");
    private static final ResourceLocation INSTRUMENTS =
            ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "navigation");
    private static final int RINGS = 24;
    private static final int SIDES = 32;
    private static final float RADIUS = 100;

    // As last seen on the surface. Until then: plains at noon, at a render distance of 10.
    private static float[] sky = {0.47f, 0.65f, 1.0f};
    private static float[] fog = {0.64f, 0.79f, 1.0f};
    private static float timeOfDay;
    private static int moonPhase;

    /** What the player's craft is above: the opacity there, and the directions of the ground's axes in the world's. */
    private record View(float opacity, Vector3 east, Vector3 up, Vector3 south) {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void remember(ViewportEvent.ComputeFogColor event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.dimension() != Level.OVERWORLD
                || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float partial = (float) event.getPartialTick();
        Vec3 colour = level.getSkyColor(event.getCamera().getPosition(), partial);
        sky = new float[] {(float) colour.x, (float) colour.y, (float) colour.z};
        fog = new float[] {event.getRed(), event.getGreen(), event.getBlue()};
        timeOfDay = level.getTimeOfDay(partial);
        moonPhase = level.getMoonPhase();
    }

    /** Null where nothing of the surface's sky is left, or the craft's place is not known. */
    private static View view() {
        LocalPlayer player = Minecraft.getInstance().player;
        ClockSync clock = ClockSync.received();
        if (player == null || clock == null || player.level().dimension() != SpaceDimension.KEY
                || !(player.getVehicle() instanceof CraftEntity craft)) {
            return null;
        }
        // The clock of the last tick: the ground turns by 0.0002 degrees in one.
        AstroState state = craft.astroState(clock.micros()).orElse(null);
        if (state == null || !state.body().equals(BodyCatalog.EARTH)) {
            return null;
        }
        Vector3 r = state.state().position();
        float opacity = (float) Veil.opacity(r.norm() - Site.RADIUS);
        if (opacity <= 0) {
            return null;
        }
        Vector3 up = r.scale(1 / r.norm());
        Vector3 east = Bodies.CATALOG.axes(BodyCatalog.EARTH, state.t()).pole().cross(up);
        east = east.scale(1 / east.norm());
        return new View(opacity, NativeAxes.toNative(east), NativeAxes.toNative(up),
                NativeAxes.toNative(east.cross(up)));
    }

    /** Over the space dimension's finished sky, before anything else. {@code modelView} is the camera's rotation. */
    public static void draw(Matrix4f modelView) {
        View view = Pictures.plainSky() ? null : view();
        if (view == null) {
            return;
        }
        Vector3 e = view.east;
        Vector3 u = view.up;
        Vector3 s = view.south;
        Matrix4f pose = new Matrix4f(modelView).mul(new Matrix4f(
                (float) e.x(), (float) e.y(), (float) e.z(), 0, (float) u.x(), (float) u.y(), (float) u.z(), 0,
                (float) s.x(), (float) s.y(), (float) s.z(), 0, 0, 0, 0, 1));
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        dome(pose, view.opacity);
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        lights(pose, view.opacity);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    private static void dome(Matrix4f pose, float alpha) {
        double end = Minecraft.getInstance().gameRenderer.getRenderDistance();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder quads = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_COLOR);
        for (int ring = 0; ring <= RINGS; ring++) {
            boolean last = ring == RINGS; // From the lowest ring to straight down: all fog.
            double top = Veil.ring(ring, RINGS, end);
            double bottom = last ? end : Veil.ring(ring + 1, RINGS, end);
            double high = Veil.elevation(top);
            double low = last ? -Math.PI / 2 : Veil.elevation(bottom);
            // The last one in steps, or its flat sides would pass behind the eye.
            int steps = last ? 8 : 1;
            for (int step = 0; step < steps; step++) {
                double a = high + (low - high) * step / steps;
                double b = high + (low - high) * (step + 1) / steps;
                for (int side = 0; side < SIDES; side++) {
                    vertex(quads, pose, a, side, Veil.fog(top, end), alpha);
                    vertex(quads, pose, b, side, Veil.fog(bottom, end), alpha);
                    vertex(quads, pose, b, side + 1, Veil.fog(bottom, end), alpha);
                    vertex(quads, pose, a, side + 1, Veil.fog(top, end), alpha);
                }
            }
        }
        BufferUploader.drawWithShader(quads.buildOrThrow());
    }

    private static void vertex(BufferBuilder quads, Matrix4f pose, double elevation, int side, double share,
            float alpha) {
        double azimuth = 2 * Math.PI * (side % SIDES) / SIDES;
        double flat = RADIUS * Math.cos(elevation);
        float f = (float) share;
        quads.addVertex(pose, (float) (flat * Math.cos(azimuth)), (float) (RADIUS * Math.sin(elevation)),
                (float) (flat * Math.sin(azimuth))).setColor(Mth.lerp(f, sky[0], fog[0]), Mth.lerp(f, sky[1], fog[1]),
                Mth.lerp(f, sky[2], fog[2]), alpha);
    }

    // As LevelRenderer.renderSky draws them.
    private static void lights(Matrix4f pose, float alpha) {
        Matrix4f turned = new Matrix4f(pose).rotateY(-Mth.HALF_PI).rotateX(timeOfDay * Mth.TWO_PI);
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, SUN);
        BufferBuilder sun = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        sun.addVertex(turned, -30, 100, -30).setUv(0, 0);
        sun.addVertex(turned, 30, 100, -30).setUv(1, 0);
        sun.addVertex(turned, 30, 100, 30).setUv(1, 1);
        sun.addVertex(turned, -30, 100, 30).setUv(0, 1);
        BufferUploader.drawWithShader(sun.buildOrThrow());
        float left = moonPhase % 4 / 4f;
        float top = moonPhase / 4 % 2 / 2f;
        RenderSystem.setShaderTexture(0, MOON);
        BufferBuilder moon = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        moon.addVertex(turned, -20, -100, 20).setUv(left + 0.25f, top + 0.5f);
        moon.addVertex(turned, 20, -100, 20).setUv(left, top + 0.5f);
        moon.addVertex(turned, 20, -100, -20).setUv(left, top);
        moon.addVertex(turned, -20, -100, -20).setUv(left + 0.25f, top);
        BufferUploader.drawWithShader(moon.buildOrThrow());
    }

    /** The orbit's panel would otherwise appear in the frame of the crossing; it comes once space is mostly seen. */
    @SubscribeEvent
    static void instruments(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(INSTRUMENTS)) {
            View view = view();
            if (view != null && view.opacity > 0.5f) {
                event.setCanceled(true);
            }
        }
    }

    private SurfaceSky() {}
}
