package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.region.Structures;

/**
 * Orders the writing of blocks in the space dimension after that of the structure they belong to
 * (REGION-04 R7), and lets the server stop whatever its chunks were doing (R11).
 */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
    @Shadow
    @Final
    ServerLevel level;

    @Shadow
    @Final
    private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    @WrapOperation(method = "save", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ChunkMap;write(Lnet/minecraft/world/level/ChunkPos;"
            + "Lnet/minecraft/nbt/CompoundTag;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> spacemod$afterStructure(ChunkMap map, ChunkPos pos, CompoundTag tag,
            Operation<CompletableFuture<Void>> write, @Local(argsOnly = true) ChunkAccess chunk) {
        Structures.saving(level);
        CompletableFuture<Void> written = write.call(map, pos, tag);
        Structures.saved(level, chunk, written);
        return written;
    }

    /**
     * Ends the unloading of a chunk that has been wanted again meanwhile. Minecraft 1.21.1 only sees
     * that there is nothing left to do once the chunk is not being generated, and until then puts the
     * task back into the queue it is working through. While the server stops, which has no time limit,
     * that goes on for ever: generating needs the thread that is busy with the queue.
     */
    @Inject(method = "scheduleUnload", at = @At("HEAD"), cancellable = true)
    private void spacemod$onlyIfStillUnwanted(long pos, ChunkHolder chunk, CallbackInfo unload) {
        if (pendingUnloads.get(pos) != chunk) {
            unload.cancel();
        }
    }
}
