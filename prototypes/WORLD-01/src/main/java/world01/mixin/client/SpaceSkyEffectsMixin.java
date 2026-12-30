package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import spacemod.client.SpaceSkyEffects;
import spacemod.sky.SkyScene;
import world01.client.Recorder;
import world01.client.SurfaceSky;

/** The surface's sky over space's, near the ground; and how long space's takes, which loads its maps the first time. */
@Mixin(value = SpaceSkyEffects.class, remap = false)
abstract class SpaceSkyEffectsMixin {
    @WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = "Lspacemod/client/"
            + "SkyRenderer;render(Lspacemod/sky/SkyScene;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void world01$surface(SkyScene scene, Matrix4f modelView, Matrix4f projection, Operation<Void> original) {
        Recorder.timeLong("sky", () -> original.call(scene, modelView, projection));
        SurfaceSky.draw(modelView);
    }
}
