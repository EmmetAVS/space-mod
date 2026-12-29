package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.Weightlessness;

/** In space there is no bottom to fall out of (REGION-04 R3). Every caller goes through this method. */
@Mixin(Entity.class)
abstract class BelowWorldMixin {
    @Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
    private void spacemod$noBottom(CallbackInfo info) {
        if (Weightlessness.inSpace(((Entity) (Object) this).level())) {
            info.cancel();
        }
    }
}
