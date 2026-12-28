package spacemod.space;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;

/**
 * Says so, once, if what keeps a coasting mob's small velocity (REGION-04 R4) has not applied: then
 * another mod has changed Minecraft's cut-off, and a mob may lose less than 0.06 m/s.
 */
public final class SlowDrift {
    private static final Logger LOG = LogUtils.getLogger();
    private static boolean applies;
    private static boolean told;

    /** The cut-off of a mob has just been looked at. */
    public static void kept() {
        applies = true;
    }

    /** After a mob's step. */
    public static void stepped(Entity mob) {
        if (!applies && !told && Weightlessness.coasts(mob)) {
            told = true;
            LOG.warn("Another mod has changed how Minecraft stops slow mobs; in space they may lose velocities "
                    + "below 0.06 m/s");
        }
    }

    private SlowDrift() {}
}
