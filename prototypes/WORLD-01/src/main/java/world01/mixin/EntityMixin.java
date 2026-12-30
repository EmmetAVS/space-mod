package world01.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import world01.server.Waits;

/** NeoForge makes the server wait for the chunk any entity moves into. A fast craft would stop it all the time. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @WrapOperation(method = "setPosRaw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk world01$doNotWait(Level level, int x, int z, Operation<LevelChunk> original) {
        return Waits.needNotWait((Entity) (Object) this) ? null : original.call(level, x, z);
    }
}
