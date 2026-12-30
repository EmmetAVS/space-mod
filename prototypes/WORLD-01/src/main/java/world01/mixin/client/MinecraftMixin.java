package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import world01.client.Recorder;

/** Times the parts of a change of world. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @WrapMethod(method = "setLevel")
    private void world01$setLevel(ClientLevel level, ReceivingLevelScreen.Reason reason, Operation<Void> original) {
        Recorder.time("setLevel", () -> original.call(level, reason));
    }

    @WrapMethod(method = "updateScreenAndTick")
    private void world01$frameBetween(net.minecraft.client.gui.screens.Screen screen, Operation<Void> original) {
        Recorder.time("frame between", () -> original.call(screen));
    }
}
