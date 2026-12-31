package session.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import session.Row;

/** Where a session or the add-on adds its own values in a client. Every channel gets the frame's number in front. */
public final class ClientValues {
    /** Writes any number of rows for a frame that has just been drawn. */
    @FunctionalInterface
    public interface FrameWriter {
        void write(float partialTick, Row row);
    }

    /** Reads the finished picture, panel included. It is closed afterwards. */
    @FunctionalInterface
    public interface PictureReader {
        void read(NativeImage picture, Row row);
    }

    static final class Sum {
        long nanos;
        int calls;
    }

    static final TreeMap<String, Sum> TIMES = new TreeMap<>();

    ClientValues() {}

    /**
     * Adds the channel {@code <player>.<name>}. A column is a name, or a name and its unit after a space. A channel
     * with the columns thing, x, y and z is also searched for jumps and for things that vanish.
     */
    public void value(String name, int everyFrames, List<String> columns, FrameWriter writer) {
        FrameRecorder.add(name, everyFrames, columns, writer);
    }

    /** The same from the finished picture. Getting it takes some milliseconds: not in every frame. */
    public void picture(String name, int everyFrames, List<String> columns, PictureReader reader) {
        Pictures.read(name, everyFrames, columns, reader);
    }

    /** What this frame's places are measured from in {@code <player>.drawn}, for its column {@code from}. */
    public static Entity viewpoint() {
        return FrameRecorder.viewpoint();
    }

    /** Where this frame draws an entity, in the level. */
    public static Vec3 drawn(Entity entity, float partialTick) {
        return FrameRecorder.drawn(entity, partialTick);
    }

    /** Runs a piece of code and adds the time it took to the channel {@code <player>.timings}. Render thread only. */
    public static void time(String name, Runnable code) {
        long from = System.nanoTime();
        try {
            code.run();
        } finally {
            Sum sum = TIMES.computeIfAbsent(name, n -> new Sum());
            sum.nanos += System.nanoTime() - from;
            sum.calls++;
        }
    }
}
