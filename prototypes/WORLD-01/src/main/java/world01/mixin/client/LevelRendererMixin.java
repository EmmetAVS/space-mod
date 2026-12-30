package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import world01.client.Recorder;
import world01.client.Riders;

/** Times the making of a new world's cubes; and draws riders as {@link Riders} says. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @WrapMethod(method = "allChanged")
    private void world01$allChanged(Operation<Void> original) {
        Recorder.time("allChanged", original::call);
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean world01$builtOrRider(LevelRenderer self, BlockPos at, Operation<Boolean> original,
            @Local Entity entity) {
        return Riders.isOne(entity) || original.call(self, at);
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/"
            + "EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;"
            + "Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean world01$seenOrRider(EntityRenderDispatcher dispatcher, Entity entity, Frustum frustum, double x,
            double y, double z, Operation<Boolean> original) {
        return Riders.isOne(entity) && Riders.isNear(entity, x, y, z)
                || original.call(dispatcher, entity, frustum, x, y, z);
    }
}
