package region04session;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** For the comparison with main from before REGION-04: there are no regions to wait for. */
final class Regions {
    static boolean has(ServerPlayer player) {
        return true;
    }

    static Vec3 anchor(ServerPlayer player) {
        throw new IllegalStateException("this build has no regions");
    }

    private Regions() {}
}
