package assy01;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

/**
 * Assembly and disassembly, each in one server tick and in steps: CHECK, SAVE, RECORD, CHANGE, STORE,
 * (DROP,) CLOSE. Writing the record's state is the commit point: before it nothing has happened, after it
 * the operation is completed, if need be by {@link Recovery}. Every chunk that has been changed carries the
 * operation's stamp in the same write as its blocks, so recovery knows which are still to do.
 */
public final class Operation {
    static final Logger LOG = LogUtils.getLogger();

    public enum Step { CHECK, SAVE, RECORD, CHANGE, STORE, DROP, CLOSE }

    public static final String ASSEMBLING = "ASSEMBLING";
    public static final String HELD = "HELD";
    public static final String PLACING = "PLACING";

    /** {@code craft} is 0 when nothing was made; {@code inTheWay} only when blocks stood there. */
    public record Result(boolean done, String message, int craft, List<BlockPos> inTheWay) {
        static Result refused(String why) {
            return new Result(false, why, 0, List.of());
        }
    }

    public static Result assemble(ServerLevel level, Collection<BlockPos> positions) {
        Crafts crafts = Crafts.of(level.getServer());
        // CHECK
        List<String> refusals = Checks.assembly(level, positions);
        if (!refusals.isEmpty()) {
            return Result.refused(String.join("; ", refusals));
        }
        for (ServerPlayer player : level.players()) {
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
        }
        Contents contents;
        try {
            BlockPos origin = new BlockPos(positions.stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                    positions.stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                    positions.stream().mapToInt(BlockPos::getZ).min().orElseThrow());
            contents = Mover.capture(level, origin, positions);
            trialLoad(level, contents);
        } catch (RuntimeException e) {
            LOG.error("assembly refused", e);
            return Result.refused(e.getMessage());
        }
        Set<ChunkPos> chunks = Mover.chunks(contents);
        // While the structure still stands: a shape may depend on a block entity or a neighbour.
        List<List<AABB>> shapes = Solid.capture(level, contents);
        List<Fit.Drop> cut;
        try {
            assy01.mods.Modded.check(level, contents);
            cut = assy01.mods.Modded.cut(level, contents);
        } catch (RuntimeException e) {
            LOG.error("assembly refused", e);
            return Result.refused(e.getMessage());
        }
        Faults.after("assemble", Step.CHECK, chunks);
        // SAVE: what an unstamped chunk holds on disk is now exactly the state before the operation.
        if (!Crafts.BASELINE) {
            if (!Faults.skipPlayers) {
                level.getServer().getPlayerList().saveAll();
            }
            if (!store(level, chunks, Step.SAVE)) {
                return Result.refused("the structure's chunks cannot be written");
            }
        }
        Faults.after("assemble", Step.SAVE, chunks);
        // RECORD
        int id = crafts.next++;
        String name = HeldCraft.name(id);
        String op = UUID.randomUUID().toString();
        HeldCraft craft = new HeldCraft(id, contents, shapes);
        CompoundTag state = state(craft, Crafts.BASELINE ? HELD : ASSEMBLING, op, chunks);
        try {
            CompoundTag saved = contents.save();
            saved.put("solid", Solid.save(shapes));
            crafts.store.write(name + ".contents", saved);
            crafts.store.write(name + ".state", state);
        } catch (IOException e) {
            LOG.error("assembly refused: the craft's record cannot be written", e);
            crafts.store.delete(name + ".state");
            crafts.store.delete(name + ".contents");
            return Result.refused("the craft's record cannot be written: " + e.getMessage());
        }
        Faults.after("assemble", Step.RECORD, chunks);
        // CHANGE
        Mover.remove(level, contents, chunk -> true);
        Stamps.add(level, chunks, op);
        Faults.after("assemble", Step.CHANGE, chunks);
        // STORE and CLOSE
        crafts.held.put(id, craft);
        if (Crafts.BASELINE) {
            Stamps.remove(level, chunks, op);
        } else if (!store(level, chunks, Step.STORE)) {
            craft.open = true;
            LOG.error("craft {}: its chunks could not be written; the record stays open for recovery", id);
        } else {
            Faults.after("assemble", Step.STORE, chunks);
        }
        if (!craft.open && !cut.isEmpty()) {
            craft.open = !Drops.ensure(level, op, cut, !Crafts.BASELINE);
            if (!craft.open) {
                Faults.after("assemble", Step.DROP, chunks);
            }
        }
        if (!craft.open && !Crafts.BASELINE) {
            close(level, crafts, craft, state, chunks, op);
            Faults.after("assemble", Step.CLOSE, chunks);
        }
        Around.update(level, contents);
        crafts.tick();
        // Scaffolding, say, lets a player in where the craft does not.
        Aboard.settle(level, craft);
        return new Result(true, "craft " + id + " of " + contents.cells().size() + " blocks", id, List.of());
    }

