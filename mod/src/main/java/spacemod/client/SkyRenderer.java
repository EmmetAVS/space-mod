package spacemod.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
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
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.sky.SkyBody;
import spacemod.sky.SkyExposure;
import spacemod.sky.SkyOrientation;
import spacemod.sky.SkyScene;
import spacemod.sky.SkyScene.BodyView;
import spacemod.sky.SkyVector;
import spacemod.sky.SolarVisibility;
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
    private static ShaderInstance earthShader;
    private static ShaderInstance resolveShader;
    private static VertexBuffer starBuffer;
    private static VertexBuffer bodyBuffer;
    private static VertexBuffer screenBuffer;
    private static final SkyRenderTarget SOLIDS = new SkyRenderTarget();
    private static final SkyRenderTarget EARTH_COMPOSITE = new SkyRenderTarget();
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
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("celestial_earth"),
                DefaultVertexFormat.POSITION), shader -> earthShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("celestial_resolve"),
                DefaultVertexFormat.POSITION), shader -> resolveShader = shader);
    }

    @SubscribeEvent
    static void close(GameShuttingDownEvent event) {
        SOLIDS.close();
        EARTH_COMPOSITE.close();
        if (screenBuffer != null) {
            screenBuffer.close();
        }
        if (bodyBuffer != null) {
            bodyBuffer.close();
        }
        if (starBuffer != null) {
            starBuffer.close();
        }
    }

    /** Draws the sky; {@code modelView} holds only the camera's rotation. */
    static void render(SkyScene scene, Matrix4f modelView, Matrix4f projection) {
        if (bodyShader == null || starShader == null || earthShader == null || resolveShader == null) {
            return;
        }
        int[] viewport = new int[4];
        GL30.glGetIntegerv(GL30.GL_VIEWPORT, viewport);
        if (viewport[2] <= 0 || viewport[3] <= 0) {
            return;
        }
        BufferUploader.invalidate();
        if (starBuffer == null) {
            starBuffer = buildStars();
        }
        if (bodyBuffer == null) {
            bodyBuffer = buildBody();
        }
        if (screenBuffer == null) {
            screenBuffer = buildScreen();
        }
        Matrix4f clip = new Matrix4f(projection).mul(modelView);
        // The clip x, y and w rows applied to a direction (w=0) give the inverse ray mapping.
        Matrix3f rays = new Matrix3f(clip.m00(), clip.m01(), clip.m03(),
                clip.m10(), clip.m11(), clip.m13(), clip.m20(), clip.m21(), clip.m23()).invert();
        List<BodyView> views = scene.view();
        BodyView sun = views.stream().filter(view -> SkyScene.SUN_ID.equals(view.body().id())).findFirst().orElse(null);
        double visibleSun = sun == null ? 0 : SolarVisibility.visibleFraction(sun, views);
        SkyExposure exposure = SkyExposure.measure(views, List.of(corner(rays, -1, -1),
                corner(rays, 1, -1), corner(rays, 1, 1), corner(rays, -1, 1)), visibleSun);
        int destination = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean encode = !destinationEncodesSrgb(destination);
        boolean depth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
        boolean depthWrite = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
        boolean cull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
        boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
        int srcRgb = GL30.glGetInteger(GL30.GL_BLEND_SRC_RGB);
        int dstRgb = GL30.glGetInteger(GL30.GL_BLEND_DST_RGB);
        int srcAlpha = GL30.glGetInteger(GL30.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL30.glGetInteger(GL30.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.viewport(0, 0, viewport[2], viewport[3]);
            SOLIDS.bind(viewport[2], viewport[3]);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                GL30.glClearBufferfv(GL30.GL_COLOR, 0, stack.floats(0, 0, 0, 1));
            }

            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            starShader.getUniform("StarGain").set(exposure.starGain());
            starBuffer.bind();
            starBuffer.drawWithShader(modelView, projection, starShader);
            RenderSystem.disableBlend();

            int skyImage = SOLIDS.color();
            for (BodyView view : views) {
                if (SkyScene.EARTH_ID.equals(view.body().id())) {
                    EARTH_COMPOSITE.bind(viewport[2], viewport[3]);
                    drawEarth(view, rays, skyImage);
                    skyImage = EARTH_COMPOSITE.color();
                } else {
                    drawBody(view, modelView, projection, view == sun);
                }
            }

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            resolveShader.setSampler("SkyImage", skyImage);
            resolveShader.getUniform("RayFromClip").set(rays);
            resolveShader.getUniform("ViewportOrigin").set(viewport[0], viewport[1]);
            resolveShader.getUniform("EncodeDisplay").set(encode ? 1 : 0);
            resolveShader.getUniform("GlareVisibility").set((float) visibleSun);
            resolveShader.getUniform("Exposure").set(exposure.exposure());
            if (sun != null) {
                direction(resolveShader, "GlareSun", sun.direction());
                resolveShader.getUniform("GlareRadius").set((float) sun.angularRadius());
            }
            drawScreen(resolveShader);
        } finally {
            VertexBuffer.unbind();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            if (depth) {
                RenderSystem.enableDepthTest();
            }
            if (cull) {
                RenderSystem.enableCull();
            }
            RenderSystem.depthMask(depthWrite);
        }
    }

    private static SkyVector corner(Matrix3f rays, float x, float y) {
        Vector3f q = rays.transform(new Vector3f(x, y, 1));
        return new SkyVector(q.x, q.y, q.z).normalized();
    }

    private static boolean destinationEncodesSrgb(int destination) {
        if (!GL30.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB)) {
            return false;
        }
        int attachment = destination == 0 ? GL30.GL_BACK_LEFT : GL30.glGetInteger(GL30.GL_DRAW_BUFFER);
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, attachment,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_COLOR_ENCODING) == GL30.GL_SRGB;
    }

    private static void drawBody(BodyView view, Matrix4f modelView, Matrix4f projection, boolean emissive) {
        SkyBody body = view.body();
        setBodyUniforms(bodyShader, view);
        bodyShader.setSampler("SurfaceMap", texture(emissive ? whiteTexture() : mapTexture(body)));
        bodyShader.getUniform("Unlit").set(emissive ? 1.0F : 0.0F);
        RenderSystem.enableCull();
        bodyBuffer.bind();
        bodyBuffer.drawWithShader(modelView, projection, bodyShader);
        RenderSystem.disableCull();
    }

    private static void drawEarth(BodyView view, Matrix3f rays, int background) {
        setBodyUniforms(earthShader, view);
        earthShader.getUniform("RayFromClip").set(rays);
        earthShader.getUniform("GroundRadius").set((float) view.body().radius());
        earthShader.setSampler("Background", background);
        earthShader.setSampler("SurfaceMap", texture(mapTexture(view.body())));
        earthShader.setSampler("WaterMap", texture(layer("earth_water", true)));
        earthShader.setSampler("CloudMap", texture(layer("earth_clouds", true)));
        earthShader.setSampler("SolarColumns", texture(layer("earth_air", false)));
        drawScreen(earthShader);
    }

    private static void setBodyUniforms(ShaderInstance shader, BodyView view) {
        SkyBody body = view.body();
        shader.getUniform("Orient").set(body.hasMap()
                ? new Matrix3f().set(SkyOrientation.shaderMatrix(body.orientation()))
                : new Matrix3f());
        direction(shader, "CentreDir", view.direction());
        shader.getUniform("RadiusRatio").set((float) view.ratio());
        direction(shader, "SunDir", view.sunDirection());
    }

    private static void direction(ShaderInstance shader, String uniform, SkyVector vector) {
        shader.getUniform(uniform).set((float) vector.x(), (float) vector.y(), (float) vector.z());
    }

    private static void drawScreen(ShaderInstance shader) {
        screenBuffer.bind();
        shader.apply();
        try {
            screenBuffer.draw();
        } finally {
            shader.clear();
        }
    }

    private static VertexBuffer buildScreen() {
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(3 * DefaultVertexFormat.POSITION.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.TRIANGLES,
                    DefaultVertexFormat.POSITION);
            builder.addVertex(-1, -1, 0);
            builder.addVertex(3, -1, 0);
            builder.addVertex(-1, 3, 0);
            return upload(builder.buildOrThrow());
        }
    }

    private static VertexBuffer buildBody() {
        SphereMesh mesh = SphereMesh.build();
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
            Minecraft.getInstance().getTextureManager().register(file,
                    new SkyTexture(file, SkyScene.EARTH_ID.equals(key), false, true));
            return file;
        });
    }

    private static ResourceLocation layer(String name, boolean map) {
        return BODY_TEXTURES.computeIfAbsent(name, key -> {
            ResourceLocation file = id("textures/sky/" + key + ".png");
            Minecraft.getInstance().getTextureManager().register(file, new SkyTexture(file, map, true, map));
            return file;
        });
    }

    private static int texture(ResourceLocation location) {
        return Minecraft.getInstance().getTextureManager().getTexture(location).getId();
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
