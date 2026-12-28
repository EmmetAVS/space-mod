package spacemod.region;

import com.mojang.logging.LogUtils;
import java.util.Locale;
import org.slf4j.Logger;

/**
 * For tests of the server: {@code -Dspacemod.region.haltAt=<kind>:<step>} ends the process, saving
 * nothing, the first time a transfer of that kind reaches that step (REGION-04 R13).
 */
public final class Halt {
    /** What a transfer is for; {@code ANCHOR} and {@code END} are the start and end of a structure. */
    public enum Kind {
        MERGE, SPLIT, JOIN, LEAVE, RECENTRE, RETURN, COMMAND, ANCHOR, END
    }

    public enum Step {
        /** Chunks have been asked for. */
        ASKED,
        /** Some but not all of the work is done. */
        MOVING,
        DONE
    }

    private static final Logger LOG = LogUtils.getLogger();
    private static final String PROPERTY = "spacemod.region.haltAt";
    private static final Kind KIND;
    private static final Step STEP;

    static {
        String wanted = System.getProperty(PROPERTY);
        if (wanted == null) {
            KIND = null;
            STEP = null;
        } else {
            String[] parts = wanted.toUpperCase(Locale.ROOT).split(":", -1);
            if (parts.length != 2) {
                throw new IllegalArgumentException(PROPERTY + " is not <kind>:<step>: " + wanted);
            }
            KIND = Kind.valueOf(parts[0]);
            STEP = Step.valueOf(parts[1]);
        }
    }

    public static void at(Kind kind, Step step) {
        if (kind == KIND && step == STEP) {
            LOG.warn("Halting at {}:{}, as {} asks", kind, step, PROPERTY);
            Runtime.getRuntime().halt(86);
        }
    }

    private Halt() {}
}
