package spacemod.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import spacemod.space.Weightlessness;

@Mixin(PrimedTnt.class)
abstract class PrimedTntMixin {
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;", ordinal = 0))
    private double spacemod$noDrag(double factor) {
        return Weightlessness.coasts((Entity) (Object) this) ? 1.0 : factor;
    }
}
