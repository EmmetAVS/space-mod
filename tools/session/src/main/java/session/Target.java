package session;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Something to point at, look at or go to: an entity, wherever it goes, or a place. */
public record Target(Entity entity, Vec3 place) {
    public static Target entity(Entity entity) {
        return new Target(entity, null);
    }

    public static Target place(Vec3 place) {
        return new Target(null, place);
    }

    /** The middle of a block. */
    public static Target block(BlockPos block) {
        return new Target(null, Vec3.atCenterOf(block));
    }

    public Vec3 at() {
        return entity == null ? place : entity.getBoundingBox().getCenter();
    }
}
