package spacemod.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Squid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import spacemod.space.Weightlessness;

@Mixin(Squid.class)
abstract class SquidMixin {
    // Out of water a squid drops its sideways velocity every tick (R3).
    @WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/entity/animal/Squid;setDeltaMovement(DDD)V"))
    private boolean spacemod$keepVelocity(Squid squid, double x, double y, double z) {
        return !Weightlessness.coasts(squid) || squid.hasEffect(MobEffects.LEVITATION);
    }
}
