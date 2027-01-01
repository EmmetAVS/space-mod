package spacemod;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import spacemod.craft.CraftEntities;
import spacemod.space.SpaceConfig;

@Mod(SpaceMod.MOD_ID)
public final class SpaceMod {
    /** Temporary ID; also in gradle.properties and the data/ folder name. */
    public static final String MOD_ID = "spacemod";
    private static final Logger LOG = LogUtils.getLogger();

    public SpaceMod(IEventBus modBus, ModContainer container) {
        CraftEntities.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, SpaceConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, InstrumentConfig.SPEC);
        LOG.info("Space Mod loaded");
        if (Boolean.getBoolean("spacemod.smoke.autostop")) {
            NeoForge.EVENT_BUS.addListener(
                    (ServerStartedEvent event) -> event.getServer().halt(false));
        }
    }
}
