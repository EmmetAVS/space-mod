package assy01;

import assy01.mixin.EntityManagerInvoker;
import assy01.mixin.ServerLevelAccessor;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;

/**
 * The items a disassembly drops. They are saved in other files than blocks, so each carries the operation
 * and its number: recovery makes only those that are not there.
 */
final class Drops {
    private static final String OPERATION = "assy01_op";
    private static final String NUMBER = "assy01_drop";

    static boolean ensure(ServerLevel level, String op, List<Fit.Drop> drops, boolean write) {
        Set<ChunkPos> chunks = Mover.chunks(drops.stream().map(Fit.Drop::at).toList());
        Set<Integer> there = new HashSet<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity && entity.getPersistentData().getString(OPERATION).equals(op)) {
                there.add(entity.getPersistentData().getInt(NUMBER));
            }
        }
        for (int i = 0; i < drops.size(); i++) {
            if (there.contains(i)) {
                continue;
            }
            Fit.Drop drop = drops.get(i);
            ItemEntity item = new ItemEntity(level, drop.at().getX() + 0.5, drop.at().getY() + 0.25,
                    drop.at().getZ() + 0.5, drop.stack().copy(), 0, 0, 0);
            item.setDefaultPickUpDelay();
            item.getPersistentData().putString(OPERATION, op);
            item.getPersistentData().putInt(NUMBER, i);
            if (!level.addFreshEntity(item)) {
                Operation.LOG.error("cannot make the dropped {} at {}", drop.stack(), drop.at().toShortString());
                return false;
            }
        }
        if (!write) {
            return true;
        }
        if (Faults.failStore == Operation.Step.DROP) {
            return false;
        }
        int failures = Silent.writeFailures;
        EntityManagerInvoker entities = (EntityManagerInvoker) ((ServerLevelAccessor) level).assy01$entityManager();
        for (ChunkPos c : chunks) {
            while (!entities.assy01$store(c.toLong(), entity -> {})) {
                entities.assy01$storage().flush(false);
                entities.assy01$processPendingLoads();
            }
        }
        entities.assy01$storage().flush(true);
        return Silent.writeFailures == failures;
    }

    private Drops() {}
}
