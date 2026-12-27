package assy01;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * What a held craft is solid with (R13). Server and client build it from the same {@link CraftLook} and ask
 * it with the same centre and attitude, so that both get the same boxes to the bit.
 *
 * <p>Turned by right angles, the boxes are the blocks' own. At any other attitude the space around the
 * centre is cut into cubes of {@code 1/FINE} of a block, and a cube is solid if its middle is inside a
 * block's box. Its surface is then within half a cube's diagonal, 0.11 of a block, of the true one. The
 * cubes are anchored to the craft's centre, so a craft that only moves keeps the same surface.
 */
public final class Solid {
    public static final int FINE = 8;
    private static final int CACHED = 4096;
    private static final Logger LOG = LogUtils.getLogger();
    private static final List<AABB> FULL = List.of(new AABB(0, 0, 0, 1, 1, 1));

    /** An entity standing above whatever asks: what some blocks are only solid for. */
    private static final CollisionContext ABOVE = new CollisionContext() {
        @Override
        public boolean isDescending() {
            return false;
        }

        @Override
        public boolean isAbove(VoxelShape shape, BlockPos pos, boolean fallback) {
            return true;
        }

        @Override
        public boolean isHoldingItem(net.minecraft.world.item.Item item) {
            return false;
        }

        @Override
        public boolean canStandOnFluid(FluidState above, FluidState fluid) {
            return false;
        }
    };

    // The boxes of each local cell, in local coordinates and cut at the cell's faces.
    private final Long2ObjectOpenHashMap<List<AABB>> cells = new Long2ObjectOpenHashMap<>();
    private final Vector3d middle;
    private final Vector3d size = new Vector3d();
    private final double radius;

    // For the attitude asked last: the right-angled turn it is, or else the cubes worked out so far.
    private Quaternionf attitude;
    private Turn turn;
    private final Matrix3d inverse = new Matrix3d();
    private final Long2ObjectOpenHashMap<List<AABB>> cubes = new Long2ObjectOpenHashMap<>();

