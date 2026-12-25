package assy01.modtest;

import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.BlockState;
import java.util.HashSet;
import java.util.TreeSet;
import java.util.Set;
import assy01.Turning;
import assy01.Fit;
import assy01.Checks;
import assy01.Contents;
import assy01.CraftLook;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Vec3i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import assy01.Crafts;
import assy01.Faults;
import assy01.HeldCraft;
import assy01.Mover;
import assy01.Operation;
import assy01.Recovery;
import assy01.Relocate;
import assy01.census.Census;
import assy01.mods.Modded;
import assy01.test.Check;
import assy01.test.Plots;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R11: each mod's working setup, built three times. One stays; one has its chunks unloaded and loaded by the
 * game where it stands; one is assembled, held and put back elsewhere. Sixty ticks after they are loaded
 * again, the moved one must be as the reloaded one, and as one that never moved and was watched as long.
 */
@GameTestHolder("assy01mods")
@PrefixGameTestTemplate(false)
public final class SetupTests {
    /** One builder for all three copies: AE2 saves who placed each device. */
    private static final UUID BUILDER = UUID.nameUUIDFromBytes("builder".getBytes());
    private static final int BUILT = 30;
    private static final int LOADED = 40;
    private static final int WATCH = 40;

    @GameTest(template = "empty", batch = "create", timeoutTicks = 3000)
    public static void create(GameTestHelper helper) {
        run(helper, "create", Create.SETUP, 30);
    }

    @GameTest(template = "empty", batch = "mekanism", timeoutTicks = 3000)
    public static void mekanism(GameTestHelper helper) {
        run(helper, "mekanism", Mekanism.SETUP, 33);
    }

    @GameTest(template = "empty", batch = "ae2", timeoutTicks = 3000)
    public static void ae2(GameTestHelper helper) {
        run(helper, "ae2", Ae2.SETUP, 36);
    }

    @GameTest(template = "empty", batch = "immersive", timeoutTicks = 3000)
    public static void immersiveengineering(GameTestHelper helper) {
        run(helper, "immersiveengineering", Immersive.SETUP, 39);
    }

