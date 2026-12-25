package assy01.test;

import assy01.Assy01;
import assy01.Choice;
import assy01.Contents;
import assy01.Crafts;
import assy01.Mover;
import assy01.Operation;
import assy01.census.Census;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Milestone 2: what is refused and why, and what happens around the structure. */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChoiceTests {
    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static List<String> world(ServerLevel level, BlockPos plot) {
        List<String> out = new ArrayList<>();
        BlockPos.betweenClosed(plot.offset(-4, -2, -4), plot.offset(60, 12, 20)).forEach(pos -> {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                var entity = level.getBlockEntity(pos);
                out.add(pos.toShortString() + " " + state + (entity == null ? "" : " " + entity.saveWithId(level.registryAccess())));
            }
        });
        return out;
    }

    private static void refused(ServerLevel level, BlockPos plot, String what, String reason, Choice.Chosen chosen) {
        List<String> before = world(level, plot);
        String message;
        if (chosen.refusals().isEmpty()) {
            Operation.Result result = Operation.assemble(level, chosen.positions());
            Check.that(!result.done(), what + " was not refused");
            message = result.message();
        } else {
            message = chosen.refusals().getFirst();
        }
        Check.that(message.contains(reason), what + ": refused with the wrong reason: " + message);
        Check.none(Plots.differences(before, world(level, plot)), what + ": a refusal changed the world");
        Check.LOG.info("ASSY01 refused {}: {}", what, message);
    }

    @GameTest(template = "empty", batch = "refusals", timeoutTicks = 300)
    public static void refusals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 10);
        helper.runAtTickTime(Plots.READY, () -> {
            set(level, plot, Blocks.BEDROCK.defaultBlockState());
            set(level, plot.offset(2, 0, 0), Blocks.OAK_DOOR.defaultBlockState());
            set(level, plot.offset(2, 1, 0), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            set(level, plot.offset(4, 0, 0), Blocks.RED_BED.defaultBlockState());
            set(level, plot.offset(4, 0, -1), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD));
            set(level, plot.offset(6, 0, 0), Blocks.TALL_GRASS.defaultBlockState());
            set(level, plot.offset(6, 1, 0), Blocks.TALL_GRASS.defaultBlockState()
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
            set(level, plot.offset(8, 0, 0), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT));
            set(level, plot.offset(9, 0, 0), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT));
            set(level, plot.offset(11, 0, 0), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)
                    .setValue(BlockStateProperties.EXTENDED, true));
            set(level, plot.offset(11, 1, 0), Blocks.PISTON_HEAD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            // A wrongly chosen part and whole, for each.
            one(level, plot, "empty", "empty", plot.offset(20, 0, 0), plot.offset(21, 1, 1));
            one(level, plot, "bedrock", "cannot be broken by hand", plot, plot);
            one(level, plot, "door", "only part of", plot.offset(2, 0, 0), plot.offset(2, 0, 0));
            one(level, plot, "bed", "only part of", plot.offset(4, 0, 0), plot.offset(4, 0, 0));
            one(level, plot, "tall plant", "only part of", plot.offset(6, 1, 0), plot.offset(6, 1, 0));
            one(level, plot, "double chest", "only part of", plot.offset(8, 0, 0), plot.offset(8, 0, 0));
            one(level, plot, "piston base", "only part of", plot.offset(11, 0, 0), plot.offset(11, 0, 0));
            one(level, plot, "piston head", "only part of", plot.offset(11, 1, 0), plot.offset(11, 1, 0));
            refused(level, plot, "long box", "along an axis", Choice.box(level, plot, plot.offset(300, 0, 0)));
            refused(level, plot, "far away", "not fully loaded",
                    Choice.box(level, plot.offset(40_000, 0, 0), plot.offset(40_001, 0, 0)));
            refused(level, plot, "connected from air", "is not a block",
                    Choice.connected(level, plot.offset(30, 0, 0), plot, plot.offset(40, 2, 2)));
            // The limit: 40 x 32 x 40 = 51,200 blocks.
            BlockPos.betweenClosed(plot.offset(0, 4, 4), plot.offset(39, 35, 43))
                    .forEach(pos -> set(level, pos, Blocks.GLASS.defaultBlockState()));
            refused(level, plot, "too many", "too large", Choice.box(level, plot.offset(0, 4, 4), plot.offset(39, 35, 43)));
            refused(level, plot, "too many connected", "too large", Choice.connected(level, plot.offset(0, 4, 4),
                    plot.offset(0, 4, 4), plot.offset(39, 35, 43)));
            BlockPos.betweenClosed(plot.offset(0, 4, 4), plot.offset(39, 35, 43))
                    .forEach(pos -> set(level, pos, Blocks.AIR.defaultBlockState()));
            Check.that(Crafts.of(level.getServer()).all().isEmpty(), "a refusal made a craft");
            helper.succeed();
        });
    }

    private static void one(ServerLevel level, BlockPos plot, String what, String reason, BlockPos a, BlockPos b) {
        refused(level, plot, what, reason, Choice.box(level, a, b));
    }

    /** A player with a chest of the structure open and a stack held by the pointer. */
    @GameTest(template = "empty", batch = "menu", timeoutTicks = 300)
    public static void openContainer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 11);
        helper.runAtTickTime(Plots.READY, () -> {
            set(level, plot.below(), Blocks.STONE.defaultBlockState());
            set(level, plot, Blocks.CHEST.defaultBlockState());
            Container chest = (Container) level.getBlockEntity(plot);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 64));
            chest.setItem(1, new ItemStack(Items.EMERALD, 10));
            ServerPlayer player = Players.join(level, plot.offset(1, 0, 0), "opener");
            player.openMenu((MenuProvider) level.getBlockEntity(plot));
            player.containerMenu.clicked(0, 0, ClickType.PICKUP, player);
            Check.that(player.containerMenu.getCarried().getCount() == 64, "the player did not pick up the stack");
            int oldId = player.containerMenu.containerId;
            var old = player.containerMenu;
            List<ChunkPos> chunks = Plots.chunks(plot);
            Census before = new Census().chunks(level, chunks).entities(level, chunks).player(player);
            Operation.Result result = Operation.assemble(level, List.of(plot));
            Check.that(result.done(), result.message());
            Check.that(player.containerMenu == player.inventoryMenu && player.containerMenu != old, "the screen stayed open");
            // A click on the screen the player no longer has.
            player.connection.handleContainerClick(new ServerboundContainerClickPacket(oldId, 0, 1, 0,
                    ClickType.QUICK_MOVE, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()));
            Census after = new Census().chunks(level, chunks).entities(level, chunks).player(player)
                    .craftFile(level, Crafts.of(level.getServer()).store.file("craft" + result.craft() + ".contents"));
            Check.same(before, after, "assembly with a chest open");
            Check.that(player.getInventory().countItem(Items.DIAMOND) == 64, "the held stack did not return");
            Players.leave(player);
            helper.succeed();
        });
    }

    /** A hopper outside the structure that draws from a chest inside it. */
    @GameTest(template = "empty", batch = "hopper", timeoutTicks = 300)
    public static void hopperOutside(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 12);
        List<Census> before = new ArrayList<>();
        List<Operation.Result> result = new ArrayList<>();
        helper.runAtTickTime(Plots.READY, () -> {
            set(level, plot.below(), Blocks.STONE.defaultBlockState());
            set(level, plot, Blocks.HOPPER.defaultBlockState());
            set(level, plot.above(), Blocks.CHEST.defaultBlockState());
            ((Container) level.getBlockEntity(plot.above())).setItem(0, new ItemStack(Items.GOLD_INGOT, 64));
        });
        helper.runAtTickTime(Plots.READY + 30, () -> {
            Container hopper = (Container) level.getBlockEntity(plot);
            Check.that(hopper.getItem(0).getCount() > 0, "the hopper has drawn nothing yet");
            before.add(census(level, plot));
            result.add(Operation.assemble(level, List.of(plot.above())));
            Check.that(result.getFirst().done(), result.getFirst().message());
        });
        helper.runAtTickTime(Plots.READY + 80, () -> {
            Check.same(before.getFirst(), census(level, plot).craftFile(level, Crafts.of(level.getServer()).store
                    .file("craft" + result.getFirst().craft() + ".contents")), "hopper outside");
            helper.succeed();
        });
    }

    private static Census census(ServerLevel level, BlockPos plot) {
        return new Census().chunks(level, Plots.chunks(plot)).entities(level, Plots.chunks(plot));
    }

    /** Things that depend on the structure without being part of it. What becomes of them is reported. */
    @GameTest(template = "empty", batch = "surroundings", timeoutTicks = 600)
    public static void surroundings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 13);
        BoundingBox hull = BoundingBox.fromCorners(plot, plot.offset(8, 3, 4));
        List<Entity> attached = new ArrayList<>();
        List<Census> before = new ArrayList<>();
        List<Operation.Result> result = new ArrayList<>();
        List<ServerPlayer> players = new ArrayList<>();
        helper.runAtTickTime(Plots.READY, () -> {
            BlockPos.betweenClosed(plot.offset(-3, -1, -3), plot.offset(12, -1, 8))
                    .forEach(pos -> set(level, pos, Blocks.STONE.defaultBlockState()));
            BlockPos.betweenClosedStream(hull).forEach(pos -> set(level, pos, Blocks.IRON_BLOCK.defaultBlockState()));
            set(level, plot.offset(-1, 2, 1), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
            set(level, plot.offset(9, 2, 1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
            set(level, plot.offset(1, 4, 1), Blocks.RAIL.defaultBlockState());
            set(level, plot.offset(2, 4, 1), Blocks.RAIL.defaultBlockState());
            set(level, plot.offset(4, 0, -1), Blocks.WATER.defaultBlockState());
            set(level, plot.offset(3, -1, -1), Blocks.STONE.defaultBlockState());
            set(level, plot.offset(3, 0, -1), Blocks.STONE.defaultBlockState());
            set(level, plot.offset(5, 0, -1), Blocks.STONE.defaultBlockState());
            ItemFrame frame = new ItemFrame(level, plot.offset(9, 1, 3), Direction.EAST);
            frame.setItem(new ItemStack(Items.CLOCK), false);
            level.addFreshEntity(frame);
            attached.add(frame);
            attached.add(spawn(level, new ArmorStand(EntityType.ARMOR_STAND, level), plot.offset(5, 4, 2)));
            attached.add(spawn(level, new MinecartChest(level, plot.getX() + 2.5, plot.getY() + 4.1, plot.getZ() + 1.5), null));
            Pig pig = new Pig(EntityType.PIG, level);
            pig.setNoAi(false);
            attached.add(spawn(level, pig, plot.offset(7, 4, 2)));
            players.add(Players.join(level, plot.offset(3, 4, 3), "standing"));
        });
        helper.runAtTickTime(Plots.READY + 40, () -> {
            before.add(census(level, plot));
            List<BlockPos> positions = Plots.positions(hull);
            result.add(Operation.assemble(level, positions));
            Check.that(result.getFirst().done(), result.getFirst().message());
        });
        helper.runAtTickTime(Plots.READY + 240, () -> {
            Census after = census(level, plot).craftFile(level, Crafts.of(level.getServer()).store
                    .file("craft" + result.getFirst().craft() + ".contents"));
            List<String> difference = before.getFirst().difference(after);
            Check.LOG.info("ASSY01 surroundings, census: {}", difference);
            // Only what broke for want of support: the block gone, its item there instead.
            for (String line : difference) {
                Check.that(line.startsWith("block Block{minecraft:wall_torch}") || line.startsWith("block Block{minecraft:ladder}")
                        || line.startsWith("block Block{minecraft:rail}") || line.startsWith("block Block{minecraft:water}")
                        || line.matches("item minecraft:(torch|ladder|rail|item_frame|clock): .*"),
                        "an unexpected change: " + line);
            }
            String fates = "torch " + level.getBlockState(plot.offset(-1, 2, 1)).getBlock() + ", ladder "
                    + level.getBlockState(plot.offset(9, 2, 1)).getBlock() + ", water beside now at "
                    + level.getBlockState(plot.offset(4, 0, 0)).getBlock();
            for (Entity entity : attached) {
                fates += "; " + EntityType.getKey(entity.getType()).getPath() + (entity.isRemoved() ? " gone ("
                        + entity.getRemovalReason() + ")" : " now " + (int) Math.round(entity.getY() - plot.getY()) + " above");
            }
            fates += "; player now " + (int) Math.round(players.getFirst().getY() - plot.getY()) + " above";
            Check.LOG.info("ASSY01 surroundings, fates: {}", fates);
            players.forEach(Players::leave);
            level.getEntitiesOfClass(Entity.class, AABB.of(hull).inflate(20), e -> !(e instanceof ServerPlayer))
                    .forEach(Entity::discard);
            helper.succeed();
        });
    }

    private static Entity spawn(ServerLevel level, Entity entity, BlockPos at) {
        if (at != null) {
            entity.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }
        level.addFreshEntity(entity);
        return entity;
    }

    /** What the connected choice takes along when a hull stands on something. */
    @GameTest(template = "empty", batch = "connected", timeoutTicks = 300)
    public static void connectedChoice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 14);
        helper.runAtTickTime(Plots.READY, () -> {
            // On the ground of the flat world, which is at -61.
            BlockPos ground = new BlockPos(plot.getX(), -60, plot.getZ());
            BlockPos.betweenClosed(ground, ground.offset(4, 2, 4)).forEach(p -> set(level, p, Blocks.IRON_BLOCK.defaultBlockState()));
            var onGround = Choice.connected(level, ground, ground.offset(-8, -3, -8), ground.offset(12, 8, 12));
            // On a stone platform in the air.
            BlockPos.betweenClosed(plot.offset(-4, -1, -4), plot.offset(8, -1, 8)).forEach(p -> set(level, p, Blocks.STONE.defaultBlockState()));
            BlockPos.betweenClosed(plot, plot.offset(4, 2, 4)).forEach(p -> set(level, p, Blocks.IRON_BLOCK.defaultBlockState()));
            var onPlatform = Choice.connected(level, plot, plot.offset(-8, -3, -8), plot.offset(12, 8, 12));
            var aboveIt = Choice.connected(level, plot, plot.offset(-8, 0, -8), plot.offset(12, 8, 12));
            // Docked: another hull touches corner to corner.
            BlockPos.betweenClosed(plot.offset(5, 3, 5), plot.offset(7, 4, 7)).forEach(p -> set(level, p, Blocks.GOLD_BLOCK.defaultBlockState()));
            var docked = Choice.connected(level, plot, plot.offset(-8, 0, -8), plot.offset(12, 8, 12));
            Check.LOG.info("ASSY01 connected, hull of 75: on natural ground {}, on a platform {}, box above the platform {}, docked corner to corner {}",
                    onGround.positions().size(), onPlatform.positions().size(), aboveIt.positions().size(), docked.positions().size());
            Check.that(aboveIt.positions().size() == 75, "a box above the platform should take the hull alone");
            Check.that(docked.positions().size() == 75 + 18, "a docked hull is connected");
            BlockPos.betweenClosed(ground, ground.offset(4, 2, 4)).forEach(p -> set(level, p, Blocks.AIR.defaultBlockState()));
            helper.succeed();
        });
    }
}
