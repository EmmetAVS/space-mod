package assy01.modtest;

import assy01.test.Check;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** A fermenter, formed with the hammer and at work, and two connectors joined by a copper wire. */
final class Immersive extends Setup {
    static final Setup SETUP = new Immersive();
    private static final ResourceLocation FERMENTER =
            ResourceLocation.parse("immersiveengineering:multiblocks/fermenter");

    private Immersive() {
        super("immersiveengineering", 12, 5, 6);
    }

    @Override
    public void place(Build b) {
        StructureTemplate template = b.level.getStructureManager().get(FERMENTER).orElseThrow();
        BlockPos at = b.at(0, 1, 0);
        template.placeInWorld(b.level, at, at, new StructurePlaceSettings(), RandomSource.create(1), Block.UPDATE_ALL);
        form(b, at);
        for (int x : new int[] {6, 11}) {
            b.set(x, 0, 2, "minecraft:iron_block");
            b.set(x, 1, 2, "immersiveengineering:connector_lv[facing=down]");
        }
        var coil = b.use(Build.stack("immersiveengineering:wirecoil_copper", 1), b.at(6, 1, 2), Direction.UP);
        b.use(coil, b.at(11, 1, 2), Direction.UP);
    }

    /** As the Engineer's Hammer does, through the multi-block's own method, on whichever block it wants struck. */
    private static void form(Build b, BlockPos at) {
        try {
            Class<?> handler = Class.forName("blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler");
            Object multiblock = handler.getMethod("getByUniqueName", ResourceLocation.class).invoke(null, FERMENTER);
            BlockPos trigger = (BlockPos) multiblock.getClass().getMethod("getTriggerOffset").invoke(multiblock);
            var create = java.util.Arrays.stream(multiblock.getClass().getMethods())
                    .filter(m -> m.getName().equals("createStructure")).findFirst().orElseThrow();
            for (Direction side : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
                if ((boolean) create.invoke(multiblock, b.level, at.offset(trigger), side, b.player)) {
                    return;
                }
            }
            Check.that(false, "the fermenter would not form");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Wherever a part of the multi-block takes what is offered. */
    @Override
    public void load(Build b) {
        int energy = 0;
        int items = 0;
        for (BlockPos pos : BlockPos.betweenClosed(b.at(0, 1, 0), b.at(3, 4, 3))) {
            if (!BuiltInRegistries.BLOCK.getKey(b.level.getBlockState(pos).getBlock()).getNamespace()
                    .equals("immersiveengineering")) {
                continue;
            }
            if (energy == 0) {
                energy = b.charge(pos, 32_000);
            }
            if (items == 0) {
                items = b.insert(pos, Build.stack("minecraft:sugar_cane", 64));
            }
        }
        Check.that(energy > 0 && items > 0, "the fermenter takes energy " + energy + ", items " + items);
    }

    @Override
    public void topUp(Build b) {
        Check.that(b.charge(b.at(1, 2, 1), 32_000) + b.charge(b.at(2, 1, 2), 32_000) + b.charge(b.at(0, 1, 0), 32_000) > 0,
                "the fermenter takes no more energy");
    }

    @Override
    int wires() {
        return 1;
    }

    @Override
    List<BlockPos> machines() {
        return List.of(new BlockPos(1, 2, 1));
    }

    @Override
    List<BlockPos> holders() {
        return List.of(new BlockPos(1, 2, 1));
    }

    @Override
    List<BlockPos> asked() {
        return List.of(new BlockPos(0, 1, 0), new BlockPos(1, 2, 1), new BlockPos(2, 1, 2));
    }
}
