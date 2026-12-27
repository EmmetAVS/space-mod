package assy01;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The world as it would be with these blocks in it, for asking whether each can stay. Only reads: the
 * interface's own methods run against this view, the rest goes to the world.
 */
public final class Overlay {
    private final LevelReader view;

    public Overlay(ServerLevel level, Map<BlockPos, BlockState> states) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (args != null && args.length == 1 && args[0] instanceof BlockPos pos) {
                BlockState state = states.get(pos);
                if (method.getName().equals("getBlockState")) {
                    return state != null ? state : level.getBlockState(pos);
                }
                if (method.getName().equals("getFluidState")) {
                    return state != null ? state.getFluidState() : level.getFluidState(pos);
                }
                if (method.getName().equals("getBlockEntity") && state != null) {
                    return null;
                }
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            return method.invoke(level, args);
        };
        view = (LevelReader) Proxy.newProxyInstance(Overlay.class.getClassLoader(), new Class<?>[] {LevelReader.class},
                handler);
    }

    public boolean canSurvive(BlockState state, BlockPos pos) {
        try {
            return state.isAir() || state.canSurvive(view, pos);
        } catch (RuntimeException e) {
            // A block that insists on the real world stays: it keeps its data, which is what counts.
            Operation.LOG.warn("cannot tell whether {} can stay at {}", state, pos.toShortString(), e);
            return true;
        }
    }
}
