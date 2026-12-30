package world01;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;

/**
 * Where to look up the light for something far above the world. {@link BlockPos#asLong} keeps 12 bits of the height,
 * -2048 to 2047, and Minecraft's light is stored by that number: asked about y 2048 and up it answers for a place deep
 * under the ground, where it is dark. Above the build height it is as light as just above it.
 */
public final class HighLight {
    public static BlockPos lookup(LevelHeightAccessor level, BlockPos at) {
        return at.getY() <= level.getMaxBuildHeight() ? at : at.atY(level.getMaxBuildHeight());
    }

    private HighLight() {}
}
