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
                     CraftEffects.EffectState state,
                     CraftEffects.EffectEmitter mainWorld,
                     java.util.List<CraftEffects.EffectEmitter> directionalWorld) {
        if (!state.mainExhaust() && directionalWorld.isEmpty()) {
            return;
        }

        BufferBuilder builder = Tesselator.getInstance().begin(
                VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        if (state.mainExhaust()) {
            addPlume(builder, camera, mainWorld, 0.42f, 0.32f,
                    230, 248, 255, 180);
            addPlume(builder, camera, mainWorld, 3.2f, 0.64f,
                    70, 178, 255, 105);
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

    private static void addPlume(BufferBuilder builder, Camera camera,
                                 CraftEffects.EffectEmitter emitter, float length, float radius,
                                 int red, int green, int blue, int alpha) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);
        Vec tip = origin.add(direction.scale(length));

        quad(builder, camera, origin.add(up.scale(radius)), origin.add(right.scale(radius)),
                tip.add(up.scale(0.04f)), tip.add(right.scale(0.04f)),
                red, green, blue, alpha);
        quad(builder, camera, origin.add(right.scale(radius)), origin.add(up.scale(-radius)),
                tip.add(right.scale(0.04f)), tip.add(up.scale(-0.04f)),
                red, green, blue, alpha);
        quad(builder, camera, origin.add(up.scale(-radius)), origin.add(right.scale(-radius)),
                tip.add(up.scale(-0.04f)), tip.add(right.scale(-0.04f)),
                red, green, blue, alpha);
        quad(builder, camera, origin.add(right.scale(-radius)), origin.add(up.scale(radius)),
                tip.add(right.scale(-0.04f)), tip.add(up.scale(0.04f)),
                red, green, blue, alpha);
    }

    private static void addJet(BufferBuilder builder, Camera camera,
                               CraftEffects.EffectEmitter emitter) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);
        float radius = 0.16f;
        Vec tip = origin.add(direction.scale(THRUSTER_LENGTH));

        quad(builder, camera, origin.add(up.scale(radius)), origin.add(right.scale(radius)),
                tip, tip, 150, 210, 255, 175);
        quad(builder, camera, origin.add(right.scale(radius)), origin.add(up.scale(-radius)),
                tip, tip, 150, 210, 255, 175);
        quad(builder, camera, origin.add(up.scale(-radius)), origin.add(right.scale(-radius)),
                tip, tip, 150, 210, 255, 175);
        quad(builder, camera, origin.add(right.scale(-radius)), origin.add(up.scale(radius)),
                tip, tip, 150, 210, 255, 175);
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

    private static final float THRUSTER_LENGTH = 0.85f;

    private CraftEffectRenderer() {}
}
