package world01.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;

/** Between the two vector types of the product, and to blocks. */
final class Convert {
    static Vec vec(Vector3 v) {
        return new Vec(v.x(), v.y(), v.z());
    }

    static Vector3 vector(Vec v) {
        return new Vector3(v.x(), v.y(), v.z());
    }

    static BlockPos block(Vec v) {
        return BlockPos.containing(v.x(), v.y(), v.z());
    }

    static ChunkPos chunk(Vec v) {
        return new ChunkPos(block(v));
    }

    private Convert() {}
}
