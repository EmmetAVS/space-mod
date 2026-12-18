package spacemod.client.craft;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;

/** Draws craft-local additive cones and nozzle glow without spawning world-space particles. */
final class CraftEffectMesh {
    static void draw(Matrix4f modelView, Matrix4f projection, Camera camera,
                     CraftPose pose, double throttle, CraftEffects.EffectState state,
                     CraftEffects.EffectEmitter mainLocal,
                     java.util.List<CraftEffects.EffectEmitter> directionalLocal) {
        if (!state.mainExhaust() && directionalLocal.isEmpty()) {
            return;
        }

        BufferBuilder builder = Tesselator.getInstance().begin(
                VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        if (state.mainExhaust()) {
            float level = (float) Math.max(0.0, Math.min(1.0, throttle));
            float length = 3.0f + 3.0f * level;
            float radius = 1.15f + 0.85f * level;
            addMainBell(builder, camera, pose, mainLocal, length, radius);
            addNozzleGlow(builder, camera, pose, mainLocal);
        }

        for (CraftEffects.EffectEmitter emitter : directionalLocal) {
            addRcsCone(builder, camera, pose, emitter);
        }

        MeshData data = builder.build();
        if (data == null) {
            return;
        }

        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE);

        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(data);
        ShaderInstance shader = GameRenderer.getPositionColorShader();
        if (shader != null) {
            buffer.drawWithShader(modelView, projection, shader);
        }
        VertexBuffer.unbind();
        buffer.close();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        BufferUploader.invalidate();
    }

    private static void addMainBell(BufferBuilder builder, Camera camera, CraftPose pose,
                                    CraftEffects.EffectEmitter emitter,
                                    float length, float radius) {
        addBellLayer(builder, camera, pose, emitter, length, radius,
                92, 124, 250, 82);
        addBellLayer(builder, camera, pose, emitter, length * 0.72f,
                radius * 0.72f, 179, 157, 219, 150);
        addBellLayer(builder, camera, pose, emitter, length * 0.30f,
                radius * 0.28f, 255, 243, 214, 220);
    }

