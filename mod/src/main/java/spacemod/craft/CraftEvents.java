package spacemod.craft;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import spacemod.SpaceMod;
import spacemod.universe.Universe;

/**
 * What happens to the player that ends their being aboard, and what does not; and keeps other ways
 * into a seat shut.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class CraftEvents {
    /** Logged out players, who stay aboard when they leave their seat. */
    private static final Set<UUID> LEAVING = new HashSet<>();
    /** The player the mod itself is moving to their craft, if any. */
    private static Entity moving;

    /** Whether a player is logging out, though Minecraft may still list them. */
    public static boolean isLeaving(ServerPlayer player) {
        return player.hasDisconnected() || LEAVING.contains(player.getUUID());
    }

    static void moving(ServerPlayer player, Runnable move) {
        moving = player;
        try {
            move.run();
        } finally {
            moving = null;
        }
    }

    // Before the player's data is saved, so that they are saved where they got up.
    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LEAVING.add(event.getEntity().getUUID());
        unseat(event.getEntity());
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        LEAVING.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player
                && Universe.of(player.server).craftAboard(player.getUUID()).isPresent()) {
            player.setDeltaMovement(Vec3.ZERO);
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        LEAVING.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        release(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTravel(EntityTravelToDimensionEvent event) {
        release(event.getEntity());
    }

    // Teleport commands, ender pearls and chorus fruit. Some of them would otherwise move a rider
    // only for the craft to put them back in the seat.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTeleport(EntityTeleportEvent event) {
        release(event.getEntity());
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

    /** Gets the player up, and ends their being aboard. @return whether they were aboard */
    public static boolean release(Entity entity) {
        if (entity == moving || !(entity instanceof ServerPlayer player)) {
            return false;
        }
        boolean seated = unseat(player);
        Universe universe = Universe.of(player.server);
        boolean aboard = universe.release(player.getUUID());
        universe.players().remove(player.getUUID()); // Nor are they still to be brought anywhere.
        return seated || aboard;
    }

    private static boolean unseat(Entity entity) {
        if (entity instanceof ServerPlayer player && player.getVehicle() instanceof CraftEntity) {
            player.stopRiding();
            return true;
        }
        return false;
    }

    private CraftEvents() {}
}
