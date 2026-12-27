package assy01.mixin;

import assy01.Silent;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets {@link assy01.Mover} change blocks the way a chunk that loads or unloads has them: without their own reactions. */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onRemove(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private boolean assy01$onRemove(BlockState old, Level level, BlockPos pos, BlockState now, boolean moving) {
        return !Silent.on;
    }

    @WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onPlace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private boolean assy01$onPlace(BlockState now, Level level, BlockPos pos, BlockState old, boolean moving) {
        return !Silent.on;
    }

    @WrapOperation(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/EntityBlock;newBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity assy01$newBlockEntity(EntityBlock block, BlockPos pos, BlockState state, Operation<BlockEntity> original) {
        return Silent.noDefaultEntity ? null : original.call(block, pos, state);
    }
}
