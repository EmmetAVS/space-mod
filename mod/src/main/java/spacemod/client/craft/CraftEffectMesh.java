package spacemod.client.craft;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;

/** 3D craft-attached nozzle hardware and nested vacuum exhaust geometry. */
final class CraftEffectMesh {
    private static final int MAIN_RADIAL_SEGMENTS = 32;
    private static final int MAIN_LENGTH_RINGS = 16;
    private static final int HARDWARE_RADIAL_SEGMENTS = 24;
    private static final int RCS_RADIAL_SEGMENTS = 24;

    static void draw(Matrix4f modelView, Matrix4f projection, Camera camera,
                     CraftPose pose, double throttle, CraftEffects.EffectState state,
                     CraftEffects.EffectEmitter mainLocal,
                     java.util.List<CraftEffects.EffectEmitter> directionalLocal,
                     float thermalHeat) {
        BufferBuilder builder = Tesselator.getInstance().begin(
                VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        boolean firing = state.mainExhaust();
        addMainBell(builder, camera, pose, mainLocal, firing, thermalHeat);
        if (firing) {
            addMainPlume(builder, camera, pose, mainLocal,
                    3.0f + 3.0f * (float) Math.max(0.0, Math.min(1.0, throttle)));
        }
        for (CraftEffects.EffectEmitter emitter : directionalLocal) {
            addRcsPod(builder, camera, pose, emitter);
            addRcsCone(builder, camera, pose, emitter);
        }

        MeshData data = builder.build();
        if (data == null) {
            return;
        }

        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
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
                                    boolean firing, float thermalHeat) {
        Vec direction = pose.rotation().apply(emitter.direction()).scale(1.0);
        Vec worldOrigin = pose.toWorld(emitter.origin());
        Vec up = pose.rotation().apply(perpendicular(emitter.direction(), true));
        Vec right = pose.rotation().apply(perpendicular(emitter.direction(), false));

        // The bell attaches through the rear face and protrudes -z in craft-local space.
        Vec rear = worldOrigin.add(direction.scale(-0.02f));
        Vec lip = worldOrigin.add(direction.scale(1.05f));
        float rearRadius = 0.70f;
        float lipRadius = 0.70f;

        for (int ring = 0; ring < 6; ring++) {
            float t0 = ring / 6.0f;
            float t1 = (ring + 1) / 6.0f;
            float r0 = rearRadius + (lipRadius - rearRadius) * bellRadius(t0);
            float r1 = rearRadius + (lipRadius - rearRadius) * bellRadius(t1);
            for (int segment = 0; segment < HARDWARE_RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / HARDWARE_RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / HARDWARE_RADIAL_SEGMENTS;
                Vec p0 = ringPoint(rear, lip, direction, up, right, t0, r0, a0);
                Vec p1 = ringPoint(rear, lip, direction, up, right, t0, r0, a1);
                Vec p2 = ringPoint(rear, lip, direction, up, right, t1, r1, a1);
                Vec p3 = ringPoint(rear, lip, direction, up, right, t1, r1, a0);
                quadWorld(builder, camera, p0, p1, p2, p3, 43, 48, 58, 255);
            }
        }

        // Bright inner throat/lining at the exit lip.
        int red;
        int green;
        int blue;
        if (firing) {
            red = (int) (230 + 25 * thermalHeat);
            green = (int) (81 + 90 * thermalHeat);
            blue = (int) (30 + 10 * thermalHeat);
        } else if (thermalHeat > 0.03f) {
            float cool = Math.min(1.0f, thermalHeat);
            red = (int) (142 + 12 * cool);
            green = (int) (36 + 12 * cool);
            blue = 30;
        } else {
            red = 43;
            green = 48;
            blue = 58;
        }

        for (int segment = 0; segment < HARDWARE_RADIAL_SEGMENTS; segment++) {
            double a0 = Math.PI * 2.0 * segment / HARDWARE_RADIAL_SEGMENTS;
            double a1 = Math.PI * 2.0 * (segment + 1) / HARDWARE_RADIAL_SEGMENTS;
            float inner0 = 0.50f;
            float inner1 = 0.50f;
            Vec p0 = lip.add(up.scale(Math.cos(a0) * inner0)).add(right.scale(Math.sin(a0) * inner0));
            Vec p1 = lip.add(up.scale(Math.cos(a1) * inner0)).add(right.scale(Math.sin(a1) * inner1));
            Vec p2 = lip.add(direction.scale(0.12f)).add(up.scale(Math.cos(a1) * 0.42f)).add(right.scale(Math.sin(a1) * 0.42f));
            Vec p3 = lip.add(direction.scale(0.12f)).add(up.scale(Math.cos(a0) * 0.42f)).add(right.scale(Math.sin(a0) * 0.42f));
            quadWorld(builder, camera, p0, p1, p2, p3, red, green, blue,
                    firing ? 255 : 190);
        }

        // Dark rear face, visible where the bell joins the hull.
        for (int segment = 0; segment < HARDWARE_RADIAL_SEGMENTS; segment++) {
            double a0 = Math.PI * 2.0 * segment / HARDWARE_RADIAL_SEGMENTS;
            double a1 = Math.PI * 2.0 * (segment + 1) / HARDWARE_RADIAL_SEGMENTS;
            Vec center = rear;
            Vec p0 = rear.add(up.scale(Math.cos(a0) * rearRadius)).add(right.scale(Math.sin(a0) * rearRadius));
            Vec p1 = rear.add(up.scale(Math.cos(a1) * rearRadius)).add(right.scale(Math.sin(a1) * rearRadius));
            quadWorld(builder, camera, center, p0, p1, center, 43, 48, 58, 255);
        }
    }

    private static float bellRadius(float t) {
        // Rounded, flared bell profile: slightly wider at the exit lip.
        return 0.45f + 0.55f * (float) Math.sin(Math.PI * t * 0.5f);
    }

    private static void addMainPlume(BufferBuilder builder, Camera camera, CraftPose pose,
                                     CraftEffects.EffectEmitter emitter, float length) {
        float radius = 1.15f + 0.70f * 1.0f;
        Vec localOrigin = emitter.origin();
        Vec localDirection = emitter.direction();
        addRevolutionShell(builder, camera, pose, localOrigin, localDirection,
                length, radius, 92, 124, 250, 96);
        addRevolutionShell(builder, camera, pose, localOrigin, localDirection,
                length * 0.78f, radius * 0.72f, 179, 157, 219, 150);
        addRevolutionShell(builder, camera, pose, localOrigin, localDirection,
                length * 0.38f, radius * 0.28f, 255, 243, 214, 220);
    }

    private static void addRevolutionShell(BufferBuilder builder, Camera camera, CraftPose pose,
                                           Vec localOrigin, Vec localDirection,
                                           float length, float radius,
                                           int red, int green, int blue, int peakAlpha) {
        Vec origin = pose.toWorld(localOrigin);
        Vec direction = normalized(pose.rotation().apply(localDirection));
        Vec up = pose.rotation().apply(perpendicular(localDirection, true));
        Vec right = pose.rotation().apply(perpendicular(localDirection, false));

        for (int ring = 0; ring < MAIN_LENGTH_RINGS; ring++) {
            float t0 = ring / (float) MAIN_LENGTH_RINGS;
            float t1 = (ring + 1) / (float) MAIN_LENGTH_RINGS;
            for (int segment = 0; segment < MAIN_RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / MAIN_RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / MAIN_RADIAL_SEGMENTS;

                Vec p0 = shellPoint(origin, direction, up, right, t0, a0, length, radius);
                Vec p1 = shellPoint(origin, direction, up, right, t0, a1, length, radius);
                Vec p2 = shellPoint(origin, direction, up, right, t1, a1, length, radius);
                Vec p3 = shellPoint(origin, direction, up, right, t1, a0, length, radius);

                Vec normal = normalized(cross(p1.sub(p0), p3.sub(p0)));
                Vec viewDir = normalized(new Vec(camera.getPosition().x - p0.x(),
                        camera.getPosition().y - p0.y(), camera.getPosition().z - p0.z()));
                double fresnel = Math.pow(Math.abs(dot(viewDir, normal)), 1.5);
                double lengthFade = Math.pow(1.0 - t1, 2.0);
                int alpha = (int) (peakAlpha * fresnel * lengthFade);
                quadWorld(builder, camera, p0, p1, p2, p3,
                        red, green, blue, Math.max(0, alpha));
            }
        }
    }

    private static Vec shellPoint(Vec origin, Vec direction, Vec up, Vec right,
                                  float t, double angle, float length, float radius) {
        float profileRadius;
        if (t < 0.20f) {
            profileRadius = radius * (0.12f + 0.88f * (t / 0.20f));
        } else {
            float u = (t - 0.20f) / 0.80f;
            profileRadius = radius * (0.84f + 0.16f * (float) Math.sin(Math.PI * u));
        }
        if (t > 0.72f) {
            profileRadius *= (1.0f - (t - 0.72f) / 0.28f);
        }
        if (t >= 0.999f) {
            profileRadius = 0.0f;
        }
        return origin.add(direction.scale(length * t))
                .add(up.scale(Math.cos(angle) * profileRadius))
                .add(right.scale(Math.sin(angle) * profileRadius));
    }

    private static void addRcsPod(BufferBuilder builder, Camera camera, CraftPose pose,
                                  CraftEffects.EffectEmitter emitter) {
        Vec direction = normalized(pose.rotation().apply(emitter.direction()));
        Vec origin = pose.toWorld(emitter.origin());
        Vec up = pose.rotation().apply(perpendicular(emitter.direction(), true));
        Vec right = pose.rotation().apply(perpendicular(emitter.direction(), false));

        for (int ring = 0; ring < 4; ring++) {
            float t0 = ring / 4.0f;
            float t1 = (ring + 1) / 4.0f;
            float r0 = 0.18f + t0 * 0.04f;
            float r1 = 0.18f + t1 * 0.04f;
            for (int segment = 0; segment < RCS_RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / RCS_RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / RCS_RADIAL_SEGMENTS;
                Vec rear = origin.add(direction.scale(-0.12f + t0 * 0.30f));
                Vec front = origin.add(direction.scale(-0.12f + t1 * 0.30f));
                Vec p0 = rear.add(up.scale(Math.cos(a0) * r0)).add(right.scale(Math.sin(a0) * r0));
                Vec p1 = rear.add(up.scale(Math.cos(a1) * r0)).add(right.scale(Math.sin(a1) * r0));
                Vec p2 = front.add(up.scale(Math.cos(a1) * r1)).add(right.scale(Math.sin(a1) * r1));
                Vec p3 = front.add(up.scale(Math.cos(a0) * r1)).add(right.scale(Math.sin(a0) * r1));
                quadWorld(builder, camera, p0, p1, p2, p3, 56, 61, 70, 255);
            }
        }
    }

    private static void addRcsCone(BufferBuilder builder, Camera camera, CraftPose pose,
                                   CraftEffects.EffectEmitter emitter) {
        Vec origin = pose.toWorld(emitter.origin());
        Vec direction = normalized(pose.rotation().apply(emitter.direction()));
        Vec up = pose.rotation().apply(perpendicular(emitter.direction(), true));
        Vec right = pose.rotation().apply(perpendicular(emitter.direction(), false));

        float length = 1.80f;
        float spread = (float) Math.tan(Math.toRadians(32.5));
        int rings = 12;
        for (int ring = 0; ring < rings; ring++) {
            float t0 = ring / (float) rings;
            float t1 = (ring + 1) / (float) rings;
            for (int segment = 0; segment < RCS_RADIAL_SEGMENTS; segment++) {
                double a0 = Math.PI * 2.0 * segment / RCS_RADIAL_SEGMENTS;
                double a1 = Math.PI * 2.0 * (segment + 1) / RCS_RADIAL_SEGMENTS;
                float r0 = 0.06f + length * spread * t0 * t0;
                float r1 = 0.06f + length * spread * t1 * t1;
                if (t1 > 0.75f) {
                    r0 *= 1.0f - (t0 - 0.75f) / 0.25f;
                    r1 *= 1.0f - (t1 - 0.75f) / 0.25f;
                }
                Vec p0 = rcsPoint(origin, direction, up, right, t0, r0, a0, length);
                Vec p1 = rcsPoint(origin, direction, up, right, t0, r0, a1, length);
                Vec p2 = rcsPoint(origin, direction, up, right, t1, r1, a1, length);
                Vec p3 = rcsPoint(origin, direction, up, right, t1, r1, a0, length);

                Vec normal = normalized(cross(p1.sub(p0), p3.sub(p0)));
                Vec viewDir = normalized(new Vec(camera.getPosition().x - p0.x(),
                        camera.getPosition().y - p0.y(), camera.getPosition().z - p0.z()));
                double fresnel = Math.pow(Math.abs(dot(viewDir, normal)), 1.5);
                double tipFade = Math.pow(1.0 - t1, 2.0);
                int alpha = (int) (150 * fresnel * tipFade);
                quadWorld(builder, camera, p0, p1, p2, p3,
                        ring < 3 ? 240 : 184,
                        ring < 3 ? 250 : 230,
                        255, Math.max(0, alpha));
            }
        }
    }

    private static Vec ringPoint(Vec rear, Vec lip, Vec direction,
                                 Vec up, Vec right, float t, float radius, double angle) {
        Vec center = rear.add(lip.sub(rear).scale(t));
        return center.add(up.scale(Math.cos(angle) * radius)).add(right.scale(Math.sin(angle) * radius));
    }

    private static Vec rcsPoint(Vec origin, Vec direction, Vec up, Vec right,
                                float t, float radius, double angle, float length) {
        return origin.add(direction.scale(length * t))
                .add(up.scale(Math.cos(angle) * radius))
                .add(right.scale(Math.sin(angle) * radius));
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
