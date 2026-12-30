package world01.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import world01.server.Waits;

/** A player's own tick looks at the blocks and fluids they are in, and getting up looks for a place to stand. A craft's rider gets air where there is no chunk. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @WrapMethod(method = "tick")
    private void world01$tick(Operation<Void> original) {
        Waits.ticking((ServerPlayer) (Object) this, original::call);
    }

    // Someone who disconnects in flight gets up first, and is put beside the craft.
    @WrapMethod(method = "stopRiding")
    private void world01$stopRiding(Operation<Void> original) {
        Waits.ticking((ServerPlayer) (Object) this, original::call);
    }

    @WrapMethod(method = "doTick")
    private void world01$doTick(Operation<Void> original) {
        Waits.ticking((ServerPlayer) (Object) this, original::call);
    }
}
