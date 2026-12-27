package spacemod.region;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * What clients have been told of an entity's place; every {@link ServerEntity} is one. Minecraft's
 * tracker looks before entities move in a tick, and a transfer comes after they have. A transfer that
 * sent where they are now would therefore be a tick ahead of all that is sent before and after it, and
 * whatever moves would be seen to leap on and wait. So a transfer moves the place that the tracker saw.
 */
public interface Told {
    /** Where the tracker found the entity when it last looked. */
    Vec3 spacemod$looked();

    /** From now on, what is sent of its movement is relative to this. */
    void spacemod$tell(Vec3 at);

    static ChunkMap.TrackedEntity tracked(Entity entity) {
        return ((ServerLevel) entity.level()).getChunkSource().chunkMap.entityMap.get(entity.getId());
    }

    /** As {@link #spacemod$looked}, or where the entity is if no client can have been told anything. */
    static Vec3 looked(Entity entity) {
        ChunkMap.TrackedEntity tracked = tracked(entity);
        return tracked == null ? entity.trackingPosition() : ((Told) tracked.serverEntity).spacemod$looked();
    }

    static void tell(Entity entity, Vec3 at) {
        ChunkMap.TrackedEntity tracked = tracked(entity);
        if (tracked != null) {
            ((Told) tracked.serverEntity).spacemod$tell(at);
        }
    }
}
