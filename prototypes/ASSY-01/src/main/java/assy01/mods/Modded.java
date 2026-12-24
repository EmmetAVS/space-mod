package assy01.mods;

import net.minecraft.world.level.ChunkPos;
import java.util.Collection;
import net.neoforged.neoforge.common.IOUtilities;
import assy01.Contents;
import assy01.Fit;
import assy01.Turn;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * What a tested mod keeps outside its blocks, moved through the mod's own public methods, called without
 * a compile-time dependency. Each mod's part does nothing when the mod is absent.
 */
public final class Modded {
    /** Reasons to refuse that only a mod knows of: a part of its multi-block without the rest. */
    public static void refusals(ServerLevel level, Set<BlockPos> chosen, Set<String> into) {
        Multiblocks.refusals(level, chosen, into);
    }

    /** Before the record is written: may refuse by throwing. */
    public static void check(ServerLevel level, Contents contents) {}

    /** What a mod keeps outside the blocks at these positions, to be saved with them. Changes nothing. */
    public static CompoundTag capture(ServerLevel level, BlockPos origin, Set<BlockPos> positions) {
        CompoundTag extras = new CompoundTag();
        Wires.capture(level, origin, positions, extras);
        return extras;
    }

    /** Before the blocks are taken out. Repeating it changes nothing more. */
    public static void remove(ServerLevel level, Contents contents) {
        Wires.remove(level, contents.origin(), contents.cells().stream()
                .map(cell -> contents.origin().offset(cell.local())).toList(), contents.extras());
    }

    /** After the blocks are placed. Repeating it changes nothing more. */
    public static void restore(ServerLevel level, Contents contents) {
        Wires.restore(level, contents.origin(), contents.extras());
    }

    /** What falls off the structure as it is taken: for each, where to drop it. */
    public static List<Fit.Drop> cut(ServerLevel level, Contents contents) {
        return Wires.cut(level, contents.origin(), contents.cells().stream()
                .map(cell -> contents.origin().offset(cell.local())).collect(Collectors.toSet()), contents.extras());
    }

    public static List<Contents.Cell> turned(List<Contents.Cell> cells, BlockPos origin, Turn turn) {
        return Vessels.turned(cells, origin, turn);
    }

    public static CompoundTag turned(CompoundTag extras, Turn turn) {
        return extras.isEmpty() ? new CompoundTag() : Wires.turned(extras, turn);
    }

    /** Takes out of {@code extras} what lost its block in being turned, and gives what to drop for it. */
    public static List<Fit.Drop> loose(BlockPos origin, Set<BlockPos> local, CompoundTag extras) {
        return Wires.loose(origin, local, extras);
    }

    /**
     * Written with the chunks. What a mod keeps beside its blocks is in saved data, a file of its own:
     * Immersive Engineering's wires, the content of a Mekanism multi-block. Some keep it for every
     * dimension in the overworld's.
     */
    public static void flush(ServerLevel level, Collection<ChunkPos> chunks) {
        Caches.sync(level, chunks);
        level.getDataStorage().save();
        if (level != level.getServer().overworld()) {
            level.getServer().overworld().getDataStorage().save();
        }
        IOUtilities.waitUntilIOWorkerComplete();
    }

    /** The connections a mod keeps for blocks in this box, relative to {@code origin}; for tests. */
    public static String describe(ServerLevel level, BoundingBox box, BlockPos origin) {
        return Wires.describe(level, box::isInside, BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ()), origin);
    }

    private Modded() {}
}
