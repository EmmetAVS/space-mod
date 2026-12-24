package assy01;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The two ways of choosing a structure. A choice above the limit is refused, never cut short. */
public final class Choice {
    public static final int LIMIT = 50_000;
    public static final int AXIS = 256;

    /** {@code positions} is empty when {@code refusals} is not. */
    public record Chosen(List<BlockPos> positions, List<String> refusals) {
        static Chosen refuse(String why) {
            return new Chosen(List.of(), List.of(why));
        }
    }

    /** Every non-air block in the box. */
    public static Chosen box(ServerLevel level, BlockPos a, BlockPos b) {
        BoundingBox box = BoundingBox.fromCorners(a, b);
        String wrong = bounds(level, box);
        if (wrong != null) {
            return Chosen.refuse(wrong);
        }
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!level.getBlockState(pos).isAir()) {
                out.add(pos.immutable());
                if (out.size() > LIMIT) {
                    return Chosen.refuse("too large: more than " + LIMIT + " blocks");
                }
            }
        }
        return new Chosen(out, List.of());
    }

    /** Every block connected to {@code start} through faces, edges and corners, within the box. */
    public static Chosen connected(ServerLevel level, BlockPos start, BlockPos a, BlockPos b) {
        BoundingBox box = BoundingBox.fromCorners(a, b);
        String wrong = bounds(level, box);
        if (wrong != null) {
            return Chosen.refuse(wrong);
        }
        if (!box.isInside(start) || level.getBlockState(start).isAir()) {
            return Chosen.refuse("the start " + start.toShortString() + " is not a block inside the box");
        }
        Set<BlockPos> found = new HashSet<>(List.of(start.immutable()));
        ArrayDeque<BlockPos> open = new ArrayDeque<>(found);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        while (!open.isEmpty()) {
            BlockPos from = open.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        at.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                        if (box.isInside(at) && !found.contains(at) && !level.getBlockState(at).isAir()) {
                            BlockPos next = at.immutable();
                            found.add(next);
                            open.add(next);
                            if (found.size() > LIMIT) {
                                return Chosen.refuse("too large: more than " + LIMIT + " connected blocks");
                            }
                        }
                    }
                }
            }
        }
        return new Chosen(new ArrayList<>(found), List.of());
    }

    private static String bounds(ServerLevel level, BoundingBox box) {
        if (box.getXSpan() > AXIS || box.getYSpan() > AXIS || box.getZSpan() > AXIS) {
            return "too large: more than " + AXIS + " blocks along an axis";
        }
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                if (!Checks.loaded(level, x, z)) {
                    return "not fully loaded: chunk " + x + ", " + z;
                }
            }
        }
        return null;
    }

    private Choice() {}
}
