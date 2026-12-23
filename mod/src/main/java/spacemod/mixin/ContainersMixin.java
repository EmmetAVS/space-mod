package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import spacemod.space.Weightlessness;

@Mixin(Containers.class)
abstract class ContainersMixin {
    // Contents of a broken container (R7).
    @WrapOperation(
            method = "dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/item/ItemEntity;setDeltaMovement(DDD)V"))
    private static void spacemod$releaseSlowly(ItemEntity item, double x, double y, double z,
            Operation<Void> original) {
        if (Weightlessness.applies(item)) {
            Weightlessness.release(item);
        } else {
            original.call(item, x, y, z);
        }
    }
}
