package assy01.client;

import assy01.Assy01;
import assy01.Carry;
import assy01.CraftEntity;
import assy01.Rider;
import assy01.Walls;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** The game's hooks for {@link Rider}, and the client's time for a craft's collision (R8). */
@EventBusSubscriber(modid = Assy01.MOD_ID, value = Dist.CLIENT)
public final class Riding {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Rider RIDER = new Rider();
    private static final int REPORTED = 200;
    private static int ticks;
    private static long worst;

    static {
        Carry.onClient = message -> {
            LocalPlayer player = Minecraft.getInstance().player;
            switch (message) {
                case Carry.Pose pose -> RIDER.pose(pose);
                case Carry.Dropped dropped -> RIDER.dropped(Riding::craft);
                case Carry.Hold hold -> {
                    if (player != null) {
                        RIDER.hold(player, hold, Riding::craft, PacketDistributor::sendToServer);
                    }
                }
                default -> { }
            }
        };
    }

    private static CraftEntity craft(int id) {
        return CraftEntity.onClient().stream()
                .filter(c -> c.craft() == id && c.level() == Minecraft.getInstance().level && !c.isRemoved())
                .findFirst().orElse(null);
    }

    @SubscribeEvent
    static void before(EntityTickEvent.Pre event) {
        if (event.getEntity() == Minecraft.getInstance().player && RIDER.held(id -> craft(id) != null)) {
            event.setCanceled(true);
        }
    }

    private static long before;

    @SubscribeEvent
    static void after(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        RIDER.apply(player, Riding::craft, PacketDistributor::sendToServer);
        long spent = Walls.clientNanos - before;
        before = Walls.clientNanos;
        worst = Math.max(worst, spent);
        if (++ticks >= REPORTED) {
            // Only while there was something to collide with.
            if (!CraftEntity.onClient().isEmpty()) {
                LOG.info("ASSY01_METRIC client_collision_ms_per_tick mean={} max={} blocks={}",
                        Walls.clientNanos / 1e6 / ticks, worst / 1e6,
                        CraftEntity.onClient().stream().mapToInt(c -> c.look().cells().size()).sum());
            }
            ticks = 0;
            worst = 0;
            Walls.clientNanos = 0;
            before = 0;
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RIDER.reset();
    }
}
