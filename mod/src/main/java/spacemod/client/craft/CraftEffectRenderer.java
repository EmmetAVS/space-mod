package spacemod.client.craft;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.Vec;

/** Small, client-only emissive geometry for spacecraft propulsion effects. */
final class CraftEffectRenderer {
    static void draw(Matrix4f modelView, Matrix4f projection, Camera camera,
                     CraftEffects.EffectState state, double throttle,
                     CraftEffects.EffectEmitter mainWorld,
                     java.util.List<CraftEffects.EffectEmitter> directionalWorld) {
        if (!state.mainExhaust() && directionalWorld.isEmpty()) {
            return;
        }

        BufferBuilder builder = Tesselator.getInstance().begin(
                VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        if (state.mainExhaust()) {
            double level = Math.max(0.0, Math.min(1.0, throttle));
            float length = (float) (3.0 + 5.0 * level);
            float bellRadius = (float) (0.55 + 0.45 * level);
            float outerRadius = (float) (1.15 + 0.85 * level);

            addBell(builder, camera, mainWorld, (float) (0.20 + 0.15 * level),
                    (float) (0.24 + 0.10 * level), 255, 243, 214, 220);
            addBell(builder, camera, mainWorld, length * 0.38f, bellRadius,
                    179, 157, 219, 150);
            addBell(builder, camera, mainWorld, length, outerRadius,
                    92, 124, 250, 82);
            addNozzleGlow(builder, camera, mainWorld);
        }
        for (CraftEffects.EffectEmitter emitter : directionalWorld) {
            addJet(builder, camera, emitter);
        }

        MeshData data = builder.build();
        if (data == null) {
            return;
        }

        RenderType.translucent().setupRenderState();
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.blendFunc(
                com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);

        net.minecraft.client.renderer.ShaderInstance shader = GameRenderer.getPositionColorShader();
        com.mojang.blaze3d.vertex.VertexBuffer buffer = new com.mojang.blaze3d.vertex.VertexBuffer(
                com.mojang.blaze3d.vertex.VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(data);
        if (shader != null) {
            buffer.drawWithShader(modelView, projection, shader);
        }

        com.mojang.blaze3d.vertex.VertexBuffer.unbind();
        buffer.close();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.blendFunc(
                com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderType.translucent().clearRenderState();
        BufferUploader.invalidate();
    }

    private static void addBell(BufferBuilder builder, Camera camera,
                                CraftEffects.EffectEmitter emitter, float length, float maxRadius,
                                int red, int green, int blue, int alpha) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);

        float[] distances = {0.0f, length * 0.18f, length * 0.48f, length * 0.78f, length};
        float[] radii = {0.12f, maxRadius * 0.72f, maxRadius,
                maxRadius * 0.82f, maxRadius * 0.10f};

        for (int ring = 0; ring < distances.length - 1; ring++) {
            Vec near = origin.add(direction.scale(distances[ring]));
            Vec far = origin.add(direction.scale(distances[ring + 1]));
            float nearRadius = radii[ring];
            float farRadius = radii[ring + 1];
            quad(builder, camera,
                    near.add(up.scale(nearRadius)), near.add(right.scale(nearRadius)),
                    far.add(up.scale(farRadius)), far.add(right.scale(farRadius)),
                    red, green, blue, ring == 0 ? alpha : alpha * 7 / 10);
            quad(builder, camera,
                    near.add(right.scale(nearRadius)), near.add(up.scale(-nearRadius)),
                    far.add(right.scale(farRadius)), far.add(up.scale(-farRadius)),
                    red, green, blue, ring == 0 ? alpha : alpha * 7 / 10);
            quad(builder, camera,
                    near.add(up.scale(-nearRadius)), near.add(right.scale(-nearRadius)),
                    far.add(up.scale(-farRadius)), far.add(right.scale(-farRadius)),
                    red, green, blue, ring == 0 ? alpha : alpha * 7 / 10);
            quad(builder, camera,
                    near.add(right.scale(-nearRadius)), near.add(up.scale(nearRadius)),
                    far.add(right.scale(-farRadius)), far.add(up.scale(farRadius)),
                    red, green, blue, ring == 0 ? alpha : alpha * 7 / 10);
        }
    }

    private static void addNozzleGlow(BufferBuilder builder, Camera camera,
                                      CraftEffects.EffectEmitter emitter) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);
        float radius = 0.34f;
        Vec tip = origin.add(direction.scale(0.36f));

        quad(builder, camera, origin.add(up.scale(radius)), origin.add(right.scale(radius)),
                tip, tip, 255, 171, 64, 210);
        quad(builder, camera, origin.add(right.scale(radius)), origin.add(up.scale(-radius)),
                tip, tip, 255, 171, 64, 210);
        quad(builder, camera, origin.add(up.scale(-radius)), origin.add(right.scale(-radius)),
                tip, tip, 255, 171, 64, 210);
        quad(builder, camera, origin.add(right.scale(-radius)), origin.add(up.scale(radius)),
                tip, tip, 255, 171, 64, 210);
    }

    private static void addJet(BufferBuilder builder, Camera camera,
                               CraftEffects.EffectEmitter emitter) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);
        float length = 1.45f;
        float radius = 0.55f;
        Vec tip = origin.add(direction.scale(length));

        quad(builder, camera, origin.add(up.scale(0.10f)), origin.add(right.scale(0.10f)),
                tip.add(up.scale(radius)), tip.add(right.scale(radius)),
                184, 230, 255, 112);
        quad(builder, camera, origin.add(right.scale(0.10f)), origin.add(up.scale(-0.10f)),
                tip.add(right.scale(radius)), tip.add(up.scale(-radius)),
                184, 230, 255, 112);
        quad(builder, camera, origin.add(up.scale(-0.10f)), origin.add(right.scale(-0.10f)),
                tip.add(up.scale(-radius)), tip.add(right.scale(-radius)),
                184, 230, 255, 112);
        quad(builder, camera, origin.add(right.scale(-0.10f)), origin.add(up.scale(0.10f)),
                tip.add(right.scale(-radius)), tip.add(up.scale(radius)),
                184, 230, 255, 112);
    }

    private static Vec perpendicular(Vec direction, boolean first) {
        Vec candidate = Math.abs(direction.y()) < 0.9f
                ? new Vec(0, 1, 0) : new Vec(1, 0, 0);
        Vec cross = first
                ? cross(candidate, direction)
                : cross(direction, candidate);
        double length = cross.length();
        return length == 0 ? candidate : cross.scale(1.0 / length);
    }

    private static Vec cross(Vec a, Vec b) {
        return new Vec(a.y() * b.z() - a.z() * b.y(),
                a.z() * b.x() - a.x() * b.z(),
                a.x() * b.y() - a.y() * b.x());
    }

    private static void quad(BufferBuilder builder, Camera camera,
                             Vec a, Vec b, Vec c, Vec d,
                             int red, int green, int blue, int alpha) {
        vertex(builder, camera, a, red, green, blue, alpha);
        vertex(builder, camera, b, red, green, blue, alpha);
        vertex(builder, camera, c, red, green, blue, 18);
        vertex(builder, camera, d, red, green, blue, 18);
    }

    private static void vertex(BufferBuilder builder, Camera camera, Vec position,
                               int red, int green, int blue, int alpha) {
        double x = position.x() - camera.getPosition().x;
        double y = position.y() - camera.getPosition().y;
        double z = position.z() - camera.getPosition().z;
        builder.addVertex((float) x, (float) y, (float) z)
                .setColor(red, green, blue, alpha);
    }

    private CraftEffectRenderer() {}
}
