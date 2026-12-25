package assy01.mods;

import java.util.Collection;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

/**
 * A Mekanism multi-block's content is kept in saved data under an id its blocks name. The live
 * multi-block is copied there at the end of a tick it took part in, so a change made between ticks is not
 * there yet: taken apart then, it would be lost. This makes the copy now.
 */
final class Caches {
    private static final String PACKAGE = "mekanism.common.lib.multiblock.";

    static void sync(ServerLevel level, Collection<ChunkPos> chunks) {
        if (!ModList.get().isLoaded("mekanism")) {
            return;
        }
        try {
            Class<?> part = Class.forName(PACKAGE + "IMultiblock");
            Class<?> data = Class.forName(PACKAGE + "MultiblockData");
            for (ChunkPos c : chunks) {
                for (BlockEntity entity : List.copyOf(level.getChunk(c.x, c.z).getBlockEntities().values())) {
                    if (!part.isInstance(entity)) {
                        continue;
                    }
                    Object multiblock = part.getMethod("getMultiblock").invoke(entity);
                    Object manager = part.getMethod("getManager").invoke(entity);
                    if (manager != null && (boolean) data.getMethod("isFormed").invoke(multiblock)) {
                        manager.getClass().getMethod("handleDirtyMultiblock", data).invoke(manager, multiblock);
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Mekanism is not the version this prototype was made for", e);
        }
    }

    private Caches() {}
}