    private static void addBellLayer(BufferBuilder builder, Camera camera, CraftPose pose,
                                     CraftEffects.EffectEmitter emitter,
                                     float length, float radius,
                                     int red, int green, int blue, int alpha) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);

        float[] distances = {0.12f, length * 0.42f, length * 0.72f, length};
        float[] radii = {0.12f, radius * 0.82f, radius, radius * 0.18f};

        for (int ring = 0; ring < distances.length - 1; ring++) {
            Vec near = pose.toWorld(origin.add(direction.scale(distances[ring])));
            Vec far = pose.toWorld(origin.add(direction.scale(distances[ring + 1])));
            Vec localUp = pose.rotation().apply(up);
            Vec localRight = pose.rotation().apply(right);
            float nearRadius = radii[ring];
            float farRadius = radii[ring + 1];
            int ringAlpha = ring == 0 ? alpha : alpha * 7 / 10;

            quadWorld(builder, camera,
                    near.add(localUp.scale(nearRadius)), near.add(localRight.scale(nearRadius)),
                    far.add(localUp.scale(farRadius)), far.add(localRight.scale(farRadius)),
                    red, green, blue, ringAlpha);
            quadWorld(builder, camera,
                    near.add(localRight.scale(nearRadius)), near.add(localUp.scale(-nearRadius)),
                    far.add(localRight.scale(farRadius)), far.add(localUp.scale(-farRadius)),
                    red, green, blue, ringAlpha);
            quadWorld(builder, camera,
                    near.add(localUp.scale(-nearRadius)), near.add(localRight.scale(-nearRadius)),
                    far.add(localUp.scale(-farRadius)), far.add(localRight.scale(-farRadius)),
                    red, green, blue, ringAlpha);
            quadWorld(builder, camera,
                    near.add(localRight.scale(-nearRadius)), near.add(localUp.scale(nearRadius)),
                    far.add(localRight.scale(-farRadius)), far.add(localUp.scale(farRadius)),
                    red, green, blue, ringAlpha);
        }
    }

    private static void addNozzleGlow(BufferBuilder builder, Camera camera, CraftPose pose,
                                      CraftEffects.EffectEmitter emitter) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = pose.rotation().apply(perpendicular(direction, true));
        Vec right = pose.rotation().apply(perpendicular(direction, false));
        Vec worldOrigin = pose.toWorld(origin);
        Vec worldDirection = pose.rotation().apply(direction);
        Vec tip = worldOrigin.add(worldDirection.scale(0.36f));
        float radius = 0.34f;

        quadWorld(builder, camera, worldOrigin.add(up.scale(radius)), worldOrigin.add(right.scale(radius)),
                tip, tip, 255, 171, 64, 210);
        quadWorld(builder, camera, worldOrigin.add(right.scale(radius)), worldOrigin.add(up.scale(-radius)),
                tip, tip, 255, 171, 64, 210);
        quadWorld(builder, camera, worldOrigin.add(up.scale(-radius)), worldOrigin.add(right.scale(-radius)),
                tip, tip, 255, 171, 64, 210);
        quadWorld(builder, camera, worldOrigin.add(right.scale(-radius)), worldOrigin.add(up.scale(radius)),
                tip, tip, 255, 171, 64, 210);
    }

    private static void addRcsCone(BufferBuilder builder, Camera camera, CraftPose pose,
                                   CraftEffects.EffectEmitter emitter) {
        Vec origin = emitter.origin();
        Vec direction = emitter.direction();
        Vec up = pose.rotation().apply(perpendicular(direction, true));
        Vec right = pose.rotation().apply(perpendicular(direction, false));
        Vec worldOrigin = pose.toWorld(origin);
        Vec worldDirection = pose.rotation().apply(direction);
        Vec tip = worldOrigin.add(worldDirection.scale(1.80f));
        float radius = 0.72f;

        quadWorld(builder, camera, worldOrigin.add(up.scale(0.10f)), worldOrigin.add(right.scale(0.10f)),
                tip.add(up.scale(radius)), tip.add(right.scale(radius)),
                240, 250, 255, 150);
        quadWorld(builder, camera, worldOrigin.add(right.scale(0.10f)), worldOrigin.add(up.scale(-0.10f)),
                tip.add(right.scale(radius)), tip.add(up.scale(-radius)),
                184, 230, 255, 112);
        quadWorld(builder, camera, worldOrigin.add(up.scale(-0.10f)), worldOrigin.add(right.scale(-0.10f)),
                tip.add(up.scale(-radius)), tip.add(right.scale(-radius)),
                184, 230, 255, 112);
        quadWorld(builder, camera, worldOrigin.add(right.scale(-0.10f)), worldOrigin.add(up.scale(0.10f)),
                tip.add(right.scale(-radius)), tip.add(up.scale(radius)),
                184, 230, 255, 112);
    }

    private static Vec perpendicular(Vec direction, boolean first) {
        Vec candidate = Math.abs(direction.y()) < 0.9
                ? new Vec(0, 1, 0) : new Vec(1, 0, 0);
        Vec cross = first ? cross(candidate, direction) : cross(direction, candidate);
        double length = cross.length();
        return length == 0 ? candidate : cross.scale(1.0 / length);
    }

    private static Vec cross(Vec a, Vec b) {
        return new Vec(a.y() * b.z() - a.z() * b.y(),
                a.z() * b.x() - a.x() * b.z(),
                a.x() * b.y() - a.y() * b.x());
    }

    private static void quadWorld(BufferBuilder builder, Camera camera,
                                  Vec a, Vec b, Vec c, Vec d,
                                  int red, int green, int blue, int alpha) {
        vertexWorld(builder, camera, a, red, green, blue, alpha);
        vertexWorld(builder, camera, b, red, green, blue, alpha);
        vertexWorld(builder, camera, c, red, green, blue, alpha / 5);
        vertexWorld(builder, camera, d, red, green, blue, alpha / 5);
    }

    private static void vertexWorld(BufferBuilder builder, Camera camera, Vec position,
                                    int red, int green, int blue, int alpha) {
        double x = position.x() - camera.getPosition().x;
        double y = position.y() - camera.getPosition().y;
        double z = position.z() - camera.getPosition().z;
        builder.addVertex((float) x, (float) y, (float) z)
                .setColor(red, green, blue, alpha);
    }

    private CraftEffectMesh() {}
}
