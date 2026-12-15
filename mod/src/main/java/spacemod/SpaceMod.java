package spacemod;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import spacemod.craft.CraftEntities;

@Mod(SpaceMod.MOD_ID)
public final class SpaceMod {
    /** Temporary ID; also in gradle.properties and the data/ folder name. */
    public static final String MOD_ID = "spacemod";
    private static final Logger LOG = LogUtils.getLogger();

    public SpaceMod(IEventBus modBus) {
        CraftEntities.register(modBus);
        LOG.info("Space Mod loaded");
        if (Boolean.getBoolean("spacemod.smoke.autostop")) {
            NeoForge.EVENT_BUS.addListener(
                    (ServerStartedEvent event) -> event.getServer().halt(false));
        }
    }
}
