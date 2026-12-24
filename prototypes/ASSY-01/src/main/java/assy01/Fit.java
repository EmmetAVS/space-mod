package assy01;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Where and how a held craft goes back into the world (R2 and R12). Looks at the world and changes
 * nothing: the answer is recorded before the first change, so that recovery repeats exactly it.
 */
public final class Fit {
    /** An item that comes into the world where a block or plant was. */
    public record Drop(BlockPos at, ItemStack stack) {}

    /**
     * Either {@code inTheWay} has positions and the craft cannot go there, or {@code placing} is what will
     * be put into the world, {@code plants} what goes first and {@code drops} the items that appear.
     */
    public record Plan(Turn turn, Contents placing, List<BlockPos> plants, List<Drop> drops, List<BlockPos> inTheWay) {}

    /**
     * @param center where the centre of the craft's box of blocks is held
     * @param asked null to choose by the attitude, true for upright, false for lying
     */
    public static Plan plan(ServerLevel level, Contents craft, Vector3d center, Quaterniond attitude, Boolean asked) {
        Turn turn = Turn.nearest(attitude, asked);
        BlockPos origin = start(craft, center, attitude, turn);
        List<BlockPos> targets = craft.cells().stream().map(c -> origin.offset(turn.apply(c.local()))).toList();

        List<BlockPos> inTheWay = targets.stream().filter(pos -> !free(level, pos)).toList();
        if (!inTheWay.isEmpty()) {
            return new Plan(turn, null, List.of(), List.of(), inTheWay);
        }
        // Straight down until it rests on something. With nothing at all below, it stays.
        int down = 0;
        for (int step = 1; ; step++) {
            BlockPos below = new BlockPos(0, -step, 0);
            if (targets.stream().anyMatch(pos -> level.isOutsideBuildHeight(pos.offset(below)))) {
                down = 0;
                break;
            }
            if (targets.stream().anyMatch(pos -> !free(level, pos.offset(below)))) {
                break;
            }
            down = step;
        }
        BlockPos at = origin.below(down);
        Contents placing = Relocate.move(craft, level.dimension(), at, turn);
        List<Drop> drops = new ArrayList<>();
        if (turn.lying()) {
            placing = settle(level, placing, halves(craft, at, turn), drops);
        }
        Set<BlockPos> plants = new LinkedHashSet<>();
        for (Contents.Cell cell : craft.cells()) {
            plant(level, at.offset(turn.apply(cell.local())), plants);
        }
        for (BlockPos pos : plants) {
            BlockState state = level.getBlockState(pos);
            // One flower for both halves of a tall one.
            boolean upper = state.getBlock() instanceof DoublePlantBlock && plants.contains(pos.below())
                    && level.getBlockState(pos.below()).is(state.getBlock());
            if (!upper && (state.is(BlockTags.SMALL_FLOWERS) || state.is(BlockTags.TALL_FLOWERS))) {
                drops.add(new Drop(pos, new ItemStack(state.getBlock())));
            }
        }
        return new Plan(turn, placing, List.copyOf(plants), drops, List.of());
    }

    /**
     * Where the local origin goes before the craft comes down: turned exactly, about its centre, its lowest
     * blocks level with the lowest point of the tilted craft. What is in the way is judged here.
     */
    public static BlockPos start(Contents craft, Vector3d center, Quaterniond attitude, Turn turn) {
        Vector3d middle = middle(craft);
        Vector3d corner = turn.quaternion().transform(new Vector3d(0.5, 0.5, 0.5).sub(middle)).add(center).sub(0.5, 0.5, 0.5);
        int turnedLowest = craft.cells().stream().mapToInt(c -> turn.apply(c.local()).getY()).min().orElse(0);
        return new BlockPos(round(corner.x), round(lowest(craft, middle, center, attitude)) - turnedLowest,
                round(corner.z));
    }

    private static int round(double v) {
        return (int) Math.floor(v + 0.5);
    }

