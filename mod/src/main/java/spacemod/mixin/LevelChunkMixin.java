package spacemod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.region.Structures;

/** The one place through which a block of a loaded chunk changes (REGION-04 R7). */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    // Every return: some give null although the block has changed.
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void spacemod$changed(BlockPos pos, BlockState state, boolean moved,
            CallbackInfoReturnable<BlockState> result) {
        Structures.changed((LevelChunk) (Object) this, pos);
    }
}
