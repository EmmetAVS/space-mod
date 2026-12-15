package spacemod.craft;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import spacemod.SpaceMod;

/** Frees a player's seat when something happens to the player, and keeps other ways in shut. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class CraftEvents {
    // Before the player's data is saved, so that they are saved where they got up.
    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        unseat(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        unseat(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTravel(EntityTravelToDimensionEvent event) {
        unseat(event.getEntity());
    }

    // Teleport commands, ender pearls and chorus fruit. Some of them would otherwise move a rider
    // only for the craft to put them back in the seat.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTeleport(EntityTeleportEvent event) {
        unseat(event.getEntity());
    }

    // Only players sit in craft, and only in a seat the craft assigned: this refuses /ride and the like.
    @SubscribeEvent
    static void onMount(EntityMountEvent event) {
        if (event.isMounting() && !event.getLevel().isClientSide()
                && event.getEntityBeingMounted() instanceof CraftEntity craft
                && !(event.getEntityMounting() instanceof ServerPlayer && craft.isBoarding())) {
            event.setCanceled(true);
        }
    }

    static boolean unseat(Entity entity) {
        if (entity instanceof ServerPlayer player && player.getVehicle() instanceof CraftEntity) {
            player.stopRiding();
            return true;
        }
        return false;
    }

    private CraftEvents() {}
}
