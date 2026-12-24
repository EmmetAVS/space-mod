package assy01.measure;

import assy01.Assy01;
import assy01.Choice;
import assy01.CraftLook;
import assy01.Crafts;
import assy01.Faults;
import assy01.HeldCraft;
import assy01.Operation;
import assy01.test.Players;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The measurements of R8, in a dedicated server: {@code -Dassy01.measure=file} appends rows to the file
 * and stops the server. With {@code -Dassy01.busy} there are two players and, before each operation, a
 * change in every chunk around them.
 */
@EventBusSubscriber(modid = Assy01.MOD_ID)
public final class Measure {
    private static final String OUT = System.getProperty("assy01.measure");
    private static final boolean BUSY = Boolean.getBoolean("assy01.busy");
    private static final int WARM = 2;
    private static final int REPEATS = 7;
    private static final BlockPos AT = new BlockPos(64, -60, 64);
    private static final int TICKS_TIMED = 600;
    private static final int ROUNDS = 3;

    /** Width, height and depth: exactly the numbers of blocks R8 names. */
    private static final int[][] SIZES = BUSY ? new int[][] {{20, 5, 20}, {50, 20, 50}}
            : new int[][] {{20, 5, 20}, {25, 16, 25}, {50, 20, 50}};

    private static final List<Runnable> QUEUE = new ArrayList<>();
    private static final List<Integer> PAUSES = new ArrayList<>();
    private static int pause;
    private static boolean started;
    private static int flip;
    private static long tickBegan;
    private static List<Long> timing;

    private static void then(int ticks, Runnable action) {
        QUEUE.add(action);
        PAUSES.add(ticks);
    }

    @SubscribeEvent
    static void before(ServerTickEvent.Pre event) {
        tickBegan = System.nanoTime();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (OUT == null) {
            return;
        }
        if (timing != null) {
            timing.add(System.nanoTime() - tickBegan);
        }
        MinecraftServer server = event.getServer();
        if (!started) {
            started = true;
            plan(server);
        }
        if (pause-- > 0) {
            return;
        }
        if (QUEUE.isEmpty()) {
            server.halt(false);
            return;
        }
        pause = PAUSES.removeFirst();
        QUEUE.removeFirst().run();
    }

    private static void plan(MinecraftServer server) {
        ServerLevel level = server.overworld();
        then(100, () -> {
            if (BUSY) {
                Players.join(level, AT.offset(25, 40, -20), "first");
                Players.join(level, AT.offset(600, 40, 600), "second");
            } else {
                Players.join(level, AT.offset(25, 40, -20), "first");
            }
        });
        // The chunks around the players take a while.
        then(BUSY ? 600 : 200, () -> {});
        for (int[] size : SIZES) {
            int blocks = size[0] * size[1] * size[2];
            then(60, () -> build(level, size));
            int[] craft = new int[1];
            for (int i = 0; i < REPEATS; i++) {
                int repeat = i - WARM;
                then(10, () -> {
                    changes(level);
                    craft[0] = timed(blocks, repeat, "assemble", () -> {
                        var chosen = Choice.box(level, AT, AT.offset(size[0] - 1, size[1] - 1, size[2] - 1));
                        check(chosen.positions().size() == blocks, "chose " + chosen.positions().size());
                        return Operation.assemble(level, chosen.positions());
                    });
                });
                if (i == REPEATS - 1) {
                    then(20, () -> sizes(level, blocks, craft[0]));
                }
                then(20, () -> {
                    changes(level);
                    timed(blocks, repeat, "disassemble",
                            () -> Operation.disassemble(Crafts.of(server), craft[0], true));
                });
            }
            // The tick with the craft held and without, turn about, so that neither gets the warmer server.
            List<Long> held = new ArrayList<>();
            List<Long> none = new ArrayList<>();
            for (int round = 0; round < ROUNDS; round++) {
                then(60, () -> {
                    var chosen = Choice.box(level, AT, AT.offset(size[0] - 1, size[1] - 1, size[2] - 1));
                    craft[0] = Operation.assemble(level, chosen.positions()).craft();
                });
                then(TICKS_TIMED / ROUNDS, () -> timing = held);
                then(60, () -> {
                    timing = null;
                    check(Operation.disassemble(Crafts.of(server), craft[0], true).done(), "disassemble");
                });
                then(TICKS_TIMED / ROUNDS, () -> timing = none);
                then(1, () -> timing = null);
            }
            then(1, () -> ticks(blocks, "held", held));
            then(1, () -> ticks(blocks, "none", none));
            then(40, () -> clear(level, size));
        }
    }

