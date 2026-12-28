package spacemod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.PushRecorder;
import spacemod.space.SlowDrift;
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

    // Minecraft stops a movement of less than 0.06 m/s along an axis. In space it is real motion, which a
    // transfer to a region with nearly the same velocity gives a mob at rest (REGION-04 R4). Not required:
    // another mod may have replaced the constant, and that is no reason to stop the game.
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "CONSTANT", args = "doubleValue=0.003"),
            require = 0, allow = 3)
    private double spacemod$keepSlowDrift(double least) {
        SlowDrift.kept();
        return Weightlessness.coasts((Entity) (Object) this) ? 0.0 : least;
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void spacemod$checkSlowDrift(CallbackInfo info) {
        SlowDrift.stepped((Entity) (Object) this);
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
