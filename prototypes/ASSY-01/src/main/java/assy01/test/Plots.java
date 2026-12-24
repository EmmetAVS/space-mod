package assy01.test;

import assy01.Contents;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Where tests work: each on ground of its own, far from the others, with its chunks forced to tick, since
 * blocks in a chunk that does not tick stand still and would look as if they differed. Work may start
 * after {@link #READY} ticks, when the chunks and their entities are there.
 */
public final class Plots {
    public static final int READY = 20;
    private static final int CHUNKS = 6;

    /** Plot {@code index} of its level, its corner at chunk boundaries. */
    public static BlockPos plot(ServerLevel level, int index) {
        BlockPos corner = new BlockPos(4096 + 512 * (index % 16), 80, 4096 + 512 * (index / 16));
        force(level, chunks(corner));
        return corner;
    }

    /** The chunks of a plot, one around it included. */
    public static List<ChunkPos> chunks(BlockPos corner) {
        ChunkPos at = new ChunkPos(corner);
        return ChunkPos.rangeClosed(new ChunkPos(at.x - 1, at.z - 1), new ChunkPos(at.x + CHUNKS - 1, at.z + CHUNKS - 1))
                .collect(Collectors.toList());
    }

    public static void force(ServerLevel level, List<ChunkPos> chunks) {
        chunks.forEach(c -> level.setChunkForced(c.x, c.z, true));
        // The framework runs ticks as fast as it can, and entities load in their own time.
        assy01.Chunks.ready(level, chunks);
    }

    public static List<BlockPos> positions(BoundingBox box) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos.betweenClosedStream(box).forEach(pos -> out.add(pos.immutable()));
        return out;
    }

    /**
     * Without what is not data. Create's animated values mark the next client update with {@code Force},
     * which saving writes once and clears ({@code LerpedFloat.writeNBT}): any save drops it, the game's too.
     */
    public static String comparable(String saved) {
        return saved.replace("{Force:1b,", "{").replace("Force:1b,Speed:", "Speed:");
    }

    /** One line per block, tick and event, ticks in their order. */
    public static List<String> describe(Contents contents) {
        List<String> out = new ArrayList<>();
        contents.cells().forEach(c -> out.add(comparable(c.local().toShortString() + " " + c.state() + " " + c.data())));
        for (int i = 0; i < contents.ticks().size(); i++) {
            Contents.Tick t = contents.ticks().get(i);
            out.add(t.local().toShortString() + " tick " + i + " " + t.type() + " " + t.delay() + " " + t.priority());
        }
        contents.events().forEach(e -> out.add(e.local().toShortString() + " event " + e.block() + " " + e.id() + " "
                + e.parameter()));
        return out;
    }

    public static List<String> differences(List<String> expected, List<String> found) {
        List<String> out = new ArrayList<>();
        java.util.Set<String> f = new java.util.HashSet<>(found);
        java.util.Set<String> e = new java.util.HashSet<>(expected);
        expected.stream().filter(line -> !f.contains(line)).forEach(line -> out.add("- " + line));
        found.stream().filter(line -> !e.contains(line)).forEach(line -> out.add("+ " + line));
        return out;
    }

    private Plots() {}
}
