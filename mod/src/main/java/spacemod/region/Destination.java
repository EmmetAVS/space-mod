package spacemod.region;

import java.util.Objects;
import net.minecraft.server.level.ServerLevel;
import spacemod.frames.RegionFrame;

/**
 * Where a transfer goes: a dimension, and what places in it stand for. Nothing in {@link Transfer}
 * or {@link RegionChunks} looks for the space dimension by itself (REGION-04 R4).
 */
public record Destination(ServerLevel level, RegionFrame frame) {
    public Destination {
        Objects.requireNonNull(level);
        Objects.requireNonNull(frame);
    }
}
