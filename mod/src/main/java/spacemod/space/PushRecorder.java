package spacemod.space;

import net.minecraft.world.phys.Vec3;

/** Implemented on mobs by a mixin, so that knockback during an AI step is not undone with it. */
public interface PushRecorder {
    void spacemod$recordPush(Vec3 change);
}
