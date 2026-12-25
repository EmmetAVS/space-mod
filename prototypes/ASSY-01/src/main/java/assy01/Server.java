package assy01;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** What the prototype does as the server runs. */
final class Server {
    static void register() {
        Commands.register();
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> Recovery.run(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            Crafts.forget();
            Aboard.forgetAll();
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            Crafts.of(event.getServer()).tick();
            Aboard.tick(event.getServer());
        });
        players();
        NeoForge.EVENT_BUS.addListener((LevelEvent.Save event) -> {
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                    && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
                Crafts.of(level.getServer()).savePoses();
            }
        });
    }

    /** Players on held crafts (R13). */
    private static void players() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Aboard.joined(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Aboard.forget(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof CraftEntity craft) {
                Aboard.sees(player, craft, true);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StopTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof CraftEntity craft) {
                Aboard.sees(player, craft, false);
            }
        });
    }

    private Server() {}
}