    private static void check(boolean right, String what) {
        if (!right) {
            throw new IllegalStateException(what);
        }
    }

    private static int timed(int blocks, int repeat, String operation, java.util.function.Supplier<Operation.Result> run) {
        List<Long> at = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Faults.halt = (name, step, chunks) -> {
            at.add(System.nanoTime());
            names.add(step.name());
        };
        long began = System.nanoTime();
        Operation.Result result = run.get();
        long ended = System.nanoTime();
        Faults.reset();
        check(result.done(), result.message());
        if (repeat >= 0) {
            long last = began;
            for (int i = 0; i < at.size(); i++) {
                row(blocks, operation, names.get(i), repeat, (at.get(i) - last) / 1e6);
                last = at.get(i);
            }
            row(blocks, operation, "after", repeat, (ended - last) / 1e6);
            row(blocks, operation, "total", repeat, (ended - began) / 1e6);
        }
        return result.craft();
    }

    private static void sizes(ServerLevel level, int blocks, int id) {
        Crafts crafts = Crafts.of(level.getServer());
        HeldCraft craft = crafts.get(id);
        try {
            row(blocks, "size", "record bytes", 0, Files.size(crafts.store.file(HeldCraft.name(id) + ".contents"))
                    + Files.size(crafts.store.file(HeldCraft.name(id) + ".state")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        CraftLook.of(craft.contents).write(buffer);
        row(blocks, "size", "client bytes", 0, buffer.readableBytes());
        row(blocks, "size", "chunks loaded", 0, level.getChunkSource().getLoadedChunksCount());
    }

    private static void ticks(int blocks, String with, List<Long> times) {
        List<Long> sorted = times.stream().sorted().toList();
        row(blocks, "tick " + with, "median", 0, sorted.get(sorted.size() / 2) / 1e6);
        row(blocks, "tick " + with, "mean", 0, sorted.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6);
        row(blocks, "tick " + with, "p95", 0, sorted.get(sorted.size() * 95 / 100) / 1e6);
    }

    private static void row(int blocks, String operation, String what, int repeat, double value) {
        try {
            Files.writeString(Path.of(OUT), String.format(Locale.ROOT, "%s,%d,%s,%s,%d,%.3f%n",
                    BUSY ? "busy" : "quiet", blocks, operation, what, repeat, value), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One block in fifty is a chest with every slot full; the rest are plain. */
    private static void build(ServerLevel level, int[] size) {
        for (int x = AT.getX() >> 4; x <= (AT.getX() + size[0]) >> 4; x++) {
            for (int z = AT.getZ() >> 4; z <= (AT.getZ() + size[2]) >> 4; z++) {
                level.setChunkForced(x, z, true);
            }
        }
        int index = 0;
        for (int y = 0; y < size[1]; y++) {
            for (int x = 0; x < size[0]; x++) {
                for (int z = 0; z < size[2]; z++, index++) {
                    BlockPos pos = AT.offset(x, y, z);
                    boolean chest = index % 50 == 0;
                    level.setBlock(pos, (chest ? Blocks.CHEST : index % 3 == 0 ? Blocks.OAK_PLANKS : Blocks.STONE)
                            .defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    if (chest) {
                        Container container = (Container) level.getBlockEntity(pos);
                        for (int slot = 0; slot < container.getContainerSize(); slot++) {
                            container.setItem(slot, new ItemStack(slot % 2 == 0 ? Items.IRON_INGOT : Items.OAK_LOG,
                                    1 + (index + slot) % 64));
                        }
                    }
                }
            }
        }
    }

    private static void clear(ServerLevel level, int[] size) {
        for (BlockPos pos : BlockPos.betweenClosed(AT, AT.offset(size[0] - 1, size[1] - 1, size[2] - 1))) {
            level.removeBlockEntity(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** A block changed in every loaded chunk within sight of the players. */
    private static void changes(ServerLevel level) {
        if (!BUSY) {
            return;
        }
        var state = (flip++ % 2 == 0 ? Blocks.COBBLESTONE : Blocks.MOSSY_COBBLESTONE).defaultBlockState();
        int changed = 0;
        for (var player : level.players()) {
            ChunkPos at = player.chunkPosition();
            for (int x = at.x - 10; x <= at.x + 10; x++) {
                for (int z = at.z - 10; z <= at.z + 10; z++) {
                    if (level.hasChunk(x, z)) {
                        level.setBlock(new BlockPos(x * 16 + 1, -40, z * 16 + 1), state, Block.UPDATE_CLIENTS);
                        changed++;
                    }
                }
            }
        }
        check(changed > 100, "only " + changed + " chunks changed");
    }

    private Measure() {}
}
