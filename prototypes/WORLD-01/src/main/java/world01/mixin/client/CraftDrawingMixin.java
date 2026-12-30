package world01.mixin.client;

import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.client.craft.CraftDrawing;
import world01.client.Pictures;

/** The craft is not drawn in the pictures of the view at 3 km: down would show its floor. */
@Mixin(value = CraftDrawing.class, remap = false)
abstract class CraftDrawingMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private static void world01$hide(RenderLevelStageEvent event, CallbackInfo info) {
        if (Pictures.hidesCraft()) {
            info.cancel();
        }
    }
}
