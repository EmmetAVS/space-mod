package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import spacemod.region.EntityStorageLevel;
import spacemod.region.Things;

/** Keeps the things of the space dimension out of its chunk files (REGION-04 R6). */
@Mixin(EntityStorage.class)
abstract class EntityStorageMixin implements EntityStorageLevel {
    @Shadow
    @Final
    private ServerLevel level;

    @Override
    public ServerLevel spacemod$level() {
        return level;
    }

    @ModifyVariable(method = "storeEntities", at = @At("HEAD"), argsOnly = true)
    private ChunkEntities<Entity> spacemod$withoutThings(ChunkEntities<Entity> chunk) {
        return Things.toChunk(level, chunk);
    }

    @WrapOperation(method = "storeEntities", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/chunk/storage/SimpleRegionStorage;write(Lnet/minecraft/world/level/ChunkPos;"
            + "Lnet/minecraft/nbt/CompoundTag;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> spacemod$whenWritten(SimpleRegionStorage storage, ChunkPos chunk,
            CompoundTag tag, Operation<CompletableFuture<Void>> write) {
        CompletableFuture<Void> written = write.call(storage, chunk, tag);
        Things.written(level, chunk, written);
        return written;
    }
}
