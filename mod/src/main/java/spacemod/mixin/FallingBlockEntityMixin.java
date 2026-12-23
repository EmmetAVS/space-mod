package spacemod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.space.Weightlessness;

@Mixin(FallingBlockEntity.class)
abstract class FallingBlockEntityMixin {
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;", ordinal = 0))
    private double spacemod$noDrag(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }

    // The one way vanilla and most mods turn a block into a falling one (R2). The caller gets an
    // entity to configure that never joins the level, and the block stays with its data.
    @Inject(method = "fall", at = @At("HEAD"), cancellable = true)
    private static void spacemod$stayPut(Level level, BlockPos pos, BlockState state,
            CallbackInfoReturnable<FallingBlockEntity> result) {
        if (Weightlessness.inSpace(level)) {
            result.setReturnValue(new FallingBlockEntity(EntityType.FALLING_BLOCK, level));
        }
    }
}
