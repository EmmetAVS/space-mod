package assy01.spike;

import assy01.Assy01;
import assy01.spike.Moves.Captured;
import assy01.spike.Moves.Placing;
import assy01.spike.Moves.Removal;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The planning spike: each test logs what it saw on lines starting ASSY01. */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpikeTests {
    private static final Logger LOG = LogUtils.getLogger();

    /** With -Dassy01.only=<batch>, the other batches do nothing. */
    private static boolean skip(GameTestHelper helper, String batch) {
        String only = System.getProperty("assy01.only");
        if (only == null ? batch.equals("mods") : !only.equals(batch)) {
            helper.succeed();
            return true;
        }
        return false;
    }

    /** What caused drops and neighbour updates during an operation: the calls that led there, counted. */
    static final java.util.Map<String, Integer> CAUSES = new java.util.HashMap<>();
    static boolean tracing;

    private static void trace(String what) {
        if (tracing) {
            // From our own code outwards: where the chain starts, not where it ends.
            List<String> calls = new ArrayList<>(java.util.Arrays.stream(new Throwable().getStackTrace())
                    .takeWhile(f -> !f.getClassName().endsWith("SpikeTests") || f.getMethodName().contains("trace") || f.getMethodName().contains("lambda$static"))
                    .map(f -> f.getClassName().replaceAll(".*[.]", "") + "." + f.getMethodName()).toList());
            java.util.Collections.reverse(calls);
            calls = calls.stream().limit(11).toList();
            CAUSES.merge(what + ": " + String.join(" > ", calls), 1, Integer::sum);
        }
    }

    static {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent event) -> trace("update"));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof ItemEntity) {
                trace("drop");
            }
        });
    }

    private static List<String> drops(ServerLevel level, BoundingBox box) {
        return level.getEntitiesOfClass(ItemEntity.class, AABB.of(box).inflate(6)).stream()
                .map(e -> e.getItem().toString()).sorted().toList();
    }

    @GameTest(template = "empty", batch = "removal", timeoutTicks = 200)
    public static void removal(GameTestHelper helper) {
        if (skip(helper, "removal")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        for (Removal method : Removal.values()) {
            BlockPos origin = helper.absolutePos(new BlockPos(4, 20 + 20 * method.ordinal(), 4));
            BoundingBox box = Fixture.build(level, origin);
            helper.runAtTickTime(10, () -> {
                Fixture.press(level, origin);
                Captured captured = Moves.capture(level, box);
                Moves.remove(level, origin, captured, method);
                Captured left = Moves.capture(level, box);
                LOG.info("ASSY01 removal {} cells {} ticks {} left {}", method, captured.cells().size(),
                        captured.ticks().size(), left.cells().stream().map(c -> c.state().toString()).toList());
            });
            helper.runAtTickTime(14, () -> LOG.info("ASSY01 removal {} drops {} torch outside {}", method,
                    drops(level, box), level.getBlockState(origin.offset(-1, 0, 6))));
        }
        helper.runAtTickTime(16, helper::succeed);
    }

    /** What differs right after putting back, and 60 ticks on against a copy that never moved. */
    @GameTest(template = "empty", batch = "trip", timeoutTicks = 300)
    public static void roundTrip(GameTestHelper helper) {
        if (skip(helper, "trip")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos control = helper.absolutePos(new BlockPos(4, 20, 4));
        // A block in a chunk that does not tick waits, which would look like a difference.
        net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(control), 3)
                .forEach(c -> level.setChunkForced(c.x, c.z, true));
        BoundingBox controlBox = Fixture.build(level, control);
        Set<String> expected = new TreeSet<>();
        Set<String> before = new TreeSet<>();
        helper.runAtTickTime(10, () -> {
            Fixture.press(level, control);
            before.addAll(Moves.capture(level, controlBox).describe());
        });
        helper.runAtTickTime(70, () -> expected.addAll(Moves.capture(level, controlBox).describe()));
        for (Placing method : Placing.values()) {
            BlockPos origin = helper.absolutePos(new BlockPos(4, 40 + 20 * method.ordinal(), 4));
            BlockPos target = origin.offset(3, 80, 5); // Above, so that its chunks tick as the control's do.
            BoundingBox box = Fixture.build(level, origin);
            BoundingBox there = box.moved(3, 80, 5);
            List<Captured> held = new ArrayList<>();
            helper.runAtTickTime(10, () -> {
                Fixture.press(level, origin);
                held.add(Moves.capture(level, box));
                Moves.remove(level, origin, held.getFirst(), Removal.SILENT);
            });
            helper.runAtTickTime(50, () -> {
                Moves.place(level, target, held.getFirst(), method);
                report("placed", method, held.getFirst().describe(), Moves.capture(level, there).describe());
            });
            helper.runAtTickTime(110, () -> {
                report("after 60", method, expected, Moves.capture(level, there).describe());
                LOG.info("ASSY01 {} drops {}", method, drops(level, there));
            });
        }
        helper.runAtTickTime(112, () -> {
            LOG.info("ASSY01 control changed in 60 ticks: {}", before.stream().filter(s -> !expected.contains(s)).count());
            helper.succeed();
        });
    }

    private static void report(String when, Placing method, Set<String> expected, Set<String> found) {
        List<String> missing = expected.stream().filter(s -> !found.contains(s)).toList();
        List<String> extra = found.stream().filter(s -> !expected.contains(s)).toList();
        LOG.info("ASSY01 {} {} differs {}\n  expected {}\n  found    {}", method, when, missing.size() + extra.size(), missing, extra);
    }

    /** A player with the chest open: what a click gives them after the chest has been taken. */
    @GameTest(template = "empty", batch = "menu")
    public static void openMenu(GameTestHelper helper) {
        if (skip(helper, "menu")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 3, 1));
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        ((Container) level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.DIAMOND, 64));
        GameProfile profile = new GameProfile(UUID.randomUUID(), "spike");
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        player.teleportTo(level, pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        player.openMenu((MenuProvider) level.getBlockEntity(pos));
        BoundingBox box = new BoundingBox(pos);
        Captured captured = Moves.capture(level, box);
        boolean before = player.containerMenu.stillValid(player);
        Moves.remove(level, pos, captured, Removal.SILENT);
        LOG.info("ASSY01 menu valid before {} after {}", before, player.containerMenu.stillValid(player));
        // As a packet handled without the validity check would, or a mod's own menu that has none.
        player.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        LOG.info("ASSY01 menu taken after removal without the check: {} (captured still holds {})",
                player.getInventory().countItem(Items.DIAMOND), captured.cells().getFirst().data().get("Items"));
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "timing", timeoutTicks = 400)
    public static void timing(GameTestHelper helper) {
        if (skip(helper, "timing")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        int[][] sizes = {{10, 10, 20}, {25, 20, 20}, {25, 25, 80}};
        for (int i = 0; i < sizes.length; i++) {
            int[] size = sizes[i];
            BlockPos origin = helper.absolutePos(new BlockPos(4, 20, 4 + 100 * i));
            helper.runAtTickTime(5 + 20 * i, () -> time(level, origin, size));
        }
        helper.runAtTickTime(60, helper::succeed);
    }

    private static void time(ServerLevel level, BlockPos origin, int[] size) {
        BoundingBox box = BoundingBox.fromCorners(origin, origin.offset(size[0] - 1, size[1] - 1, size[2] - 1));
        int n = 0;
        for (BlockPos pos : BlockPos.betweenClosed(Fixture.corners(box).get(0), Fixture.corners(box).get(1))) {
            // One block in 50 is a barrel with 27 stacks.
            level.setBlock(pos, (++n % 50 == 0 ? Blocks.BARREL : Blocks.IRON_BLOCK).defaultBlockState(), Block.UPDATE_CLIENTS);
            if (n % 50 == 0) {
                for (int slot = 0; slot < 27; slot++) {
                    ((Container) level.getBlockEntity(pos)).setItem(slot, new ItemStack(Items.IRON_INGOT, slot + 1));
                }
            }
        }
        long[] t = new long[9];
        t[0] = System.nanoTime();
        Captured captured = Moves.capture(level, box);
        t[1] = System.nanoTime();
        Collection<LevelChunk> chunks = Moves.chunks(level, origin, captured);
        Moves.store(level, chunks);
        t[2] = System.nanoTime();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(captured.save(), new DataOutputStream(bytes));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        t[3] = System.nanoTime();
        Moves.remove(level, origin, captured, Removal.SILENT);
        t[4] = System.nanoTime();
        Moves.store(level, chunks);
        t[5] = System.nanoTime();
        Moves.place(level, origin, captured, Placing.SILENT);
        t[6] = System.nanoTime();
        level.getServer().saveEverything(true, true, true);
        t[7] = System.nanoTime();
        LOG.info("ASSY01 timing {} cells {} chunks: capture {} store {} encode {} ({} bytes) remove {} store {} place {} saveEverything {} ms",
                captured.cells().size(), chunks.size(), ms(t, 1), ms(t, 2), ms(t, 3), bytes.size(), ms(t, 4), ms(t, 5), ms(t, 6), ms(t, 7));
        Moves.remove(level, origin, captured, Removal.SILENT);
    }

    /** Every block state of every registered block, taken out and put back somewhere else. */
    @GameTest(template = "empty", batch = "sweep", timeoutTicks = 400)
    public static void everyState(GameTestHelper helper) {
        if (skip(helper, "sweep")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 20, 4));
        List<net.minecraft.world.level.block.state.BlockState> states = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        for (Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            boolean unbreakable = block.defaultDestroyTime() < 0;
            boolean tagged = block.defaultBlockState().is(net.neoforged.neoforge.common.Tags.Blocks.RELOCATION_NOT_SUPPORTED);
            if (unbreakable || tagged) {
                refused.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath() + (tagged ? "*" : ""));
            }
            block.getStateDefinition().getPossibleStates().stream().filter(state -> !state.isAir()).forEach(states::add);
        }
        int side = 32;
        BoundingBox box = BoundingBox.fromCorners(origin, origin.offset(side - 1, states.size() / (side * side), side - 1));
        List<Moves.Cell> cells = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            cells.add(new Moves.Cell(new BlockPos(i % side, i / (side * side), i / side % side), states.get(i), null));
        }
        Moves.place(level, origin, new Captured(cells, List.of()), Placing.SILENT);
        int[] dropped = new int[4];
        dropped[0] = drops(level, box).size();
        Captured first = Moves.capture(level, box);
        dropped[1] = drops(level, box).size();
        Moves.remove(level, origin, first, Removal.SILENT);
        dropped[2] = drops(level, box).size();
        int left = Moves.capture(level, box).cells().size();
        BlockPos target = origin.offset(5, 60, 3);
        Moves.place(level, target, first, Placing.SILENT);
        Captured second = Moves.capture(level, box.moved(5, 60, 3));
        Set<String> a = first.describe();
        Set<String> b = second.describe();
        LOG.info("ASSY01 sweep states {} captured {} left {} differ {} entities {} drops {} refused {}", states.size(),
                first.cells().size(), left, a.stream().filter(x -> !b.contains(x)).limit(20).toList(),
                first.cells().stream().filter(c -> c.data() != null).map(c -> c.data().getString("id")).distinct().count(),
                java.util.Arrays.toString(dropped) + " " + drops(level, box.moved(5, 60, 3)).size(), refused);
        Moves.remove(level, target, second, Removal.SILENT);
        // Nothing of this may fall into another test's plot.
        level.getEntitiesOfClass(ItemEntity.class, AABB.of(box).inflate(200)).forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** As everyState, one mod at a time, for whatever mods are loaded. */
    @GameTest(template = "empty", batch = "mods", timeoutTicks = 400)
    public static void everyMod(GameTestHelper helper) {
        if (skip(helper, "mods")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        java.util.Map<String, List<net.minecraft.world.level.block.state.BlockState>> mods = new java.util.TreeMap<>();
        for (Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            String mod = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace();
            if (mod.equals(System.getProperty("assy01.mod"))) {
                // Some blocks have thousands of states; the first 200 of each will do here.
                block.getStateDefinition().getPossibleStates().stream().limit(200)
                        .forEach(state -> mods.computeIfAbsent(mod, m -> new ArrayList<>()).add(state));
            }
        }
        mods.forEach((mod, states) -> {
            BlockPos origin = helper.absolutePos(new BlockPos(4, 20, 4));
            int side = 32;
            BoundingBox box = BoundingBox.fromCorners(origin, origin.offset(side - 1, states.size() / (side * side), side - 1));
            List<Moves.Cell> cells = new ArrayList<>();
            for (int i = 0; i < states.size(); i++) {
                cells.add(new Moves.Cell(new BlockPos(i % side, i / (side * side), i / side % side), states.get(i), null));
            }
            String at = "place";
            tracing = true;
            try {
                Moves.place(level, origin, new Captured(cells, List.of()), Placing.SILENT);
                at = "capture";
                Captured first = Moves.capture(level, box);
                at = "remove";
                Moves.remove(level, origin, first, Removal.SILENT);
                int left = Moves.capture(level, box).cells().size();
                BlockPos target = origin.offset(5, 90, 3);
                at = "place again";
                Moves.place(level, target, first, Placing.SILENT);
                Captured second = Moves.capture(level, box.moved(5, 90, 3));
                Set<String> b = second.describe();
                List<String> changed = first.describe().stream().filter(x -> !b.contains(x)).toList();
                LOG.info("ASSY01 mod {} states {} captured {} types {} left {} changed {} drops {} {}", mod, states.size(), first.cells().size(),
                        first.cells().stream().filter(c -> c.data() != null).map(c -> c.data().getString("id")).distinct().count(),
                        left, changed.size(), drops(level, box).size() + drops(level, box.moved(5, 90, 3)).size(),
                        changed.stream().limit(4).map(x -> x.substring(0, Math.min(300, x.length()))).toList());
                // Control: what the game itself changes when it loads the same data at the same place.
                Set<String> reloaded = new TreeSet<>();
                for (Moves.Cell cell : first.cells()) {
                    if (cell.data() != null) {
                        BlockPos pos = origin.offset(cell.local());
                        var data = cell.data().copy();
                        data.putInt("x", pos.getX());
                        data.putInt("y", pos.getY());
                        data.putInt("z", pos.getZ());
                        var entity = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, cell.state(), data, level.registryAccess());
                        if (entity == null || !entity.saveWithId(level.registryAccess()).equals(cell.data())) {
                            reloaded.add(cell.local().toShortString() + " " + cell.state() + " " + cell.data());
                        }
                    }
                }
                LOG.info("ASSY01 mod {} control: reload alone changes {}, of the {} changed by the move {} are among them", mod, reloaded.size(),
                        changed.size(), changed.stream().filter(reloaded::contains).count());
                java.util.Map<String, String> after = new java.util.HashMap<>();
                second.cells().forEach(c -> after.put(c.local().toShortString(), c.state() + " " + c.data()));
                first.cells().stream().filter(c -> changed.contains(c.local().toShortString() + " " + c.state() + " " + c.data()))
                        .collect(Collectors.groupingBy(c -> c.state().getBlock(), Collectors.counting()))
                        .forEach((block, n) -> LOG.info("ASSY01 mod {} changed {} x {}", mod, n, block));
                Set<net.minecraft.world.level.block.Block> shown = new java.util.HashSet<>();
                first.cells().stream().filter(c -> changed.contains(c.local().toShortString() + " " + c.state() + " " + c.data()))
                        .filter(c -> shown.add(c.state().getBlock())).limit(6).forEach(c -> {
                            String x = c.state() + " " + c.data(), y = String.valueOf(after.get(c.local().toShortString()));
                            int i = 0;
                            while (i < Math.min(x.length(), y.length()) && x.charAt(i) == y.charAt(i)) {
                                i++;
                            }
                            int from = Math.max(0, i - 60);
                            LOG.info("ASSY01 mod {} differs {} WAS ..{} NOW ..{}", mod, c.state().getBlock(),
                                    x.substring(from, Math.min(x.length(), i + 90)), y.substring(Math.min(from, y.length()), Math.min(y.length(), i + 90)));
                        });
                CAUSES.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(8)
                        .forEach(e -> LOG.info("ASSY01 cause {} x {}", e.getValue(), e.getKey()));
                Moves.remove(level, target, second, Removal.SILENT);
            } catch (RuntimeException e) {
                Silent.on = false;
                LOG.info("ASSY01 mod {} FAILED at {}", mod, at, e);
            }
        });
        helper.succeed();
    }

    /** How many vanilla blocks can be tipped a quarter turn about x: up becomes south. */
    @GameTest(template = "empty", batch = "tip")
    public static void tipping(GameTestHelper helper) {
        if (skip(helper, "tip")) {
            return;
        }
        ServerLevel level = helper.getLevel();
        java.util.Map<String, List<String>> kinds = new java.util.TreeMap<>();
        for (Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            if (block.defaultDestroyTime() < 0 || block.defaultBlockState().isAir()
                    || !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) {
                continue;
            }
            String worst = "a exact";
            for (var state : block.getStateDefinition().getPossibleStates()) {
                String kind = tip(level, state);
                worst = kind.compareTo(worst) > 0 ? kind : worst;
            }
            kinds.computeIfAbsent(worst, k -> new ArrayList<>()).add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath());
        }
        kinds.forEach((kind, blocks) -> LOG.info("ASSY01 tip {}: {} {}", kind, blocks.size(), blocks));
        helper.succeed();
    }

    private static String tip(ServerLevel level, net.minecraft.world.level.block.state.BlockState state) {
        boolean facingLost = false;
        for (var property : state.getProperties()) {
            if (state.getValue(property) instanceof net.minecraft.core.Direction d) {
                facingLost |= !property.getPossibleValues().contains(switch (d) {
                    case UP -> net.minecraft.core.Direction.SOUTH;
                    case SOUTH -> net.minecraft.core.Direction.DOWN;
                    case DOWN -> net.minecraft.core.Direction.NORTH;
                    case NORTH -> net.minecraft.core.Direction.UP;
                    default -> d;
                });
            }
        }
        Set<String> wanted = new TreeSet<>();
        for (AABB b : state.getShape(level, BlockPos.ZERO).toAabbs()) {
            wanted.add(box(b.minX, 1 - b.maxZ, b.minY, b.maxX, 1 - b.minZ, b.maxY));
        }
        boolean shape = state.getBlock().getStateDefinition().getPossibleStates().stream().anyMatch(other -> {
            Set<String> found = new TreeSet<>();
            other.getShape(level, BlockPos.ZERO).toAabbs().forEach(b -> found.add(box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)));
            return found.equals(wanted);
        });
        return !shape ? "c shape impossible" : facingLost ? "b facing impossible" : "a exact";
    }

    private static String box(double... edges) {
        return java.util.Arrays.stream(edges).mapToObj(e -> String.format("%.3f", e + 0.0)).collect(Collectors.joining(","));
    }

    private static String ms(long[] t, int i) {
        return String.format("%.1f", (t[i] - t[i - 1]) / 1e6);
    }
}
