package spacemod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.PushRecorder;
import spacemod.space.Weightlessness;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @ModifyReturnValue(method = "shouldDiscardFriction", at = @At("RETURN"))
    private boolean spacemod$noDrag(boolean discard) {
        return discard || Weightlessness.coasts((Entity) (Object) this);
    }

    // The decay of a mob whose AI is not running.
    @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"))
    private double spacemod$noIdleDecay(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }

    @WrapMethod(method = "knockback")
    private void spacemod$recordKnockback(double strength, double x, double z,
            Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        Vec3 before = self.getDeltaMovement();
        original.call(strength, x, z);
        if (self instanceof PushRecorder mob) {
            mob.spacemod$recordPush(self.getDeltaMovement().subtract(before));
        }
    }
}
