package assy01.modtest;

import java.util.List;
import net.minecraft.core.BlockPos;

/** One working arrangement of one mod's machines, built the same wherever it is. */
public abstract class Setup {
    public final String mod;
    /** The box of the structure, from the origin. */
    public final BlockPos size;

    Setup(String mod, int x, int y, int z) {
        this.mod = mod;
        this.size = new BlockPos(x, y, z);
    }

    /** Places the blocks. */
    public abstract void place(Build build);

    /** Puts in what the machines work on, once multi-blocks and networks have formed. */
    public abstract void load(Build build);

    /** Refills what runs down, just before the copies are parted. */
    public void topUp(Build build) {}

    /** How many wires its mod keeps outside the blocks. */
    int wires() {
        return 0;
    }

    /** Blocks whose saved data goes on changing while the setup works. */
    abstract List<BlockPos> machines();

    /** Blocks that hold items or fluid by now. */
    abstract List<BlockPos> holders();

    /** Blocks to ask what they hold, once the three copies have been watched. */
    abstract List<BlockPos> asked();

    public static List<Setup> all() {
        return List.of(Mekanism.SETUP, Create.SETUP, Ae2.SETUP, Immersive.SETUP);
    }
}
