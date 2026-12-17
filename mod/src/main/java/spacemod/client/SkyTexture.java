package spacemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL30;

/**
 * A linearly filtered sky PNG, with optional longitude wrapping and mipmaps.
 */
final class SkyTexture extends AbstractTexture {
    private static final int MIP_LEVELS = 8;
    private final ResourceLocation location;
    private final boolean wrapLongitude;
    private final boolean linearData;
    private final boolean mipmapped;

    SkyTexture(ResourceLocation location, boolean wrapLongitude, boolean linearData, boolean mipmapped) {
        this.location = location;
        this.wrapLongitude = wrapLongitude;
        this.linearData = linearData;
        this.mipmapped = mipmapped;
    }

    @Override
    public void load(ResourceManager manager) throws IOException {
        NativeImage image;
        try (InputStream in = manager.getResourceOrThrow(location).open()) {
            image = NativeImage.read(in);
        }
        if (RenderSystem.isOnRenderThreadOrInit()) {
            upload(image);
        } else {
            RenderSystem.recordRenderCall(() -> upload(image));
        }
    }

    private void upload(NativeImage image) {
        int levelCount = mipmapped ? Math.min(MIP_LEVELS,
                Integer.numberOfTrailingZeros(image.getWidth() | image.getHeight())) : 0;
        if (!linearData) {
            uploadColor(image, levelCount);
            return;
        }
        NativeImage[] levels = dataMipmaps(image, levelCount);
        try {
            NativeImage.InternalGlFormat storage = linearData && mipmapped
                    ? NativeImage.InternalGlFormat.RED : NativeImage.InternalGlFormat.RGBA;
            TextureUtil.prepareImage(storage, getId(), levelCount, image.getWidth(), image.getHeight());
            for (int level = 0; level < levels.length; level++) {
                levels[level].upload(level, 0, 0, 0, 0, image.getWidth() >> level,
                        image.getHeight() >> level, true, true, levelCount > 0, false);
            }
            if (wrapLongitude) {
                GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_WRAP_S, GL30.GL_REPEAT);
            }
        } finally {
            for (NativeImage level : levels) {
                level.close();
            }
        }
    }

    /** Decode color before interpolation and mip filtering. The shader samples linear RGB. */
    private void uploadColor(NativeImage image, int lastLevel) {
        try (image) {
            RenderSystem.bindTexture(getId());
            GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LEVEL, lastLevel);
            GL30.glTexImage2D(GL30.GL_TEXTURE_2D, 0, GL30.GL_SRGB8_ALPHA8, image.getWidth(),
                    image.getHeight(), 0, GL30.GL_RGBA, GL30.GL_UNSIGNED_BYTE, 0L);
            image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), true, true, lastLevel > 0, false);
            if (wrapLongitude) {
                GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_WRAP_S, GL30.GL_REPEAT);
            }
            if (lastLevel > 0) {
                GL30.glGenerateMipmap(GL30.GL_TEXTURE_2D);
            }
        }
    }

    /** Water coverage and cloud opacity are already linear. */
    private static NativeImage[] dataMipmaps(NativeImage image, int count) {
        NativeImage[] levels = new NativeImage[count + 1];
        levels[0] = image;
        for (int level = 1; level <= count; level++) {
            NativeImage source = levels[level - 1];
            NativeImage dest = new NativeImage(source.getWidth() / 2, source.getHeight() / 2, false);
            levels[level] = dest;
            for (int y = 0; y < dest.getHeight(); y++) {
                for (int x = 0; x < dest.getWidth(); x++) {
                    int sum = (source.getPixelRGBA(2 * x, 2 * y) & 255)
                            + (source.getPixelRGBA(2 * x + 1, 2 * y) & 255)
                            + (source.getPixelRGBA(2 * x, 2 * y + 1) & 255)
                            + (source.getPixelRGBA(2 * x + 1, 2 * y + 1) & 255);
                    int average = (sum + 2) / 4;
                    dest.setPixelRGBA(x, y, 0xff000000 | average * 0x010101);
                }
            }
        }
        return levels;
    }
}
