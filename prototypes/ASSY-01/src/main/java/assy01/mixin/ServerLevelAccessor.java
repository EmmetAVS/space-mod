package assy01.mixin;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The block events (a piston's order to move, for one) that wait for the next tick. */
@Mixin(ServerLevel.class)
public interface ServerLevelAccessor {
    @Accessor("blockEvents")
    ObjectLinkedOpenHashSet<BlockEventData> assy01$blockEvents();

    @Accessor("entityManager")
    PersistentEntitySectionManager<Entity> assy01$entityManager();
}
