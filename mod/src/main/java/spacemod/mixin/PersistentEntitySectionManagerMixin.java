package spacemod.mixin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.region.EntityStorageLevel;
import spacemod.region.Things;

/** Lets things of the space dimension be kept before Minecraft unloads them with their chunk (REGION-04 R6). */
@Mixin(PersistentEntitySectionManager.class)
abstract class PersistentEntitySectionManagerMixin<T extends EntityAccess> {
    @Shadow
    @Final
    EntitySectionStorage<T> sectionStorage;

    @Shadow
    @Final
    private EntityPersistentStorage<T> permanentStorage;

    @Inject(method = "processChunkUnload", at = @At("HEAD"))
    private void spacemod$keepThings(long chunk, CallbackInfoReturnable<Boolean> result) {
        if (permanentStorage instanceof EntityStorageLevel storage) {
            List<Entity> entities = new ArrayList<>();
            sectionStorage.getExistingSectionsInChunk(chunk).forEach(section -> section.getEntities().forEach(entity -> {
                if (entity instanceof Entity e) {
                    entities.add(e);
                }
            }));
            Things.unloading(storage.spacemod$level(), entities);
        }
    }
}
