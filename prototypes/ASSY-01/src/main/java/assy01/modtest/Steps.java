package assy01.modtest;

import assy01.Chunks;
import assy01.test.Check;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** A test as a list of steps, each run once its wait is over and its condition holds; one a tick at most. */
final class Steps {
    private record Step(int ticks, BooleanSupplier ready, Runnable work) {}

    private final List<Step> steps = new ArrayList<>();
    private int next;
    java.util.function.Supplier<String> debug = () -> "";
    private int waited;

    private String waiting() {
        return "";
    }

    Steps after(int ticks, Runnable work) {
        steps.add(new Step(ticks, () -> true, work));
        return this;
    }

    Steps when(BooleanSupplier ready, Runnable work) {
        steps.add(new Step(0, ready, work));
        return this;
    }

    void run(GameTestHelper helper) {
        helper.onEachTick(() -> {
            if (next >= steps.size()) {
                return;
            }
            Step step = steps.get(next);
            if (helper.getTick() % 1000 == 999) {
                Check.LOG.info("ASSY01 still waiting for step {}: {} {}", next + 1, waiting(), debug.get());
            }
            if (waited++ < step.ticks || !step.ready.getAsBoolean()) {
                return;
            }
            waited = 0;
            next++;
            Check.LOG.info("ASSY01 step {} of {} at tick {}", next, steps.size(), helper.getTick());
            try {
                step.work.run();
            } catch (RuntimeException e) {
                Check.LOG.error("ASSY01 FAILED with an exception", e);
                next = steps.size();
                helper.fail("exception: " + e);
                return;
            }
            if (next == steps.size()) {
                helper.succeed();
            }
        });
    }

    /** Chunks the game has unloaded, by its own event: one that is only released may still be revived. */
    private static final java.util.Set<String> UNLOADED = new java.util.HashSet<>();

    static {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.level.ChunkEvent.Unload event) -> {
                    if (event.getLevel() instanceof ServerLevel level) {
                        UNLOADED.add(key(level, event.getChunk().getPos()));
                    }
                });
    }

    private static String key(ServerLevel level, ChunkPos chunk) {
        return level.dimension().location() + " " + chunk;
    }

    /** Lets these chunks go, as when nobody is near. */
    static void release(ServerLevel level, List<ChunkPos> chunks) {
        chunks.forEach(c -> {
            UNLOADED.remove(key(level, c));
            level.setChunkForced(c.x, c.z, false);
        });
    }

    static boolean gone(ServerLevel level, List<ChunkPos> chunks) {
        return chunks.stream().allMatch(c -> UNLOADED.contains(key(level, c)));
    }

    static void restore(ServerLevel level, List<ChunkPos> chunks) {
        chunks.forEach(c -> level.setChunkForced(c.x, c.z, true));
        Chunks.ready(level, chunks);
    }
}
