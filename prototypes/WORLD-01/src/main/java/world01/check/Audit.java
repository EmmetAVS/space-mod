package world01.check;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import org.spongepowered.asm.mixin.MixinEnvironment;
import spacemod.SpaceMod;

/**
 * Applies every mixin of the client without a window, in the only run that has the client's classes and needs none
 * (data generation; {@code runAudit}). One that does not fit would otherwise show when the session starts.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class Audit {
    @SubscribeEvent
    static void audit(GatherDataEvent event) {
        MixinEnvironment.getCurrentEnvironment().audit();
        LogUtils.getLogger().info("WORLD-01 every mixin has been applied");
    }

    private Audit() {}
}
