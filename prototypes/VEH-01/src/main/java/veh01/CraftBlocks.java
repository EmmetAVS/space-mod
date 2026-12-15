package veh01;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3d;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The captured blocks of a craft: a palette of distinct block states and, per block, one int packing
 * the local position (8 bits per axis) and the palette index (8 bits).
 */
public final class CraftBlocks {
    public static final int MAX_SPAN = 256;
    public static final int MAX_STATES = 256;

    private final BlockState[] palette;
    private final int[] blocks;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    /** Seat blocks, frontmost first; index 0 is the pilot. */
    private final List<BlockPos> seats;
    /** Block state by x + sizeX * (y + sizeY * z); 0 is air, otherwise palette index + 1. */
    private final short[] grid;

    private CraftBlocks(BlockState[] palette, int[] blocks) {
        this.palette = palette;
        this.blocks = blocks;
        int mx = 0;
        int my = 0;
        int mz = 0;
        for (int b : blocks) {
            mx = Math.max(mx, x(b));
            my = Math.max(my, y(b));
            mz = Math.max(mz, z(b));
        }
        sizeX = mx + 1;
        sizeY = my + 1;
        sizeZ = mz + 1;
        grid = new short[sizeX * sizeY * sizeZ];
        for (int b : blocks) {
            grid[x(b) + sizeX * (y(b) + sizeY * z(b))] = (short) (index(b) + 1);
        }
        List<BlockPos> found = new ArrayList<>();
        for (int b : blocks) {
            if (palette[index(b)].getBlock() instanceof StairBlock
                    && state(x(b), y(b) - 1, z(b)).is(Blocks.GOLD_BLOCK)) {
                found.add(new BlockPos(x(b), y(b), z(b)));
            }
        }
        found.sort(Comparator.<BlockPos>comparingInt(p -> -p.getZ())
                .thenComparingInt(p -> Math.abs(2 * p.getX() + 1 - sizeX))
                .thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getY));
        seats = List.copyOf(found);
    }

    public static int x(int packed) {
        return packed & 0xFF;
    }

    public static int y(int packed) {
        return packed >>> 8 & 0xFF;
    }

    public static int z(int packed) {
        return packed >>> 16 & 0xFF;
    }

    public static int index(int packed) {
        return packed >>> 24;
    }

    public int count() {
        return blocks.length;
    }

    public int packed(int i) {
        return blocks[i];
    }

    public BlockState paletteState(int index) {
        return palette[index];
    }

    public int paletteSize() {
        return palette.length;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public List<BlockPos> seats() {
        return seats;
    }

    /** The block at a local position; air outside the craft. */
    public BlockState state(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
            return Blocks.AIR.defaultBlockState();
        }
        int entry = grid[x + sizeX * (y + sizeY * z)];
        return entry == 0 ? Blocks.AIR.defaultBlockState() : palette[entry - 1];
    }

    /** The reference point: the centre of the blocks' bounds. */
    public Vector3d ref() {
        return new Vector3d(sizeX / 2.0, sizeY / 2.0, sizeZ / 2.0);
    }

    /** Where the eyes of a rider on {@code seat} are, in local coordinates. */
    public Vector3d seatEye(int seat) {
        BlockPos p = seats.get(seat);
        return new Vector3d(p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(palette.length);
        for (BlockState state : palette) {
            buf.writeVarInt(Block.getId(state));
        }
        buf.writeVarInt(blocks.length);
        for (int b : blocks) {
            buf.writeInt(b);
        }
    }

    public static CraftBlocks read(FriendlyByteBuf buf) {
        BlockState[] palette = new BlockState[buf.readVarInt()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = Block.stateById(buf.readVarInt());
        }
        int[] blocks = new int[buf.readVarInt()];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = buf.readInt();
        }
        return new CraftBlocks(palette, blocks);
    }

    /** Palette as block state IDs, for saving. Not stable across mod sets; fine for a prototype. */
    public int[] paletteIds() {
        return Arrays.stream(palette).mapToInt(Block::getId).toArray();
    }

    public int[] packedBlocks() {
        return blocks.clone();
    }

    public static CraftBlocks fromIds(int[] paletteIds, int[] blocks) {
        BlockState[] palette = Arrays.stream(paletteIds).mapToObj(Block::stateById).toArray(BlockState[]::new);
        return new CraftBlocks(palette, blocks.clone());
    }

    /** Collects blocks at local positions, which must not be negative. */
    public static final class Builder {
        private final Map<BlockState, Integer> palette = new LinkedHashMap<>();
        private int[] blocks = new int[256];
        private int count;

        public void add(int x, int y, int z, BlockState state) {
            if (x < 0 || y < 0 || z < 0 || x >= MAX_SPAN || y >= MAX_SPAN || z >= MAX_SPAN) {
                throw new IllegalArgumentException("A craft may span at most " + MAX_SPAN + " blocks on each axis");
            }
            Integer index = palette.get(state);
            if (index == null) {
                if (palette.size() == MAX_STATES) {
                    throw new IllegalArgumentException("A craft may hold at most " + MAX_STATES + " distinct block states");
                }
                index = palette.size();
                palette.put(state, index);
            }
            if (count == blocks.length) {
                blocks = Arrays.copyOf(blocks, count * 2);
            }
            blocks[count++] = x | y << 8 | z << 16 | index << 24;
        }

        public int count() {
            return count;
        }

        public CraftBlocks build() {
            if (count == 0) {
                throw new IllegalStateException("A craft needs at least one block");
            }
            return new CraftBlocks(palette.keySet().toArray(BlockState[]::new), Arrays.copyOf(blocks, count));
        }
    }
}
