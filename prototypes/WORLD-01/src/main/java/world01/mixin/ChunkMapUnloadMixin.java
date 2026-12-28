package world01.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A stopping server unloads chunks until the queue for that is empty. A chunk that is still being made puts itself
 * back into the queue, and only the thread doing this could finish making it, so the server never stops. It happens
 * when chunks are being loaded, as after a crossing or in flight. This handles each entry once a pass.
 */
@Mixin(ChunkMap.class)
abstract class ChunkMapUnloadMixin {
    private static final boolean WORLD01$ON = Boolean.parseBoolean(System.getProperty("world01.unloadOnce", "true"));

    @Shadow
    @Final
    private Queue<Runnable> unloadQueue;

    @Inject(method = "processUnloads", at = @At("HEAD"))
    private void world01$count(BooleanSupplier haveTime, CallbackInfo info, @Share("left") LocalIntRef left) {
        left.set(unloadQueue.size() + 2000); // Room for those that this pass itself adds.
    }

    @WrapOperation(method = "processUnloads",
            at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object world01$once(Queue<Runnable> queue, Operation<Object> original,
            @Share("left") LocalIntRef left) {
        if (WORLD01$ON && left.get() <= 0) {
            return null;
        }
        left.set(left.get() - 1);
        return original.call(queue);
    }
}