    /**
     * R7: each block of a held multi-block machine draws the same piece of the machine's model as it did in
     * the world. Without that each drew the whole machine, over its neighbours.
     */
    @GameTest(template = "empty", batch = "drawn", timeoutTicks = 3000)
    public static void immersivedrawn(GameTestHelper helper) {
        if (!SweepTests.mods().contains("immersiveengineering")) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 49);
        new Steps().after(Plots.READY, () -> Immersive.SETUP.place(
                new Build(level, site, FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder"))))
        ).after(10, () -> {
            Contents contents = Mover.capture(level, site, Plots.positions(BoundingBox.fromCorners(site, site.offset(Immersive.SETUP.size))).stream()
                    .filter(pos -> !level.getBlockState(pos).isAir()).toList());
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            CraftLook.of(contents).write(buffer);
            Set<Object> pieces = new HashSet<>();
            int parts = 0;
            for (CraftLook.Cell cell : CraftLook.read(buffer).cells()) {
                BlockPos at = site.offset(cell.local());
                Object placed = piece(level.getBlockEntity(at), cell.state());
                if (placed == null) {
                    continue;
                }
                parts++;
                pieces.add(placed);
                Object held = piece(CraftLook.standIn(cell, at.above(100), level.registryAccess()), cell.state());
                Check.that(placed.equals(held), cell.local() + " draws piece " + held + " held, " + placed
                        + " in the world");
            }
            Check.that(parts > 1 && pieces.size() == parts, parts + " parts, " + pieces.size() + " pieces");
        }).run(helper);
    }

    /** The piece of its machine's model that a block draws, as Immersive Engineering asks for it; or null. */
    private static Object piece(BlockEntity entity, BlockState state) {
        try {
            Class<?> provider = Class.forName("blusunrize.immersiveengineering.api.client.IModelOffsetProvider");
            return provider.isInstance(entity) ? provider.getMethod("getModelOffset", BlockState.class, Vec3i.class)
                    .invoke(entity, state, new Vec3i(3, 3, 3)) : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A wire from the structure to a connector outside it: cut at assembly, and its coil not lost. */
    @GameTest(template = "empty", batch = "wirecut", timeoutTicks = 3000)
    public static void immersivecut(GameTestHelper helper) {
        if (!SweepTests.mods().contains("immersiveengineering")) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 43);
        BoundingBox inside = BoundingBox.fromCorners(site, site.offset(2, 1, 0));
        BoundingBox both = BoundingBox.fromCorners(site, site.offset(6, 1, 0));
        BlockPos near = site.offset(2, 1, 0);
        BlockPos far = site.offset(6, 1, 0);
        int[] craft = new int[1];
        new Steps().after(Plots.READY, () -> {
            Build build = new Build(level, site, FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder")));
            for (int x : new int[] {0, 1, 2, 6}) {
                build.set(x, 0, 0, "minecraft:iron_block");
            }
            build.set(0, 1, 0, "immersiveengineering:connector_lv[facing=down]");
            build.set(2, 1, 0, "immersiveengineering:connector_lv_relay[facing=down]");
            build.set(6, 1, 0, "immersiveengineering:connector_lv[facing=down]");
            // One wire that stays on the structure, and one that leaves it.
            var coil = build.use(Build.stack("immersiveengineering:wirecoil_copper", 1), build.at(0, 1, 0), Direction.UP);
            build.use(coil, near, Direction.UP);
            coil = build.use(Build.stack("immersiveengineering:wirecoil_copper", 1), near, Direction.UP);
            build.use(coil, far, Direction.UP);
        }).after(10, () -> {
            String wires = Modded.describe(level, both, site);
            Check.that(wires.equals("[0, 1, 0 - 2, 1, 0, 2, 1, 0 - 6, 1, 0]"), "wires made: " + wires);
            Operation.Result result = Operation.assemble(level,
                    Plots.positions(inside).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList());
            Check.that(result.done(), result.message());
            craft[0] = result.craft();
        }).after(5, () -> {
            Check.that(Modded.describe(level, both, site).equals("[]"), "wires are left");
            Check.that(coils(level, site) == 1, "coils dropped at assembly: " + coils(level, site));
            // Ground for it to come down on, or it would go down to the world's.
            for (int x = 0; x <= 2; x++) {
                level.setBlock(site.offset(x, -1, 0), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            Operation.Result result = Operation.disassemble(Crafts.of(level.getServer()), craft[0], true);
            Check.that(result.done(), result.message());
        }).after(10, () -> {
            String wires = Modded.describe(level, both, site);
            Check.that(wires.equals("[0, 1, 0 - 2, 1, 0]"), "wires after putting back: " + wires);
            Check.that(coils(level, site) == 1, "coils lying about: " + coils(level, site));
        }).run(helper);
    }

    /** Part of a mod's multi-block object is refused, naming it; all of it is taken. */
    @GameTest(template = "empty", batch = "parts", timeoutTicks = 3000)
    public static void partsofwholes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 46);
        Map<String, List<BlockPos>> parts = new java.util.LinkedHashMap<>();
        new Steps().after(Plots.READY, () -> {
            Build build = new Build(level, site, FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder")));
            if (SweepTests.mods().contains("mekanism")) {
                parts.put("mekanism", List.of(build.set(2, 1, 2, "mekanism:digital_miner[facing=north]")));
            }
            if (SweepTests.mods().contains("create")) {
                parts.put("create", List.of(build.set(12, 3, 2, "create:large_water_wheel[axis=x]")));
            }
            if (SweepTests.mods().contains("immersiveengineering")) {
                Immersive.SETUP.place(new Build(level, site.offset(20, 0, 0), build.player));
                parts.put("immersiveengineering", Plots.positions(BoundingBox.fromCorners(site.offset(20, 1, 0),
                        site.offset(24, 1, 4))).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList());
            }
        }).after(20, () -> parts.forEach((mod, some) -> {
            Operation.Result refused = Operation.assemble(level, some);
            Check.LOG.info("ASSY01 part of a multi-block, {}: {}", mod, refused.message());
            Check.that(!refused.done() && refused.message().contains("only part of"), mod + ": " + refused.message());
            int x = some.getFirst().getX() - site.getX();
            BoundingBox all = x < 8 ? BoundingBox.fromCorners(site, site.offset(6, 6, 6))
                    : x < 18 ? BoundingBox.fromCorners(site.offset(9, 0, -1), site.offset(15, 6, 5))
                            : BoundingBox.fromCorners(site.offset(20, 0, 0), site.offset(32, 5, 6));
            Operation.Result taken = Operation.assemble(level,
                    Plots.positions(all).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList());
            Check.LOG.info("ASSY01 whole multi-block, {}: {}", mod, taken.message());
            Check.that(taken.done(), mod + ": " + taken.message());
        })).run(helper);
    }

    /**
     * Each setup laid on its side. A mod's own saved directions are not turned, so its machines may not work
     * as before; nothing they held may be gone, standing or some ticks later.
     */
    @GameTest(template = "empty", batch = "laid", timeoutTicks = 3000)
    public static void setupslaiddown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Setup> setups = Setup.all().stream().filter(one -> SweepTests.mods().contains(one.mod)).toList();
        List<BlockPos> sites = new ArrayList<>();
        for (int i = 0; i < setups.size(); i++) {
            sites.add(Plots.plot(level, 48 + i));
        }
        List<Build> builds = new ArrayList<>();
        List<Census> before = new ArrayList<>();
        List<Contents> built = new ArrayList<>();
        List<List<BlockPos>> laidAt = new ArrayList<>();
        new Steps().after(Plots.READY, () -> {
            for (int i = 0; i < setups.size(); i++) {
                builds.add(new Build(level, sites.get(i), FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder"))));
                setups.get(i).place(builds.get(i));
            }
        }).after(BUILT, () -> {
            for (int i = 0; i < setups.size(); i++) {
                setups.get(i).load(builds.get(i));
            }
        }).after(LOADED, () -> {
            Crafts crafts = Crafts.of(level.getServer());
            for (int i = 0; i < setups.size(); i++) {
                BlockPos site = sites.get(i);
                level.getEntitiesOfClass(ItemEntity.class, around(site)).forEach(ItemEntity::discard);
                before.add(census(level, site));
                Operation.Result result = Operation.assemble(level, inside(level, site, setups.get(i)));
                Check.that(result.done(), setups.get(i).mod + ": " + result.message());
                crafts.tilt(crafts.get(result.craft()), 90, 0, 0, 1);
                crafts.move(crafts.get(result.craft()), 0, 12, 12);
                HeldCraft held = crafts.get(result.craft());
                Fit.Plan plan = Fit.plan(level, held.contents, held.center, held.attitude, null);
                Set<String> exact = new TreeSet<>();
                Set<String> nearest = new TreeSet<>();
                held.contents.cells().forEach(cell -> (Turning.keeps(cell.state(), plan.turn()) ? exact : nearest)
                        .add(Checks.name(cell.state())));
                Check.LOG.info("ASSY01 setup {} on its side: turn exactly {}; in the nearest state they can {}; become items {}",
                        setups.get(i).mod, exact, nearest, plan.drops().stream().map(d -> d.stack().toString()).toList());
                built.add(held.contents);
                laidAt.add(positions(plan.placing()));
                Operation.Result laid = Operation.disassemble(crafts, result.craft(), null);
                Check.LOG.info("ASSY01 setup {} laid down: {}", setups.get(i).mod, laid.message());
                Check.that(laid.done(), setups.get(i).mod + ": " + laid.message());
                kept(level, site, setups.get(i).mod, before.get(i), "at once");
            }
        }).after(100, () -> {
            for (int i = 0; i < setups.size(); i++) {
                kept(level, sites.get(i), setups.get(i).mod, before.get(i), "100 ticks later");
            }
        }).after(1, () -> {
            for (int i = 0; i < setups.size(); i++) {
                if (setups.get(i).mod.equals("create")) {
                    Check.LOG.info("ASSY01 create tank laid, before breaking a part: {}", census(level, sites.get(i)).substances);
                }
            }
        }).after(1, () -> {
            Crafts crafts = Crafts.of(level.getServer());
            for (int i = 0; i < setups.size(); i++) {
                Operation.Result result = Operation.assemble(level,
                        laidAt.get(i).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList());
                Check.that(result.done(), setups.get(i).mod + ": " + result.message());
                HeldCraft held = crafts.get(result.craft());
                crafts.tilt(held, -90, 0, 0, 1);
                crafts.move(held, 0, 16, 0);
                Fit.Plan plan = Fit.plan(level, held.contents, held.center, held.attitude, null);
                Operation.Result stood = Operation.disassemble(crafts, result.craft(), null);
                Check.that(stood.done(), setups.get(i).mod + ": " + stood.message());
                List<String> differ = Plots.differences(states(built.get(i)),
                        states(Mover.capture(level, lowest(positions(plan.placing())), positions(plan.placing()))));
                Check.LOG.info("ASSY01 setup {} stood up after lying: {} states not as built: {}", setups.get(i).mod,
                        differ.stream().filter(line -> line.startsWith("-")).count(), differ);
            }
        }).run(helper);
    }

    /** Each setup put back upright facing another way: everything there, nothing dropped, the machines at work. */
    @GameTest(template = "empty", batch = "turned", timeoutTicks = 3000)
    @SuppressWarnings("unchecked")
    public static void setupsturned(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Setup> setups = Setup.all().stream().filter(one -> SweepTests.mods().contains(one.mod)).toList();
        List<BlockPos> sites = new ArrayList<>();
        for (int i = 0; i < setups.size(); i++) {
            sites.add(Plots.plot(level, 64 + i));
        }
        List<Build> builds = new ArrayList<>();
        List<List<BlockPos>> machines = new ArrayList<>();
        List<String> first = new ArrayList<>();
        List<Census> had = new ArrayList<>();
        List<List<BlockPos>> placedAt = new ArrayList<>();
        List<BlockPos> tanks = new ArrayList<>();
        List<String> start = new ArrayList<>();
        List<Integer> workingBefore = new ArrayList<>();
        new Steps().after(Plots.READY, () -> {
            for (int i = 0; i < setups.size(); i++) {
                builds.add(new Build(level, sites.get(i), FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder"))));
                setups.get(i).place(builds.get(i));
            }
        }).after(BUILT, () -> {
            for (int i = 0; i < setups.size(); i++) {
                setups.get(i).load(builds.get(i));
            }
        }).after(LOADED, () -> {
        }).after(5, () -> {
            builds.forEach(build -> setups.get(builds.indexOf(build)).topUp(build));
            for (int i = 0; i < setups.size(); i++) {
                if (setups.get(i).mod.equals("create")) {
                    // Fuller than one half of the tank holds, so that a part left out would show.
                    builds.get(i).fill(builds.get(i).at(7, 1, 0), new FluidStack(Fluids.WATER, 40_000));
                }
            }
        }).after(2, () -> {
            for (int i = 0; i < setups.size(); i++) {
                for (BlockPos m : setups.get(i).machines()) {
                    start.add(data(level, sites.get(i).offset(m)));
                }
            }
        }).after(40, () -> {
            int k = 0;
            for (int i = 0; i < setups.size(); i++) {
                int working = 0;
                for (BlockPos m : setups.get(i).machines()) {
                    working += data(level, sites.get(i).offset(m)).equals(start.get(k++)) ? 0 : 1;
                }
                workingBefore.add(working);
            }
            Crafts crafts = Crafts.of(level.getServer());
            for (int i = 0; i < setups.size(); i++) {
                BlockPos site = sites.get(i);
                level.getEntitiesOfClass(ItemEntity.class, around(site)).forEach(ItemEntity::discard);
                Census before = census(level, site);
                had.add(before);
                Operation.Result result = Operation.assemble(level, inside(level, site, setups.get(i)));
                Check.that(result.done(), setups.get(i).mod + ": " + result.message());
                HeldCraft held = crafts.get(result.craft());
                crafts.tilt(held, 90, 0, 1, 0);
                crafts.move(held, 0, 0, 24);
                Fit.Plan plan = Fit.plan(level, held.contents, held.center, held.attitude, null);
                Check.that(!plan.turn().lying() && plan.drops().isEmpty(), setups.get(i).mod + ": " + plan.drops());
                BlockPos origin = held.contents.origin();
                machines.add(setups.get(i).machines().stream()
                        .map(m -> plan.placing().origin().offset(plan.turn().apply(site.offset(m).subtract(origin))))
                        .toList());
                Operation.Result turned = Operation.disassemble(crafts, result.craft(), null);
                Check.that(turned.done(), setups.get(i).mod + ": " + turned.message());
                placedAt.add(positions(plan.placing()));
                if (setups.get(i).mod.equals("create")) {
                    tanks.add(plan.placing().origin().offset(plan.turn().apply(site.offset(8, 3, 1).subtract(origin))));
                }
                // Power again, wherever the machine takes it now.
                for (BlockPos pos : positions(plan.placing())) {
                    builds.get(i).charge(pos, 32_000);
                }
                Census now = census(level, site);
                before.items.forEach((key, n) -> Check.that(now.items.getOrDefault(key, 0L) >= n, "items lost " + key));
                Check.that(before.substances.equals(now.substances), before.substances + " " + now.substances);
            }
        }).after(5, () -> machines.forEach(some -> some.forEach(pos -> first.add(data(level, pos)))))
                .after(40, () -> {
                    int k = 0;
                    for (int i = 0; i < setups.size(); i++) {
                        int working = 0;
                        for (BlockPos pos : machines.get(i)) {
                            boolean changed = !data(level, pos).equals(first.get(k++));
                            working += changed ? 1 : 0;
                            if (!changed) {
                                Check.LOG.info("ASSY01 setup {} turned a quarter: still at {} {}: {}", setups.get(i).mod,
                                        pos.toShortString(), level.getBlockState(pos), data(level, pos));
                            }
                        }
                        Check.LOG.info("ASSY01 setup {} turned a quarter: {} of {} machines change, {} before",
                                setups.get(i).mod, working, machines.get(i).size(), workingBefore.get(i));
                        if (setups.get(i).mod.equals("create")) {
                            BlockPos corner = tanks.get(0);
                            Check.LOG.info("ASSY01 create tank turned, before breaking a part: {}",
                                    census(level, sites.get(i)).substances);
                            level.removeBlock(corner, false);
                        }
                        // Create's belt has carried its load off its end by now.
                        Check.that(setups.get(i).mod.equals("create") || working >= workingBefore.get(i),
                                setups.get(i).mod + ": stopped working after a quarter turn");
                        // Immersive Engineering puts a broken multi-block back into its blocks by the way it
                        // faces. Turned wrongly, they would land outside it, over whatever is there.
                        if (setups.get(i).mod.equals("immersiveengineering")) {
                            String outside = breakOne(level, machines.get(i).getFirst(), new HashSet<>(placedAt.get(i)));
                            Check.that(outside.isEmpty(), "broken multi-block: " + outside);
                        }
                        // Ingots that a belt has carried off its end lie in the world; none may be gone.
                        Census now = census(level, sites.get(i));
                        had.get(i).items.forEach((key, n) -> {
                            if (key.toString().contains("iron_ingot")) {
                                Check.that(now.items.getOrDefault(key, 0L) >= n, "ingots gone: " + n + " -> " + now.items);
                            }
                        });
                    }
                }).after(10, () -> {
                    for (int i = 0; i < setups.size(); i++) {
                        if (setups.get(i).mod.equals("create")) {
                            Check.LOG.info("ASSY01 create tank turned, a part broken: {}", census(level, sites.get(i)).substances);
                        }
                    }
                }).run(helper);
    }

    /** Every part of a Create tank around {@code near} is inside what its controller says the tank is. */
    private static void consistent(ServerLevel level, BlockPos near) {
        for (BlockPos pos : BlockPos.betweenClosed(near.offset(-5, -5, -5), near.offset(5, 5, 5))) {
            if (level.getBlockEntity(pos) == null || !BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())
                    .toString().equals("create:fluid_tank")) {
                continue;
            }
            CompoundTag data = level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess());
            BlockPos controller = NbtUtils.readBlockPos(data, "Controller").orElse(pos.immutable());
            CompoundTag held = level.getBlockEntity(controller).saveWithoutMetadata(level.registryAccess());
            BlockPos from = pos.subtract(controller);
            int size = held.getInt("Size");
            Check.that(from.getX() >= 0 && from.getX() < size && from.getZ() >= 0 && from.getZ() < size
                    && from.getY() >= 0 && from.getY() < held.getInt("Height"), "tank part " + from.toShortString()
                    + " from a controller of size " + size + " and height " + held.getInt("Height"));
        }
    }

    private static String breakOne(ServerLevel level, BlockPos part, Set<BlockPos> footprint) {
        Map<BlockPos, BlockState> before = new HashMap<>();
        BlockPos.betweenClosed(part.offset(-9, -5, -9), part.offset(9, 7, 9))
                .forEach(pos -> before.put(pos.immutable(), level.getBlockState(pos)));
        Block multiblock = level.getBlockState(part).getBlock();
        level.removeBlock(part, false);
        List<String> outside = before.entrySet().stream()
                .filter(e -> !level.getBlockState(e.getKey()).equals(e.getValue()) && !footprint.contains(e.getKey()))
                .map(e -> e.getKey().subtract(part).toShortString() + " " + level.getBlockState(e.getKey())).toList();
        long left = before.keySet().stream().filter(pos -> level.getBlockState(pos).is(multiblock)).count();
        Check.LOG.info("ASSY01 multi-block broken after a quarter turn: {} parts left, {} changes outside it", left,
                outside.size());
        return outside.isEmpty() && left == 0 ? "" : left + " parts left, outside: " + outside;
    }

    private static BlockPos lowest(List<BlockPos> all) {
        return new BlockPos(all.stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                all.stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                all.stream().mapToInt(BlockPos::getZ).min().orElseThrow());
    }

    private static List<BlockPos> positions(Contents contents) {
        return contents.cells().stream().map(cell -> contents.origin().offset(cell.local())).toList();
    }

    private static List<String> states(Contents contents) {
        return contents.cells().stream().map(c -> c.local().toShortString() + " " + c.state()).toList();
    }

    /**
     * A part of each mod multi-block is broken after the structure was moved, moved and turned a quarter,
     * and laid on its side. The copy that was only moved is the control: the others may lose no more than
     * it does, and no fluid at all. Upright, nothing outside the structure may change; a multi-block of
     * Immersive Engineering laid on its side cannot face as it lies, and what it then writes is reported.
     */
    @GameTest(template = "empty", batch = "multiblocks", timeoutTicks = 3000)
    public static void multiblocksbroken(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Setup> setups = Setup.all().stream()
                .filter(one -> !one.mod.equals("ae2") && SweepTests.mods().contains(one.mod)).toList();
        String[] how = {"moved", "turned a quarter", "laid"};
        List<BlockPos> sites = new ArrayList<>();
        for (int i = 0; i < setups.size() * how.length; i++) {
            sites.add(Plots.plot(level, 70 + i));
        }
        List<Build> builds = new ArrayList<>();
        List<Census> before = new ArrayList<>();
        List<BlockPos> broken = new ArrayList<>();
        List<String> wrong = new ArrayList<>();
        List<Set<BlockPos>> footprints = new ArrayList<>();
        List<BlockPos> valves = new ArrayList<>();
        Map<String, List<String>> moved = new HashMap<>();
        Map<BlockPos, BlockState> taken = new HashMap<>();
        new Steps().after(Plots.READY, () -> {
            for (int i = 0; i < sites.size(); i++) {
                builds.add(new Build(level, sites.get(i), FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder"))));
                Setup setup = setups.get(i / how.length);
                setup.place(builds.get(i));
                if (setup.mod.equals("create")) {
                    for (int x = 2; x <= 4; x++) {
                        builds.get(i).set(x, 1, 5, "create:item_vault[axis=x]");
                    }
                }
            }
        }).after(BUILT, () -> {
            for (int i = 0; i < sites.size(); i++) {
                Build build = builds.get(i);
                setups.get(i / how.length).load(build);
                if (setups.get(i / how.length).mod.equals("create")) {
                    // Fuller than one half of the tank holds, so that a part left out would show.
                    build.fill(build.at(7, 1, 0), new FluidStack(Fluids.WATER, 40_000));
                    Check.that(build.insert(build.at(2, 1, 5), Build.stack("minecraft:gold_ingot", 40)) == 40, "vault");
                }
            }
        }).after(LOADED, () -> {
            Crafts crafts = Crafts.of(level.getServer());
            for (int i = 0; i < sites.size(); i++) {
                BlockPos site = sites.get(i);
                Setup setup = setups.get(i / how.length);
                level.getEntitiesOfClass(ItemEntity.class, around(site)).forEach(ItemEntity::discard);
                before.add(census(level, site));
                Operation.Result result = Operation.assemble(level, inside(level, site, setup));
                Check.that(result.done(), setup.mod + ": " + result.message());
                HeldCraft held = crafts.get(result.craft());
                if (i % how.length == 1) {
                    crafts.tilt(held, 90, 0, 1, 0);
                } else if (i % how.length == 2) {
                    crafts.tilt(held, 90, 0, 0, 1);
                }
                crafts.move(held, 0, i % how.length == 2 ? 12 : 0, 24);
                Fit.Plan plan = Fit.plan(level, held.contents, held.center, held.attitude, null);
                BlockPos origin = held.contents.origin();
                // Where the parts to be broken end up.
                List<BlockPos> parts = switch (setup.mod) {
                    case "create" -> List.of(new BlockPos(8, 3, 1), new BlockPos(3, 1, 5));
                    case "mekanism" -> List.of(new BlockPos(7, 3, 2));
                    default -> setup.machines();
                };
                Operation.Result put = Operation.disassemble(crafts, result.craft(), null);
                Check.that(put.done(), setup.mod + ": " + put.message());
                parts.forEach(part -> broken.add(plan.placing().origin()
                        .offset(plan.turn().apply(site.offset(part).subtract(origin)))));
                broken.add(null);
                footprints.add(new HashSet<>(positions(plan.placing())));
                valves.add(setup.mod.equals("mekanism") ? plan.placing().origin()
                        .offset(plan.turn().apply(site.offset(5, 2, 1).subtract(origin))) : null);
            }
        }).after(40, () -> {
            int at = 0;
            for (int i = 0; i < sites.size(); i++, at++) {
                Check.LOG.info("ASSY01 multi-block {} {}: before breaking {}", setups.get(i / how.length).mod,
                        how[i % how.length], census(level, sites.get(i)).substances);
                Census stands = census(level, sites.get(i));
                Check.that(stands.substances.equals(before.get(i).substances),
                        "put back: " + stands.substances + ", before " + before.get(i).substances);
                // The laid tank is parted and joined again into shapes of its own: there a part may hold more
                // than the rest has room for, as in any tank. What must hold is that every part is where its
                // controller looks for it.
                boolean create = setups.get(i / how.length).mod.equals("create");
                if (create) {
                    consistent(level, broken.get(at));
                    if (i % how.length == 2) {
                        at++;
                    }
                }
                // Mekanism's water is in none of its blocks' data: ask a valve.
                if (valves.get(i) != null) {
                    String holds = builds.get(i).holds(valves.get(i));
                    Check.that(holds.contains("20000 minecraft:water"), how[i % how.length] + ": " + holds);
                }
                for (; broken.get(at) != null; at++) {
                    BlockPos part = broken.get(at);
                    Check.that(!level.getBlockState(part).isAir(), "nothing to break at " + part.toShortString());
                    taken.put(part, level.getBlockState(part));
                    if (setups.get(i / how.length).mod.equals("immersiveengineering")) {
                        // A multi-block lying on its side cannot face the way it lies: only said, not judged.
                        String outside = breakOne(level, part, footprints.get(i));
                        Check.LOG.info("ASSY01 multi-block {} broken: outside the structure {}", how[i % how.length],
                                outside);
                        if (i % how.length != 2 && !outside.isEmpty()) {
                            wrong.add(how[i % how.length] + " writes outside: " + outside);
                        }
                    } else {
                        level.removeBlock(part, false);
                    }
                }
            }
        }).after(40, () -> {
            for (int i = 0; i < sites.size(); i++) {
                String which = setups.get(i / how.length).mod + " " + how[i % how.length];
                Census now = census(level, sites.get(i));
                List<String> lost = new ArrayList<>();
                before.get(i).items.forEach((key, n) -> {
                    if (now.items.getOrDefault(key, 0L) < n) {
                        lost.add(key + " " + n + " -> " + now.items.getOrDefault(key, 0L));
                    }
                });
                Check.LOG.info("ASSY01 multi-block {}: a part broken {}, before all {}, items short {}", which,
                        now.substances, before.get(i).substances, lost);
                // What a mod itself loses when a part goes is what it loses from the copy only moved.
                if (i % how.length == 0) {
                    moved.put(setups.get(i / how.length).mod, lost);
                }
                if (!now.substances.equals(before.get(i).substances)
                        || !lost.equals(moved.get(setups.get(i / how.length).mod))) {
                    wrong.add(which);
                }
            }
            Check.that(wrong.isEmpty(), "breaking a part loses or makes: " + wrong);
            // Mekanism keeps the content while the tank is open: close it again.
            for (int i = 0; i < sites.size(); i++) {
                if (valves.get(i) != null) {
                    BlockPos site = sites.get(i);
                    taken.entrySet().stream().filter(entry -> footprints.get(sites.indexOf(site)).contains(entry.getKey()))
                            .forEach(entry -> level.setBlockAndUpdate(entry.getKey(), entry.getValue()));
                }
            }
        }).after(40, () -> {
            for (int i = 0; i < sites.size(); i++) {
                if (valves.get(i) != null) {
                    String holds = builds.get(i).holds(valves.get(i));
                    Check.LOG.info("ASSY01 multi-block mekanism {}: closed again, holds {}", how[i % how.length], holds);
                    Check.that(holds.contains("20000 minecraft:water"), how[i % how.length] + ": " + holds);
                }
            }
        }).run(helper);
    }

    /** Items and fluids are all still somewhere. What a machine used up while working is allowed for by name. */
    private static void kept(ServerLevel level, BlockPos site, String mod, Census before, String when) {
        Census now = census(level, site);
        Check.LOG.info("ASSY01 setup {} laid down, {}: {}", mod, when, before.difference(now).stream()
                .filter(line -> !line.startsWith("block ")).toList());
        if (when.equals("at once")) {
            before.items.forEach((key, n) -> Check.that(now.items.getOrDefault(key, 0L) >= n,
                    mod + ": items lost " + key + " " + n + " -> " + now.items.getOrDefault(key, 0L)));
            Check.that(before.substances.equals(now.substances), mod + ": " + before.substances + " " + now.substances);
        }
    }

    /**
     * The same cut wire, with assembly cut off after each step and recovered: one coil when the wire was
     * cut and none when nothing happened, and the wire that stays on the structure kept either way.
     */
    @GameTest(template = "empty", batch = "wirerecovery", timeoutTicks = 3000)
    public static void immersiverecovery(GameTestHelper helper) {
        if (!SweepTests.mods().contains("immersiveengineering")) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos site = Plots.plot(level, 58);
        BoundingBox inside = BoundingBox.fromCorners(site, site.offset(2, 1, 0));
        BoundingBox both = BoundingBox.fromCorners(site, site.offset(6, 1, 0));
        BlockPos near = site.offset(2, 1, 0);
        BlockPos far = site.offset(6, 1, 0);
        String stays = "0, 1, 0 - 2, 1, 0";
        String all = "[" + stays + ", 2, 1, 0 - 6, 1, 0]";
        Build[] build = new Build[1];
        Steps steps = new Steps().after(Plots.READY, () -> {
            build[0] = new Build(level, site, FakePlayerFactory.get(level, new GameProfile(BUILDER, "builder")));
            for (int x : new int[] {0, 1, 2, 6}) {
                build[0].set(x, 0, 0, "minecraft:iron_block");
            }
            for (int x = 0; x <= 2; x++) {
                level.setBlock(site.offset(x, -1, 0), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            build[0].set(0, 1, 0, "immersiveengineering:connector_lv[facing=down]");
            build[0].set(2, 1, 0, "immersiveengineering:connector_lv_relay[facing=down]");
            build[0].set(6, 1, 0, "immersiveengineering:connector_lv[facing=down]");
            var coil = build[0].use(Build.stack("immersiveengineering:wirecoil_copper", 1), build[0].at(0, 1, 0), Direction.UP);
            build[0].use(coil, near, Direction.UP);
        });
        for (Operation.Step step : new Operation.Step[] {Operation.Step.CHECK, Operation.Step.SAVE,
                Operation.Step.RECORD, Operation.Step.CHANGE, Operation.Step.STORE, Operation.Step.DROP,
                Operation.Step.CLOSE}) {
            boolean happens = step != Operation.Step.CHECK && step != Operation.Step.SAVE;
            int[] craft = new int[1];
            steps.after(5, () -> {
                level.getEntitiesOfClass(ItemEntity.class, around(site)).forEach(ItemEntity::discard);
                var coil = build[0].use(Build.stack("immersiveengineering:wirecoil_copper", 1), near, Direction.UP);
                build[0].use(coil, far, Direction.UP);
            }).after(5, () -> {
                Check.that(Modded.describe(level, both, site).equals(all), "wires made: " + Modded.describe(level, both, site));
                Faults.halt = (operation, after, chunks) -> {
                    if (operation.equals("assemble") && after == step) {
                        Faults.halt = null;
                        throw new Halt();
                    }
                };
                java.util.Set<Integer> others = Crafts.of(level.getServer()).all().stream().map(held -> held.id)
                        .collect(java.util.stream.Collectors.toSet());
                try {
                    Operation.assemble(level,
                            Plots.positions(inside).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList());
                    Check.that(false, "not cut off at " + step);
                } catch (Halt e) {
                    // Cut off, as intended.
                } finally {
                    Faults.reset();
                }
                Recovery.run(level.getServer());
                Recovery.run(level.getServer());
                Crafts crafts = Crafts.of(level.getServer());
                crafts.all().stream().filter(held -> !others.contains(held.id)).forEach(held -> craft[0] = held.id);
                Check.that(happens == (craft[0] != 0), step + ": craft " + craft[0]);
            }).after(5, () -> {
                int expected = happens ? 1 : 0;
                Check.that(coils(level, site) == expected, step + ": coils " + coils(level, site) + " not " + expected);
                Check.that(Modded.describe(level, both, site).equals(happens ? "[]" : all),
                        step + ": wires " + Modded.describe(level, both, site));
                if (happens) {
                    Operation.Result result = Operation.disassemble(Crafts.of(level.getServer()), craft[0], true);
                    Check.that(result.done(), result.message());
                }
            }).after(10, () -> {
                String wires = Modded.describe(level, both, site);
                Check.that(wires.equals(happens ? "[" + stays + "]" : all), step + ": wires at the end " + wires);
                Check.that(coils(level, site) == (happens ? 1 : 0), step + ": coils at the end " + coils(level, site));
                Check.LOG.info("ASSY01 recovery of a cut wire, after {}: ok", step);
                if (!happens) {
                    // Break the outside wire's connector and put it back, so that the next round starts alike.
                    level.destroyBlock(far, false);
                    build[0].set(6, 1, 0, "immersiveengineering:connector_lv[facing=down]");
                }
            });
        }
        steps.run(helper);
    }

    private static final class Halt extends Error {}

    /** A block entity left where a block was taken would be saved with whatever comes there next. */
    private static void noneLeft(ServerLevel level, List<BlockPos> taken) {
        List<String> left = taken.stream()
                .filter(pos -> level.getChunkAt(pos).getBlockEntitiesPos().contains(pos))
                .map(pos -> pos.toShortString() + " " + level.getChunkAt(pos).getBlockEntity(pos)).toList();
        Check.that(left.isEmpty(), "block entities left behind: " + left);
    }

    private static int coils(ServerLevel level, BlockPos site) {
        return level.getEntitiesOfClass(ItemEntity.class, around(site)).stream()
                .filter(e -> e.getItem().is(Build.item("immersiveengineering:wirecoil_copper")))
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static void run(GameTestHelper helper, String mod, Setup setup, int plot) {
        if (!SweepTests.mods().contains(mod)) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos stays = Plots.plot(level, plot);
        BlockPos reloaded = Plots.plot(level, plot + 1);
        BlockPos moved = Plots.plot(level, plot + 2);
        BlockPos target = moved.offset(3, 40, 5);
        List<BlockPos> sites = List.of(stays, reloaded, moved);
        List<Build> builds = new ArrayList<>();
        Map<String, Object> seen = new HashMap<>();
        List<ChunkPos> control = Plots.chunks(reloaded);
        int[] craft = new int[1];
        new Steps().after(Plots.READY, () -> {
            for (BlockPos site : sites) {
                // A stand-in with no client: mods send their own packets to real players.
                Build build = new Build(level, site, FakePlayerFactory.get(level,
                        new GameProfile(BUILDER, "builder")));
                builds.add(build);
                setup.place(build);
            }
        }).after(BUILT, () -> builds.forEach(setup::load)).after(LOADED, () -> {
            sites.forEach(site -> level.getEntitiesOfClass(ItemEntity.class, around(site)).forEach(ItemEntity::discard));
            seen.put("first", describe(level, stays, setup));
        }).after(5, () -> {
            builds.forEach(setup::topUp);
        }).after(2, () -> {
            for (BlockPos machine : setup.machines()) {
                Check.that(!data(level, stays.offset(machine)).equals(line((List<?>) seen.get("first"), machine)),
                        mod + ": not at work: " + machine.toShortString() + " " + data(level, stays.offset(machine)));
            }
            for (BlockPos holder : setup.holders()) {
                Check.that(assy01.Stuff.holds(level.getBlockEntity(stays.offset(holder))
                        .saveWithoutMetadata(level.registryAccess())),
                        mod + ": nothing in " + holder.toShortString() + " " + data(level, stays.offset(holder)));
            }
            for (BlockPos site : sites) {
                seen.put("census " + site, census(level, site));
            }
            seen.put("before", describe(level, reloaded, setup));
            String wired = Modded.describe(level, box(moved, setup), moved);
            seen.put("wires", wired);
            Check.LOG.info("ASSY01 setup {} wires: {}", mod, wired);
            Check.that(setup.wires() == 0 || wired.contains(" - "), mod + ": no wire was made");
            // What is put back comes down until it rests: give it ground at the height it left from.
            List<BlockPos> blocks = inside(level, moved, setup);
            int lowest = blocks.stream().mapToInt(BlockPos::getY).min().orElseThrow() - moved.getY();
            for (BlockPos pos : BlockPos.betweenClosed(target.offset(-1, lowest - 1, -1),
                    target.offset(setup.size.getX() + 1, lowest - 1, setup.size.getZ() + 1))) {
                level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            Operation.Result result = Operation.assemble(level, blocks);
            Check.that(result.done(), mod + ": " + result.message());
            craft[0] = result.craft();
            noneLeft(level, blocks);
            Steps.release(level, control);
        }).after(WATCH + 1, () -> seen.put("never moved", describe(level, stays, setup)))
                .when(() -> Steps.gone(level, control), () -> {
                    Steps.restore(level, control);
                    Crafts crafts = Crafts.of(level.getServer());
                    HeldCraft held = crafts.get(craft[0]);
                    crafts.move(held, target.getX() - moved.getX(), target.getY() - moved.getY(), target.getZ() - moved.getZ());
                    Operation.Result result = Operation.disassemble(crafts, craft[0], true);
                    Check.that(result.done(), mod + ": " + result.message());
                }).after(WATCH, () -> {
                    List<String> control60 = describe(level, reloaded, setup);
                    List<String> moved60 = describe(level, target, setup);
                    List<String> never = (List<String>) seen.get("never moved");
                    List<String> fromControl = Plots.differences(control60, moved60);
                    List<String> fromNever = Plots.differences(never, moved60);
                    Check.LOG.info("ASSY01 setup {}: {} lines; moved differs from reloaded in {}, from never moved in {}; reloaded from never moved in {}",
                            mod, moved60.size(), fromControl.size() / 2, fromNever.size() / 2,
                            Plots.differences(never, control60).size() / 2);
                    for (BlockPos asked : setup.asked()) {
                        String kept = builds.get(1).holds(reloaded.offset(asked));
                        String there = new Build(level, target, builds.get(2).player).holds(target.offset(asked));
                        Check.LOG.info("ASSY01 setup {} at {} holds: moved {} reloaded {} never moved {}", mod,
                                asked.toShortString(), there, kept, builds.get(0).holds(stays.offset(asked)));
                        Check.that(there.equals(kept), mod + ": " + asked.toShortString() + " holds " + there
                                + ", the reloaded one " + kept);
                    }
                    fromControl.forEach(line -> Check.LOG.info("ASSY01 setup {} vs reloaded {}", mod, line));
                    fromNever.forEach(line -> Check.LOG.info("ASSY01 setup {} vs never {}", mod, line));
                    Census before = (Census) seen.get("census " + moved);
                    // The same chunks hold where it was and where it is.
                    Census after = census(level, moved);
                    Check.LOG.info("ASSY01 setup {} census: {} | moved, against before: {}", mod, after.summary(),
                            before.difference(after));
                    Check.LOG.info("ASSY01 setup {} census, never moved against itself before: {}", mod,
                            ((Census) seen.get("census " + stays)).difference(census(level, stays)));
                    String wires = Modded.describe(level, box(target, setup), target);
                    Check.that(wires.equals(seen.get("wires")), mod + ": wires were " + seen.get("wires") + ", are " + wires);
                    // Neither the control nor the craft may hold fewer or more items than before.
                    Check.that(before.items.equals(after.items), mod + ": items " + before.items + " became " + after.items);
                    // Ticks count in the comparison: machinery goes on from where it stopped (R4).
                    Check.none(fromControl, mod + ": differs from the reloaded one");
                }).run(helper);
    }

    private static AABB around(BlockPos site) {
        return new AABB(site).inflate(60);
    }

    private static BoundingBox box(BlockPos site, Setup setup) {
        return BoundingBox.fromCorners(site, site.offset(setup.size));
    }

    private static List<BlockPos> inside(ServerLevel level, BlockPos site, Setup setup) {
        return Plots.positions(box(site, setup)).stream()
                .filter(pos -> !level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(Blocks.BARRIER)).toList();
    }

    /** Relative to the site, positions inside the data too. */
    private static List<String> describe(ServerLevel level, BlockPos site, Setup setup) {
        Contents contents = Mover.capture(level, site, inside(level, site, setup));
        return Plots.describe(Relocate.move(contents, contents.dimension(), BlockPos.ZERO)).stream()
                .map(SetupTests::withoutNames).toList();
    }

    /** Names a mod makes up for each copy, which differ between any two copies. */
    private static String withoutNames(String line) {
        return line.replaceAll("\\[I;-?\\d{5,},-?\\d+,-?\\d+,-?\\d+\\]", "[id]");
    }

    private static String data(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        return entity == null ? "" : entity.saveWithId(level.registryAccess()).toString();
    }

    private static String line(List<?> described, BlockPos local) {
        return described.stream().map(Object::toString).filter(s -> s.startsWith(local.toShortString() + " "))
                .map(s -> s.substring(s.indexOf("] ") + 2)).findFirst().orElse("");
    }

    private static Census census(ServerLevel level, BlockPos site) {
        List<ChunkPos> chunks = Plots.chunks(site);
        return new Census().chunks(level, chunks).entities(level, chunks);
    }
}
