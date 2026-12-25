package assy01;

import java.util.Collection;
import net.minecraft.world.level.ChunkPos;

/** What tests use to interrupt and break an operation. All null or false in play. */
public final class Faults {
    /** Called after each step of an operation or of recovery; a restart run ends the process here. */
    public interface HaltPoint {
        void after(String operation, Operation.Step step, Collection<ChunkPos> chunks);
    }

    public static HaltPoint halt;
    /** A record whose name ends with this cannot be written. */
    public static String failWrite;
    /** Chunks cannot be written at this step. */
    public static Operation.Step failStore;
    /** SAVE leaves the players unsaved, to show what that costs. */
    public static boolean skipPlayers;

    static void after(String operation, Operation.Step step, Collection<ChunkPos> chunks) {
        if (halt != null) {
            halt.after(operation, step, chunks);
        }
    }

    public static void reset() {
        halt = null;
        failWrite = null;
        failStore = null;
        skipPlayers = false;
    }

    private Faults() {}
}
