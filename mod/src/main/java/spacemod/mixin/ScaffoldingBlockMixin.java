package spacemod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.Weightlessness;

@Mixin(ScaffoldingBlock.class)
abstract class ScaffoldingBlockMixin {
    // Unsupported scaffolding is destroyed and dropped before it would fall (R2).
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void spacemod$stayPut(BlockState state, ServerLevel level, BlockPos pos,
            RandomSource random, CallbackInfo info) {
        if (Weightlessness.inSpace(level)
                && ScaffoldingBlock.getDistance(level, pos) == ScaffoldingBlock.STABILITY_MAX_DISTANCE) {
            info.cancel();
        }
    }
}