    public Solid(CraftLook look) {
        middle = new Vector3d(look.middle());
        double farthest = 0;
        for (CraftLook.Cell cell : look.cells()) {
            BlockPos at = cell.local();
            size.max(new Vector3d(at.getX() + 1, at.getY() + 1, at.getZ() + 1));
            for (AABB box : cell.solid()) {
                add(box.move(at));
            }
            farthest = Math.max(farthest, middle.distance(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
        }
        // A fence reaches half a block above its cell.
        radius = farthest + 1.5;
    }

    /** How far from the centre any box of the craft may be. */
    public double radius() {
        return radius;
    }

    private void add(AABB box) {
        for (int x = (int) Math.floor(box.minX); x < box.maxX; x++) {
            for (int y = (int) Math.floor(box.minY); y < box.maxY; y++) {
                for (int z = (int) Math.floor(box.minZ); z < box.maxZ; z++) {
                    cells.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new ArrayList<>(1))
                            .add(box.intersect(new AABB(x, y, z, x + 1, y + 1, z + 1)));
                }
            }
        }
    }

    private void facing(Quaternionf asked) {
        if (asked.equals(attitude)) {
            return;
        }
        attitude = new Quaternionf(asked);
        cubes.clear();
        Quaterniond exact = new Quaterniond(asked.x, asked.y, asked.z, asked.w).normalize();
        turn = null;
        for (Turn one : Turn.ALL) {
            if (Math.abs(exact.dot(one.quaternion())) > 1 - 1e-11) {
                turn = one;
            }
        }
        inverse.set(exact).transpose();
    }

    /** Adds the boxes, in the world, that touch {@code box}. */
    public void boxes(Vec3 center, Quaternionf attitude, AABB box, List<AABB> out) {
        AABB near = box.move(-center.x, -center.y, -center.z).inflate(1e-7);
        if (near.minX > radius || near.maxX < -radius || near.minY > radius || near.maxY < -radius
                || near.minZ > radius || near.maxZ < -radius) {
            return;
        }
        facing(attitude);
        if (turn != null) {
            turned(center, near, out);
            return;
        }
        near = near.intersect(new AABB(-radius, -radius, -radius, radius, radius, radius));
        for (int x = (int) Math.floor(near.minX); x <= (int) Math.floor(near.maxX); x++) {
            for (int y = (int) Math.floor(near.minY); y <= (int) Math.floor(near.maxY); y++) {
                for (int z = (int) Math.floor(near.minZ); z <= (int) Math.floor(near.maxZ); z++) {
                    for (AABB one : cube(x, y, z)) {
                        if (one.intersects(near)) {
                            out.add(one.move(center));
                        }
                    }
                }
            }
        }
    }

    /** At right angles: the few local cells under the box, their boxes turned. */
    private void turned(Vec3 center, AABB near, List<AABB> out) {
        Vector3d a = inverse.transform(new Vector3d(near.minX, near.minY, near.minZ)).add(middle);
        Vector3d b = inverse.transform(new Vector3d(near.maxX, near.maxY, near.maxZ)).add(middle);
        Vector3d low = a.min(b, new Vector3d()).max(new Vector3d());
        Vector3d high = a.max(b, new Vector3d()).min(new Vector3d(size.x, size.y + 1, size.z));
        for (int x = (int) Math.floor(low.x - 1e-6); x <= (int) Math.floor(high.x + 1e-6); x++) {
            for (int y = (int) Math.floor(low.y - 1e-6); y <= (int) Math.floor(high.y + 1e-6); y++) {
                for (int z = (int) Math.floor(low.z - 1e-6); z <= (int) Math.floor(high.z + 1e-6); z++) {
                    List<AABB> found = cells.get(BlockPos.asLong(x, y, z));
                    if (found == null) {
                        continue;
                    }
                    for (AABB one : found) {
                        Vector3d from = turn(one.minX, one.minY, one.minZ);
                        Vector3d to = turn(one.maxX, one.maxY, one.maxZ);
                        AABB placed = new AABB(from.x, from.y, from.z, to.x, to.y, to.z);
                        if (placed.intersects(near)) {
                            out.add(placed.move(center));
                        }
                    }
                }
            }
        }
    }

    /** A local point as it is from the centre, at a right angle: exact, since only signs and order change. */
    private Vector3d turn(double x, double y, double z) {
        x -= middle.x;
        y -= middle.y;
        z -= middle.z;
        Direction east = turn.east();
        Direction up = turn.up();
        Direction south = turn.south();
        return new Vector3d(x * east.getStepX() + y * up.getStepX() + z * south.getStepX(),
                x * east.getStepY() + y * up.getStepY() + z * south.getStepY(),
                x * east.getStepZ() + y * up.getStepZ() + z * south.getStepZ());
    }

    /** The solid part of one unit cube around the centre, as boxes relative to the centre. */
    private List<AABB> cube(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        List<AABB> found = cubes.get(key);
        if (found == null) {
            if (cubes.size() >= CACHED) {
                cubes.clear();
            }
            found = sample(x, y, z);
            cubes.put(key, found);
        }
        return found;
    }

    private List<AABB> sample(int x, int y, int z) {
        Vector3d centre = inverse.transform(new Vector3d(x + 0.5, y + 0.5, z + 0.5)).add(middle);
        if (!anyNear(centre)) {
            return List.of();
        }
        double step = 1.0 / FINE;
        Vector3d first = inverse.transform(new Vector3d(x + step / 2, y + step / 2, z + step / 2)).add(middle);
        Vector3d u = inverse.transform(new Vector3d(step, 0, 0));
        Vector3d v = inverse.transform(new Vector3d(0, step, 0));
        Vector3d w = inverse.transform(new Vector3d(0, 0, step));
        // One long per layer: bit 8 * z + x.
        long[] layers = new long[FINE];
        for (int j = 0; j < FINE; j++) {
            for (int k = 0; k < FINE; k++) {
                for (int i = 0; i < FINE; i++) {
                    if (inside(first.x + i * u.x + j * v.x + k * w.x, first.y + i * u.y + j * v.y + k * w.y,
                            first.z + i * u.z + j * v.z + k * w.z)) {
                        layers[j] |= 1L << (FINE * k + i);
                    }
                }
            }
        }
        return merge(x, y, z, layers);
    }

    private boolean anyNear(Vector3d p) {
        // Half a cube's diagonal.
        double reach = Math.sqrt(3) / 2;
        for (int x = (int) Math.floor(p.x - reach); x <= (int) Math.floor(p.x + reach); x++) {
            for (int y = (int) Math.floor(p.y - reach); y <= (int) Math.floor(p.y + reach); y++) {
                for (int z = (int) Math.floor(p.z - reach); z <= (int) Math.floor(p.z + reach); z++) {
                    if (cells.containsKey(BlockPos.asLong(x, y, z))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean inside(double x, double y, double z) {
        List<AABB> found = cells.get(BlockPos.asLong((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
        if (found == null) {
            return false;
        }
        for (AABB box : found) {
            if (box.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** As few boxes as a greedy pass finds: along x, then z, then y. */
    private static List<AABB> merge(int x, int y, int z, long[] layers) {
        List<AABB> out = new ArrayList<>();
        double step = 1.0 / FINE;
        for (int j = 0; j < FINE; j++) {
            while (layers[j] != 0) {
                int bit = Long.numberOfTrailingZeros(layers[j]);
                int i = bit % FINE;
                int k = bit / FINE;
                int wide = 1;
                while (i + wide < FINE && (layers[j] & 1L << (bit + wide)) != 0) {
                    wide++;
                }
                long row = ((1L << wide) - 1) << i;
                int deep = 1;
                while (k + deep < FINE && (layers[j] >>> (FINE * (k + deep)) & row) == row) {
                    deep++;
                }
                long rect = 0;
                for (int d = 0; d < deep; d++) {
                    rect |= row << (FINE * (k + d));
                }
                int high = 1;
                while (j + high < FINE && (layers[j + high] & rect) == rect) {
                    high++;
                }
                for (int h = 0; h < high; h++) {
                    layers[j + h] &= ~rect;
                }
                out.add(new AABB(x + i * step, y + j * step, z + k * step, x + (i + wide) * step,
                        y + (j + high) * step, z + (k + deep) * step));
            }
        }
        return out;
    }

    /** Whether a point of the world is within the box around the craft's blocks, turned as the craft is. */
    public boolean encloses(Vec3 center, Quaternionf attitude, Vec3 point) {
        facing(attitude);
        Vector3d local = inverse.transform(new Vector3d(point.x - center.x, point.y - center.y, point.z - center.z))
                .add(middle);
        return local.x >= 0 && local.x <= size.x && local.y >= 0 && local.y <= size.y && local.z >= 0
                && local.z <= size.z;
    }

    // What each block is solid with, asked while the structure still stands.

    /**
     * The collision shape of each cell of {@code contents}, in its order, as the world has it: asked of the
     * world itself, with the block entities and neighbours there, whoever they would let in.
     */
    public static List<List<AABB>> capture(BlockGetter world, Contents contents) {
        return contents.cells().stream()
                .map(cell -> of(world, contents.origin().offset(cell.local()), cell.local(), cell.state()))
                .toList();
    }

    /** Without a world: for a record that does not hold them. */
    public static List<List<AABB>> plain(Contents contents) {
        return contents.cells().stream()
                .map(cell -> of(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, cell.local(), cell.state())).toList();
    }

    /**
     * @param at where the block is asked
     * @param local where it is in the craft, which is what a model of it is offset by
     * @return relative to the block's own corner
     */
    public static List<AABB> of(BlockGetter world, BlockPos at, BlockPos local, BlockState state) {
        // Solid only for some who touch them, in ways that no one shape says: the craft lets no one in.
        if (state.getBlock() instanceof ScaffoldingBlock || state.getBlock() instanceof PowderSnowBlock) {
            return FULL;
        }
        try {
            VoxelShape shape = Shapes.joinUnoptimized(state.getCollisionShape(world, at, CollisionContext.empty()),
                    state.getCollisionShape(world, at, ABOVE), BooleanOp.OR).optimize();
            if (state.hasOffsetFunction()) {
                Vec3 shift = state.getOffset(world, local).subtract(state.getOffset(world, at));
                shape = shape.move(shift.x, shift.y, shift.z);
            }
            // At the precision a client is sent, so that the server has the same numbers.
            return shape.toAabbs().stream().map(b -> new AABB((float) b.minX, (float) b.minY, (float) b.minZ,
                    (float) b.maxX, (float) b.maxY, (float) b.maxZ)).toList();
        } catch (RuntimeException e) {
            LOG.warn("assy01: {} gives no shape at {}; the craft holds it as a full block", state, at, e);
            return FULL;
        }
    }

    public static CompoundTag save(List<List<AABB>> shapes) {
        Map<List<AABB>, Integer> palette = new LinkedHashMap<>();
        int[] indices = shapes.stream().mapToInt(s -> palette.computeIfAbsent(s, k -> palette.size())).toArray();
        ListTag list = new ListTag();
        for (List<AABB> shape : palette.keySet()) {
            int[] bits = new int[6 * shape.size()];
            int i = 0;
            for (AABB box : shape) {
                for (double value : new double[] {box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ}) {
                    bits[i++] = Float.floatToIntBits((float) value);
                }
            }
            list.add(new IntArrayTag(bits));
        }
        CompoundTag tag = new CompoundTag();
        tag.put("palette", list);
        tag.putIntArray("cells", indices);
        return tag;
    }

    /** @return the shapes of {@code contents}' cells, or those of {@link #plain} if the tag has none for them */
    public static List<List<AABB>> load(CompoundTag tag, Contents contents) {
        int[] indices = tag.getIntArray("cells");
        if (indices.length != contents.cells().size()) {
            LOG.warn("assy01: a record holds no shapes; taken from its states");
            return plain(contents);
        }
        List<List<AABB>> palette = new ArrayList<>();
        for (Tag entry : tag.getList("palette", Tag.TAG_INT_ARRAY)) {
            int[] bits = ((IntArrayTag) entry).getAsIntArray();
            List<AABB> shape = new ArrayList<>();
            for (int i = 0; i < bits.length; i += 6) {
                shape.add(box(new Vector3f(Float.intBitsToFloat(bits[i]), Float.intBitsToFloat(bits[i + 1]),
                        Float.intBitsToFloat(bits[i + 2])), new Vector3f(Float.intBitsToFloat(bits[i + 3]),
                                Float.intBitsToFloat(bits[i + 4]), Float.intBitsToFloat(bits[i + 5]))));
            }
            palette.add(List.copyOf(shape));
        }
        List<List<AABB>> out = new ArrayList<>(indices.length);
        for (int index : indices) {
            out.add(palette.get(index));
        }
        return out;
    }

    static AABB box(Vector3f min, Vector3f max) {
        return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
    }
}
