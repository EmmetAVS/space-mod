package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.Weightlessness;

@Mixin(AbstractArrow.class)
abstract class AbstractArrowMixin {
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"))
    private double spacemod$noDrag(double factor) {
        return Weightlessness.coasts((Entity) (Object) this)
                && !((AbstractArrow) (Object) this).isNoPhysics() ? 1.0 : factor;
    }
}
