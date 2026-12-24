package assy01.mods;

import assy01.Checks;
import java.lang.reflect.InvocationTargetException;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * The mods' multi-block objects: machines that are one thing in several blocks, where breaking a part
 * takes down the whole. Part of one must not be taken: what stayed behind would still drop all of it.
 * (Tanks and the like, which are only separate blocks that found each other, are not meant.)
 */
final class Multiblocks {
    private static final String IE = "blusunrize.immersiveengineering.api.multiblocks.blocks.";
    private static final String MEKANISM = "mekanism.common.tile.TileEntityBoundingBlock";
    private static final String CREATE = "com.simibubi.create.content.kinetics.waterwheel.WaterWheelStructuralBlock";

    private static final Class<?> IE_PART = find("immersiveengineering", IE + "logic.IMultiblockBE");
    private static final Class<?> MEKANISM_PART = find("mekanism", MEKANISM);
    private static final Class<?> CREATE_PART = find("create", CREATE);

    static void refusals(ServerLevel level, Set<BlockPos> chosen, Set<String> into) {
        if (IE_PART == null && MEKANISM_PART == null && CREATE_PART == null) {
            return;
        }
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        for (BlockPos pos : chosen) {
            // Every part, and every block that has parts, is one of these.
            BlockState state = level.getBlockState(pos);
            if (!state.hasBlockEntity() && (CREATE_PART == null || !CREATE_PART.isInstance(state.getBlock()))) {
                continue;
            }
            Object whole = whole(level, pos);
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        near.setWithOffset(pos, x, y, z);
                        if (!chosen.contains(near) && !level.getBlockState(near).isAir()
                                && whole.equals(whole(level, near.immutable()))) {
                            into.add("only part of a " + Checks.name(state) + " at " + pos.toShortString());
                            return;
                        }
                    }
                }
            }
        }
    }

    /** The same for all blocks of one object; a block that is no part of anything stands for itself. */
    private static Object whole(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockEntity entity = level.getBlockEntity(pos);
        if (MEKANISM_PART != null && MEKANISM_PART.isInstance(entity)) {
            return call(MEKANISM_PART, "getMainPos", entity);
        }
        if (CREATE_PART != null && CREATE_PART.isInstance(state.getBlock())) {
            return call(CREATE_PART, "getMaster", null, level, pos, state);
        }
        if (IE_PART != null && IE_PART.isInstance(entity)) {
            Object context = call(find("immersiveengineering", IE + "env.IMultiblockBEHelper"), "getContext",
                    call(IE_PART, "getHelper", entity));
            if (context != null) {
                Object in = call(find("immersiveengineering", IE + "env.IMultiblockContext"), "getLevel", context);
                return "immersiveengineering " + call(find("immersiveengineering", IE + "env.IMultiblockLevel"),
                        "getAbsoluteOrigin", in);
            }
        }
        return pos;
    }

    private static Class<?> find(String mod, String name) {
        if (!ModList.get().isLoaded(mod)) {
            return null;
        }
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Class<?> type, String name, Object on, Object... arguments) {
        for (var method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == arguments.length) {
                try {
                    return method.invoke(on, arguments);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new IllegalStateException(name + " failed", e);
                }
            }
        }
        throw new IllegalStateException("no method " + name + " on " + type.getName());
    }

    private Multiblocks() {}
}
