package assy01;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * A machine as other mods commonly write one: standard item, fluid and energy capabilities, no
 * vanilla {@code Container}, progress over time, contents dropped by its own onRemove.
 */
public final class TestMachine extends BaseEntityBlock {
    private static final MapCodec<TestMachine> CODEC = simpleCodec(TestMachine::new);

    public TestMachine(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<TestMachine> codec() {
        return CODEC;
    }

    // A block with an entity is not drawn unless it says it has a model.
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, Assy01.MACHINE_ENTITY.get(), (l, p, s, machine) -> machine.work());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!state.is(now.getBlock()) && level.getBlockEntity(pos) instanceof Entity machine) {
            for (int slot = 0; slot < machine.items.getSlots(); slot++) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), machine.items.getStackInSlot(slot));
            }
        }
        super.onRemove(state, level, pos, now, moving);
    }

    /** Turns one item of slot 0 into one of slot 1 in 50 ticks, for 10 energy and 1 mB a tick. */
    public static final class Entity extends BlockEntity {
        public final ItemStackHandler items = new ItemStackHandler(2) {
            @Override
            protected void onContentsChanged(int slot) {
                setChanged();
            }
        };
        public final FluidTank fluid = new FluidTank(16000);
        public final EnergyStorage energy = new EnergyStorage(100_000, 1000, 1000, 50_000);
        public int progress;

        public Entity(BlockPos pos, BlockState state) {
            super(Assy01.MACHINE_ENTITY.get(), pos, state);
        }

        void work() {
            ItemStack in = items.getStackInSlot(0);
            if (in.isEmpty() || energy.getEnergyStored() < 10 || fluid.getFluidAmount() < 1) {
                return;
            }
            energy.extractEnergy(10, false);
            fluid.drain(1, IFluidHandler.FluidAction.EXECUTE);
            if (++progress == 50) {
                progress = 0;
                items.insertItem(1, items.extractItem(0, 1, false), false);
            }
            setChanged();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.put("items", items.serializeNBT(registries));
            tag.put("fluid", fluid.writeToNBT(registries, new CompoundTag()));
            tag.put("energy", energy.serializeNBT(registries));
            tag.putInt("progress", progress);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            items.deserializeNBT(registries, tag.getCompound("items"));
            fluid.readFromNBT(registries, tag.getCompound("fluid"));
            if (tag.contains("energy")) {
                energy.deserializeNBT(registries, tag.get("energy"));
            }
            progress = tag.getInt("progress");
        }
    }
}
