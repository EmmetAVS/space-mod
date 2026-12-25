package assy01.modtest;

import assy01.test.Check;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Building another mod's machines from outside: block names, item use and the standard capabilities. */
public final class Build {
    final ServerLevel level;
    final BlockPos origin;
    final ServerPlayer player;

    public Build(ServerLevel level, BlockPos origin, ServerPlayer player) {
        this.level = level;
        this.origin = origin;
        this.player = player;
    }

    BlockPos at(int x, int y, int z) {
        return origin.offset(x, y, z);
    }

    static BlockState state(ServerLevel level, String text) {
        try {
            return BlockStateParser.parseForBlock(level.holderLookup(Registries.BLOCK), text, false).blockState();
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(text, e);
        }
    }

    /** Places the block as the game does when a player places it, without a player's choice of direction. */
    BlockPos set(int x, int y, int z, String block) {
        BlockPos pos = at(x, y, z);
        BlockState state = state(level, block);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        ItemStack as = new ItemStack(state.getBlock());
        // As placing the item does: Mekanism keeps a new machine's side settings on the item.
        var entity = level.getBlockEntity(pos);
        if (entity != null) {
            entity.applyComponentsFromItemStack(as);
        }
        // No placer: a test server cannot look up a stand-in's name, which Mekanism's ownership asks for.
        state.getBlock().setPlacedBy(level, pos, state, null, as);
        return pos;
    }

    static Item item(String id) {
        ResourceLocation key = ResourceLocation.parse(id);
        Check.that(BuiltInRegistries.ITEM.containsKey(key), "no item " + id);
        return BuiltInRegistries.ITEM.get(key);
    }

    static ItemStack stack(String id, int count) {
        return new ItemStack(item(id), count);
    }

    /** The player uses the held item on a face of a block, as with the right mouse button. */
    ItemStack use(ItemStack held, BlockPos pos, Direction face) {
        player.teleportTo(level, pos.getX() + 0.5 + 2 * face.getStepX(), pos.getY() + 0.5 + 2 * face.getStepY(),
                pos.getZ() + 0.5 + 2 * face.getStepZ(), 0, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        // The stand-in is not ticked, so an item's waiting time would never run out.
        player.getCooldowns().removeCooldown(held.getItem());
        Vec3 point = Vec3.atCenterOf(pos).add(0.5 * face.getStepX(), 0.5 * face.getStepY(), 0.5 * face.getStepZ());
        player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND,
                new BlockHitResult(point, face, pos, false));
        return player.getItemInHand(InteractionHand.MAIN_HAND);
    }

    /** Every side the block offers the handler on, and none. */
    private <T> List<T> handlers(net.neoforged.neoforge.capabilities.BlockCapability<T, Direction> what, BlockPos pos) {
        List<T> out = new ArrayList<>();
        T none = level.getCapability(what, pos, null);
        if (none != null) {
            out.add(none);
        }
        for (Direction side : Direction.values()) {
            T found = level.getCapability(what, pos, side);
            if (found != null) {
                out.add(found);
            }
        }
        return out;
    }

    /** @return how many were taken */
    int insert(BlockPos pos, ItemStack stack) {
        ItemStack left = stack.copy();
        for (IItemHandler handler : handlers(Capabilities.ItemHandler.BLOCK, pos)) {
            left = ItemHandlerHelper.insertItemStacked(handler, left, false);
            if (left.isEmpty()) {
                break;
            }
        }
        return stack.getCount() - left.getCount();
    }

    public int fill(BlockPos pos, FluidStack fluid) {
        for (IFluidHandler handler : handlers(Capabilities.FluidHandler.BLOCK, pos)) {
            int taken = handler.fill(fluid.copy(), IFluidHandler.FluidAction.EXECUTE);
            if (taken > 0) {
                return taken;
            }
        }
        return 0;
    }

    /** What the block says it holds, to anything that asks it. */
    public String holds(BlockPos pos) {
        var out = new java.util.TreeSet<String>();
        for (IItemHandler handler : handlers(Capabilities.ItemHandler.BLOCK, pos)) {
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack stack = handler.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    out.add("slot " + i + ": " + stack.getCount() + " " + stack.getItem());
                }
            }
        }
        for (IFluidHandler handler : handlers(Capabilities.FluidHandler.BLOCK, pos)) {
            for (int i = 0; i < handler.getTanks(); i++) {
                FluidStack fluid = handler.getFluidInTank(i);
                if (!fluid.isEmpty()) {
                    out.add("tank " + i + ": " + fluid.getAmount() + " "
                            + BuiltInRegistries.FLUID.getKey(fluid.getFluid()));
                }
            }
        }
        for (IEnergyStorage handler : handlers(Capabilities.EnergyStorage.BLOCK, pos)) {
            out.add("energy " + handler.getEnergyStored());
        }
        return out.toString();
    }

    int charge(BlockPos pos, int energy) {
        int total = 0;
        for (IEnergyStorage handler : handlers(Capabilities.EnergyStorage.BLOCK, pos)) {
            total += handler.receiveEnergy(energy - total, false);
            if (total >= energy) {
                break;
            }
        }
        return total;
    }

    /** An Immersive Engineering wire from a relay here to a connector {@code east} blocks on. */
    public void wire(int east) {
        set(0, 0, 0, "immersiveengineering:connector_lv_relay[facing=down]");
        set(east, 0, 0, "immersiveengineering:connector_lv[facing=down]");
        ItemStack coil = use(stack("immersiveengineering:wirecoil_copper", 1), at(0, 0, 0), Direction.UP);
        use(coil, at(east, 0, 0), Direction.UP);
    }
}
