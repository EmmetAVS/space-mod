package assy01.spike;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

/** Taking blocks out of the world and putting them back, by the ways being compared. */
public final class Moves {
    public enum Removal { ORDINARY, ENTITY_FIRST, SILENT }

    public enum Placing { ORDINARY, KNOWN_SHAPE, SILENT }

    /** {@code data} is the block entity's, without its position; null without one. */
    public record Cell(BlockPos local, BlockState state, CompoundTag data) {}

    public record Tick(BlockPos local, Object type, int delay, net.minecraft.world.ticks.TickPriority priority, long order) {}

    public record Captured(List<Cell> cells, List<Tick> ticks) {
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            ListTag list = new ListTag();
            for (Cell cell : cells) {
                if (cell.data != null) {
                    CompoundTag one = cell.data.copy();
                    one.putLong("at", cell.local.asLong());
                    list.add(one);
                }
            }
            tag.put("entities", list);
            List<BlockState> palette = cells.stream().map(Cell::state).distinct().toList();
            ListTag states = new ListTag();
            palette.forEach(state -> states.add(NbtUtils.writeBlockState(state)));
            tag.put("palette", states);
            java.util.Map<BlockState, Integer> index = new java.util.HashMap<>();
            palette.forEach(state -> index.put(state, index.size()));
            tag.putIntArray("states", cells.stream().mapToInt(c -> index.get(c.state)).toArray());
            tag.putLongArray("places", cells.stream().mapToLong(c -> c.local.asLong()).toArray());
            return tag;
        }

        Set<String> describe() {
            Set<String> out = new TreeSet<>();
            cells.forEach(c -> out.add(c.local.toShortString() + " " + c.state + " " + c.data));
            ticks.forEach(t -> out.add(t.local.toShortString() + " tick " + t.type + " " + t.delay + " " + t.priority));
            return out;
        }
    }

    static Captured capture(ServerLevel level, BoundingBox box) {
        BlockPos origin = new BlockPos(box.minX(), box.minY(), box.minZ());
        List<Cell> cells = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin, new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            CompoundTag data = null;
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity != null) {
                data = entity.saveWithId(level.registryAccess());
            }
            cells.add(new Cell(pos.subtract(origin), state, data));
        }
        List<Tick> ticks = new ArrayList<>();
        ChunkPos.rangeClosed(new ChunkPos(origin), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).forEach(c -> {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            for (Object container : List.of(chunk.getBlockTicks(), chunk.getFluidTicks())) {
                ((LevelChunkTicks<?>) container).getAll().filter(t -> box.isInside(t.pos())).forEach(t -> ticks.add(new Tick(
                        t.pos().subtract(origin), t.type(), (int) (t.triggerTick() - level.getGameTime()), t.priority(), t.subTickOrder())));
            }
        });
        ticks.sort(java.util.Comparator.comparingLong(Tick::order));
        return new Captured(cells, ticks);
    }

    static void remove(ServerLevel level, BlockPos origin, Captured captured, Removal method) {
        for (Cell cell : captured.cells) {
            BlockPos pos = origin.offset(cell.local);
            if (method != Removal.ORDINARY && cell.data != null) {
                // Not the level's method, which also tells neighbouring comparators.
                unload(level, pos);
            }
        }
        for (Tick tick : captured.ticks) {
            BlockPos pos = origin.offset(tick.local);
            level.getBlockTicks().clearArea(new BoundingBox(pos));
            level.getFluidTicks().clearArea(new BoundingBox(pos));
        }
        write(method == Removal.SILENT, () -> {
            for (Cell cell : captured.cells) {
                BlockPos pos = origin.offset(cell.local);
                int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
                        | (method == Removal.ORDINARY ? 0 : Block.UPDATE_MOVE_BY_PISTON);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
                if (method == Removal.SILENT) {
                    level.invalidateCapabilities(pos);
                }
            }
        });
    }

    static void place(ServerLevel level, BlockPos origin, Captured captured, Placing method) {
        write(method == Placing.SILENT, () -> {
            for (Cell cell : captured.cells) {
                level.setBlock(origin.offset(cell.local), cell.state, method == Placing.ORDINARY ? Block.UPDATE_ALL
                        : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        });
        for (Cell cell : captured.cells) {
            if (cell.data != null) {
                BlockPos pos = origin.offset(cell.local);
                CompoundTag data = cell.data.copy();
                data.putInt("x", pos.getX());
                data.putInt("y", pos.getY());
                data.putInt("z", pos.getZ());
                // As the game loads a chunk: filled before it is in the world. Many mods update the
                // world when data is loaded into a block entity that is already there.
                BlockEntity entity = BlockEntity.loadStatic(pos, cell.state, data, level.registryAccess());
                if (entity != null) {
                    unload(level, pos); // The empty one that came with the block state.
                    level.getChunkAt(pos).addAndRegisterBlockEntity(entity);
                }
                level.getChunkAt(pos).setUnsaved(true);
            }
        }
        for (Tick tick : captured.ticks) {
            schedule((LevelTicks<?>) (tick.type instanceof Block ? level.getBlockTicks() : level.getFluidTicks()), level, origin, tick);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void schedule(LevelTicks<T> to, ServerLevel level, BlockPos origin, Tick tick) {
        to.schedule(new ScheduledTick<>((T) tick.type, origin.offset(tick.local), level.getGameTime() + tick.delay,
                tick.priority, level.nextSubTickCount()));
    }

    /** As when a chunk unloads: many mods undo their connections, with updates, only when a block is really removed. */
    private static void unload(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        BlockEntity entity = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        if (entity != null) {
            entity.onChunkUnloaded();
        }
        chunk.removeBlockEntity(pos);
    }

    private static void write(boolean silent, Runnable work) {
        Silent.on = silent;
        try {
            work.run();
        } finally {
            Silent.on = false;
        }
    }

    static Collection<LevelChunk> chunks(ServerLevel level, BlockPos origin, Captured captured) {
        Set<LevelChunk> chunks = new HashSet<>();
        captured.cells.forEach(cell -> chunks.add(level.getChunkAt(origin.offset(cell.local))));
        return chunks;
    }

    /** Writes only these chunks, and waits until the files hold them. */
    static void store(ServerLevel level, Collection<LevelChunk> chunks) {
        chunks.forEach(chunk -> {
            chunk.setUnsaved(true);
            ((assy01.mixin.ChunkMapInvoker) level.getChunkSource().chunkMap).assy01$save(chunk);
        });
        level.getChunkSource().chunkMap.flushWorker();
    }

    private Moves() {}
}
