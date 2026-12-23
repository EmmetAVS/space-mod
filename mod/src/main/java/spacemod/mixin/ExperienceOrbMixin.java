package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.Weightlessness;

@Mixin(ExperienceOrb.class)
abstract class ExperienceOrbMixin {
    @Shadow
    private Player followingPlayer;

    // In place of air drag. An orb drawn to a player is steered towards them, because vanilla's
    // pull alone cannot turn an orb that nothing slows, which would orbit or leave (R5).
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;",
            ordinal = 0))
    private Vec3 spacemod$noDrag(Vec3 velocity, double x, double y, double z,
            Operation<Vec3> original) {
        ExperienceOrb self = (ExperienceOrb) (Object) this;
        if (!Weightlessness.coasts(self)) {
            return original.call(velocity, x, y, z);
        }
        // Vanilla's attraction reaches 8 blocks, to half the player's eye height.
        if (followingPlayer == null) {
            return velocity;
        }
        Vec3 towards = followingPlayer.position()
                .add(0.0, followingPlayer.getEyeHeight() / 2.0, 0.0)
                .subtract(self.position());
        return towards.lengthSqr() < 64.0
                ? velocity.lerp(towards.normalize().scale(0.15), 0.2)
                : velocity;
    }

    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;DDDI)V", at = @At("RETURN"))
    private void spacemod$releaseSlowly(Level level, double x, double y, double z, int value,
            CallbackInfo info) {
        ExperienceOrb self = (ExperienceOrb) (Object) this;
        if (Weightlessness.applies(self)) {
            Weightlessness.release(self);
        }
    }
}
