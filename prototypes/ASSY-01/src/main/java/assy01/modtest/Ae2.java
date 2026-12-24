package assy01.modtest;

import assy01.test.Check;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** A powered network: energy cell, controller, cable, interface, and a drive whose storage cell holds items. */
final class Ae2 extends Setup {
    static final Setup SETUP = new Ae2();

    private Ae2() {
        super("ae2", 4, 4, 1);
    }

    @Override
    public void place(Build b) {
        b.set(0, 1, 0, "ae2:creative_energy_cell");
        b.set(1, 1, 0, "ae2:drive");
        b.set(2, 1, 0, "ae2:interface");
        b.set(0, 2, 0, "ae2:controller");
        b.use(Build.stack("ae2:fluix_glass_cable", 1), b.at(2, 1, 0), Direction.UP);
        b.use(Build.stack("ae2:export_bus", 1), b.at(2, 2, 0), Direction.EAST);
    }

    @Override
    public void load(Build b) {
        Check.that(b.insert(b.at(1, 1, 0), Build.stack("ae2:item_storage_cell_1k", 1)) == 1, "the drive takes no cell");
        Check.that(b.insert(b.at(2, 1, 0), Build.stack("minecraft:diamond", 64)) == 64, "the network takes no diamonds");
    }

    @Override
    List<BlockPos> machines() {
        return List.of();
    }

    @Override
    List<BlockPos> holders() {
        return List.of(new BlockPos(1, 1, 0));
    }

    @Override
    List<BlockPos> asked() {
        return List.of(new BlockPos(1, 1, 0), new BlockPos(2, 1, 0));
    }
}
