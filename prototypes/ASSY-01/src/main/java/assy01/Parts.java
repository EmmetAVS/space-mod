package assy01;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Two-part blocks, and what a block is worth as items. */
final class Parts {
    /** The other half a door, bed or tall plant needs; null for every other block. */
    static BlockPos other(BlockState state, BlockPos pos) {
        Block block = state.getBlock();
        return block instanceof DoorBlock || block instanceof DoublePlantBlock || block instanceof BedBlock
                ? Checks.otherPart(state, pos) : null;
    }

    /** Whether {@code found} is the other half of {@code state}. */
    static boolean matches(BlockState state, BlockState found) {
        if (found == null || !found.is(state.getBlock())) {
            return false;
        }
        if (state.getBlock() instanceof BedBlock) {
            return found.getValue(BedBlock.PART) != state.getValue(BedBlock.PART)
                    && found.getValue(BedBlock.FACING) == state.getValue(BedBlock.FACING);
        }
        return found.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)
                != state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
    }

    /** The single form of a double chest half that has lost its partner; null if nothing is to change. */
    static BlockState single(BlockState state, BlockPos pos, Map<BlockPos, BlockState> states) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        BlockState found = states.get(Checks.otherPart(state, pos));
        boolean paired = found != null && found.is(state.getBlock())
                && found.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)
                && found.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite();
        return paired ? null : state.setValue(ChestBlock.TYPE, ChestType.SINGLE);
    }

    /**
     * The block as items: as many as it was made of, carrying the block's data. Nothing for blocks
     * that have no item, such as fire.
     */
    static List<ItemStack> items(ServerLevel level, BlockPos pos, BlockState state, CompoundTag data) {
        List<ItemStack> out = new ArrayList<>();
        Block block = state.getBlock();
        if (block instanceof FlowerPotBlock pot && pot.getPotted() != net.minecraft.world.level.block.Blocks.AIR) {
            out.add(new ItemStack(Items.FLOWER_POT));
            out.add(new ItemStack(pot.getPotted()));
            return out;
        }
        if (block instanceof CandleCakeBlock) {
            out.add(new ItemStack(Items.CAKE));
            out.add(new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(
                    BuiltInRegistries.BLOCK.getKey(block).getPath().replace("_cake", "")))));
            return out;
        }
        if (block.asItem() == Items.AIR) {
            // A kelp stalk or an attached stem has no item of its own: what picking it gives. Fire and the
            // like give nothing, and a piston's head is part of its base.
            ItemStack picked = block instanceof PistonHeadBlock ? ItemStack.EMPTY
                    : block.getCloneItemStack(level, pos, state);
            if (!picked.isEmpty()) {
                out.add(picked);
            }
            return out;
        }
        int count = 1;
        if (state.hasProperty(BlockStateProperties.CANDLES)) {
            count = state.getValue(BlockStateProperties.CANDLES);
        } else if (state.hasProperty(BlockStateProperties.PICKLES)) {
            count = state.getValue(BlockStateProperties.PICKLES);
        } else if (state.hasProperty(BlockStateProperties.EGGS)) {
            count = state.getValue(BlockStateProperties.EGGS);
        } else if (state.hasProperty(BlockStateProperties.LAYERS)) {
            count = state.getValue(BlockStateProperties.LAYERS);
        } else if (state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            count = 2;
        }
        ItemStack stack = new ItemStack(block.asItem(), count);
        if (data != null) {
            BlockEntity entity = BlockEntity.loadStatic(pos, state, data.copy(), level.registryAccess());
            if (entity != null) {
                entity.saveToItem(stack, level.registryAccess());
            }
        }
        out.add(stack);
        return out;
    }

    private Parts() {}
}
