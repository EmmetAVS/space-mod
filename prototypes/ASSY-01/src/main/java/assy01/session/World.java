package assy01.session;

import assy01.Checks;
import assy01.Chunks;
import assy01.Crafts;
import assy01.HeldCraft;
import assy01.census.Census;
import assy01.modtest.Build;
import assy01.modtest.Setup;
import assy01.test.Fixture;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.fml.ModList;

/** What the session builds and counts. The ground is the flat world's, its surface below y = -60. */
final class World {
    static final int GROUND = -60;
    static final BlockPos HOME = new BlockPos(0, GROUND, 0);
    /** The deck under everything, and the height the assembly box reaches. */
    static final BoundingBox DECK = BoundingBox.fromCorners(HOME, HOME.offset(34, 12, 22));
    /** The fixture's first chest, which the panel marks. */
    static final BlockPos CHEST = HOME.offset(1, 2, 1);
    static final BlockPos TOWER = new BlockPos(0, GROUND, 60);
    /** The floor's near left corner of the cabin to walk on; its porch reaches two blocks before it. */
    static final BlockPos CABIN = new BlockPos(40, GROUND, 58);

    private static final GameProfile BUILDER =
            new GameProfile(UUID.nameUUIDFromBytes("builder".getBytes()), "builder");

    /** Everything the session uses, to clear and to keep loaded. */
    private static final BoundingBox ALL = BoundingBox.fromCorners(new BlockPos(-8, GROUND, -16),
            new BlockPos(103, GROUND + 40, 79));

    static List<ChunkPos> chunks() {
        return ChunkPos.rangeClosed(new ChunkPos(ALL.minX() >> 4, ALL.minZ() >> 4),
                new ChunkPos(ALL.maxX() >> 4, ALL.maxZ() >> 4)).toList();
    }

    static void load(ServerLevel level) {
        chunks().forEach(c -> level.setChunkForced(c.x, c.z, true));
        Chunks.ready(level, chunks());
    }

    /** Throws away every craft and block of the session, leaving the bare ground. */
    static void clear(ServerLevel level) {
        Crafts crafts = Crafts.of(level.getServer());
        List.copyOf(crafts.all()).forEach(crafts::discard);
        for (BlockPos pos : BlockPos.betweenClosed(ALL.minX(), ALL.minY(), ALL.minZ(), ALL.maxX(), ALL.maxY(),
                ALL.maxZ())) {
            if (!level.getBlockState(pos).isAir()) {
                if (level.getBlockEntity(pos) != null) {
                    level.removeBlockEntity(pos);
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        discardItems(level);
    }

    static void discardItems(ServerLevel level) {
        level.getEntitiesOfClass(ItemEntity.class, AABB.of(ALL)).forEach(ItemEntity::discard);
    }

    /** The deck, the vanilla structure and one setup of each mod that is there. */
    static List<Runnable> build(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(HOME, HOME.offset(34, 0, 22))) {
            level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        Fixture.build(level, HOME.offset(1, 1, 1));
        List<Runnable> loads = new ArrayList<>();
        for (Setup setup : Setup.all()) {
            if (!ModList.get().isLoaded(setup.mod)) {
                continue;
            }
            BlockPos at = switch (setup.mod) {
                case "mekanism" -> HOME.offset(17, 1, 1);
                // All of these begin one block above their origin, or stand on stone at it.
                case "create" -> HOME.offset(17, 0, 7);
                case "ae2" -> HOME.offset(29, 0, 1);
                default -> HOME.offset(17, 0, 15);
            };
            Build build = new Build(level, at, FakePlayerFactory.get(level, BUILDER));
            setup.place(build);
            if (setup.mod.equals("mekanism")) {
                // The tank is built a block up; give it something to stand on.
                for (BlockPos pos : BlockPos.betweenClosed(at.offset(5, 0, 0), at.offset(7, 0, 2))) {
                    level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            loads.add(() -> setup.load(build));
        }
        return loads;
    }

    /** A short hollow tower with a chest in it, which the session lets fall. */
    static void buildTower(ServerLevel level) {
        for (int y = 0; y < 9; y++) {
            for (int x = 0; x < 3; x++) {
                for (int z = 0; z < 3; z++) {
                    // A hollow, and a hole in the wall that is on top of the chest once the tower lies.
                    BlockState state = x == 1 && z == 1 && y > 0 && y < 8 || x == 0 && z == 1 && y == 1 ? null
                            : y % 4 == 0 ? Blocks.SMOOTH_STONE.defaultBlockState()
                                    : Blocks.IRON_BLOCK.defaultBlockState();
                    if (state != null) {
                        level.setBlock(TOWER.offset(x, y, z), state, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        level.setBlock(TOWER.offset(1, 1, 1), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,
                Direction.SOUTH), Block.UPDATE_CLIENTS);
    }

    /**
     * A cabin to walk on and in: a porch and a door, glass windows, a slab, a chest, and stairs through a
     * hole in the roof.
     */
    static void buildCabin(ServerLevel level) {
        for (int x = 0; x <= 8; x++) {
            for (int z = -2; z <= 10; z++) {
                set(level, x, 0, z, Blocks.SMOOTH_STONE.defaultBlockState());
                if (z < 0) {
                    continue;
                }
                if (x != 7 || z < 3 || z > 5) {
                    set(level, x, 4, z, Blocks.OAK_PLANKS.defaultBlockState());
                }
                for (int y = 1; y <= 3; y++) {
                    boolean wall = x == 0 || x == 8 || z == 0 || z == 10;
                    if (wall && !(x == 4 && z == 0 && y < 3)) {
                        boolean window = y == 2 && x == 0 && z >= 3 && z <= 7;
                        set(level, x, y, z, window ? Blocks.GLASS.defaultBlockState()
                                : Blocks.IRON_BLOCK.defaultBlockState());
                    }
                }
            }
        }
        for (int step = 0; step < 4; step++) {
            set(level, 7, 1 + step, 3 + step, Blocks.OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.SOUTH));
        }
        set(level, 2, 1, 7, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        set(level, 1, 1, 9, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
        if (level.getBlockEntity(CABIN.offset(1, 1, 9)) instanceof Container chest) {
            chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        }
    }

    private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
        level.setBlock(CABIN.offset(x, y, z), state, Block.UPDATE_CLIENTS);
    }

    /** The blocks and dropped items around, and the held craft: everything that must neither go nor double. */
    static Census census(ServerLevel level) {
        List<ChunkPos> chunks = chunks().stream().filter(c -> Checks.loaded(level, c.x, c.z)).toList();
        Census census = new Census().chunks(level, chunks).entities(level, chunks);
        var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        for (HeldCraft craft : Crafts.of(level.getServer()).all()) {
            census = census.plus(new Census().craft(lookup, craft.contents.save()));
        }
        return census;
    }

    private World() {}
}
