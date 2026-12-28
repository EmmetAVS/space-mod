package spacemod.region;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import spacemod.region.Cells.Cell;
import spacemod.region.Halt.Kind;
import spacemod.region.Halt.Step;
import spacemod.space.SpaceDimension;
import spacemod.universe.StructureRecord;
import spacemod.universe.StructureRecord.Box;
import spacemod.universe.Universe;

/**
 * Keeps the records of structures true to the blocks of the space dimension (REGION-04 R7). The
 * blocks are in Minecraft's chunk files, which it writes long before the universe file; so the
 * universe file is written when a structure begins and no chunk before that is done, and a structure
 * that has ended is forgotten only when no chunk file holds a block of it any more.
 */
public final class Structures {
    private final RegionManager manager;
    private final ServerLevel space;
    private final Universe universe;
    /** Chunks whose box may have become smaller. */
    private final Set<Long> toMeasure = new LinkedHashSet<>();
    private CompletableFuture<?> writing = CompletableFuture.completedFuture(null);

    Structures(RegionManager manager, ServerLevel space, Universe universe) {
        this.manager = manager;
        this.space = space;
        this.universe = universe;
    }

    void add(StructureRecord structure) {
        // One that has ended here, but is still in chunk files, gives them to its successor.
        Cell cell = Cells.of(structure.anchor());
        for (StructureRecord old : List.copyOf(universe.structures().values())) {
            if (Cells.of(old.anchor()).equals(cell)) {
                old.stale().forEach(structure::addStale);
                universe.structures().remove(old.id());
            }
        }
        universe.structures().put(structure.id(), structure);
        writing = universe.write(space.getServer());
    }

    /** After a block of a loaded chunk may have changed. Server thread. */
    public static void changed(LevelChunk chunk, BlockPos pos) {
        if (!(chunk.getLevel() instanceof ServerLevel level) || level.dimension() != SpaceDimension.KEY
                || !level.getServer().isSameThread()) {
            return;
        }
        RegionManager manager = RegionManager.of(level.getServer());
        if (manager != null) {
            manager.structures().changed(chunk, pos.getX(), pos.getY(), pos.getZ());
        }
    }

    private void changed(LevelChunk chunk, int x, int y, int z) {
        Region region = manager.at(Cells.of(x + 0.5, z + 0.5));
        if (region == null) {
            return; // Plain Minecraft.
        }
        long key = chunk.getPos().toLong();
        StructureRecord structure = region.structure();
        boolean air = chunk.getBlockState(new BlockPos(x, y, z)).isAir();
        if (structure == null) {
            if (!air) {
                manager.begin(region, Box.of(x, y, z), key);
            }
            return;
        }
        Box box = structure.blocks().get(key);
        if (!air) {
            structure.setBlocks(key, box == null ? Box.of(x, y, z) : box.and(Box.of(x, y, z)));
        } else if (box != null && box.onFace(x, y, z)) {
            toMeasure.add(key);
        }
    }

    /** A chunk of the space dimension has been loaded: its blocks may be newer than the record. */
    void loaded(LevelChunk chunk) {
        measureAgain(chunk);
    }

    void tick() {
        for (long key : List.copyOf(toMeasure)) {
            toMeasure.remove(key);
            ChunkPos pos = new ChunkPos(key);
            LevelChunk chunk = space.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null) {
                measureAgain(chunk);
            }
        }
        universe.structures().values().removeIf(structure -> structure.ended() && structure.stale().isEmpty());
    }

    private void measureAgain(LevelChunk chunk) {
        long key = chunk.getPos().toLong();
        StructureRecord structure = in(Cells.of(chunk.getPos().getMiddleBlockX(), chunk.getPos().getMiddleBlockZ()));
        if (structure == null) {
            return;
        }
        Box box = measure(chunk);
        structure.setBlocks(key, box);
        if (box == null && !chunk.isUnsaved() && structure.stale().containsKey(key)) {
            structure.dropStale(key, structure.stale().get(key)); // Its file has none either.
        }
        if (structure.blocks().isEmpty()) {
            Halt.at(Kind.END, Step.MOVING);
            structure.end();
            manager.end(structure);
        }
    }

    private StructureRecord in(Cell cell) {
        for (StructureRecord structure : universe.structures().values()) {
            if (!structure.ended() && Cells.of(structure.anchor()).equals(cell)) {
                return structure;
            }
        }
        return null;
    }

    /** The box around the blocks of a chunk, or null if it has none. */
    private static Box measure(LevelChunk chunk) {
        Box box = null;
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            LevelChunkSection section = chunk.getSection(i);
            if (section.hasOnlyAir()) {
                continue;
            }
            int x0 = chunk.getPos().getMinBlockX();
            int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            int z0 = chunk.getPos().getMinBlockZ();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!state.isAir()) {
                            Box block = Box.of(x0 + x, y0 + y, z0 + z);
                            box = box == null ? block : box.and(block);
                        }
                    }
                }
            }
        }
        return box;
    }

    /** Before Minecraft writes a chunk's blocks. Waits, very rarely, for a structure's first write. */
    public static void saving(ServerLevel level) {
        RegionManager manager = level.dimension() == SpaceDimension.KEY
                ? RegionManager.of(level.getServer()) : null;
        if (manager != null) {
            manager.structures().writing.join();
        }
    }

    /** A chunk as it now is will be on disk once {@code written} is complete. */
    public static void saved(ServerLevel level, ChunkAccess chunk, CompletableFuture<?> written) {
        RegionManager manager = level.dimension() == SpaceDimension.KEY
                ? RegionManager.of(level.getServer()) : null;
        if (manager == null) {
            return;
        }
        long key = chunk.getPos().toLong();
        Map<StructureRecord, Box> gone = new HashMap<>();
        for (StructureRecord structure : manager.structures().universe.structures().values()) {
            Box stale = structure.stale().get(key);
            if (stale != null && !structure.blocks().containsKey(key)) {
                gone.put(structure, stale);
            }
        }
        if (!gone.isEmpty()) {
            written.thenRunAsync(() -> gone.forEach((structure, stale) -> structure.dropStale(key, stale)),
                    level.getServer());
        }
    }
}
