package spacemod.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import spacemod.space.Weightlessness;

@Mixin(Player.class)
abstract class PlayerMixin {
    // The scattering drop used on death (R7). A thrown item is handled by ThrownItems.
    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN"))
    private void spacemod$releaseSlowly(ItemStack stack, boolean dropAround, boolean includeName,
            CallbackInfoReturnable<ItemEntity> result) {
        ItemEntity item = result.getReturnValue();
        if (dropAround && item != null && Weightlessness.applies(item)) {
            Weightlessness.release(item);
        }
    }
}
