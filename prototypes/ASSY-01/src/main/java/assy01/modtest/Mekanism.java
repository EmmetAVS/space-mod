package assy01.modtest;

import assy01.test.Check;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

/** An enrichment chamber fed through a cable from an energy cube, and a dynamic tank of 3 x 3 x 3 with water. */
final class Mekanism extends Setup {
    static final Setup SETUP = new Mekanism();

    private Mekanism() {
        super("mekanism", 8, 5, 3);
    }

    @Override
    public void place(Build b) {
        for (int x = 0; x < 3; x++) {
            b.set(x, 0, 0, "minecraft:stone");
        }
        b.set(0, 1, 0, "mekanism:basic_energy_cube[facing=east]");
        b.set(1, 1, 0, "mekanism:basic_universal_cable");
        b.set(2, 1, 0, "mekanism:enrichment_chamber[facing=south]");
        for (int x = 5; x <= 7; x++) {
            for (int y = 1; y <= 3; y++) {
                for (int z = 0; z <= 2; z++) {
                    if (!(x == 6 && y == 2 && z == 1)) {
                        b.set(x, y, z, x == 5 && y == 2 && z == 1 ? "mekanism:dynamic_valve" : "mekanism:dynamic_tank");
                    }
                }
            }
        }
    }

    @Override
    public void load(Build b) {
        Check.that(b.charge(b.at(0, 1, 0), 1_000_000) > 0, "the energy cube takes no energy");
        Check.that(b.insert(b.at(2, 1, 0), Build.stack("minecraft:raw_iron", 48)) == 48, "the chamber takes no iron");
        Check.that(b.fill(b.at(5, 2, 1), new FluidStack(Fluids.WATER, 20_000)) > 0, "the tank did not form");
    }

    @Override
    List<BlockPos> machines() {
        return List.of(new BlockPos(2, 1, 0));
    }

    @Override
    List<BlockPos> holders() {
        return List.of(new BlockPos(2, 1, 0));
    }

    @Override
    List<BlockPos> asked() {
        return List.of(new BlockPos(0, 1, 0), new BlockPos(2, 1, 0), new BlockPos(5, 2, 1));
    }
}
