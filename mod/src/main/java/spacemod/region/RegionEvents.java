package spacemod.region;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/** What Minecraft tells the {@link RegionManager} between ticks. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
final class RegionEvents {
    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && RegionManager.of(player.server) != null) {
            RegionManager.of(player.server).loggedIn(player);
        }
    }

    // First, while the player still counts as there, and before their data is saved.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && RegionManager.of(player.server) != null) {
            RegionManager.of(player.server).loggedOut(player);
        }
    }

    // Last, so that nothing is noted of an entity that another listener refuses.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (isSpace(event.getLevel()) && !RegionManager.of(event.getLevel().getServer()).things()
                .joins(event.getEntity(), event.loadedFromDisk())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (isSpace(event.getLevel())) {
            RegionManager.of(event.getLevel().getServer()).things().leaves(event.getEntity());
        }
    }

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && isSpace(level)
                && event.getChunk() instanceof LevelChunk chunk && level.getServer().isSameThread()) {
            RegionManager.of(level.getServer()).structures().loaded(chunk);
        }
    }

    @SubscribeEvent
    static void onLevelTicked(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && isSpace(level)) {
            RegionManager.of(level.getServer()).spaceTicked();
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        RegionManager.forget();
    }

    private static boolean isSpace(Level level) {
        return level instanceof ServerLevel && level.dimension() == SpaceDimension.KEY;
    }

    private RegionEvents() {}
}
