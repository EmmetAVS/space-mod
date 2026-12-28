package world01.client;

import com.mojang.blaze3d.platform.GlStateManager;

/**
 * An attempt at a shorter stall. For a new world Minecraft makes three graphics objects for each of five layers of
 * every 16-block cube within the render distance, before it draws anything; nearly all stay empty, all of them in
 * space. With this on, a buffer gets its objects when it is first used.
 */
public final class LeanBuffers {
    /** Stands for "not made yet"; no graphics object has this number and -1 means closed. */
    public static final int LATER = -2;
    public static boolean on;

    public static int buffer() {
        return on ? LATER : GlStateManager._glGenBuffers();
    }

    public static int array() {
        return on ? LATER : GlStateManager._glGenVertexArrays();
    }

    private LeanBuffers() {}
}
