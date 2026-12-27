package assy01.mixin;

import assy01.Silent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A failed chunk write is only logged by the game, but an operation has to know of it. */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "reportChunkSaveFailure", at = @At("HEAD"))
    private void assy01$failed(Throwable cause, RegionStorageInfo storage, ChunkPos pos, CallbackInfo info) {
        Silent.writeFailures++;
    }
}
