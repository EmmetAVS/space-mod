package region04.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import region04.Held;

/** Keeps entities that the universe file holds out of the chunk files, on every way there. */
@Mixin(EntityStorage.class)
abstract class EntityStorageMixin {
    @ModifyVariable(method = "storeEntities", at = @At("HEAD"), argsOnly = true)
    private ChunkEntities<Entity> region04$withoutHeld(ChunkEntities<Entity> chunk) {
        return Held.withoutHeld(chunk);
    }
}
