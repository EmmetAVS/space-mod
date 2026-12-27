package assy01;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * Runs when the server has started and before its first tick: finishes every operation whose record was
 * committed, in the chunks that do not carry its stamp, and takes up the held crafts.
 */
public final class Recovery {
    private static final Pattern RECORD = Pattern.compile("craft(\\d+)\\.(state|contents|placing)");

    /** What was found: one line each. */
    public record Report(List<String> completed, List<String> held, List<String> conflicts, List<String> unreadable) {}

    public static Report run(MinecraftServer server) {
        Crafts crafts = Crafts.of(server);
        crafts.held.clear();
        Report report = new Report(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        List<String> names = crafts.store.names();
        Set<Integer> ids = names.stream().map(RECORD::matcher).filter(Matcher::matches)
                .map(m -> Integer.parseInt(m.group(1))).collect(Collectors.toCollection(java.util.TreeSet::new));
        for (int id : ids) {
            crafts.next = Math.max(crafts.next, id + 1);
            String name = HeldCraft.name(id);
            if (!names.contains(name + ".state")) {
                // From before an assembly's commit point, or after a disassembly closed: the blocks are
                // in the world either way.
                Operation.LOG.info("assy01: {} has no state and is a leftover; deleted", name);
                Operation.forget(crafts, id);
                continue;
            }
            try {
                recover(crafts, id, name, report);
            } catch (IOException | RuntimeException e) {
                Operation.LOG.error("assy01: the record of {} cannot be read; its files are kept and nothing is changed",
                        name, e);
                report.unreadable.add(name + ": " + e.getMessage());
            }
        }
        Operation.LOG.info("assy01: recovery completed {}, held {}, conflicts {}, unreadable {}", report.completed,
                report.held, report.conflicts, report.unreadable);
        return report;
    }

    private static void recover(Crafts crafts, int id, String name, Report report) throws IOException {
        CompoundTag state = crafts.store.read(name + ".state");
        String phase = state.getString("phase");
        String op = state.getString("op");
        Set<ChunkPos> chunks = java.util.Arrays.stream(state.getLongArray("chunks")).mapToObj(ChunkPos::new)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        MinecraftServer server = crafts.server;
        CompoundTag saved = crafts.store.read(name + ".contents");
        if (saved == null) {
            throw new IOException("the contents file is missing");
        }
        Contents contents = Contents.load(saved, server.registryAccess());
        HeldCraft craft = new HeldCraft(id, contents, Solid.load(saved.getCompound("solid"), contents));
        craft.readPose(state);
        switch (phase) {
            case Operation.HELD -> {
                crafts.held.put(id, craft);
                report.held.add(name);
            }
            case Operation.ASSEMBLING -> {
                ServerLevel level = server.getLevel(contents.dimension());
                Chunks.ready(level, chunks);
                Set<ChunkPos> todo = todo(level, chunks, op);
                Contents still = contents.only(local -> {
                    BlockPos pos = contents.origin().offset(local);
                    return todo.contains(new ChunkPos(pos));
                });
                Set<BlockPos> changed = still.cells().stream()
                        .filter(cell -> !level.getBlockState(contents.origin().offset(cell.local())).equals(cell.state()))
                        .map(Contents.Cell::local).collect(Collectors.toSet());
                changed.forEach(local -> report.conflicts.add(name + " at " + contents.origin().offset(local)
                        .toShortString() + ": not what was taken"));
                Mover.remove(level, still.only(local -> !changed.contains(local)), chunk -> true);
                Stamps.add(level, todo, op);
                Faults.after("recover assemble", Operation.Step.CHANGE, chunks);
                crafts.held.put(id, craft);
                if (!Operation.store(level, chunks, Operation.Step.STORE)) {
                    craft.open = true;
                    throw new IOException("the chunks cannot be written; the record stays open");
                }
                Faults.after("recover assemble", Operation.Step.STORE, chunks);
                List<Fit.Drop> cut = assy01.mods.Modded.cut(level, contents);
                if (!cut.isEmpty() && !Drops.ensure(level, op, cut, true)) {
                    craft.open = true;
                    throw new IOException("the dropped items cannot be written; the record stays open");
                }
                Operation.close(level, crafts, craft, state, chunks, op);
                Around.update(level, still);
                report.completed.add("assembly of " + name + " in " + todo.size() + " chunks");
            }
            case Operation.PLACING -> {
                CompoundTag record = crafts.store.read(name + ".placing");
                if (record == null) {
                    throw new IOException("the placing record is missing");
                }
                Contents placing = Contents.load(record.getCompound("contents"), server.registryAccess());
                ServerLevel level = server.getLevel(placing.dimension());
                List<Fit.Drop> drops = Operation.drops(record, level);
                Chunks.ready(level, chunks);
                Set<ChunkPos> todo = todo(level, chunks, op);
                Set<BlockPos> plants = java.util.Arrays.stream(record.getLongArray("plants")).mapToObj(BlockPos::of)
                        .filter(pos -> todo.contains(new ChunkPos(pos))).collect(Collectors.toSet());
                plants.removeIf(pos -> !Fit.givesWay(level.getBlockState(pos)));
                Mover.clear(level, plants);
                Contents still = placing.only(local -> todo.contains(new ChunkPos(placing.origin().offset(local))));
                Set<BlockPos> taken = still.cells().stream()
                        .filter(cell -> !level.getBlockState(placing.origin().offset(cell.local())).isAir())
                        .map(Contents.Cell::local).collect(Collectors.toSet());
                taken.forEach(local -> report.conflicts.add(name + " at " + placing.origin().offset(local)
                        .toShortString() + ": something is there"));
                Contents free = still.only(local -> !taken.contains(local));
                Mover.place(level, free, chunk -> true);
                Stamps.add(level, todo, op);
                Faults.after("recover disassemble", Operation.Step.CHANGE, chunks);
                if (!Operation.store(level, chunks, Operation.Step.STORE)) {
                    throw new IOException("the chunks cannot be written; the record stays open");
                }
                Faults.after("recover disassemble", Operation.Step.STORE, chunks);
                if (!drops.isEmpty() && !Drops.ensure(level, op, drops, true)) {
                    throw new IOException("the dropped items cannot be written; the record stays open");
                }
                Operation.forget(crafts, id);
                Stamps.remove(level, chunks, op);
                Around.update(level, free);
                Around.update(level, plants);
                report.completed.add("disassembly of " + name + " in " + todo.size() + " chunks");
            }
            default -> throw new IOException("unknown phase " + phase);
        }
    }

    private static Set<ChunkPos> todo(ServerLevel level, Set<ChunkPos> chunks, String op) {
        return chunks.stream().filter(c -> !Stamps.has(level, c, op))
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    private Recovery() {}
}
