package assy01.spike;

import assy01.Assy01;
import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Whether the stamp a chunk carries always agrees with its blocks after the process is ended abruptly.
 * {@code assy01.spike=stored|unstored|straddle}: which of the two chunks were written after the
 * removal; {@code verify} reads what the next start finds.
 */
public final class RestartSpike {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MODE = System.getProperty("assy01.spike");
    private static final BlockPos ORIGIN = new BlockPos(8, 100, 0);
    private static int ticks;

    public static void register(IEventBus bus) {
        if (MODE != null) {
            bus.addListener(RestartSpike::tick);
        }
    }

    private static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        BoundingBox box = BoundingBox.fromCorners(ORIGIN, ORIGIN.offset(Fixture.SIZE - 1, 3, Fixture.SIZE - 1));
        if (++ticks != 20) {
            return;
        }
        if (MODE.equals("verify")) {
            for (int x = 0; x <= 1; x++) {
                int chunk = x;
                long blocks = Moves.capture(level, box).cells().stream()
                        .filter(c -> ORIGIN.getX() + c.local().getX() >> 4 == chunk).count();
                LOG.info("ASSY01 restart chunk {} blocks {} stamps {}", x, blocks, level.getChunk(x, 0).getData(Assy01.STAMPS));
            }
            server.halt(false);
            return;
        }
        Fixture.build(level, ORIGIN);
        server.saveEverything(true, true, true);
        Moves.Captured captured = Moves.capture(level, box);
        Moves.remove(level, ORIGIN, captured, Moves.Removal.SILENT);
        var chunks = Moves.chunks(level, ORIGIN, captured);
        chunks.forEach(chunk -> chunk.setData(Assy01.STAMPS, List.of("op1")));
        switch (MODE) {
            case "stored" -> Moves.store(level, chunks);
            case "straddle" -> Moves.store(level, List.of(level.getChunk(0, 0)));
            default -> { }
        }
        Runtime.getRuntime().halt(17);
    }

    private RestartSpike() {}
}
