package assy01.modtest;

import assy01.test.Check;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

/** A motor driving a millstone by a cogwheel, a belt carrying ingots, and a fluid tank of 2 x 3 x 2. */
final class Create extends Setup {
    static final Setup SETUP = new Create();

    private Create() {
        super("create", 10, 6, 6);
    }

    @Override
    public void place(Build b) {
        b.set(0, 1, 0, "create:creative_motor[facing=up]");
        b.set(0, 2, 0, "create:cogwheel[axis=y]");
        b.set(1, 2, 0, "create:millstone");
        b.set(0, 4, 3, "create:shaft[axis=z]");
        b.set(4, 4, 3, "create:shaft[axis=z]");
        var belt = b.use(Build.stack("create:belt_connector", 1), b.at(0, 4, 3), Direction.UP);
        b.use(belt, b.at(4, 4, 3), Direction.UP);
        b.set(0, 4, 2, "create:creative_motor[facing=south]");
        for (int x = 7; x <= 8; x++) {
            for (int y = 1; y <= 3; y++) {
                for (int z = 0; z <= 1; z++) {
                    b.set(x, y, z, "create:fluid_tank");
                }
            }
        }
    }

    @Override
    public void load(Build b) {
        Check.that(b.level.getBlockState(b.at(2, 4, 3)).getBlock().builtInRegistryHolder().key().location().getPath()
                .equals("belt"), "no belt was made: " + b.level.getBlockState(b.at(2, 4, 3)));
        Check.that(b.insert(b.at(1, 2, 0), Build.stack("minecraft:wheat", 32)) == 32, "the millstone takes no wheat");
        Check.that(b.insert(b.at(2, 4, 3), Build.stack("minecraft:iron_ingot", 16)) > 0, "the belt takes nothing");
        Check.that(b.fill(b.at(7, 1, 0), new FluidStack(Fluids.WATER, 40_000)) > 0, "the tank takes no water");
    }

    @Override
    List<BlockPos> machines() {
        return List.of(new BlockPos(1, 2, 0), new BlockPos(0, 4, 3));
    }

    @Override
    List<BlockPos> holders() {
        return List.of(new BlockPos(1, 2, 0), new BlockPos(0, 4, 3), new BlockPos(7, 1, 0));
    }

    @Override
    List<BlockPos> asked() {
        return List.of(new BlockPos(1, 2, 0), new BlockPos(0, 4, 3), new BlockPos(2, 4, 3), new BlockPos(7, 1, 0), new BlockPos(8, 3, 1));
    }
}
