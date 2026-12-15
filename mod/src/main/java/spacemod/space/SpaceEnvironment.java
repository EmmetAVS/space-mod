package spacemod.space;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;

/** The rules of the space dimension that its data files cannot express. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SpaceEnvironment {
    public static final ResourceLocation WEIGHTLESS =
            ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "weightless");
    private static final Logger LOG = LogUtils.getLogger();

    // Every way a player gets into a level (login, teleport, portal, respawn) joins it.
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        if (event.getLevel().dimension() == SpaceDimension.KEY) {
            // Transient: never written to player data, so it cannot outlive the visit.
            gravity.addOrUpdateTransientModifier(new AttributeModifier(
                    WEIGHTLESS, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            gravity.removeModifier(WEIGHTLESS);
        }
    }

    // Not LevelEvent.Load: NeoForge 21.1.268 posts it with a null level for datapack dimensions.
    @SubscribeEvent
    static void onServerStarting(ServerStartingEvent event) {
        ServerLevel space = event.getServer().getLevel(SpaceDimension.KEY);
        if (space == null) {
            LOG.error("Space dimension {} is missing", SpaceDimension.KEY.location());
            return;
        }
        clearWeather(space);
        LOG.info("Space dimension {} loaded", SpaceDimension.KEY.location());
    }

    /**
     * A level starts with the overworld's saved rain and thunder, and without skylight it never
     * updates them again.
     */
    public static void clearWeather(ServerLevel level) {
        level.setRainLevel(0.0F);
        level.setThunderLevel(0.0F);
    }

    private SpaceEnvironment() {}
}
