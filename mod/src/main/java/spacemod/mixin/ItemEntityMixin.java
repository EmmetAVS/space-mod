package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.Weightlessness;

@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;", ordinal = 0))
    private Vec3 spacemod$noDrag(Vec3 velocity, double x, double y, double z,
            Operation<Vec3> original) {
        return Weightlessness.coasts((ItemEntity) (Object) this)
                ? velocity
                : original.call(velocity, x, y, z);
    }

    // The constructor used for block drops and mob loot, which gives a 0.2 upward pop (R7).
    // Code that sets a velocity afterwards, such as a dispenser, keeps its own.
    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            at = @At("RETURN"))
    private void spacemod$releaseSlowly(Level level, double x, double y, double z,
            ItemStack stack, CallbackInfo info) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (Weightlessness.applies(self)) {
            Weightlessness.release(self);
        }
    }
}
