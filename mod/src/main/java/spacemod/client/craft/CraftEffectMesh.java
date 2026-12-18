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
import org.joml.Vector3f;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;

/** True 3D craft-attached nozzle, RCS pod, and vacuum-plume geometry. */
final class CraftEffectMesh {
    private static final int RADIAL_SEGMENTS = 28;
    private static final int LENGTH_RINGS = 10;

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
            addMainHardware(builder, camera, pose, mainLocal);
            addMainBell(builder, camera, pose, mainLocal, length, radius);
        }

        for (CraftEffects.EffectEmitter emitter : directionalLocal) {
            addRcsHardware(builder, camera, pose, emitter);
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

    private static void addMainHardware(BufferBuilder builder, Camera camera, CraftPose pose,
                                        CraftEffects.EffectEmitter emitter) {
        Vec localOrigin = emitter.origin();
        Vec localDirection = emitter.direction();
        Vec direction = pose.rotation().apply(localDirection);
        Vec origin = pose.toWorld(localOrigin);
        Vec up = pose.rotation().apply(perpendicular(localDirection, true));
        Vec right = pose.rotation().apply(perpendicular(localDirection, false));

        float length = 1.05f;
        float rearRadius = 0.46f;
        float frontRadius = 0.34f;
        Vec rear = origin.add(direction.scale(0.02f));
        Vec front = origin.add(direction.scale(length));

        for (int segment = 0; segment < RADIAL_SEGMENTS; segment++) {
            double a0 = Math.PI * 2.0 * segment / RADIAL_SEGMENTS;
            double a1 = Math.PI * 2.0 * (segment + 1) / RADIAL_SEGMENTS;
            Vec p0 = rear.add(up.scale(Math.cos(a0) * rearRadius)).add(right.scale(Math.sin(a0) * rearRadius));
            Vec p1 = rear.add(up.scale(Math.cos(a1) * rearRadius)).add(right.scale(Math.sin(a1) * rearRadius));
            Vec p2 = front.add(up.scale(Math.cos(a1) * frontRadius)).add(right.scale(Math.sin(a1) * frontRadius));
            Vec p3 = front.add(up.scale(Math.cos(a0) * frontRadius)).add(right.scale(Math.sin(a0) * frontRadius));
            quadWorld(builder, camera, p0, p1, p2, p3, 43, 48, 58, 255);
        }

        for (int segment = 0; segment < RADIAL_SEGMENTS; segment++) {
            double a = Math.PI * 2.0 * (segment + 0.5) / RADIAL_SEGMENTS;
            Vec p0 = front.add(up.scale(Math.cos(a) * 0.30f)).add(right.scale(Math.sin(a) * 0.30f));
            Vec p1 = front.add(direction.scale(0.08f)).add(up.scale(Math.cos(a) * 0.22f)).add(right.scale(Math.sin(a) * 0.22f));
            Vec normal = cross(p1.sub(p0), direction);
            int alpha = hardwareSilhouetteAlpha(camera, p0, normal, 230);
            vertexWorld(builder, camera, p0, 142, 36, 30, alpha);
            vertexWorld(builder, camera, p1, 255, 171, 64, alpha);
        }
    }

    private static void addMainBell(BufferBuilder builder, Camera camera, CraftPose pose,
                                    CraftEffects.EffectEmitter emitter,
                                    float length, float radius) {
        Vec localOrigin = emitter.origin();
        Vec localDirection = emitter.direction();
        addRevolutionShell(builder, camera, pose, emitter,
                localOrigin, localDirection, length, radius,
                92, 124, 250, 96, 1.0f);
        addRevolutionShell(builder, camera, pose, emitter,
                localOrigin, localDirection, length * 0.78f, radius * 0.72f,
                179, 157, 219, 150, 0.82f);
        addRevolutionShell(builder, camera, pose, emitter,
                localOrigin, localDirection, length * 0.38f, radius * 0.28f,
                255, 243, 214, 220, 0.68f);
    }

    private static void addRevolutionShell(BufferBuilder builder, Camera camera, CraftPose pose,
                                           CraftEffects.EffectEmitter emitter,
                                           Vec localOrigin, Vec localDirection,
                                           float length, float radius,
                                           int red, int green, int blue, int peakAlpha,
                                           float silhouetteBias) {
        Vec worldDirection = normalized(pose.rotation().apply(localDirection));
        Vec up = pose.rotation().apply(perpendicular(localDirection, true));
        Vec right = pose.rotation().apply(perpendicular(localDirection, false));

        for (int ring = 0; ring < LENGTH_RINGS; ring++) {
            float t0 = (float) ring / LENGTH_RINGS;
            float t1 = (float) (ring + 1) / LENGTH_RINGS;
            for (int segment = 0; segment < RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / RADIAL_SEGMENTS;

                Vec p0 = shellPoint(pose, localOrigin, worldDirection, up, right,
                        t0, a0, length, radius);
                Vec p1 = shellPoint(pose, localOrigin, worldDirection, up, right,
                        t0, a1, length, radius);
                Vec p2 = shellPoint(pose, localOrigin, worldDirection, up, right,
                        t1, a1, length, radius);
                Vec p3 = shellPoint(pose, localOrigin, worldDirection, up, right,
                        t1, a0, length, radius);

                Vec surfaceNormal = normalized(cross(p1.sub(p0), p3.sub(p0)));
                int a = (int) (peakAlpha * lengthAlpha(t0) * lengthAlpha(t1)
                        * silhouetteAlpha(camera, p0, surfaceNormal, silhouetteBias));
                quadWorld(builder, camera, p0, p1, p2, p3,
                        red, green, blue, Math.max(0, a));
            }
        }
    }

    private static Vec shellPoint(CraftPose pose, Vec localOrigin,
                                  Vec direction, Vec up, Vec right,
                                  float t, double angle,
                                  float length, float radius) {
        float profileRadius;
        if (t < 0.18f) {
            profileRadius = radius * (0.10f + 0.72f * (t / 0.18f));
        } else {
            float u = (t - 0.18f) / 0.82f;
            profileRadius = radius * (0.82f + 0.18f * (1.0f - u) * (1.0f - u) * u);
        }
        if (t > 0.72f) {
            profileRadius *= 1.0f - 0.92f * ((t - 0.72f) / 0.28f);
        }
        Vec origin = pose.toWorld(localOrigin);
        return origin.add(direction.scale(length * t))
                .add(up.scale(Math.cos(angle) * profileRadius))
                .add(right.scale(Math.sin(angle) * profileRadius));
    }

    private static void addRcsHardware(BufferBuilder builder, Camera camera, CraftPose pose,
                                       CraftEffects.EffectEmitter emitter) {
        Vec direction = pose.rotation().apply(emitter.direction());
        Vec origin = pose.toWorld(emitter.origin());
        Vec up = pose.rotation().apply(perpendicular(emitter.direction(), true));
        Vec right = pose.rotation().apply(perpendicular(emitter.direction(), false));
        float podRadius = 0.20f;

        for (int segment = 0; segment < RADIAL_SEGMENTS; segment++) {
            double a0 = Math.PI * 2.0 * segment / RADIAL_SEGMENTS;
            double a1 = Math.PI * 2.0 * (segment + 1) / RADIAL_SEGMENTS;
            Vec rear = origin.add(direction.scale(-0.10f));
            Vec front = origin.add(direction.scale(0.18f));
            Vec p0 = rear.add(up.scale(Math.cos(a0) * podRadius)).add(right.scale(Math.sin(a0) * podRadius));
            Vec p1 = rear.add(up.scale(Math.cos(a1) * podRadius)).add(right.scale(Math.sin(a1) * podRadius));
            Vec p2 = front.add(up.scale(Math.cos(a1) * 0.14f)).add(right.scale(Math.sin(a1) * 0.14f));
            Vec p3 = front.add(up.scale(Math.cos(a0) * 0.14f)).add(right.scale(Math.sin(a0) * 0.14f));
            quadWorld(builder, camera, p0, p1, p2, p3, 56, 61, 70, 255);
        }
    }

    private static void addRcsCone(BufferBuilder builder, Camera camera, CraftPose pose,
                                   CraftEffects.EffectEmitter emitter) {
        Vec worldOrigin = pose.toWorld(emitter.origin());
        Vec worldDirection = normalized(pose.rotation().apply(emitter.direction()));
        Vec up = pose.rotation().apply(perpendicular(emitter.direction(), true));
        Vec right = pose.rotation().apply(perpendicular(emitter.direction(), false));

        float length = 1.80f;
        float spread = (float) Math.tan(Math.toRadians(32.5));
        for (int ring = 0; ring < LENGTH_RINGS; ring++) {
            float t0 = (float) ring / LENGTH_RINGS;
            float t1 = (float) (ring + 1) / LENGTH_RINGS;
            for (int segment = 0; segment < RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / RADIAL_SEGMENTS;
                float r0 = 0.06f + length * spread * t0 * t0;
                float r1 = 0.06f + length * spread * t1 * t1;
                Vec p0 = rcsPoint(worldOrigin, worldDirection, up, right, t0, r0, a0, length);
                Vec p1 = rcsPoint(worldOrigin, worldDirection, up, right, t0, r0, a1, length);
                Vec p2 = rcsPoint(worldOrigin, worldDirection, up, right, t1, r1, a1, length);
                Vec p3 = rcsPoint(worldOrigin, worldDirection, up, right, t1, r1, a0, length);
                Vec normal = normalized(cross(p1.sub(p0), p3.sub(p0)));
                int alpha = (int) (150 * lengthAlpha(t0) * lengthAlpha(t1)
                        * silhouetteAlpha(camera, p0, normal, 0.55f));
                quadWorld(builder, camera, p0, p1, p2, p3,
                        ring < 2 ? 240 : 184,
                        ring < 2 ? 250 : 230,
                        255, Math.max(0, alpha));
            }
        }
    }

    private static Vec rcsPoint(Vec origin, Vec direction, Vec up, Vec right,
                                float t, float radius, double angle, float length) {
        return origin.add(direction.scale(length * t))
                .add(up.scale(Math.cos(angle) * radius))
                .add(right.scale(Math.sin(angle) * radius));
    }

    private static float lengthAlpha(float t) {
        float fadeIn = Math.min(1.0f, t / 0.08f);
        float fadeOut = 1.0f - Math.min(1.0f, Math.max(0.0f, (t - 0.72f) / 0.28f));
        return fadeIn * fadeOut;
    }

    private static float silhouetteAlpha(Camera camera, Vec position, Vec normal,
                                         float bias) {
        Vec cameraDirection = normalized(new Vec(camera.getPosition().x - position.x(),
                camera.getPosition().y - position.y(),
                camera.getPosition().z - position.z()));
        double dot = Math.abs(dot(normal, cameraDirection));
        float facing = (float) dot;
        float grazing = 1.0f - facing;
        return Math.min(1.0f, bias + (1.0f - bias) * grazing);
    }

    private static int hardwareSilhouetteAlpha(Camera camera, Vec position, Vec normal,
                                               int alpha) {
        Vec cameraDirection = normalized(new Vec(camera.getPosition().x - position.x(),
                camera.getPosition().y - position.y(),
                camera.getPosition().z - position.z()));
        return (int) (alpha * Math.max(0.25f, 1.0f - Math.abs(dot(normal, cameraDirection)) * 0.45f));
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

    private static Vec normalized(Vec v) {
        double length = v.length();
        return length == 0 ? v : v.scale(1.0 / length);
    }

    private static double dot(Vec a, Vec b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    private static void quadWorld(BufferBuilder builder, Camera camera,
                                  Vec a, Vec b, Vec c, Vec d,
                                  int red, int green, int blue, int alpha) {
        vertexWorld(builder, camera, a, red, green, blue, alpha);
        vertexWorld(builder, camera, b, red, green, blue, alpha);
        vertexWorld(builder, camera, c, red, green, blue, alpha);
        vertexWorld(builder, camera, d, red, green, blue, alpha);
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
