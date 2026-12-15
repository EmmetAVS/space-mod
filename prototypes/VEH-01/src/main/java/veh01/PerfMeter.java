package veh01;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.server.MinecraftServer;

/** Mean server tick time over 30 seconds, started by {@code /veh01 perf <label>}. */
public final class PerfMeter {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int TICKS = 600;

    private static String label;
    private static long started;
    private static long total;
    private static long worst;
    private static int ticks;

    private PerfMeter() {}

    static void measure(String newLabel) {
        label = newLabel;
        total = 0;
        worst = 0;
        ticks = 0;
        started = 0;
        // Marks the window, so that the analysis can line proxy traffic up with it.
        LOG.info("VEH01_DEMO craft=0 phase=perf_{} time_ms={}", newLabel, System.currentTimeMillis());
    }

    static void start() {
        if (label != null) {
            started = System.nanoTime();
        }
    }

    static void end(MinecraftServer server) {
        if (label == null || started == 0) {
            return;
        }
        long took = System.nanoTime() - started;
        total += took;
        worst = Math.max(worst, took);
        if (++ticks == TICKS) {
            LOG.info("VEH01_METRIC perf label={} mean_tick_ms={} worst_tick_ms={} ticks={}",
                    label, total / 1e6 / ticks, worst / 1e6, ticks);
            server.getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                    "perf " + label + " done: mean tick " + String.format("%.3f", total / 1e6 / ticks) + " ms"), false);
            LOG.info("VEH01_DEMO craft=0 phase=end time_ms={}", System.currentTimeMillis());
            label = null;
        }
    }
}