    static void close(ServerLevel level, Crafts crafts, HeldCraft craft, CompoundTag state, Collection<ChunkPos> chunks,
            String op) {
        state.putString("phase", HELD);
        try {
            crafts.store.write(HeldCraft.name(craft.id) + ".state", state);
            craft.open = false;
            Stamps.remove(level, chunks, op);
        } catch (IOException e) {
            craft.open = true;
            LOG.error("craft {}: the record cannot be closed; recovery will close it", craft.id, e);
        }
    }

    /**
     * @param asked null to stand the craft or lay it as it is tilted, true to stand it, false to lay it
     */
    public static Result disassemble(Crafts crafts, int id, Boolean asked) {
        // CHECK
        HeldCraft craft = crafts.get(id);
        if (craft == null) {
            return Result.refused("there is no craft " + id);
        }
        ServerLevel level = crafts.server.getLevel(craft.dimension);
        if (level == null) {
            return Result.refused("there is no dimension " + craft.dimension.location());
        }
        String name = HeldCraft.name(id);
        CompoundTag held;
        try {
            held = crafts.store.read(name + ".state");
        } catch (IOException e) {
            return Result.refused("the craft's record cannot be read: " + e.getMessage());
        }
        if (held == null) {
            return Result.refused("craft " + id + " has no record");
        }
        if (craft.open) {
            // Its assembly could not finish: the source chunks must be written before it may go anywhere.
            ServerLevel source = crafts.server.getLevel(craft.contents.dimension());
            Set<ChunkPos> chunks = Mover.chunks(craft.contents);
            Chunks.ready(source, chunks);
            if (!store(source, chunks, Step.STORE)
                    || !Drops.ensure(source, held.getString("op"), assy01.mods.Modded.cut(source, craft.contents), true)) {
                return Result.refused("the assembly of this craft cannot be completed: chunks cannot be written");
            }
            close(source, crafts, craft, held, chunks, held.getString("op"));
            if (craft.open) {
                return Result.refused("the assembly of this craft cannot be completed");
            }
        }
        Fit.Plan plan;
        CompoundTag record;
        Set<ChunkPos> chunks;
        try {
            Set<ChunkPos> near = Chunks.around(craft);
            Chunks.ready(level, near);
            plan = Fit.plan(level, craft.contents, craft.center, craft.attitude, asked);
            if (!plan.inTheWay().isEmpty()) {
                return new Result(false, plan.inTheWay().size() + " blocks are in the way", id, plan.inTheWay());
            }
            chunks = touched(plan);
            Chunks.ready(level, chunks);
            trialLoad(level, plan.placing());
            record = record(plan, level);
        } catch (RuntimeException e) {
            LOG.error("disassembly refused", e);
            return Result.refused(e.getMessage());
        }
        Faults.after("disassemble", Step.CHECK, chunks);
        // SAVE
        if (!Crafts.BASELINE && !store(level, chunks, Step.SAVE)) {
            return Result.refused("the chunks to place into cannot be written");
        }
        Faults.after("disassemble", Step.SAVE, chunks);
        // RECORD
        String op = UUID.randomUUID().toString();
        CompoundTag state = state(craft, PLACING, op, chunks);
        if (!Crafts.BASELINE) {
            try {
                crafts.store.write(name + ".placing", record);
                crafts.store.write(name + ".state", state);
            } catch (IOException e) {
                LOG.error("disassembly refused: the record cannot be written", e);
                crafts.store.delete(name + ".placing");
                return Result.refused("the craft's record cannot be written: " + e.getMessage());
            }
        }
        Faults.after("disassemble", Step.RECORD, chunks);
        // CHANGE
        // Before the craft goes: those on it wait for the blocks, which reach them later.
        List<ServerPlayer> near = Aboard.hold(level, craft);
        crafts.dropEntity(craft);
        crafts.held.remove(id);
        Mover.clear(level, plan.plants());
        Mover.place(level, plan.placing(), chunk -> true);
        Stamps.add(level, chunks, op);
        Faults.after("disassemble", Step.CHANGE, chunks);
        // STORE, DROP and CLOSE
        boolean stored = Crafts.BASELINE || store(level, chunks, Step.STORE);
        if (stored) {
            Faults.after("disassemble", Step.STORE, chunks);
            if (!plan.drops().isEmpty()) {
                stored = Drops.ensure(level, op, plan.drops(), !Crafts.BASELINE);
                if (stored) {
                    Faults.after("disassemble", Step.DROP, chunks);
                }
            }
        }
        if (stored) {
            if (Crafts.BASELINE) {
                crafts.store.delete(name + ".state");
                crafts.store.delete(name + ".contents");
            } else {
                forget(crafts, id);
            }
            Stamps.remove(level, chunks, op);
            Faults.after("disassemble", Step.CLOSE, chunks);
        } else {
            LOG.error("craft {}: what was placed could not be written; the record stays open for recovery", id);
        }
        Around.update(level, plan.placing());
        Around.update(level, plan.plants());
        Aboard.settle(level, near, plan.placing());
        return new Result(true, "craft " + id + " is back as blocks"
                + (plan.turn().lying() ? ", lying" : "") + (plan.drops().isEmpty() ? "" : ", "
                        + plan.drops().size() + " items dropped"), id, List.of());
    }

