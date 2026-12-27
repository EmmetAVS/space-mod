package assy01.mixin;

import java.util.function.Consumer;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Writing and loading the entities of single chunks. */
@Mixin(PersistentEntitySectionManager.class)
public interface EntityManagerInvoker {
    @Invoker("storeChunkSections")
    boolean assy01$store(long chunk, Consumer<Object> each);

    @Invoker("processPendingLoads")
    void assy01$processPendingLoads();

    @Accessor("permanentStorage")
    EntityPersistentStorage<?> assy01$storage();
}
