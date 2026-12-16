package spacemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.sky.MapTurn;
import spacemod.sky.SkyBody;
import spacemod.sky.SkyScene;
import spacemod.sky.SkyScene.BodyView;
import spacemod.sky.SkyVector;
import spacemod.sky.SphereMesh;
import spacemod.sky.StarCatalog;
import spacemod.sky.StarField;

/**
 * Draws the stars and bodies of a {@link SkyScene}. Every vertex is sent to the card as a direction
 * from the viewer (w = 0), see {@code celestial.vsh}, so the picture depends only on the camera's
 * rotation: walking, view bobbing, render distance and block coordinates cannot move it.
 * Buffers are built once, lazily, on the render thread.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyRenderer {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation WHITE = id("sky/white");
    private static final ResourceLocation STARS_FILE = id("sky/stars.csv");

    private static ShaderInstance bodyShader;
    private static ShaderInstance starShader;
    private static VertexBuffer starBuffer;
    private static final Map<String, VertexBuffer> BODY_BUFFERS = new HashMap<>();
    private static final Map<String, ResourceLocation> BODY_TEXTURES = new HashMap<>();
    private static boolean whiteRegistered;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, path);
    }

    @SubscribeEvent
    static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("celestial"),
                DefaultVertexFormat.POSITION_TEX), shader -> bodyShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("celestial_star"),
                DefaultVertexFormat.POSITION_TEX_COLOR), shader -> starShader = shader);
    }

    /** Draws the sky; {@code modelView} holds only the camera's rotation. */
    static void render(SkyScene scene, Matrix4f modelView, Matrix4f projection) {
        if (bodyShader == null || starShader == null) {
            return;
        }
        if (starBuffer == null) {
            starBuffer = buildStars();
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Stars first, added together; the opaque bodies then cover them.
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        starBuffer.bind();
        starBuffer.drawWithShader(modelView, projection, starShader);
        VertexBuffer.unbind();

        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        for (BodyView view : scene.view()) {
            SkyBody body = view.body();
            VertexBuffer buffer = BODY_BUFFERS.computeIfAbsent(body.id(), key -> buildBody(body));
            boolean sun = SkyScene.SUN_ID.equals(body.id());
            SkyBody baked = bakedOrientation(body);
            bodyShader.getUniform("Orient").set(body.hasMap() && baked.hasMap()
                    ? new Matrix3f().set(MapTurn.between(baked.primeMeridian(), body.primeMeridian()))
                    : new Matrix3f());
            RenderSystem.setShaderTexture(0, sun ? whiteTexture() : mapTexture(body));
            bodyShader.getUniform("CentreDir").set(
                    (float) view.direction().x(), (float) view.direction().y(), (float) view.direction().z());
            bodyShader.getUniform("RadiusRatio").set((float) view.ratio());
            SkyVector toSun = view.sunDirection();
            bodyShader.getUniform("SunDir").set((float) toSun.x(), (float) toSun.y(), (float) toSun.z());
            bodyShader.getUniform("Unlit").set(sun ? 1.0F : 0.0F);
            buffer.bind();
            buffer.drawWithShader(modelView, projection, bodyShader);
            VertexBuffer.unbind();
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /**
     * The orientation built into a body's mesh: REND-04's, whichever scene happens to be drawn
     * first. Other orientations are a turn of it, applied in the shader.
     */
    private static SkyBody bakedOrientation(SkyBody body) {
        for (SkyBody known : SkyScene.DEFAULT_BODIES) {
            if (known.id().equals(body.id())) {
                return known;
            }
        }
        return body;
    }

    private static VertexBuffer buildBody(SkyBody body) {
        SkyBody baked = bakedOrientation(body);
        SkyVector k = baked.hasMap() ? baked.spinAxis() : new SkyVector(0, 0, 1);
        SkyVector i0 = baked.hasMap() ? baked.primeMeridian() : new SkyVector(1, 0, 0);
        SphereMesh mesh = SphereMesh.build(k, i0);
        float[] v = mesh.vertices();
        int stride = SphereMesh.FLOATS_PER_VERTEX;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(
                mesh.vertexCount() * DefaultVertexFormat.POSITION_TEX.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS,
                    DefaultVertexFormat.POSITION_TEX);
            for (int i = 0; i < mesh.vertexCount(); i++) {
                int o = i * stride;
                builder.addVertex(v[o], v[o + 1], v[o + 2]).setUv(v[o + 3], v[o + 4]);
            }
            return upload(builder.buildOrThrow());
        }
    }

    private static VertexBuffer buildStars() {
        List<StarCatalog.Star> stars;
        try (InputStream in = Minecraft.getInstance().getResourceManager()
                .getResourceOrThrow(STARS_FILE).open()) {
            stars = StarCatalog.parse(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + STARS_FILE, e);
        }
        float[] v = StarField.build(stars);
        int stride = StarField.FLOATS_PER_VERTEX;
        int count = stars.size() * 4;
        LOG.info("Sky: {} stars", stars.size());
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(
                count * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS,
                    DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < count; i++) {
                int o = i * stride;
                builder.addVertex(v[o], v[o + 1], v[o + 2]).setUv(v[o + 3], v[o + 4])
                        .setColor(v[o + 5], v[o + 6], v[o + 7], v[o + 8]);
            }
            return upload(builder.buildOrThrow());
        }
    }

    private static VertexBuffer upload(MeshData data) {
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(data);
        VertexBuffer.unbind();
        return buffer;
    }

    private static ResourceLocation mapTexture(SkyBody body) {
        return BODY_TEXTURES.computeIfAbsent(body.id(), key -> {
            String name = key.substring(key.indexOf(':') + 1);
            ResourceLocation file = id("textures/sky/" + name + ".png");
            Minecraft.getInstance().getTextureManager().register(file, new SkyTexture(file));
            return file;
        });
    }

    private static ResourceLocation whiteTexture() {
        if (!whiteRegistered) {
            NativeImage image = new NativeImage(1, 1, false);
            image.setPixelRGBA(0, 0, 0xFFFFFFFF);
            Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(image));
            whiteRegistered = true;
        }
        return WHITE;
    }

    private SkyRenderer() {}
}
