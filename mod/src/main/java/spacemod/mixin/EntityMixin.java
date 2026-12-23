package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.space.Weightlessness;

@Mixin(Entity.class)
abstract class EntityMixin {
    // Final, and behind nearly every fall: items, mobs, projectiles, TNT, vehicles (R1).
    @Inject(method = "getGravity", at = @At("HEAD"), cancellable = true)
    private void spacemod$noGravity(CallbackInfoReturnable<Double> result) {
        if (Weightlessness.applies((Entity) (Object) this)) {
            result.setReturnValue(0.0);
        }
    }

    // Walking, swimming-style flight and ridden steering all push through here (R4).
    @Inject(method = "moveRelative", at = @At("HEAD"), cancellable = true)
    private void spacemod$nothingToPushAgainst(float amount, Vec3 input, CallbackInfo info) {
        if (Weightlessness.adrift((Entity) (Object) this)) {
            info.cancel();
        }
    }
}
