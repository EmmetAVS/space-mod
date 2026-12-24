package spacemod.clock;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import spacemod.SpaceMod;
import spacemod.region.RegionManager;
import spacemod.universe.Universe;

/** The only place the world clock advances. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class ClockTicks {
    // Post, because runsNormally() is refreshed by tickRateManager.tick(), which runs after Pre
    // and then holds for the rest of the tick. Levels and entities have ticked by now, so they
    // all saw one value; LOWEST keeps that true for other Post listeners of default priority.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Universe universe = Universe.of(server);
        // Before advancing: an anchor must stay at or before the start of the next tick's burn,
        // which is the value the entities have just seen.
        universe.advanceAnchors();
        if (server.tickRateManager().runsNormally()) {
            universe.advanceClock();
        }
        RegionManager regions = RegionManager.of(server);
        if (regions != null) {
            regions.tick();
        }
        ClockSync.send(server);
    }

    private ClockTicks() {}
}
