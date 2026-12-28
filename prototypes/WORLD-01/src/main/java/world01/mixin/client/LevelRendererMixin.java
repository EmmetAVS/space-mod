package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import world01.client.Recorder;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @WrapMethod(method = "allChanged")
    private void world01$allChanged(Operation<Void> original) {
        Recorder.time("allChanged", original::call);
    }
}
