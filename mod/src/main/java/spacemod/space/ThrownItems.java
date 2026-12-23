package spacemod.space;

import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import spacemod.SpaceMod;
import spacemod.mixin.ItemEntityAccessor;

/** Throwing an item to another player in space (R6). */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class ThrownItems {
    private static final double THROW_SPEED = 0.3;
    private static final int CATCH_DELAY = 10;
    private static final int NEVER_PICK_UP = 32767;

    // Fired for a thrown item before it enters the level: no lift and no spread.
    @SubscribeEvent
    static void onToss(ItemTossEvent event) {
        ItemEntity item = event.getEntity();
        if (Weightlessness.applies(item)) {
            item.setDeltaMovement(event.getPlayer().getLookAngle().scale(THROW_SPEED));
        }
    }

    // The thrower keeps vanilla's delay; anyone else may catch the item sooner.
    @SubscribeEvent
    static void onPickup(ItemEntityPickupEvent.Pre event) {
        ItemEntity item = event.getItemEntity();
        ItemEntityAccessor state = (ItemEntityAccessor) item;
        if (event.canPickup() == TriState.DEFAULT
                && Weightlessness.applies(item)
                && state.spacemod$getThrower() != null
                && !state.spacemod$getThrower().equals(event.getPlayer().getUUID())
                && (item.getTarget() == null
                        || item.getTarget().equals(event.getPlayer().getUUID()))
                && state.spacemod$getPickupDelay() != NEVER_PICK_UP
                && item.getAge() >= CATCH_DELAY) {
            event.setCanPickup(TriState.TRUE);
        }
    }

    private ThrownItems() {}
}
