package spacemod.region;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;

/** Between the vector types of {@code core}, the craft and Minecraft. All are in Minecraft's axes. */
public final class Coordinates {
    public static Vector3 vector(Vec3 v) {
        return new Vector3(v.x, v.y, v.z);
    }

    public static Vector3 vector(Vec v) {
        return new Vector3(v.x(), v.y(), v.z());
    }

    public static Vec vec(Vector3 v) {
        return new Vec(v.x(), v.y(), v.z());
    }

    public static Vec vec(Vec3 v) {
        return new Vec(v.x, v.y, v.z);
    }

    public static Vec3 vec3(Vector3 v) {
        return new Vec3(v.x(), v.y(), v.z());
    }

    public static BlockPos block(Vector3 v) {
        return BlockPos.containing(v.x(), v.y(), v.z());
    }

    public static ChunkPos chunk(Vector3 v) {
        return new ChunkPos(block(v));
    }

    private Coordinates() {}
}
