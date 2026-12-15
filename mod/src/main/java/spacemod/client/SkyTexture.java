package spacemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * A PNG map loaded with mipmaps and linear filtering, clamped at the edges. Vanilla's plain
 * texture loader makes no mipmaps, so a map a few pixels across would shimmer as the camera turns.
 */
final class SkyTexture extends AbstractTexture {
    private static final int MIP_LEVELS = 8;
    private final ResourceLocation location;

    SkyTexture(ResourceLocation location) {
        this.location = location;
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
        NativeImage[] levels = MipmapGenerator.generateMipLevels(new NativeImage[] {image}, MIP_LEVELS);
        TextureUtil.prepareImage(getId(), MIP_LEVELS, image.getWidth(), image.getHeight());
        for (int level = 0; level < levels.length; level++) {
            levels[level].upload(level, 0, 0, 0, 0, image.getWidth() >> level,
                    image.getHeight() >> level, true, true, true, false);
        }
        for (NativeImage level : levels) {
            level.close();
        }
    }
}
