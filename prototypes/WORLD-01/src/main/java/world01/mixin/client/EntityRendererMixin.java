package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import world01.HighLight;

/** Riders turned black above y 2048 on the surface, 1 km below the crossing: see {@link HighLight}. */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @WrapOperation(method = "getPackedLightCoords", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;"
            + "containing(Lnet/minecraft/core/Position;)Lnet/minecraft/core/BlockPos;"))
    private BlockPos world01$high(Position at, Operation<BlockPos> original, @Local(argsOnly = true) Entity entity) {
        return HighLight.lookup(entity.level(), original.call(at));
    }
}
