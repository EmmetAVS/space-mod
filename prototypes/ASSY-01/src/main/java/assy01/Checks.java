package assy01;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Why a chosen structure cannot be assembled. Looks only at positions and states. */
public final class Checks {
    /** Loaded so far that its blocks and entities are there and its pending ticks can be read. */
    public static boolean loaded(ServerLevel level, int x, int z) {
        long chunk = ChunkPos.asLong(x, z);
        return level.getChunkSource().isPositionTicking(chunk) && level.areEntitiesLoaded(chunk);
    }

    /** One line for each reason; empty if the structure can be assembled. */
    public static List<String> assembly(ServerLevel level, Collection<BlockPos> positions) {
        List<String> out = new ArrayList<>();
        if (positions.size() > Choice.LIMIT) {
            return List.of("too large: " + positions.size() + " blocks, the limit is " + Choice.LIMIT);
        }
        for (ChunkPos chunk : Mover.chunks(positions)) {
            if (!loaded(level, chunk.x, chunk.z)) {
                return List.of("not fully loaded: chunk " + chunk.x + ", " + chunk.z);
            }
        }
        Set<BlockPos> chosen = new HashSet<>(positions);
        chosen.removeIf(pos -> level.getBlockState(pos).isAir());
        if (chosen.isEmpty()) {
            return List.of("empty: there is no block to take");
        }
        Set<String> unbreakable = new LinkedHashSet<>();
        Set<String> parts = new LinkedHashSet<>();
        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.getDestroySpeed(level, pos) < 0) {
                unbreakable.add(name(state) + " at " + pos.toShortString() + " cannot be broken by hand");
            }
            BlockPos other = otherPart(state, pos);
            if (other != null && !chosen.contains(other)) {
                parts.add("only part of a " + name(state) + " at " + pos.toShortString());
            }
        }
        assy01.mods.Modded.refusals(level, chosen, parts);
        out.addAll(unbreakable.stream().limit(5).toList());
        out.addAll(parts.stream().limit(5).toList());
        return out;
    }

    /** The other half of a two-part vanilla block, or null. */
    public static BlockPos otherPart(BlockState state, BlockPos pos) {
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof DoublePlantBlock) {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            return half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        if (state.getBlock() instanceof BedBlock) {
            return pos.relative(BedBlock.getConnectedDirection(state));
        }
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        if (state.getBlock() instanceof PistonBaseBlock && state.getValue(PistonBaseBlock.EXTENDED)) {
            return pos.relative(state.getValue(PistonBaseBlock.FACING));
        }
        if (state.getBlock() instanceof PistonHeadBlock) {
            Direction facing = state.getValue(PistonHeadBlock.FACING);
            return pos.relative(facing.getOpposite());
        }
        return null;
    }

    public static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private Checks() {}
}