    /** Removes a finished craft's records: the state first, so that the others are then only left over. */
    static void forget(Crafts crafts, int id) {
        String name = HeldCraft.name(id);
        crafts.store.delete(name + ".state");
        crafts.store.delete(name + ".contents");
        crafts.store.delete(name + ".placing");
    }

    static Set<ChunkPos> touched(Fit.Plan plan) {
        List<BlockPos> all = new ArrayList<>(plan.plants());
        plan.placing().cells().forEach(cell -> all.add(plan.placing().origin().offset(cell.local())));
        plan.drops().forEach(drop -> all.add(drop.at()));
        return Mover.chunks(all);
    }

    private static CompoundTag state(HeldCraft craft, String phase, String op, Collection<ChunkPos> chunks) {
        CompoundTag state = craft.pose(new CompoundTag());
        state.putString("phase", phase);
        state.putString("op", op);
        state.putLongArray("chunks", chunks.stream().mapToLong(ChunkPos::toLong).toArray());
        return state;
    }

    private static CompoundTag record(Fit.Plan plan, ServerLevel level) {
        CompoundTag record = new CompoundTag();
        record.put("contents", plan.placing().save());
        record.putLongArray("plants", plan.plants().stream().mapToLong(BlockPos::asLong).toArray());
        ListTag drops = new ListTag();
        for (Fit.Drop drop : plan.drops()) {
            CompoundTag one = new CompoundTag();
            one.putLong("at", drop.at().asLong());
            one.put("item", drop.stack().save(level.registryAccess()));
            drops.add(one);
        }
        record.put("drops", drops);
        return record;
    }

    static List<Fit.Drop> drops(CompoundTag record, ServerLevel level) {
        List<Fit.Drop> out = new ArrayList<>();
        for (Tag tag : record.getList("drops", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) tag;
            out.add(new Fit.Drop(BlockPos.of(one.getLong("at")), net.minecraft.world.item.ItemStack
                    .parse(level.registryAccess(), one.getCompound("item")).orElseThrow()));
        }
        return out;
    }

    static boolean store(ServerLevel level, Collection<ChunkPos> chunks, Step step) {
        return Faults.failStore != step && Mover.store(level, chunks);
    }

    /**
     * Every block entity must be able to be made again from what was saved, before anything is committed.
     */
    static void trialLoad(ServerLevel level, Contents contents) {
        for (Contents.Cell cell : contents.cells()) {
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
                throw new IllegalStateException("the block entity of " + Checks.name(cell.state()) + " at "
                        + pos.toShortString() + " cannot be loaded from its own data");
            }
        }
    }

    private Operation() {}
}
