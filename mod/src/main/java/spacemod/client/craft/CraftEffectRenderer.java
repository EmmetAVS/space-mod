package spacemod.client.craft;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import spacemod.SpaceMod;
import spacemod.craft.CraftDesign;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.effects.NozzleGeometry;
import spacemod.craft.effects.Plume;
import spacemod.craft.math.Vec;

/** Draws a craft's nozzles and the glowing gas leaving them. All buffers are built once. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class CraftEffectRenderer {
    private static ShaderInstance plumeShader;
    private static VertexBuffer hardware;
    private static VertexBuffer lining;
    private static VertexBuffer square;

    @SubscribeEvent
    static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "craft_plume"),
                        DefaultVertexFormat.POSITION),
                shader -> plumeShader = shader);
    }

    /**
     * The solid nozzles. {@code heat} from 0 to 1 is how hot the engine bell's lining glows.
     *
     * @param modelView maps craft-local coordinates about the craft's centre to view space
     */
    static void drawNozzles(Matrix4f modelView, Matrix4f projection, float heat) {
        if (hardware == null) {
            hardware = shaded(NozzleGeometry.hardware(), 74, 79, 90);
            lining = shaded(NozzleGeometry.bellLining(), 255, 255, 255);
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        // The throat disc is 3 cm from the hull's rear face, which the depth buffer cannot separate
        // from far away; the offset lets the nozzles win (REND-12).
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        draw(hardware, modelView, projection, GameRenderer.getPositionColorShader());
        // Cold metal, through dull red, to a subdued orange at full power.
        RenderSystem.setShaderColor(0.11f + 0.62f * heat, 0.12f + 0.20f * heat * heat,
                0.14f + 0.06f * heat * heat * heat, 1);
        draw(lining, modelView, projection, GameRenderer.getPositionColorShader());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
    }

    /**
     * The exhaust of everything that is firing, added onto what is already drawn. Call after all
     * opaque geometry, so that nothing drawn later covers it.
     *
     * @param seconds a running time for the flow's variation
     */
    static void drawExhaust(Matrix4f modelView, Matrix4f projection, float seconds,
                            CraftEffects.EffectState state, double throttle) {
        if (plumeShader == null || (!state.mainExhaust() && state.directional().isEmpty())) {
            return;
        }
        if (square == null) {
            square = unitSquare();
        }
        RenderSystem.enableBlend();
        // Screen blending: light adds as on black, and saturates gently over a bright planet.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        set("HullHalf", CraftDesign.CENTRE);
        plumeShader.safeGetUniform("Time").set(seconds);
        Matrix4f clipFromLocal = new Matrix4f(projection).mul(modelView);
        if (state.mainExhaust()) {
            draw(Plume.main(throttle), modelView, projection, clipFromLocal);
        }
        for (CraftEffects.EffectEmitter emitter : state.directional()) {
            draw(Plume.jet(emitter), modelView, projection, clipFromLocal);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void draw(Plume plume, Matrix4f modelView, Matrix4f projection, Matrix4f clipFromLocal) {
        float[] rect = plume.screenRect(clipFromLocal);
        if (!(rect[0] < rect[2] && rect[1] < rect[3])) {
            return;
        }
        plumeShader.safeGetUniform("ScreenRect").set(rect[0], rect[1], rect[2], rect[3]);
        set("BoxMin", plume.boxMin());
        set("BoxMax", plume.boxMax());
        set("Nozzle", plume.nozzle());
        set("Axis", plume.axis());
        plumeShader.safeGetUniform("Shape").set((float) plume.length(), (float) plume.exitRadius(),
                (float) plume.spread(), (float) plume.intensity());
        plumeShader.safeGetUniform("Engine").set(plume.main() ? 1f : 0f);
        draw(square, modelView, projection, plumeShader);
    }

    private static void set(String uniform, Vec v) {
        plumeShader.safeGetUniform(uniform).set(new Vector3f((float) v.x(), (float) v.y(), (float) v.z()));
    }

    private static void draw(VertexBuffer buffer, Matrix4f modelView, Matrix4f projection,
                             ShaderInstance shader) {
        buffer.bind();
        buffer.drawWithShader(modelView, projection, shader);
        VertexBuffer.unbind();
    }

    private static VertexBuffer shaded(List<NozzleGeometry.Vertex> vertices, int red, int green, int blue) {
        BufferBuilder builder = Tesselator.getInstance()
                .begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (NozzleGeometry.Vertex v : vertices) {
            builder.addVertex((float) v.position().x(), (float) v.position().y(), (float) v.position().z())
                    .setColor((int) (red * v.shade()), (int) (green * v.shade()), (int) (blue * v.shade()), 255);
        }
        return upload(builder);
    }

    private static VertexBuffer unitSquare() {
        BufferBuilder builder = Tesselator.getInstance()
                .begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        builder.addVertex(0, 0, 0);
        builder.addVertex(1, 0, 0);
        builder.addVertex(1, 1, 0);
        builder.addVertex(0, 1, 0);
        return upload(builder);
    }

    private static VertexBuffer upload(BufferBuilder builder) {
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
        return buffer;
    }

    private CraftEffectRenderer() {}
}
