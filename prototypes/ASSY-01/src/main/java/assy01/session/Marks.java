package assy01.session;

import assy01.Assy01;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

/** Red dust around the blocks in the way, for a while. */
@EventBusSubscriber(modid = Assy01.MOD_ID)
public final class Marks {
    private static List<BlockPos> blocks = List.of();
    private static ServerLevel in;
    private static int left;

    public static void set(ServerLevel level, List<BlockPos> positions, int ticks) {
        in = level;
        blocks = List.copyOf(positions);
        left = ticks;
    }

    @SubscribeEvent
    static void show(ServerTickEvent.Post event) {
        if (left <= 0 || in.getServer() != event.getServer() || left-- % 10 != 0) {
            return;
        }
        DustParticleOptions red = new DustParticleOptions(new Vector3f(1, 0.1F, 0.1F), 1.5F);
        // A broken block needs no mark; of very many, the first few hundred show where to look.
        for (BlockPos pos : blocks.stream().filter(pos -> !in.getBlockState(pos).isAir()).limit(200).toList()) {
            for (ServerPlayer player : in.players()) {
                for (int corner = 0; corner < 8; corner++) {
                    in.sendParticles(player, red, true, pos.getX() + (corner & 1), pos.getY() + (corner >> 1 & 1),
                            pos.getZ() + (corner >> 2 & 1), 1, 0, 0, 0, 0);
                }
            }
        }
    }

    private Marks() {}
}
