package spacemod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL30;

/** Render-thread-only, color-only floating point sky image. */
final class SkyRenderTarget implements AutoCloseable {
    private int framebuffer;
    private int color;
    private int width;
    private int height;

    int color() {
        return color;
    }

    void bind(int width, int height) {
        if (color != 0 && this.width == width && this.height == height) {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            return;
        }

        close();
        int previousTexture = GL30.glGetInteger(GL30.GL_TEXTURE_BINDING_2D);
        framebuffer = GL30.glGenFramebuffers();
        color = GL30.glGenTextures();
        try {
            RenderSystem.bindTexture(color);
            GL30.glTexImage2D(GL30.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0,
                    GL30.GL_RGBA, GL30.GL_FLOAT, 0L);
            GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_MIN_FILTER, GL30.GL_NEAREST);
            GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAG_FILTER, GL30.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL30.GL_TEXTURE_2D, color, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete space sky framebuffer: 0x" + Integer.toHexString(status));
            }
            this.width = width;
            this.height = height;
        } catch (RuntimeException e) {
            close();
            throw e;
        } finally {
            RenderSystem.bindTexture(previousTexture);
        }
    }

    @Override
    public void close() {
        if (framebuffer != 0) {
            GL30.glDeleteFramebuffers(framebuffer);
            RenderSystem.deleteTexture(color);
            framebuffer = 0;
            color = 0;
        }
    }
}
