package world01.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.client.SpaceSkyEffects;
import world01.client.SurfaceSky;

/** The surface's sky over space's, near the ground. */
@Mixin(value = SpaceSkyEffects.class, remap = false)
abstract class SpaceSkyEffectsMixin {
    @Inject(method = "renderSky", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lspacemod/client/"
            + "SkyRenderer;render(Lspacemod/sky/SkyScene;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void world01$surface(ClientLevel level, int ticks, float partialTick, Matrix4f modelView, Camera camera,
            Matrix4f projection, boolean foggy, Runnable setupFog, CallbackInfoReturnable<Boolean> info) {
        SurfaceSky.draw(modelView);
    }
}
