package assy01;

import assy01.mixin.ChunkMapInvoker;
import assy01.mixin.ServerLevelAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;

/**
 * Silent changes to the world: blocks are taken out as a chunk unloads them and put back as a chunk
 * loads them, so that neither they nor their neighbours react. Server thread only.
 */
public final class Mover {
    private static final int REMOVE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_MOVE_BY_PISTON;
    private static final int PLACE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON;

    /**
     * What is at these positions, relative to {@code origin}; air is skipped. Changes nothing.
     *
     * @throws RuntimeException if a block entity cannot be saved
     */
    public static Contents capture(ServerLevel level, BlockPos origin, Collection<BlockPos> positions) {
        List<BlockPos> ordered = positions.stream().map(BlockPos::immutable)
                .sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ)
                        .thenComparingInt(BlockPos::getX))
                .toList();
        List<Contents.Cell> cells = new ArrayList<>(ordered.size());
        Set<BlockPos> taken = new HashSet<>();
        for (BlockPos pos : ordered) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            CompoundTag data = null;
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity != null) {
                try {
                    // A copy: some block entities hand out their own arrays, a campfire its timers, so
                    // that what was "captured" would go on changing with them.
                    data = entity.saveWithId(level.registryAccess()).copy();
                } catch (RuntimeException e) {
                    throw new IllegalStateException("cannot save the block entity of " + state + " at "
                            + pos.toShortString() + ": " + e, e);
                }
            }
            cells.add(new Contents.Cell(pos.subtract(origin), state, data));
            taken.add(pos);
        }
        record Ordered(Contents.Tick tick, long order) {}
        List<Ordered> ticks = new ArrayList<>();
        for (ChunkPos c : chunks(taken)) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            for (Object container : List.of(chunk.getBlockTicks(), chunk.getFluidTicks())) {
                ((LevelChunkTicks<?>) container).getAll().filter(t -> taken.contains(t.pos())).forEach(t -> ticks.add(
                        new Ordered(new Contents.Tick(t.pos().subtract(origin), t.type(),
                                (int) (t.triggerTick() - level.getGameTime()), t.priority().getValue()), t.subTickOrder())));
            }
        }
        ticks.sort(Comparator.comparingLong(Ordered::order));
        List<Contents.Event> events = new ArrayList<>();
        for (BlockEventData event : ((ServerLevelAccessor) level).assy01$blockEvents()) {
            if (taken.contains(event.pos())) {
                events.add(new Contents.Event(event.pos().subtract(origin), event.block(), event.paramA(), event.paramB()));
            }
        }
        return new Contents(level.dimension(), origin.immutable(), cells, ticks.stream().map(Ordered::tick).toList(),
                events, assy01.mods.Modded.capture(level, origin, taken));
    }

    /** Takes the blocks out, in the chunks {@code in} accepts. Only call where the world still holds them. */
    public static void remove(ServerLevel level, Contents contents, Predicate<ChunkPos> in) {
        assy01.mods.Modded.remove(level, contents);
        Map<BlockPos, Contents.Cell> cells = new LinkedHashMap<>();
        for (Contents.Cell cell : contents.cells()) {
            BlockPos pos = contents.origin().offset(cell.local());
            if (in.test(new ChunkPos(pos))) {
                cells.put(pos, cell);
            }
        }
        // All block entities first: none of them may see a neighbour of the structure disappear.
        cells.forEach((pos, cell) -> unload(level, pos));
        for (ChunkPos c : chunks(cells.keySet())) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            // A chunk that has not ticked since it loaded still keeps its ticks apart.
            chunk.unpackTicks(level.getGameTime());
            for (Object container : List.of(chunk.getBlockTicks(), chunk.getFluidTicks())) {
                removeTicks((LevelChunkTicks<?>) container, cells.keySet());
            }
        }
        ((ServerLevelAccessor) level).assy01$blockEvents().removeIf(event -> cells.containsKey(event.pos()));
        boolean was = Silent.on;
        Silent.on = true;
        try {
            for (BlockPos pos : cells.keySet()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), REMOVE);
                level.invalidateCapabilities(pos);
                level.getChunkAt(pos).setUnsaved(true);
            }
        } finally {
            Silent.on = was;
        }
        // A block that was told of its unloading may have looked a neighbour up after that one's block entity
        // had gone, which makes a new one; with onRemove skipped it would stay, in the air, and be saved with
        // whatever comes there next. Now that all are air, nothing can make another.
        cells.keySet().forEach(pos -> unload(level, pos));
    }

    /** Takes the plants out that give way to a craft; nothing drops and nothing around them reacts yet. */
    public static void clear(ServerLevel level, Collection<BlockPos> plants) {
        boolean was = Silent.on;
        Silent.on = true;
        try {
            for (BlockPos pos : plants) {
                unload(level, pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), REMOVE);
                level.getChunkAt(pos).setUnsaved(true);
            }
        } finally {
            Silent.on = was;
        }
    }

    private static <T> void removeTicks(LevelChunkTicks<T> ticks, Set<BlockPos> positions) {
        ticks.removeIf(tick -> positions.contains(tick.pos()));
    }

    /**
     * Puts the blocks back where the contents say, in the chunks {@code in} accepts. Only call where
     * the world holds air or a plant that is to go.
     */
    public static void place(ServerLevel level, Contents contents, Predicate<ChunkPos> in) {
        List<Contents.Cell> cells = contents.cells().stream()
                .filter(cell -> in.test(new ChunkPos(contents.origin().offset(cell.local())))).toList();
        boolean was = Silent.on;
        Silent.on = true;
        try {
            for (Contents.Cell cell : cells) {
                Silent.noDefaultEntity = cell.data() != null;
                BlockPos pos = contents.origin().offset(cell.local());
                level.setBlock(pos, cell.state(), PLACE);
                level.getChunkAt(pos).setUnsaved(true);
            }
        } finally {
            Silent.on = was;
            Silent.noDefaultEntity = false;
        }
        // All blocks are there before the first block entity, as when a chunk loads.
        for (Contents.Cell cell : cells) {
            if (cell.data() == null) {
                continue;
            }
            BlockPos pos = contents.origin().offset(cell.local());
            CompoundTag data = cell.data().copy();
            data.putInt("x", pos.getX());
            data.putInt("y", pos.getY());
            data.putInt("z", pos.getZ());
            BlockEntity entity = BlockEntity.loadStatic(pos, cell.state(), data, level.registryAccess());
            if (entity == null) {
                throw new IllegalStateException("cannot load the block entity of " + cell.state() + " at "
                        + pos.toShortString());
            }
            unload(level, pos); // Whatever a block of another mod made for itself.
            level.getChunkAt(pos).addAndRegisterBlockEntity(entity);
            level.invalidateCapabilities(pos);
        }
        for (Contents.Tick tick : contents.ticks()) {
            BlockPos pos = contents.origin().offset(tick.local());
            if (!in.test(new ChunkPos(pos))) {
                continue;
            }
            if (tick.type() instanceof Block block) {
                schedule(level.getBlockTicks(), level, pos, block, tick);
            } else {
                schedule(level.getFluidTicks(), level, pos, (Fluid) tick.type(), tick);
            }
        }
        for (Contents.Event event : contents.events()) {
            BlockPos pos = contents.origin().offset(event.local());
            if (in.test(new ChunkPos(pos))) {
                level.blockEvent(pos, event.block(), event.id(), event.parameter());
            }
        }
        assy01.mods.Modded.restore(level, contents);
    }

    private static <T> void schedule(LevelTicks<T> to, ServerLevel level, BlockPos pos, T type, Contents.Tick tick) {
        to.schedule(new ScheduledTick<>(type, pos, level.getGameTime() + tick.delay(),
                TickPriority.byValue(tick.priority()), level.nextSubTickCount()));
    }

    /** As when a chunk unloads: many mods undo their connections, with updates, only when a block is really removed. */
    private static void unload(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        BlockEntity entity = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        if (entity != null) {
            entity.onChunkUnloaded();
        }
        // Not the level's method, which also tells neighbouring comparators.
        chunk.removeBlockEntity(pos);
    }

    public static Set<ChunkPos> chunks(Collection<BlockPos> positions) {
        Set<ChunkPos> chunks = new java.util.LinkedHashSet<>();
        positions.forEach(pos -> chunks.add(new ChunkPos(pos)));
        return chunks;
    }

    public static Set<ChunkPos> chunks(Contents contents) {
        return chunks(contents.cells().stream().map(cell -> contents.origin().offset(cell.local())).toList());
    }

    /**
     * Writes these chunks, and waits until the files hold them.
     *
     * @return false if any could not be written
     */
    public static boolean store(ServerLevel level, Collection<ChunkPos> chunks) {
        int failures = Silent.writeFailures;
        boolean all = true;
        for (ChunkPos c : chunks) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            chunk.setUnsaved(true);
            // The light engine works in its own time. Should the process end before it has finished,
            // the chunk must say that its light still has to be worked out.
            boolean light = chunk.isLightCorrect();
            chunk.setLightCorrect(false);
            all &= ((ChunkMapInvoker) level.getChunkSource().chunkMap).assy01$save(chunk);
            chunk.setLightCorrect(light);
            chunk.setUnsaved(true); // Written again by the game, with its light.
        }
        level.getChunkSource().chunkMap.flushWorker();
        assy01.mods.Modded.flush(level, chunks);
        return all && Silent.writeFailures == failures;
    }

    private Mover() {}
}
