package world01.server;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import spacemod.craft.CraftEntity;

/** Every time the server stood still until a chunk was there, and who asked for it. */
public final class Waits {
    /** Off to measure Minecraft as it is, which waits for the terrain under everything that moves. */
    private static final boolean NONE = Boolean.parseBoolean(System.getProperty("world01.noWaiting", "true"));
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<String, Integer> WHO = new HashMap<>();
    private static boolean riderTicking;
    private static final List<String> recent = new ArrayList<>();
    private static int count;
    private static long nanos;

    /** Whether {@code entity} may be where there is no chunk yet: a craft that is flown, and who rides it. */
    public static boolean needNotWait(Entity entity) {
        return riderTicking || NONE && (entity instanceof CraftEntity c ? c.flown()
                : entity.getVehicle() instanceof CraftEntity ridden && ridden.flown());
    }

    public static void ticking(ServerPlayer player, Runnable tick) {
        boolean before = riderTicking;
        riderTicking = needNotWait(player);
        try {
            tick.run();
        } finally {
            riderTicking = before;
        }
    }

    /** Whether a rider is ticking who must not wait for this chunk, which is not there. */
    public static boolean spared(ServerLevel level, int x, int z) {
        return riderTicking && level.getChunkSource().getChunkNow(x, z) == null;
    }

    public static LevelChunk air(ServerLevel level, int x, int z) {
        return new EmptyLevelChunk(level, new ChunkPos(x, z), level.registryAccess()
                .registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.THE_VOID));
    }

    public static void waited(int x, int z, long time) {
        count++;
        nanos += time;
        StringBuilder who = new StringBuilder();
        StackWalker.getInstance().walk(frames -> {
            frames.skip(4).filter(f -> !f.getMethodName().contains("$")).limit(9).forEach(f -> who.append(' ').append(
                    f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1)).append('.')
                    .append(f.getMethodName()));
            return null;
        });
        if (recent.size() < 100) {
            recent.add(time / 1_000_000 + " ms:" + who);
        }
        if (WHO.merge(who.toString(), 1, Integer::sum) == 1) {
            LOG.warn("WORLD-01 the server waited {} ms for chunk {} {}:{}", time / 1_000_000, x, z, who);
        }
    }

    /** What was waited for since this was last asked. */
    public static List<String> takeRecent() {
        List<String> out = List.copyOf(recent);
        recent.clear();
        return out;
    }

    /** Trial spawners and vaults beside a chunk that is not there wait for it, with or without a craft. */
    public static boolean ofABlock(String wait) {
        return wait.contains("BlockEntity.setChanged");
    }

    /** How often since the server started. */
    public static int count() {
        return count;
    }

    public static double millis() {
        return nanos / 1e6;
    }

    private Waits() {}
}
