package world01.client;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import world01.math.Far;

/**
 * Who sits in a craft is drawn whenever the craft is. Minecraft draws an entity only once the 16-block cube around it
 * has been built, and a new world begins without any, so riders were missing from craft just after a crossing; and
 * players only within some 80 blocks, however large the craft around them.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class Riders {
    private static final Set<UUID> DRAWN = new HashSet<>();

    public static boolean isOne(Entity entity) {
        return entity.getVehicle() instanceof CraftEntity;
    }

    public static boolean isNear(Entity entity, double x, double y, double z) {
        double reach = Far.reach(Minecraft.getInstance().options.getEffectiveRenderDistance());
        return entity.distanceToSqr(x, y, z) <= reach * reach;
    }

    @SubscribeEvent
    static void drawn(RenderPlayerEvent.Post event) {
        DRAWN.add(event.getEntity().getUUID());
    }

    /** For the recording: whether this frame drew them. */
    static boolean wasDrawn(Player player) {
        return DRAWN.contains(player.getUUID());
    }

    static void nextFrame() {
        DRAWN.clear();
    }

    private Riders() {}
}
