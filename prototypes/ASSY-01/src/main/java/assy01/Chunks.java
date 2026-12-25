package assy01;

import assy01.mixin.EntityManagerInvoker;
import assy01.mixin.ServerLevelAccessor;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Loading chunks and their entities here and now, for disassembly far away and for recovery. */
public final class Chunks {
    public static void ready(ServerLevel level, Collection<ChunkPos> chunks) {
        for (ChunkPos c : chunks) {
            level.getChunk(c.x, c.z).unpackTicks(level.getGameTime());
        }
        EntityManagerInvoker entities = (EntityManagerInvoker) ((ServerLevelAccessor) level).assy01$entityManager();
        long deadline = System.nanoTime() + 30_000_000_000L;
        for (ChunkPos c : chunks) {
            while (!level.areEntitiesLoaded(c.toLong())) {
                entities.assy01$storage().flush(false);
                entities.assy01$processPendingLoads();
                level.getChunkSource().pollTask();
                if (System.nanoTime() > deadline) {
                    throw new IllegalStateException("the entities of chunk " + c + " do not load");
                }
            }
        }
    }

    /** The chunks a craft could come down in: its own box's and one more all round. */
    static Set<ChunkPos> around(HeldCraft craft) {
        var middle = Fit.middle(craft.contents);
        int reach = (int) Math.ceil(middle.length()) + 2;
        Set<ChunkPos> out = new LinkedHashSet<>();
        for (int x = ((int) Math.floor(craft.center.x) - reach) >> 4; x <= ((int) craft.center.x + reach) >> 4; x++) {
            for (int z = ((int) Math.floor(craft.center.z) - reach) >> 4; z <= ((int) craft.center.z + reach) >> 4; z++) {
                out.add(new ChunkPos(x, z));
            }
        }
        return out;
    }

    private Chunks() {}
}
