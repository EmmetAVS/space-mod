package assy01.test;

import assy01.Assy01;
import assy01.Contents;
import assy01.Mover;
import assy01.Relocate;
import assy01.census.Census;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Milestone 1: blocks are taken out and put back with nothing changed, gained or lost. */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MoveTests {
    private static List<ChunkPos> join(List<ChunkPos> a, List<ChunkPos> b) {
        List<ChunkPos> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static List<ItemEntity> drops(ServerLevel level, BlockPos plot) {
        return level.getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(plot).inflate(96, 150, 96));
    }

    private static ItemStack stackWith(int count) {
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                List.of(new ItemStack(Items.EMERALD, count), new ItemStack(Items.STICK, 3))));
        return shulker;
    }

    /** Items with data of every sort the game has: names, damage, and contents of their own. */
    static List<ItemStack> dataItems() {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("kept"));
        sword.setDamageValue(7);
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.APPLE, 5))));
        ItemStack potion = PotionContents.createItemStack(Items.POTION, Potions.STRONG_SWIFTNESS);
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("log"), "crew", 0,
                List.of(Filterable.passThrough(Component.literal("day one"))), true));
        return List.of(sword, stackWith(11), bundle, potion, book, new ItemStack(Items.DIRT, 64));
    }

    /** The census has to notice one item more or fewer, however deep it sits. */
    @GameTest(template = "empty", batch = "census", timeoutTicks = 200)
    public static void censusSees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 0);
        helper.runAtTickTime(Plots.READY, () -> {
            level.setBlock(plot, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
            Container chest = (Container) level.getBlockEntity(plot);
            chest.setItem(0, stackWith(11));
            List<ChunkPos> chunks = Plots.chunks(plot);
            Census before = new Census().chunks(level, chunks).entities(level, chunks);
            Check.that(before.items.keySet().stream().anyMatch(key -> key.startsWith("minecraft:emerald")),
                    "the census does not look inside a shulker box: " + before.items);
            for (int count : new int[] {10, 12}) {
                chest.setItem(0, stackWith(count));
                List<String> difference = before.difference(new Census().chunks(level, chunks).entities(level, chunks));
                Check.that(difference.stream().anyMatch(line -> line.startsWith("item minecraft:emerald")
                        && line.endsWith("11 -> " + count)), "one emerald " + count + " not noticed: " + difference);
            }
            chest.setItem(0, stackWith(11));
            Check.same(before, new Census().chunks(level, chunks).entities(level, chunks), "unchanged");
            level.setBlock(plot, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            drops(level, plot).forEach(ItemEntity::discard);
            helper.succeed();
        });
    }

    /** Every non-air state of every registered vanilla block that can be broken by hand. */
    @GameTest(template = "empty", batch = "sweep", timeoutTicks = 1200)
    public static void everyVanillaState(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 1);
        BlockPos target = Plots.plot(level, 2);
        helper.runAtTickTime(Plots.READY, () -> {
            List<BlockState> states = new ArrayList<>();
            BuiltInRegistries.BLOCK.stream()
                    .filter(block -> BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft"))
                    .filter(block -> block.defaultDestroyTime() >= 0)
                    .forEach(block -> block.getStateDefinition().getPossibleStates().stream()
                            .filter(state -> !state.isAir()).forEach(states::add));
            int side = 32;
            List<Contents.Cell> cells = new ArrayList<>();
            for (int i = 0; i < states.size(); i++) {
                cells.add(new Contents.Cell(new BlockPos(i % side, i / (side * side), i / side % side),
                        states.get(i), null));
            }
            Mover.place(level, new Contents(level.dimension(), plot, cells, List.of(), List.of()), c -> true);
            BoundingBox box = BoundingBox.fromCorners(plot, plot.offset(side - 1, states.size() / (side * side), side - 1));
            Contents first = Mover.capture(level, plot, Plots.positions(box));
            Check.that(first.cells().size() == states.size(), "placed " + states.size() + " got " + first.cells().size());
            List<ChunkPos> chunks = join(Plots.chunks(plot), Plots.chunks(target));
            Census before = new Census().chunks(level, chunks).entities(level, chunks);
            Mover.remove(level, first, c -> true);
            Check.that(Mover.capture(level, plot, Plots.positions(box)).cells().isEmpty(), "blocks were left behind");
            var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
            Check.same(before, new Census().chunks(level, chunks).entities(level, chunks).craft(lookup, first.save()),
                    "after taking out");
            // Through the saved form, as a held craft goes.
            Contents loaded = Contents.load(first.save(), level.registryAccess());
            Mover.place(level, Relocate.move(loaded, level.dimension(), target), c -> true);
            Contents second = Mover.capture(level, target,
                    Plots.positions(box.moved(target.getX() - plot.getX(), 0, target.getZ() - plot.getZ())));
            List<String> differences = Plots.differences(Plots.describe(first),
                    Plots.describe(Relocate.move(second, first.dimension(), first.origin())));
            Check.none(differences, "states or data changed");
            Check.same(before, new Census().chunks(level, chunks).entities(level, chunks), "after putting back");
            Check.that(drops(level, plot).isEmpty() && drops(level, target).isEmpty(), "something dropped");
            Check.LOG.info("ASSY01 sweep vanilla states {} left 0 changed 0 dropped 0, entity types with data {}",
                    states.size(), first.cells().stream().filter(c -> c.data() != null)
                            .map(c -> c.data().getString("id")).distinct().count());
            Mover.remove(level, second, c -> true);
            helper.succeed();
        });
    }

    /** Every vanilla block entity type, and every vanilla container with items in it. */
    @GameTest(template = "empty", batch = "entities", timeoutTicks = 400)
    public static void everyBlockEntity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 3);
        BlockPos target = Plots.plot(level, 4).offset(5, 3, 7);
        helper.runAtTickTime(Plots.READY, () -> {
            List<Block> blocks = new ArrayList<>();
            TreeSet<String> types = new TreeSet<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                if (!(block instanceof EntityBlock entityBlock) || block.defaultDestroyTime() < 0
                        || !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) {
                    continue;
                }
                BlockEntity entity = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
                if (entity == null) {
                    continue;
                }
                String type = BlockEntityType.getKey(entity.getType()).toString();
                // Every container, and one block of each other type.
                if (entity instanceof Container || !types.contains(type)) {
                    blocks.add(block);
                }
                types.add(type);
            }
            List<String> missing = BuiltInRegistries.BLOCK_ENTITY_TYPE.keySet().stream()
                    .filter(id -> id.getNamespace().equals("minecraft") && !types.contains(id.toString()))
                    .map(Object::toString).sorted().toList();
            List<ItemStack> items = dataItems();
            List<BlockPos> placed = new ArrayList<>();
            int next = 0;
            for (Block block : blocks) {
                BlockPos pos = plot.offset(next % 12 * 2, 0, next / 12 * 2);
                next++;
                level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                placed.add(pos);
                BlockEntity entity = level.getBlockEntity(pos);
                if (entity instanceof Container container) {
                    for (int slot = 0; slot < container.getContainerSize(); slot++) {
                        ItemStack item = switch (BuiltInRegistries.BLOCK.getKey(block).getPath()) {
                            case "jukebox" -> new ItemStack(Items.MUSIC_DISC_CAT);
                            case "chiseled_bookshelf" -> items.get(4).copy();
                            default -> items.get(slot % items.size()).copy();
                        };
                        container.setItem(slot, item);
                    }
                }
                fill(level, pos, entity, placed.getFirst().below(), items);
            }
            List<BlockPos> all = new ArrayList<>(placed);
            placed.forEach(pos -> all.add(pos.below()));
            Contents first = Mover.capture(level, plot, all);
            List<ChunkPos> chunks = join(Plots.chunks(plot), Plots.chunks(target));
            Census before = new Census().chunks(level, chunks).entities(level, chunks);
            Mover.remove(level, first, c -> true);
            var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
            Check.same(before, new Census().chunks(level, chunks).entities(level, chunks).craft(lookup, first.save()),
                    "after taking out");
            Mover.place(level, Relocate.move(Contents.load(first.save(), level.registryAccess()), level.dimension(), target),
                    c -> true);
            Contents second = Mover.capture(level, target,
                    all.stream().map(pos -> target.offset(pos.subtract(plot))).toList());
            Check.none(Plots.differences(Plots.describe(first),
                    Plots.describe(Relocate.move(second, first.dimension(), first.origin()))), "data changed");
            Check.same(before, new Census().chunks(level, chunks).entities(level, chunks), "after putting back");
            Check.that(drops(level, plot).isEmpty() && drops(level, target).isEmpty(), "something dropped");
            // A position saved inside the structure has moved with it.
            BlockPos flower = NbtUtils.readBlockPos(second.cells().stream()
                    .filter(c -> c.data() != null && c.data().getString("id").equals("minecraft:beehive")).findFirst()
                    .orElseThrow().data(), "flower_pos").orElseThrow();
            Check.that(flower.equals(target.offset(placed.getFirst().below().subtract(plot))),
                    "the beehive's flower position did not move with the structure: " + flower);
            Check.LOG.info("ASSY01 entities: {} blocks, {} of {} vanilla types; refused as unbreakable: {}",
                    blocks.size(), types.size(), types.size() + missing.size(), missing);
            Mover.remove(level, second, c -> true);
            helper.succeed();
        });
    }

    /** Data for the block entities that are not containers. */
    private static void fill(ServerLevel level, BlockPos pos, BlockEntity entity, BlockPos inside, List<ItemStack> items) {
        String data = switch (BlockEntityType.getKey(entity.getType()).getPath()) {
            case "banner" -> "{patterns:[{pattern:\"minecraft:stripe_top\",color:\"red\"}]}";
            case "skull" -> "{profile:{name:\"crew\"}}";
            case "mob_spawner" -> "{Delay:400s,SpawnData:{entity:{id:\"minecraft:zombie\"}}}";
            case "beehive" -> "{bees:[{entity_data:{id:\"minecraft:bee\"},ticks_in_hive:0,min_ticks_in_hive:2000}],"
                    + "flower_pos:[I;" + inside.getX() + "," + inside.getY() + "," + inside.getZ() + "]}";
            case "brushable_block" -> "{item:{id:\"minecraft:emerald\",count:1}}";
            default -> null;
        };
        if (data != null) {
            try {
                CompoundTag tag = TagParser.parseTag(data);
                entity.loadWithComponents(tag, level.registryAccess());
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        if (entity instanceof SignBlockEntity sign) {
            sign.setText(sign.getFrontText().setMessage(0, Component.literal("hull 1")), true);
        }
        if (entity instanceof LecternBlockEntity lectern) {
            lectern.setBook(items.get(4).copy());
        }
        Optional.of(entity).filter(e -> e instanceof net.minecraft.world.level.block.entity.CampfireBlockEntity)
                .ifPresent(e -> ((net.minecraft.world.level.block.entity.CampfireBlockEntity) e)
                        .placeFood(null, new ItemStack(Items.BEEF), 600));
    }

    /**
     * R4: a fixture held for 40 ticks and then watched ends as one that was never taken, watched as long.
     * Its button, repeater, furnace, campfire, hopper and machine are all part-way through something.
     */
    @GameTest(template = "empty", batch = "trip", timeoutTicks = 500)
    public static void asIfNeverMoved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos control = Plots.plot(level, 5);
        BlockPos origin = Plots.plot(level, 6);
        BlockPos target = Plots.plot(level, 7).offset(3, 40, 5);
        List<Contents> held = new ArrayList<>();
        List<Contents> expected = new ArrayList<>();
        List<Census> before = new ArrayList<>();
        List<ChunkPos> chunks = join(Plots.chunks(origin), Plots.chunks(target));
        int start = Plots.READY + 10;
        helper.runAtTickTime(Plots.READY, () -> {
            Fixture.build(level, control);
            Fixture.build(level, origin);
        });
        helper.runAtTickTime(start, () -> {
            Fixture.press(level, control);
            Fixture.press(level, origin);
        });
        helper.runAtTickTime(start + 4, () -> {
            held.add(capture(level, origin));
            Check.that(!held.getFirst().ticks().isEmpty(), "no pending tick to keep");
            before.add(new Census().chunks(level, chunks).entities(level, chunks));
            Mover.remove(level, held.getFirst(), c -> true);
        });
        helper.runAtTickTime(start + 44, () ->
                Mover.place(level, Relocate.move(held.getFirst(), level.dimension(), target), c -> true));
        // The control has run for 64 ticks here, the moved one for 4 before and 60 after.
        helper.runAtTickTime(start + 64, () -> expected.add(capture(level, control)));
        helper.runAtTickTime(start + 104, () -> {
            Contents found = capture(level, target);
            Check.none(Plots.differences(zeroed(expected.getFirst()), zeroed(found)), "differs from one never moved");
            Check.that(!zeroed(found).equals(zeroed(held.getFirst())), "nothing changed, so nothing was compared");
            // Energy, fluid and the furnace's fuel are used up by working, so they are compared above.
            Census after = new Census().chunks(level, chunks).entities(level, chunks);
            Census control64 = new Census().chunks(level, Plots.chunks(control)).entities(level, Plots.chunks(control));
            Check.that(after.items.equals(control64.items), "items: " + control64.items + " but " + after.items);
            Check.that(drops(level, origin).isEmpty() && drops(level, target).isEmpty(), "something dropped");
            Check.LOG.info("ASSY01 fixture: {} blocks, {} ticks kept, census {}", found.cells().size(),
                    held.getFirst().ticks().size(), before.getFirst().summary());
            helper.succeed();
        });
    }

    private static Contents capture(ServerLevel level, BlockPos origin) {
        return Mover.capture(level, origin, Plots.positions(
                BoundingBox.fromCorners(origin, origin.offset(Fixture.SIZE - 1, 3, Fixture.SIZE - 1))));
    }

    /** Described as if it began at zero, so that two copies in different places can be compared. */
    private static List<String> zeroed(Contents contents) {
        return Plots.describe(Relocate.move(contents, contents.dimension(), BlockPos.ZERO));
    }

    /** The standard-interface machine and the fixture, taken in the overworld and put back in the End. */
    @GameTest(template = "empty", batch = "end", timeoutTicks = 500)
    public static void toTheEnd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel end = level.getServer().getLevel(Level.END);
        BlockPos origin = Plots.plot(level, 8);
        BlockPos target = Plots.plot(end, 8);
        helper.runAtTickTime(Plots.READY, () -> Fixture.build(level, origin));
        helper.runAtTickTime(Plots.READY * 3, () -> {
            Contents first = capture(level, origin);
            // The End has land and plants of its own where the structure goes.
            Census before = new Census().chunks(end, Plots.chunks(target)).entities(end, Plots.chunks(target))
                    .chunks(level, Plots.chunks(origin)).entities(level, Plots.chunks(origin));
            Mover.remove(level, first, c -> true);
            Mover.place(end, Relocate.move(first, end.dimension(), target), c -> true);
            Contents second = capture(end, target);
            Check.none(Plots.differences(zeroed(first), zeroed(second)), "changed on the way to the End");
            Census after = new Census().chunks(end, Plots.chunks(target)).entities(end, Plots.chunks(target))
                    .chunks(level, Plots.chunks(origin)).entities(level, Plots.chunks(origin));
            Check.same(before, after, "to the End");
            Mover.remove(end, second, c -> true);
            helper.succeed();
        });
    }

    /** Why silence is needed: removed the ordinary way, the fixture's contents are counted twice. */
    @GameTest(template = "empty", batch = "ordinary", timeoutTicks = 300)
    public static void ordinaryRemovalFails(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = Plots.plot(level, 9);
        List<ChunkPos> chunks = Plots.chunks(origin);
        List<Census> before = new ArrayList<>();
        List<Contents> taken = new ArrayList<>();
        helper.runAtTickTime(Plots.READY, () -> Fixture.build(level, origin));
        helper.runAtTickTime(Plots.READY + 10, () -> {
            taken.add(capture(level, origin));
            before.add(new Census().chunks(level, chunks).entities(level, chunks));
            for (Contents.Cell cell : taken.getFirst().cells()) {
                level.setBlock(origin.offset(cell.local()), Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        });
        helper.runAtTickTime(Plots.READY + 14, () -> {
            List<String> difference = before.getFirst().difference(new Census().chunks(level, chunks)
                    .entities(level, chunks).craft(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                            taken.getFirst().save()));
            Check.that(difference.stream().anyMatch(line -> line.startsWith("item minecraft:diamond:")),
                    "the census missed duplicated diamonds: " + difference);
            Check.LOG.info("ASSY01 ordinary removal: {} kinds of thing counted twice", difference.size());
            drops(level, origin).forEach(ItemEntity::discard);
            helper.succeed();
        });
    }
}
