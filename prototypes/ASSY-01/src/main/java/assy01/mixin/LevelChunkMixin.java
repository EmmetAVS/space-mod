package assy01.mixin;

import assy01.spike.Silent;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** While {@link Silent#on}, a block change runs neither the old block's onRemove nor the new one's onPlace. */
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
}
