package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.Weightlessness;

@Mixin(FishingHook.class)
abstract class FishingHookMixin {
    // The bobber applies its own fall of 0.03 instead of using gravity.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;", ordinal = 1))
    private Vec3 spacemod$noFall(Vec3 velocity, double x, double y, double z,
            Operation<Vec3> original) {
        return Weightlessness.applies((Entity) (Object) this)
                ? velocity
                : original.call(velocity, x, y, z);
    }

    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"))
    private double spacemod$noDrag(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }
}
