package world01.check;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;

/**
 * Makes the terrain a session flies over and stops the server: {@code -Dworld01.generate=x0:x1:z0:z1,...}, in blocks.
 * Without it the session would test how fast terrain is made and not what a crossing looks like.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
final class Generate {
    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> MAKING =
            TicketType.create("world01_making", Comparator.comparingLong(ChunkPos::toLong));
    private static final int AT_ONCE = 600;
    private static Deque<ChunkPos> todo;
    private static final List<ChunkPos> doing = new ArrayList<>();
    private static int made;

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        String wanted = System.getProperty("world01.generate");
        if (wanted == null || !event.getServer().isRunning()) {
            return;
        }
        if (todo == null) {
            todo = new ArrayDeque<>();
            for (String area : wanted.split(",")) {
                int[] c = Arrays.stream(area.split(":")).mapToInt(s -> Integer.parseInt(s) >> 4).toArray();
                for (int x = c[0]; x <= c[1]; x++) {
                    for (int z = c[2]; z <= c[3]; z++) {
                        todo.add(new ChunkPos(x, z));
                    }
                }
            }
        }
        ServerChunkCache chunks = event.getServer().overworld().getChunkSource();
        doing.removeIf(at -> {
            boolean there = chunks.getChunkNow(at.x, at.z) != null;
            if (there) {
                chunks.removeRegionTicket(MAKING, at, 0, at);
                made++;
            }
            return there;
        });
        while (doing.size() < AT_ONCE && !todo.isEmpty()) {
            ChunkPos at = todo.poll();
            chunks.addRegionTicket(MAKING, at, 0, at);
            doing.add(at);
        }
        if (event.getServer().getTickCount() % 200 == 0) {
            LOG.info("WORLD-01 terrain: {} chunks made, {} to go", made, todo.size() + doing.size());
        }
        if (doing.isEmpty()) {
            LOG.info("WORLD-01 terrain: {} chunks made", made);
            event.getServer().halt(false);
        }
    }

    private Generate() {}
}
