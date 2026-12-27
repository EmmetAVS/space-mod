package assy01.modtest;

import assy01.Contents;
import assy01.Mover;
import assy01.Relocate;
import assy01.census.Census;
import assy01.test.Check;
import assy01.test.Plots;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every block of the mods named by {@code -Dassy01.mod}, taken out and put back elsewhere, against an
 * equal set whose chunks the game unloads and loads where it stands.
 */
@GameTestHolder("assy01mods")
@PrefixGameTestTemplate(false)
public final class SweepTests {
    private static final int SIDE = 32;
    private static final java.util.Set<String> KEEPS_LOADED = java.util.Set.of("ae2:spatial_anchor");

    static List<String> mods() {
        return List.of(System.getProperty("assy01.mod", "").split(",")).stream().filter(s -> !s.isEmpty()).toList();
    }

    @GameTest(template = "empty", batch = "sweep", timeoutTicks = 3000)
    public static void everyBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<BlockState> states = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (mods().contains(BuiltInRegistries.BLOCK.getKey(block).getNamespace()) && block.defaultDestroyTime() >= 0) {
                // Some blocks have thousands of states; the first 200 of each will do.
                block.getStateDefinition().getPossibleStates().stream().limit(200).filter(s -> !s.isAir())
                        .forEach(states::add);
            }
        }
        if (states.isEmpty()) {
            helper.succeed();
            return;
        }
        BlockPos moved = Plots.plot(level, 20);
        BlockPos target = Plots.plot(level, 21);
        BlockPos stays = Plots.plot(level, 22);
        BoundingBox box = BoundingBox.fromCorners(BlockPos.ZERO,
                new BlockPos(SIDE - 1, states.size() / (SIDE * SIDE), SIDE - 1));
        Map<String, Contents> seen = new HashMap<>();
        List<ChunkPos> control = Plots.chunks(stays);
        java.util.Set<Object> oldEntities = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Steps steps = new Steps();
        steps.debug = () -> "still loaded: " + control.stream()
                .filter(c -> level.getChunkSource().getChunkNow(c.x, c.z) != null).map(c -> c.toString() + " "
                        + level.getChunkSource().getChunkDebugData(c)).limit(4).toList();
        steps.after(Plots.READY, () -> {
            for (BlockPos at : List.of(moved, stays)) {
                List<Contents.Cell> cells = new ArrayList<>();
                for (int i = 0; i < states.size(); i++) {
                    // A chunk loader in the control would keep it from ever being unloaded.
                    if (at == stays && KEEPS_LOADED.contains(BuiltInRegistries.BLOCK.getKey(states.get(i).getBlock())
                            .toString())) {
                        continue;
                    }
                    cells.add(new Contents.Cell(new BlockPos(i % SIDE, i / (SIDE * SIDE), i / SIDE % SIDE),
                            states.get(i), null));
                }
                Mover.place(level, new Contents(level.dimension(), at, cells, List.of(), List.of()), c -> true);
            }
        }).after(20, () -> {
            // Some blocks fall apart on their own, standing in the air; that is before the move.
            drops(level, moved, "before the move, where the blocks to move are");
            for (BlockPos at : List.of(moved, stays)) {
                level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(100)).forEach(ItemEntity::discard);
            }
            seen.put("moved before", capture(level, moved, box));
            seen.put("control before", capture(level, stays, box));
            oldEntities.addAll(entities(level, stays, box));
            Contents first = seen.get("moved before");
            Census before = new Census().chunks(level, Plots.chunks(moved)).entities(level, Plots.chunks(moved));
            Mover.remove(level, first, c -> true);
            Check.that(capture(level, moved, box).cells().isEmpty(), "blocks were left behind");
            Census held = new Census().chunks(level, Plots.chunks(moved)).entities(level, Plots.chunks(moved))
                    .craft(level.registryAccess().lookupOrThrow(Registries.BLOCK), first.save());
            Check.same(before, held, "after taking out");
            Steps.release(level, control);
        }).when(() -> Steps.gone(level, control), () -> {
            // Put back in the same tick as the control is loaded again, so that both have equally long to
            // react before they are compared.
            Steps.restore(level, control);
            Contents first = seen.get("moved before");
            Census empty = new Census().chunks(level, Plots.chunks(target)).entities(level, Plots.chunks(target));
            Mover.place(level, Relocate.move(Contents.load(first.save(), level.registryAccess()), level.dimension(),
                    target), c -> true);
            Census placed = new Census().chunks(level, Plots.chunks(target)).entities(level, Plots.chunks(target));
            Census expected = new Census().craft(level.registryAccess().lookupOrThrow(Registries.BLOCK), first.save());
            Check.same(expected, empty.since(placed), "after putting back");
            // Both are recorded before their first tick: what differs then, loading has done.
            seen.put("moved after", capture(level, target, box));
            seen.put("control after", capture(level, stays, box));
            Check.that(entities(level, stays, box).stream().noneMatch(oldEntities::contains),
                    "the control's chunks were not really unloaded");
        }).after(2, () -> {
            report(level, states, seen);
            // Blocks standing in the air may break when something near them ticks, where they were moved and
            // where they were reloaded alike, and which one does is chance. What must hold is that nothing
            // drops where they were moved beyond what is gone from there, or drops among the reloaded too.
            Map<String, Integer> broken = broken(seen.get("moved before"), capture(level, target, box));
            Map<String, Integer> there = drops(level, target, "around the moved blocks");
            Map<String, Integer> here = drops(level, stays, "around the reloaded blocks");
            // Or what a block was holding and has let go of, as a chute does.
            Map<String, Long> held = inside(level, seen.get("moved before"));
            Map<String, Long> holds = inside(level, capture(level, target, box));
            there.forEach((item, n) -> {
                long gone = broken.getOrDefault(item, 0) + Math.max(0, held.getOrDefault(item, 0L) - holds.getOrDefault(item, 0L));
                Check.that(n <= here.getOrDefault(item, 0) + gone, "moved blocks dropped " + n + " " + item + " with "
                        + gone + " gone from them, reloaded ones " + here.getOrDefault(item, 0));
            });
            Check.that(drops(level, moved, "where the moved blocks were").isEmpty(), "items where nothing is");
            Mover.remove(level, capture(level, target, box), c -> true);
        }).run(helper);
    }

    /** The items in the blocks' data, by item. */
    private static Map<String, Long> inside(ServerLevel level, Contents contents) {
        Map<String, Long> out = new java.util.HashMap<>();
        new Census().craft(level.registryAccess().lookupOrThrow(Registries.BLOCK), contents.save()).items
                .forEach((key, n) -> out.merge(key.split("\\{")[0], n, Long::sum));
        return out;
    }

    /** Blocks that have since broken, by the item of each. */
    private static Map<String, Integer> broken(Contents before, Contents after) {
        Map<BlockPos, String> left = byPlace(after);
        Map<BlockPos, String> was = byPlace(before);
        Map<String, Integer> out = new java.util.HashMap<>();
        Contents zero = Relocate.move(before, before.dimension(), BlockPos.ZERO);
        zero.cells().forEach(cell -> {
            if (was.containsKey(cell.local()) && !left.containsKey(cell.local())) {
                out.merge(BuiltInRegistries.ITEM.getKey(cell.state().getBlock().asItem()).toString(), 1, Integer::sum);
            }
        });
        return out;
    }

    private static Map<String, Integer> drops(ServerLevel level, BlockPos plot, String where) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        level.getEntitiesOfClass(ItemEntity.class, new AABB(plot).inflate(100)).forEach(e -> out.merge(
                BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString(), e.getItem().getCount(), Integer::sum));
        if (!out.isEmpty()) {
            Check.LOG.info("ASSY01 mod {} dropped {}: {}", mods(), where, out);
        }
        return out;
    }

    private static List<Object> entities(ServerLevel level, BlockPos at, BoundingBox box) {
        return Plots.positions(box.moved(at.getX(), at.getY(), at.getZ())).stream()
                .<Object>map(level::getBlockEntity).filter(java.util.Objects::nonNull).toList();
    }

    private static Contents capture(ServerLevel level, BlockPos at, BoundingBox box) {
        return Mover.capture(level, at, Plots.positions(box.moved(at.getX(), at.getY(), at.getZ())));
    }

    private static Map<BlockPos, String> byPlace(Contents contents) {
        Contents zero = Relocate.move(contents, contents.dimension(), BlockPos.ZERO);
        return zero.cells().stream().collect(Collectors.toMap(Contents.Cell::local,
                c -> Plots.comparable(c.state() + " " + c.data())));
    }

    /** A block is at fault only where the move changed it and the game's own reload did not, or differently. */
    private static void report(ServerLevel level, List<BlockState> states, Map<String, Contents> seen) {
        Map<BlockPos, String> before = byPlace(seen.get("moved before"));
        Map<BlockPos, String> after = byPlace(seen.get("moved after"));
        Map<BlockPos, String> controlBefore = byPlace(seen.get("control before"));
        Map<BlockPos, String> controlAfter = byPlace(seen.get("control after"));
        List<String> faults = new ArrayList<>();
        Map<String, Integer> shared = new java.util.TreeMap<>();
        int byMove = 0;
        int byReload = 0;
        for (BlockPos pos : before.keySet()) {
            String a = before.get(pos);
            String b = after.getOrDefault(pos, "gone");
            String c = controlBefore.getOrDefault(pos, "gone");
            String d = controlAfter.getOrDefault(pos, "gone");
            boolean moved = !a.equals(b);
            boolean reloaded = !c.equals(d);
            byMove += moved ? 1 : 0;
            byReload += reloaded ? 1 : 0;
            if (moved && !(reloaded && (b.equals(d) || !a.equals(c)))) {
                faults.add("moved: " + difference(a, b) + " | reload: " + (reloaded ? difference(c, d) : "unchanged"));
            } else if (moved) {
                shared.merge(a.substring(0, a.indexOf('}') + 1), 1, Integer::sum);
            }
        }
        Check.LOG.info("ASSY01 mod {} sweep: states {} present {} changed by the move {} changed by a reload {} faults {}; changed by both: {}",
                mods(), states.size(), before.size(), byMove, byReload, faults.size(), shared);
        Check.none(faults, "blocks that the move changed and a reload did not");
    }

    static String difference(String a, String b) {
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        int from = Math.max(0, i - 60);
        return a.substring(0, Math.min(a.indexOf('}') + 1, a.length())) + " .." + a.substring(from, Math.min(a.length(), i + 90))
                + ".. -> .." + b.substring(Math.min(from, b.length()), Math.min(b.length(), i + 90)) + "..";
    }
}
