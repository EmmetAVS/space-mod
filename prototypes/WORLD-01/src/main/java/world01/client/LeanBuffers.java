package world01.client;

import com.mojang.blaze3d.platform.GlStateManager;

/**
 * A shorter stall. For each world Minecraft makes three graphics objects for each of five layers of every 16-block cube
 * within the render distance; nearly all stay empty, all of them in space. Changing worlds first deletes those of the
 * old world one by one, which took 8 s at render distance 32 on the way down, and is most of the stall at any. With
 * this on, a buffer gets its objects when it is first used. On from the start: what counts is how the world that is
 * left was made.
 */
public final class LeanBuffers {
    /** Stands for "not made yet"; no graphics object has this number and -1 means closed. */
    public static final int LATER = -2;
    public static boolean on = true;

    public static int buffer() {
        return on ? LATER : GlStateManager._glGenBuffers();
    }

    public static int array() {
        return on ? LATER : GlStateManager._glGenVertexArrays();
    }

    private LeanBuffers() {}
}
