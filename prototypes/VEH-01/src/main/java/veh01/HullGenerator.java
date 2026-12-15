package veh01;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Makes test hulls of an exact block count: a hollow iron box with a band of glass at eye level,
 * a large front window, four seats in a clear cockpit at the front (+z) end, and floor layers
 * filling the rest of the inside from the bottom until the count is reached.
 */
public final class HullGenerator {
    /** Interior blocks along z kept clear at the front. */
    private static final int COCKPIT = 4;
    private static final int EYE_Y = 3;

    private HullGenerator() {}

    /** The supported block counts with their width, height and length. */
    public static int[] dimensions(int count) {
        return switch (count) {
            case 200 -> new int[] {5, 5, 10};
            case 2000 -> new int[] {11, 11, 40};
            case 10000 -> new int[] {25, 25, 60};
            case 50000 -> new int[] {50, 50, 150};
            default -> throw new IllegalArgumentException("Sizes are 200, 2000, 10000 and 50000");
        };
    }

    /** Local position to block state, exactly {@code count} entries. */
    public static Map<BlockPos, BlockState> hull(int count) {
        int[] d = dimensions(count);
        int w = d[0];
        int h = d[1];
        int l = d[2];
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        int frontTop = Math.min(h - 2, 6);
        for (int y = 0; y < h; y++) {
            for (int z = 0; z < l; z++) {
                for (int x = 0; x < w; x++) {
                    boolean side = x == 0 || x == w - 1;
                    boolean end = z == 0 || z == l - 1;
                    if (!side && !end && y != 0 && y != h - 1) {
                        continue;
                    }
                    BlockState state = Blocks.IRON_BLOCK.defaultBlockState();
                    boolean corner = side && end;
                    boolean wall = (side || end) && y != 0 && y != h - 1 && !corner;
                    if (wall && z == l - 1 && y >= 2 && y <= frontTop) {
                        // The lowest row is stained, so that a translucent layer is exercised.
                        state = y == 2 ? Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState()
                                : Blocks.GLASS.defaultBlockState();
                    } else if (wall && y == EYE_Y) {
                        state = Blocks.GLASS.defaultBlockState();
                    }
                    blocks.put(new BlockPos(x, y, z), state);
                }
            }
        }
        int middle = w / 2;
        int front = l - 2;
        seat(blocks, middle, front);
        seat(blocks, 1, front - 1);
        seat(blocks, w - 2, front - 1);
        seat(blocks, middle, front - 2);

        for (int y = 1; y < h - 1 && blocks.size() < count; y++) {
            for (int z = 1; z < l - 1 - COCKPIT && blocks.size() < count; z++) {
                for (int x = 1; x < w - 1 && blocks.size() < count; x++) {
                    blocks.put(new BlockPos(x, y, z), Blocks.IRON_BLOCK.defaultBlockState());
                }
            }
        }
        if (blocks.size() != count) {
            throw new IllegalStateException("Hull of " + count + " has " + blocks.size() + " blocks");
        }
        return blocks;
    }

    /** A stair on a gold block, its back to the rear so that the rider faces forward. */
    private static void seat(Map<BlockPos, BlockState> blocks, int x, int z) {
        blocks.put(new BlockPos(x, 1, z), Blocks.GOLD_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(x, 2, z), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
    }
}
