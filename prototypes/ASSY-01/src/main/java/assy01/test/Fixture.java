package assy01.test;

import assy01.TestMachine;

import assy01.Assy01;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** A platform carrying one of each kind of block that is awkward to move. */
public final class Fixture {
    public static final int SIZE = 14;

    private final ServerLevel level;
    private final BlockPos origin;

    private Fixture(ServerLevel level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    public static BoundingBox build(ServerLevel level, BlockPos origin) {
        new Fixture(level, origin).build();
        return BoundingBox.fromCorners(origin, origin.offset(SIZE - 1, 3, SIZE - 1));
    }

    private void set(int x, int y, int z, BlockState state) {
        level.setBlock(origin.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private void set(int x, int z, Block block) {
        set(x, 1, z, block.defaultBlockState());
    }

    private void fill(int x, int z, int first, ItemStack... stacks) {
        Container container = (Container) level.getBlockEntity(origin.offset(x, 1, z));
        for (int i = 0; i < stacks.length; i++) {
            container.setItem(first + i, stacks[i]);
        }
    }

    private static ItemStack of(net.minecraft.world.level.ItemLike item, int count) {
        return new ItemStack(item, count);
    }

    private static ItemStack book() {
        ItemStack book = of(Items.WRITABLE_BOOK, 1);
        book.set(net.minecraft.core.component.DataComponents.WRITABLE_BOOK_CONTENT, new net.minecraft.world.item.component.WritableBookContent(
                List.of(net.minecraft.server.network.Filterable.passThrough("page"))));
        return book;
    }

    private void build() {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                set(x, 0, z, Blocks.STONE.defaultBlockState());
            }
        }
        set(0, 0, Blocks.CHEST);
        ItemStack named = of(Items.DIAMOND_SWORD, 1);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("kept"));
        named.setDamageValue(7);
        fill(0, 0, 0, of(Items.DIAMOND, 64), named, of(Items.WATER_BUCKET, 1));
        set(2, 1, 0, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT));
        set(3, 1, 0, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT));
        fill(2, 0, 3, of(Items.GOLD_INGOT, 32));
        fill(3, 0, 5, of(Items.EMERALD, 16));
        set(5, 0, Blocks.FURNACE);
        fill(5, 0, 0, of(Items.RAW_IRON, 20), of(Items.COAL, 5));
        set(7, 0, Blocks.HOPPER);
        fill(7, 0, 0, of(Items.COBBLESTONE, 10));
        // A chest above, so that the hopper is passing items on while the structure is taken.
        set(7, 2, 0, Blocks.CHEST.defaultBlockState());
        ((Container) level.getBlockEntity(origin.offset(7, 2, 0))).setItem(0, of(Items.IRON_NUGGET, 40));
        set(9, 1, 0, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.HAS_BOOK, true));
        ((LecternBlockEntity) level.getBlockEntity(origin.offset(9, 1, 0))).setBook(book());
        set(11, 0, Blocks.JUKEBOX);
        fill(11, 0, 0, of(Items.MUSIC_DISC_CAT, 1));
        set(0, 2, Blocks.CAMPFIRE);
        ((CampfireBlockEntity) level.getBlockEntity(origin.offset(0, 1, 2))).placeFood(null, of(Items.BEEF, 1), 600);
        set(2, 2, Blocks.CHISELED_BOOKSHELF);
        fill(2, 2, 0, of(Items.BOOK, 1), of(Items.ENCHANTED_BOOK, 1));
        set(4, 2, Blocks.DECORATED_POT);
        fill(4, 2, 0, of(Items.STICK, 9));
        set(6, 2, Blocks.BREWING_STAND);
        fill(6, 2, 0, of(Items.POTION, 1));
        set(8, 2, Blocks.SHULKER_BOX);
        fill(8, 2, 0, of(Items.NETHERITE_INGOT, 4));
        set(10, 1, 2, Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION, FrontAndTop.NORTH_UP));
        fill(10, 2, 0, of(Items.OAK_PLANKS, 3));
        set(12, 2, Blocks.BARREL);
        fill(12, 2, 0, of(Items.APPLE, 12));
        // An extended piston, its head stored before and after its base in the sweep order (x fastest, then y).
        set(0, 1, 4, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)
                .setValue(BlockStateProperties.EXTENDED, true));
        set(0, 2, 4, Blocks.PISTON_HEAD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        set(1, 4, Blocks.REDSTONE_BLOCK);
        set(3, 1, 4, Blocks.PISTON_HEAD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        set(4, 1, 4, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST)
                .setValue(BlockStateProperties.EXTENDED, true));
        set(5, 4, Blocks.REDSTONE_BLOCK);
        set(7, 4, Blocks.OAK_DOOR);
        set(7, 2, 4, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        set(9, 4, Blocks.RED_BED);
        set(9, 1, 3, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD));
        set(12, 4, Blocks.STONE);
        set(11, 1, 4, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        set(13, 1, 4, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        set(0, 1, 7, Blocks.STONE_BUTTON.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
        set(2, 7, Blocks.REDSTONE_BLOCK);
        set(3, 1, 7, Blocks.REPEATER.defaultBlockState().setValue(DiodeBlock.FACING, Direction.WEST)
                .setValue(DiodeBlock.POWERED, true).setValue(RepeaterBlock.DELAY, 4));
        set(4, 1, 7, Blocks.REDSTONE_WIRE.defaultBlockState().setValue(RedStoneWireBlock.POWER, 15)
                .setValue(RedStoneWireBlock.WEST, RedstoneSide.SIDE).setValue(RedStoneWireBlock.EAST, RedstoneSide.SIDE));
        set(5, 1, 7, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true));
        set(7, 7, Blocks.RAIL);
        set(9, 7, Blocks.REDSTONE_TORCH);
        set(11, 7, Blocks.OAK_SIGN);
        SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(origin.offset(11, 1, 7));
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("hull 1")), true);
        set(0, 1, 9, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true));
        for (int x = 2; x <= 6; x += 4) {
            set(x, 1, 9, Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.ATTACHED, true)
                    .setValue(TripWireHookBlock.FACING, x == 2 ? Direction.EAST : Direction.WEST));
        }
        for (int x = 3; x <= 5; x++) {
            set(x, 1, 9, Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.ATTACHED, true)
                    .setValue(TripWireBlock.EAST, true).setValue(TripWireBlock.WEST, true));
        }
        set(1, 9, Blocks.STONE);
        set(7, 9, Blocks.STONE);
        set(9, 9, Blocks.OBSERVER);
        set(11, 1, 9, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 2));
        set(0, 11, Blocks.SAND);
        set(2, 11, Blocks.TNT);
        set(4, 1, 11, Blocks.COMPARATOR.defaultBlockState().setValue(DiodeBlock.FACING, Direction.EAST));
        set(5, 11, Blocks.CHEST);
        fill(5, 11, 0, of(Items.DIRT, 64), of(Items.DIRT, 64), of(Items.DIRT, 64), of(Items.DIRT, 64));
        set(7, 11, Blocks.BEEHIVE);
        set(9, 11, Blocks.PLAYER_HEAD);
        set(11, 11, Assy01.MACHINE.get());
        TestMachine.Entity machine = (TestMachine.Entity) level.getBlockEntity(origin.offset(11, 1, 11));
        machine.items.setStackInSlot(0, of(Items.COPPER_INGOT, 30));
        machine.fluid.fill(new FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 5000),
                IFluidHandler.FluidAction.EXECUTE);
        // Not part of the structure: a torch hanging on its edge.
        level.setBlock(origin.offset(-1, 0, 6), Blocks.WALL_TORCH.defaultBlockState()
                .setValue(WallTorchBlock.FACING, Direction.WEST), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Presses the button, which leaves a scheduled tick to release it 20 ticks later. */
    public static void press(ServerLevel level, BlockPos origin) {
        BlockPos button = origin.offset(0, 1, 7);
        ((ButtonBlock) Blocks.STONE_BUTTON).press(level.getBlockState(button), level, button, null);
    }
}
