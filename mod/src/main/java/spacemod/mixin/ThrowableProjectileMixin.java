package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.Weightlessness;

@Mixin(ThrowableProjectile.class)
abstract class ThrowableProjectileMixin {
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"))
    private double spacemod$noDrag(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }
}