    /** The centre of the box around the craft's blocks, relative to its origin. */
    public static Vector3d middle(Contents craft) {
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Contents.Cell cell : craft.cells()) {
            int[] p = {cell.local().getX(), cell.local().getY(), cell.local().getZ()};
            for (int i = 0; i < 3; i++) {
                min[i] = Math.min(min[i], p[i]);
                max[i] = Math.max(max[i], p[i]);
            }
        }
        return new Vector3d((min[0] + max[0] + 1) / 2.0, (min[1] + max[1] + 1) / 2.0, (min[2] + max[2] + 1) / 2.0);
    }

    private static double lowest(Contents craft, Vector3d middle, Vector3d center, Quaterniond attitude) {
        double lowest = Double.MAX_VALUE;
        for (Contents.Cell cell : craft.cells()) {
            Vector3d p = new Vector3d(cell.local().getX() + 0.5, cell.local().getY() + 0.5, cell.local().getZ() + 0.5)
                    .sub(middle);
            attitude.transform(p);
            // The lowest corner of the tilted cube is half its extent below its centre.
            Vector3d x = attitude.transform(new Vector3d(1, 0, 0));
            Vector3d y = attitude.transform(new Vector3d(0, 1, 0));
            Vector3d z = attitude.transform(new Vector3d(0, 0, 1));
            lowest = Math.min(lowest, p.y - (Math.abs(x.y) + Math.abs(y.y) + Math.abs(z.y)) / 2);
        }
        return center.y + lowest;
    }

    /** Whether the craft may put a block here: air, or a plant that gives way, inside the world. */
    public static boolean free(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.isAir() || givesWay(state);
    }

    /** Grass and similar plants: ferns, flowers, vines and thin snow (R2). */
    public static boolean givesWay(BlockState state) {
        if (!state.getFluidState().isEmpty()) {
            return false;
        }
        if (state.is(BlockTags.SMALL_FLOWERS) || state.is(BlockTags.TALL_FLOWERS)) {
            return true;
        }
        if (state.getBlock() instanceof SnowLayerBlock) {
            return state.getValue(SnowLayerBlock.LAYERS) == 1;
        }
        return state.is(BlockTags.REPLACEABLE) && !state.is(BlockTags.FIRE) && !state.is(Blocks.LIGHT)
                && !state.is(Blocks.STRUCTURE_VOID) && !state.isAir();
    }

    private static void plant(ServerLevel level, BlockPos pos, Set<BlockPos> plants) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return;
        }
        plants.add(pos);
        if (state.getBlock() instanceof DoublePlantBlock) {
            BlockPos other = Checks.otherPart(state, pos);
            if (level.getBlockState(other).is(state.getBlock())) {
                plants.add(other);
            }
        }
    }

    /**
     * The doors, beds, tall plants and double chests as they were built: for each half, where its own other
     * half is in the turned craft. Turned on its side, a half may look for it somewhere else, and must not
     * take whatever it finds there for it.
     */
    private static Map<BlockPos, BlockPos> halves(Contents craft, BlockPos at, Turn turn) {
        Map<BlockPos, BlockState> states = new HashMap<>();
        craft.cells().forEach(cell -> states.put(cell.local(), cell.state()));
        Map<BlockPos, BlockPos> out = new HashMap<>();
        states.forEach((pos, state) -> {
            BlockPos other = Parts.other(state, pos);
            boolean chest = state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
            if (chest) {
                other = Checks.otherPart(state, pos);
            }
            BlockState found = other == null ? null : states.get(other);
            if (found != null && (chest ? found.is(state.getBlock()) : Parts.matches(state, found))) {
                out.put(at.offset(turn.apply(pos)), at.offset(turn.apply(other)));
            }
        });
        return out;
    }

    /**
     * A craft laid on its side: blocks that cannot be where they would be become items, until those left
     * can all stay. Nothing is placed: the blocks ask about a view of the world with the craft in it.
     */
    private static Contents settle(ServerLevel level, Contents turned, Map<BlockPos, BlockPos> halves,
            List<Drop> drops) {
        Map<BlockPos, Contents.Cell> cells = new LinkedHashMap<>();
        turned.cells().forEach(cell -> cells.put(turned.origin().offset(cell.local()), cell));
        Map<BlockPos, BlockState> states = new HashMap<>();
        cells.forEach((pos, cell) -> states.put(pos, cell.state()));
        Predicate<BlockPos> keep = pos -> {
            Contents.Cell cell = cells.get(pos);
            return cell.data() != null && Stuff.holds(cell.data());
        };
        // A double chest whose halves are no longer side by side is two single ones.
        for (Map.Entry<BlockPos, Contents.Cell> entry : cells.entrySet()) {
            BlockState state = entry.getValue().state();
            BlockPos half = halves.get(entry.getKey());
            BlockState single = half != null && state.getBlock() instanceof ChestBlock
                    && !half.equals(Checks.otherPart(state, entry.getKey()))
                            ? state.setValue(ChestBlock.TYPE, ChestType.SINGLE) : Parts.single(state, entry.getKey(), states);
            if (single != null) {
                entry.setValue(new Contents.Cell(entry.getValue().local(), single, entry.getValue().data()));
                states.put(entry.getKey(), single);
            }
        }
        Overlay view = new Overlay(level, states);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (BlockPos pos : List.copyOf(states.keySet())) {
                BlockState state = states.get(pos);
                if (state == null || keep.test(pos)) {
                    continue;
                }
                BlockPos other = Parts.other(state, pos);
                BlockPos half = other == null ? null : halves.get(pos);
                // The other half must be its own, where this state looks for it.
                boolean broken = other != null
                        && (!other.equals(half) || !Parts.matches(state, states.get(other)));
                if (!broken && view.canSurvive(state, pos)) {
                    continue;
                }
                List<BlockPos> gone = new ArrayList<>(List.of(pos));
                // Both halves are one item: a half takes its own partner with it.
                if (half != null && states.containsKey(half) && !keep.test(half)) {
                    gone.add(half);
                }
                Contents.Cell cell = cells.get(pos);
                for (ItemStack stack : Parts.items(level, turned.origin().offset(cell.local()), state, cell.data())) {
                    drops.add(new Drop(pos, stack));
                }
                for (BlockPos one : gone) {
                    BlockState left = states.remove(one);
                    // As when it is broken: the water a block stood in stays behind.
                    if (left != null && left.getFluidState().isSource()) {
                        BlockState water = left.getFluidState().createLegacyBlock();
                        states.put(one, water);
                        cells.put(one, new Contents.Cell(cells.get(one).local(), water, null));
                    }
                }
                changed = true;
            }
        }
        List<Contents.Cell> left = cells.entrySet().stream().filter(e -> states.containsKey(e.getKey()))
                .map(Map.Entry::getValue).toList();
        Set<BlockPos> kept = states.keySet();
        net.minecraft.nbt.CompoundTag extras = turned.extras().copy();
        drops.addAll(assy01.mods.Modded.loose(turned.origin(),
                left.stream().map(Contents.Cell::local).collect(java.util.stream.Collectors.toSet()), extras));
        return new Contents(turned.dimension(), turned.origin(), left,
                turned.ticks().stream().filter(t -> kept.contains(turned.origin().offset(t.local()))).toList(),
                turned.events().stream().filter(e -> kept.contains(turned.origin().offset(e.local()))).toList(), extras);
    }

    private Fit() {}
}
