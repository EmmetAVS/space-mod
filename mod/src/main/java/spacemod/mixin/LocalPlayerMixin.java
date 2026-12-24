package spacemod.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.client.ClientRegion;

/** Keeping pace (REGION-04 R5): between these, the player's velocity is only their own. */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
    @Inject(method = "aiStep", at = @At("HEAD"))
    private void spacemod$beginStep(CallbackInfo info) {
        ClientRegion.beginStep((LocalPlayer) (Object) this);
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 spacemod$keepPace(Vec3 movement, MoverType type) {
        return type == MoverType.SELF ? ClientRegion.withPace(movement) : movement;
    }

    @Inject(method = "aiStep", at = @At("RETURN"))
    private void spacemod$endStep(CallbackInfo info) {
        ClientRegion.endStep((LocalPlayer) (Object) this);
    }
}
