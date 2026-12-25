package assy01.test;

import assy01.census.Census;
import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.gametest.framework.GameTestAssertException;
import org.slf4j.Logger;

/** What the tests assert with. A failure is logged in full, since the framework shortens its message. */
public final class Check {
    public static final Logger LOG = LogUtils.getLogger();

    public static void that(boolean condition, String message) {
        if (!condition) {
            LOG.error("ASSY01 FAILED {}", message);
            throw new GameTestAssertException(message.length() > 300 ? message.substring(0, 300) : message);
        }
    }

    public static void none(List<?> found, String what) {
        that(found.isEmpty(), what + " (" + found.size() + "): "
                + String.join(" | ", found.stream().limit(12).map(String::valueOf).toList()));
    }

    public static void same(Census before, Census after, String what) {
        none(before.difference(after), what + ": census differs");
    }

    private Check() {}
}
