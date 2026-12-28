package spacemod.universe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;
import spacemod.coast.CoastingOrbit;
import spacemod.orbit.Vector3;

/**
 * The blocks of one region, taken as one object in orbit (REGION-04 R7). The blocks themselves are
 * in the chunk files, and never move. Server thread only.
 */
public final class StructureRecord {
    /** The smallest box around some blocks, by block coordinates, both ends included. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public static Box of(int x, int y, int z) {
            return new Box(x, y, z, x, y, z);
        }

        public Box and(Box o) {
            return new Box(Math.min(minX, o.minX), Math.min(minY, o.minY), Math.min(minZ, o.minZ),
                    Math.max(maxX, o.maxX), Math.max(maxY, o.maxY), Math.max(maxZ, o.maxZ));
        }

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        /** Whether a block at this place is needed for the box to be this large. */
        public boolean onFace(int x, int y, int z) {
            return x == minX || x == maxX || y == minY || y == maxY || z == minZ || z == maxZ;
        }

        /** From a point to the nearest point of the blocks; 0 inside. */
        public double distance(double x, double y, double z) {
            double dx = Math.max(0, Math.max(minX - x, x - (maxX + 1)));
            double dy = Math.max(0, Math.max(minY - y, y - (maxY + 1)));
            double dz = Math.max(0, Math.max(minZ - z, z - (maxZ + 1)));
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    private final UUID id;
    private final CoastingOrbit orbit;
    private final Vector3 anchor;
    /** The box of the blocks in each chunk that has any. */
    private final Map<Long, Box> blocks = new LinkedHashMap<>();
    /**
     * What chunk files may still hold although the blocks have gone from the world. Saved with the
     * blocks: after a kill they may be back, and are then measured when their chunk loads.
     */
    private final Map<Long, Box> stale = new LinkedHashMap<>();
    /** The box around them all; null until asked for after a change. */
    private Box box;
    private boolean ended;

    /** @param anchor the Minecraft position that the orbit is the path of */
    public StructureRecord(UUID id, CoastingOrbit orbit, Vector3 anchor) {
        this.id = id;
        this.orbit = orbit;
        this.anchor = new Vector3(anchor.x() + 0.0, anchor.y() + 0.0, anchor.z() + 0.0);
    }

    public UUID id() {
        return id;
    }

    public CoastingOrbit orbit() {
        return orbit;
    }

    public Vector3 anchor() {
        return anchor;
    }

    public Map<Long, Box> blocks() {
        return Collections.unmodifiableMap(blocks);
    }

    /** @param chunkBox the box of the blocks in that chunk, or null if there are none */
    public void setBlocks(long chunk, Box chunkBox) {
        Box before = chunkBox == null ? blocks.remove(chunk) : blocks.put(chunk, chunkBox);
        if (chunkBox != null) {
            stale.remove(chunk);
        } else if (before != null) {
            stale.put(chunk, before);
        }
        box = null;
    }

    /** Whether the last block has gone. Kept until no chunk file holds one. */
    public boolean ended() {
        return ended;
    }

    public void end() {
        ended = true;
    }

    public Map<Long, Box> stale() {
        return Collections.unmodifiableMap(stale);
    }

    public void addStale(long chunk, Box last) {
        if (!blocks.containsKey(chunk)) {
            stale.put(chunk, last);
        }
    }

    /** What the file is to say of the blocks: the last box of each chunk whose file may hold any. */
    Collection<Box> saved() {
        List<Box> all = new ArrayList<>(blocks.values());
        all.addAll(stale.values());
        return all;
    }

    /** The chunk has been written as it was when {@code last} was its stale box. */
    public void dropStale(long chunk, Box last) {
        stale.remove(chunk, last);
    }

    public Box box() {
        if (box == null) {
            box = blocks.values().stream().reduce(Box::and).orElse(null);
        }
        return box;
    }

    /** From a Minecraft position to the box around the blocks of the nearest chunk with any. */
    public double distance(double x, double y, double z) {
        double least = Double.POSITIVE_INFINITY;
        for (Box chunkBox : blocks.values()) {
            least = Math.min(least, chunkBox.distance(x, y, z));
        }
        return least;
    }

    static long chunkOf(Box box) {
        return ChunkPos.asLong(box.minX() >> 4, box.minZ() >> 4);
    }
}
