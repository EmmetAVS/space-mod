package assy01;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** What the prototype does as the server runs. */
final class Server {
    static void register() {
        Commands.register();
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> Recovery.run(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Crafts.forget());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> Crafts.of(event.getServer()).tick());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Save event) -> {
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                    && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
                Crafts.of(level.getServer()).savePoses();
            }
        });
    }

    private Server() {}
}
