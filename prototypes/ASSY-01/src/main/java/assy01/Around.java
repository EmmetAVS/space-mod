package assy01;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * After an operation, the blocks next to the changed ones are told, as when a player breaks or places
 * there. The changed blocks themselves are not.
 */
final class Around {
    static void update(ServerLevel level, Contents contents) {
        update(level, contents.cells().stream().map(cell -> contents.origin().offset(cell.local())).toList());
    }

    static void update(ServerLevel level, Collection<BlockPos> changed) {
        Set<BlockPos> own = new HashSet<>(changed);
        for (BlockPos pos : changed) {
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (own.contains(next)) {
                    continue;
                }
                level.neighborShapeChanged(direction.getOpposite(), state, next, pos, Block.UPDATE_ALL, 512);
                level.neighborChanged(next, state.getBlock(), pos);
            }
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    private Around() {}
}
