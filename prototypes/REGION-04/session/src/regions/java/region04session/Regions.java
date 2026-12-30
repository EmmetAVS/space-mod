package region04session;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import spacemod.orbit.Vector3;
import spacemod.region.RegionManager;

/** What the session asks of the product's regions. {@code src/noregions} is for a build without them. */
final class Regions {
    static boolean has(ServerPlayer player) {
        return RegionManager.of(player.getServer()).regionOf(player) != null;
    }

    static Vec3 anchor(ServerPlayer player) {
        Vector3 anchor = RegionManager.of(player.getServer()).regionOf(player).anchor();
        return new Vec3(anchor.x(), anchor.y(), anchor.z());
    }

    private Regions() {}
}
