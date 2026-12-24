package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import spacemod.region.Structures;

/** Orders the writing of blocks in the space dimension after that of the structure they belong to (REGION-04 R7). */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
    @Shadow
    @Final
    ServerLevel level;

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
}
