package world01.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/** The remedy for craft that outrun the terrain: see {@link CraftEntity#isAlwaysTicking}. */
public final class KeepKnown {
    /** Whether {@code player}, who rides a craft on the surface, is shown {@code entity} wherever it is. */
    public static boolean to(ServerPlayer player, Entity entity) {
        return CraftEntity.KEEP_KNOWN && player.getVehicle() instanceof CraftEntity
                && player.level().dimension() != SpaceDimension.KEY
                && (entity instanceof CraftEntity || entity.getVehicle() instanceof CraftEntity);
    }

    private KeepKnown() {}
}
