package assy01.test;

import assy01.Assy01;
import assy01.Checks;
import assy01.Contents;
import assy01.Crafts;
import assy01.Fit;
import assy01.HeldCraft;
import assy01.Mover;
import assy01.Operation;
import assy01.Overlay;
import assy01.Turn;
import assy01.Turning;
import assy01.census.Census;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Milestone 4: a craft goes back upright or lying on its side (R12). */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LyingTests {
    private static Quaterniond tipped(double degrees, double x, double y, double z) {
        return new Quaterniond().rotationAxis(Math.toRadians(degrees), x, y, z);
    }

    /** A quarter turn onto each of the four sides. */
    private static List<Turn> sideways() {
        return List.of(Turn.nearest(tipped(90, 1, 0, 0), false), Turn.nearest(tipped(-90, 1, 0, 0), false),
                Turn.nearest(tipped(90, 0, 0, 1), false), Turn.nearest(tipped(-90, 0, 0, 1), false));
    }

    private static Turn back(Turn turn) {
        return Turn.ALL.stream().filter(t -> List.of(Direction.values()).stream()
                .allMatch(d -> t.apply(turn.apply(d)) == d)).findFirst().orElseThrow();
    }

    private static List<BlockState> vanilla() {
        List<BlockState> states = new ArrayList<>();
        BuiltInRegistries.BLOCK.stream()
                .filter(block -> BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft"))
                .filter(block -> block.defaultDestroyTime() >= 0)
                .forEach(block -> block.getStateDefinition().getPossibleStates().stream()
                        .filter(state -> !state.isAir()).forEach(states::add));
        return states;
    }

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }

    /**
     * What becomes of each vanilla block standing on or against the one block that holds it, laid on each
     * side; and what a quarter turn, or lying down and standing up again, does not give back.
     */
    @GameTest(template = "empty", batch = "classify", timeoutTicks = 600)
    public static void whatBecomesOfEachBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = Plots.plot(level, 30).offset(8, 8, 8);
        helper.runAtTickTime(Plots.READY, () -> {
            List<BlockState> supports = List.of(Blocks.STONE.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.FARMLAND.defaultBlockState(),
                    Blocks.SOUL_SAND.defaultBlockState(), Blocks.END_STONE.defaultBlockState(),
                    Blocks.CRIMSON_NYLIUM.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(),
                    Blocks.MYCELIUM.defaultBlockState());
            Map<String, String> fate = new TreeMap<>();
            Set<String> alone = new TreeSet<>();
            Set<String> notTurnedBack = new TreeSet<>();
            Set<String> notAfterFour = new TreeSet<>();
            for (BlockState state : vanilla()) {
                BlockState turning = state;
                for (int i = 0; i < 4; i++) {
                    turning = Turning.turn(turning, Turn.nearest(tipped(90, 0, 1, 0), true));
                }
                if (turning != state) {
                    notAfterFour.add(id(state));
                }
                Map<BlockPos, BlockState> here = new HashMap<>();
                here.put(at, state);
                BlockPos partner = Checks.otherPart(state, at);
                if (partner != null) {
                    BlockState other = partner(state);
                    if (other != null) {
                        here.put(partner, other);
                    }
                }
                Map<BlockPos, BlockState> held = held(level, at, here, supports);
                if (held == null) {
                    alone.add(id(state));
                    continue;
                }
                for (Turn turn : sideways()) {
                    Map<BlockPos, BlockState> laid = new HashMap<>();
                    held.forEach((pos, s) -> laid.put(at.offset(turn.apply(pos.subtract(at))), Turning.turn(s, turn)));
                    BlockState now = laid.get(at);
                    boolean stays = new Overlay(level, laid).canSurvive(now, at)
                            // The two halves of a door, bed or tall plant must still be where each looks for the other.
                            && (partner == null || laid.containsKey(Checks.otherPart(now, at)));
                    String what = !stays ? "item" : Turning.keeps(state, turn) ? "turned" : "level";
                    fate.merge(id(state), what, (a, b) -> rank(a) >= rank(b) ? a : b);
                    if (stays && Turning.turn(now, back(turn)) != state) {
                        notTurnedBack.add(id(state));
                    }
                }
            }
            Map<String, Set<String>> byFate = new TreeMap<>();
            fate.forEach((block, what) -> byFate.computeIfAbsent(what, w -> new TreeSet<>()).add(block));
            byFate.forEach((what, blocks) -> Check.LOG.info("ASSY01 laid down, {} ({}): {}", what, blocks.size(), blocks));
            Check.LOG.info("ASSY01 laid down, could not be stood up for the question ({}): {}", alone.size(), alone);
            Check.LOG.info("ASSY01 laid down and stood up again, not as built ({}): {}", notTurnedBack.size(), notTurnedBack);
            Check.LOG.info("ASSY01 four quarter turns do not give back ({}): {}", notAfterFour.size(), notAfterFour);
            helper.succeed();
        });
    }

    private static int rank(String what) {
        return what.equals("item") ? 2 : what.equals("level") ? 1 : 0;
    }

    private static BlockState partner(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property == BlockStateProperties.DOUBLE_BLOCK_HALF) {
                return state.cycle(property);
            }
            if (property == BlockStateProperties.BED_PART || property == BlockStateProperties.CHEST_TYPE) {
                BlockState other = state.cycle(property);
                while (property == BlockStateProperties.CHEST_TYPE && other.getValue(BlockStateProperties.CHEST_TYPE)
                        == net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                    other = other.cycle(property);
                }
                return other;
            }
        }
        return null;
    }

    /** The blocks with at most one more that lets them stay; null if none does. */
    private static Map<BlockPos, BlockState> held(ServerLevel level, BlockPos at, Map<BlockPos, BlockState> blocks,
            List<BlockState> supports) {
        List<Map<BlockPos, BlockState>> tries = new ArrayList<>();
        tries.add(blocks);
        for (Direction side : new Direction[] {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
                Direction.WEST, Direction.EAST}) {
            for (BlockPos of : blocks.keySet()) {
                if (!blocks.containsKey(of.relative(side))) {
                    for (BlockState support : supports) {
                        Map<BlockPos, BlockState> with = new HashMap<>(blocks);
                        with.put(of.relative(side), support);
                        tries.add(with);
                    }
                }
            }
        }
        return tries.stream().filter(one -> blocks.keySet().stream()
                .allMatch(pos -> new Overlay(level, one).canSurvive(one.get(pos), pos))).findFirst().orElse(null);
    }

    /**
     * All vanilla states in one box, laid on each side by the placing code itself: each block is where the
     * turn puts it or is among the dropped, and the world holds what was planned.
     */
    @GameTest(template = "empty", batch = "tipsweep", timeoutTicks = 2400)
    public static void everyStateLaidDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 31);
        BlockPos target = Plots.plot(level, 32);
        helper.runAtTickTime(Plots.READY, () -> {
            List<BlockState> states = vanilla();
            int side = 32;
            List<Contents.Cell> cells = new ArrayList<>();
            for (int i = 0; i < states.size(); i++) {
                cells.add(new Contents.Cell(new BlockPos(i % side, i / (side * side), i / side % side),
                        states.get(i), null));
            }
            Mover.place(level, new Contents(level.dimension(), plot, cells, List.of(), List.of()), c -> true);
            BoundingBox box = BoundingBox.fromCorners(plot, plot.offset(side - 1, states.size() / (side * side), side - 1));
            Contents first = Mover.capture(level, plot, Plots.positions(box));
            Mover.remove(level, first, c -> true);
            int number = 0;
            for (Turn turn : sideways()) {
                // Held well up in the air over the other plot, so that it comes down to rest there.
                Vector3d middle = Fit.middle(first).add(target.getX(), target.getY() + 40, target.getZ());
                Fit.Plan plan = Fit.plan(level, first, middle, turn.quaternion(), false);
                Check.that(plan.inTheWay().isEmpty(), "in the way: " + plan.inTheWay().size());
                Contents placing = plan.placing();
                Map<BlockPos, BlockState> placed = new HashMap<>();
                placing.cells().forEach(c -> placed.put(placing.origin().offset(c.local()), c.state()));
                Set<BlockPos> dropped = new HashSet<>();
                plan.drops().forEach(d -> dropped.add(d.at()));
                Map<String, Integer> gone = new TreeMap<>();
                List<String> lost = new ArrayList<>();
                for (Contents.Cell cell : first.cells()) {
                    BlockPos pos = placing.origin().offset(plan.turn().apply(cell.local()));
                    BlockState now = placed.get(pos);
                    if (now != null && now.is(cell.state().getBlock())) {
                        continue;
                    }
                    BlockPos other = Checks.otherPart(cell.state(), cell.local());
                    boolean covered = dropped.contains(pos) || other != null
                            && dropped.contains(placing.origin().offset(plan.turn().apply(other)));
                    if (!covered) {
                        gone.merge(id(cell.state()), 1, Integer::sum);
                    }
                    if (cell.state().getFluidState().isSource() && (now == null || !now.getFluidState().isSource())) {
                        lost.add(cell.state().toString());
                    }
                }
                Check.LOG.info("ASSY01 sweep laid down {}: {} states, {} kept, {} items dropped, gone without an item: {}",
                        ++number, first.cells().size(), placed.size(), plan.drops().size(), gone);
                Check.that(lost.isEmpty(), "water lost: " + lost.stream().limit(5).toList());
                Mover.place(level, placing, c -> true);
                BoundingBox there = BoundingBox.encapsulatingPositions(placed.keySet()).orElseThrow();
                Contents found = Mover.capture(level, placing.origin(), Plots.positions(there).stream()
                        .filter(placed::containsKey).toList());
                Check.none(Plots.differences(Plots.describe(placing).stream().filter(l -> !l.contains(" tick ")).toList(),
                        Plots.describe(found).stream().filter(l -> !l.contains(" tick ")).toList()), "not as planned");
                Mover.remove(level, found, c -> true);
            }
            helper.succeed();
        });
    }

    /** A pillar with a chest on top, on a floor. */
    private static List<BlockPos> pillar(ServerLevel level, BlockPos site) {
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-8, -1, -8), site.offset(8, -1, 8))) {
            level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        List<BlockPos> out = new ArrayList<>();
        for (int y = 0; y < 5; y++) {
            level.setBlock(site.above(y), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
            out.add(site.above(y));
        }
        level.setBlock(site.above(5), Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        ((ChestBlockEntity) level.getBlockEntity(site.above(5))).setItem(3,
                new net.minecraft.world.item.ItemStack(Items.DIAMOND, 7));
        out.add(site.above(5));
        return out;
    }

    private static Set<BlockPos> solid(ServerLevel level, BlockPos site) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-8, 0, -8), site.offset(8, 10, 8))) {
            if (!level.getBlockState(pos).isAir()) {
                out.add(pos.immutable());
            }
        }
        return out;
    }

    private static int chestDiamonds(ServerLevel level, BlockPos site) {
        int out = 0;
        for (BlockPos pos : solid(level, site)) {
            if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
                out += chest.countItem(Items.DIAMOND);
            }
        }
        return out;
    }

    /**
     * Fallen over, or leaning on a boulder or a wall: refused while blocks are in the way, which are
     * reported exactly and left alone, and set flat once the player has broken them.
     */
    @GameTest(template = "empty", batch = "leaning", timeoutTicks = 600)
    public static void leaningOnSomething(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 33).offset(20, 0, 20);
        helper.runAtTickTime(Plots.READY, () -> {
            Crafts crafts = Crafts.of(level.getServer());
            for (Quaterniond attitude : List.of(tipped(70, 0, 0, 1), tipped(100, 1, 0, 0), tipped(180, 1, 0, 0),
                    tipped(130, 0, 0, 1))) {
                List<BlockPos> pillar = pillar(level, site);
                Operation.Result result = Operation.assemble(level, pillar);
                Check.that(result.done(), result.message());
                HeldCraft craft = crafts.get(result.craft());
                crafts.tilt(craft, attitude.angle() * 180 / Math.PI, attitude.x(), attitude.y(), attitude.z());
                Fit.Plan plan = Fit.plan(level, craft.contents, craft.center, craft.attitude, null);
                Check.that(plan.turn().lying() && plan.inTheWay().isEmpty(), "not lying: " + plan.turn());
                // Where it would be before it comes down to rest: put a boulder and a bit of wall there.
                BlockPos from = Fit.start(craft.contents, craft.center, craft.attitude, plan.turn());
                Set<BlockPos> rocks = new HashSet<>();
                for (Contents.Cell cell : craft.contents.cells().subList(1, 3)) {
                    rocks.add(from.offset(plan.turn().apply(cell.local())));
                }
                rocks.forEach(pos -> level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
                Set<BlockPos> before = solid(level, site);
                Operation.Result refused = Operation.disassemble(crafts, craft.id, null);
                Check.that(!refused.done() && new HashSet<>(refused.inTheWay()).equals(rocks),
                        "refusal: " + refused.message() + " " + refused.inTheWay() + " not " + rocks);
                Check.that(solid(level, site).equals(before) && crafts.get(craft.id) != null, "a refusal changed something");
                rocks.forEach(pos -> level.removeBlock(pos, false));
                Operation.Result done = Operation.disassemble(crafts, craft.id, null);
                Check.that(done.done(), done.message());
                Check.that(chestDiamonds(level, site) == 7, "diamonds: " + chestDiamonds(level, site));
                Set<BlockPos> now = solid(level, site);
                Check.that(now.size() == 6 && now.stream().mapToInt(BlockPos::getY).allMatch(y -> y == site.getY()),
                        "not flat on the ground: " + now);
                now.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
                level.getEntitiesOfClass(ItemEntity.class, new AABB(site).inflate(32)).forEach(ItemEntity::discard);
            }
            helper.succeed();
        });
    }

    /** Grass, a flower and thin snow where it comes down give way; the flower drops once. */
    @GameTest(template = "empty", batch = "plants", timeoutTicks = 600)
    public static void plantsGiveWay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 34).offset(20, 0, 20);
        helper.runAtTickTime(Plots.READY, () -> {
            Crafts crafts = Crafts.of(level.getServer());
            Operation.Result result = Operation.assemble(level, pillar(level, site));
            Check.that(result.done(), result.message());
            BlockPos landing = site.offset(5, 0, 0);
            int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            level.setBlock(landing, Blocks.SHORT_GRASS.defaultBlockState(), quiet);
            level.setBlock(landing.above(), Blocks.POPPY.defaultBlockState(), quiet);
            level.setBlock(landing.above(2), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1), quiet);
            crafts.move(crafts.get(result.craft()), 5, 0, 0);
            Operation.Result done = Operation.disassemble(crafts, result.craft(), true);
            Check.that(done.done(), done.message());
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(site).inflate(32));
            Check.that(drops.size() == 1 && drops.getFirst().getItem().is(Items.POPPY)
                    && drops.getFirst().getItem().getCount() == 1, "drops: " + drops.stream().map(ItemEntity::getItem).toList());
            helper.succeed();
        });
    }

    /** A door, a bed and a tall plant laid down: one item for each, not one for each half. */
    @GameTest(template = "empty", batch = "halves", timeoutTicks = 600)
    public static void oneItemForTwoHalves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 36).offset(20, 0, 20);
        helper.runAtTickTime(Plots.READY, () -> {
            int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            for (Turn turn : sideways()) {
                for (BlockPos pos : BlockPos.betweenClosed(site.offset(-8, -1, -8), site.offset(8, -1, 8))) {
                    level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), quiet);
                }
                // Two of each, side by side, so that a half has strangers to take for its partner.
                List<Contents.Cell> cells = new ArrayList<>();
                for (int x = 0; x < 2; x++) {
                    BlockState door = Blocks.OAK_DOOR.defaultBlockState();
                    cells.add(new Contents.Cell(new BlockPos(x, 0, 0), door, null));
                    cells.add(new Contents.Cell(new BlockPos(x, 1, 0),
                            door.cycle(BlockStateProperties.DOUBLE_BLOCK_HALF), null));
                    BlockState plant = Blocks.SUNFLOWER.defaultBlockState();
                    cells.add(new Contents.Cell(new BlockPos(x, 0, 2), plant, null));
                    cells.add(new Contents.Cell(new BlockPos(x, 1, 2),
                            plant.cycle(BlockStateProperties.DOUBLE_BLOCK_HALF), null));
                    BlockState bed = Blocks.RED_BED.defaultBlockState();
                    cells.add(new Contents.Cell(new BlockPos(x, 0, 5), bed, null));
                    cells.add(new Contents.Cell(new BlockPos(x, 0, 5).relative(Checks.otherPart(bed, BlockPos.ZERO)
                            .equals(BlockPos.ZERO.north()) ? Direction.NORTH : Direction.SOUTH),
                            bed.cycle(BlockStateProperties.BED_PART), null));
                }
                Contents craft = new Contents(level.dimension(), site, cells, List.of(), List.of());
                Vector3d middle = Fit.middle(craft).add(site.getX(), site.getY() + 10, site.getZ());
                Fit.Plan plan = Fit.plan(level, craft, middle, turn.quaternion(), false);
                Map<String, Integer> items = new TreeMap<>();
                plan.drops().forEach(d -> items.merge(d.stack().getItem().toString(), d.stack().getCount(), Integer::sum));
                Map<String, Integer> kept = new TreeMap<>();
                plan.placing().cells().forEach(c -> kept.merge(c.state().getBlock().asItem().toString(), 1, Integer::sum));
                Check.LOG.info("ASSY01 halves laid down {}: items {}, blocks kept {}", turn, items, kept);
                // Each pair is either there as two blocks or is one item.
                for (String item : List.of("minecraft:oak_door", "minecraft:sunflower", "minecraft:red_bed")) {
                    Check.that(items.getOrDefault(item, 0) * 2 + kept.getOrDefault(item, 0) == 4,
                            item + " laid down " + turn + ": " + items + " and " + kept);
                }
            }
            helper.succeed();
        });
    }

    /** The fixture laid on its side by the whole operation: what is not a block any more is an item. */
    @GameTest(template = "empty", batch = "fixturelaid", timeoutTicks = 600)
    public static void fixtureLaidDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos plot = Plots.plot(level, 35).offset(20, 0, 20);
        helper.runAtTickTime(Plots.READY, () -> {
            BoundingBox box = Fixture.build(level, plot);
            List<net.minecraft.world.level.ChunkPos> chunks = Plots.chunks(Plots.plot(level, 35));
            level.getEntitiesOfClass(ItemEntity.class, new AABB(plot).inflate(64)).forEach(ItemEntity::discard);
            Census before = new Census().chunks(level, chunks).entities(level, chunks);
            Operation.Result result = Operation.assemble(level, Plots.positions(box).stream()
                    .filter(pos -> !level.getBlockState(pos).isAir()).toList());
            Check.that(result.done(), result.message());
            Crafts crafts = Crafts.of(level.getServer());
            HeldCraft craft = crafts.get(result.craft());
            crafts.tilt(craft, 90, 0, 0, 1);
            crafts.move(craft, 0, 30, 0);
            Fit.Plan plan = Fit.plan(level, craft.contents, craft.center, craft.attitude, null);
            Operation.Result done = Operation.disassemble(crafts, craft.id, null);
            Check.that(done.done(), done.message());
            Census after = new Census().chunks(level, chunks).entities(level, chunks);
            Check.LOG.info("ASSY01 fixture laid down: {} of {} blocks kept, drops {}", plan.placing().cells().size(),
                    craft.contents.cells().size(), plan.drops().stream().map(d -> d.stack().toString()).toList());
            Check.LOG.info("ASSY01 fixture laid down, census: {}", before.difference(after));
            // Nothing that was in a block may be gone: every item, fluid and unit of energy is still there.
            before.items.forEach((key, n) -> Check.that(after.items.getOrDefault(key, 0L) >= n,
                    "items lost: " + key + " " + n + " -> " + after.items.getOrDefault(key, 0L)));
            Check.that(before.substances.equals(after.substances), "substances: " + before.substances + " " + after.substances);
            Check.that(before.energy.equals(after.energy), "energy: " + before.energy + " " + after.energy);
            helper.succeed();
        });
    }
}
