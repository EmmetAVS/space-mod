package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Parrot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.Weightlessness;

@Mixin(Parrot.class)
abstract class ParrotMixin {
    // Slows its own fall by flapping or hovering, which needs air (R3).
    @ModifyArg(method = "calculateFlapping", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;", ordinal = 0))
    private double spacemod$noHover(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }
}
