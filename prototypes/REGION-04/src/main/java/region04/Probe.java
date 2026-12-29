package region04;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** One experiment per server process; tools/probe.py runs them. README.md says what each shows. */
@EventBusSubscriber(modid = "spacemod")
public final class Probe {
    private static final String CASE = System.getProperty("region04.case", "");
    private static final boolean AFTER = Boolean.getBoolean("region04.after");
    private static final Vec3 A = new Vec3(100_000.5, 128, 0.5);
    private static final Vec3 B = new Vec3(-100_000.5, 128, 0.5);
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("region04", Comparator.comparingLong(ChunkPos::toLong), 5);
    private static final List<Entity> things = new ArrayList<>();
    private static final StringBuilder out = new StringBuilder();
    private static int ticks;
    private static boolean holdA = true;
    private static boolean holdB = true;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tick(ServerTickEvent.Post event) {
        if (CASE.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        space.resetEmptyTime();
        ticks++;
        try {
            if (CASE.equals("costs-things")) {
                costsOfThings(server, space);
                return;
            }
            if (CASE.equals("costs")) {
                costs(server, space);
                return;
            }
            if (holdA) {
                hold(space, A);
            }
            if (holdB) {
                hold(space, B);
            }
            if (AFTER) {
                after(space);
            } else {
                before(server, space);
            }
        } catch (Exception e) {
            LogUtils.getLogger().error("probe failed", e);
            say("error=" + e);
            end(1);
        }
    }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (AFTER && event.loadedFromDisk() && Held.refuses(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }

    /** What the file costs when it holds everything loose in the dimension, most of it not loaded. */
    private static void costsOfThings(MinecraftServer server, ServerLevel space) throws Exception {
        if (ticks < 40) {
            return;
        }
        for (int n : new int[] {1000, 10_000}) {
            ListTag list = new ListTag();
            for (int i = 0; i < n; i++) {
                Entity e = i % 2 == 0 ? EntityType.COW.create(space)
                        : new ItemEntity(space, i, 128, i, new ItemStack(Items.DIAMOND, 3), 0, 0, 0);
                e.setPos(i, 128, i);
                CompoundTag tag = new CompoundTag();
                e.save(tag);
                list.add(tag);
            }
            StringBuilder build = new StringBuilder();
            StringBuilder write = new StringBuilder();
            for (int k = 0; k < 10; k++) {
                long t = System.nanoTime();
                ListTag again = new ListTag();
                again.addAll(list); // Unloaded things are only referred to.
                CompoundTag root = new CompoundTag();
                root.put("Things", again);
                build.append(String.format(Locale.ROOT, " %.2f", (System.nanoTime() - t) / 1e6));
                t = System.nanoTime();
                IOUtilities.writeNbtCompressed(root, file(server));
                write.append(String.format(Locale.ROOT, " %.0f", (System.nanoTime() - t) / 1e6));
            }
            say("things=" + n + " file_kB=" + Files.size(file(server)) / 1000 + "\n  server_thread_ms=" + build
                    + "\n  write_ms=" + write);
        }
        end(0);
    }

    private static void hold(ServerLevel space, Vec3 at) {
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        space.getChunkSource().addRegionTicket(TICKET, chunk, 3, chunk);
    }

    private static boolean ready(ServerLevel space, Vec3 at) {
        BlockPos block = BlockPos.containing(at);
        return space.isPositionEntityTicking(block) && space.areEntitiesLoaded(ChunkPos.asLong(block));
    }

    private static void before(MinecraftServer server, ServerLevel space) throws Exception {
        if (ticks < 40) {
            return;
        }
        boolean held = CASE.startsWith("held");
        if (ticks == 40) {
            if (!ready(space, A) || !ready(space, B)) {
                throw new IllegalStateException("not loaded");
            }
            if (!CASE.equals("block")) {
                make(space);
                if (held) {
                    things.forEach(Held::hold);
                }
            }
            server.saveEverything(true, true, true);
            write(server, held);
        } else if (ticks == 41) {
            if (CASE.startsWith("adopt")) {
                // Saved in chunk A by Minecraft, now taken over.
                things.forEach(Held::adopt);
                if (!CASE.equals("adopt-chunk-first")) {
                    Held.fileFirst = () -> {
                        try {
                            write(server, true);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    };
                }
            }
            if (CASE.equals("block")) {
                space.setBlockAndUpdate(BlockPos.containing(A), Blocks.STONE.defaultBlockState());
            } else {
                // What a transfer from one slot to another does.
                things.forEach(t -> {
                    t.setPos(t.position().subtract(A).add(B));
                    t.getPassengers().forEach(t::positionRider);
                });
                // Who leaves unloads: the source always, the destination in some cases.
                holdA = CASE.equals("adopt-stale") || CASE.equals("adopt-unwritten");
                holdB = !CASE.endsWith("both-unload");
            }
        } else if (CASE.equals("adopt-stale") && ticks == 45) {
            write(server, true); // Chunk A keeps its old copy until the kill.
        } else if (CASE.endsWith("-saved") && ticks == 200) {
            write(server, held); // The records' own save, in the middle of it all.
        } else if (ticks == 300) {
            say("universe_file_micros=" + clock(server) + "\nclock_at_kill=" + Universe.of(server).micros());
            end(17);
        }
    }

    private static void make(ServerLevel space) {
        ItemEntity item = new ItemEntity(space, A.x + 2, A.y, A.z, new ItemStack(Items.DIAMOND, 3), 0, 0, 0);
        things.add(item);
        Entity cow = EntityType.COW.create(space);
        cow.setPos(A.add(-3, 0, 0));
        Entity chicken = EntityType.CHICKEN.create(space);
        chicken.setPos(cow.position());
        chicken.startRiding(cow, true);
        things.add(cow);
        things.forEach(space::addFreshEntityWithPassengers);
    }

    private static void write(MinecraftServer server, boolean held) throws Exception {
        if (held) {
            CompoundTag root = new CompoundTag();
            root.put("Things", Held.write());
            root.put("Taken", Held.taken());
            IOUtilities.writeNbtCompressed(root, file(server));
        }
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("region04.dat");
    }

    private static long clock(MinecraftServer server) throws Exception {
        return NbtIo.readCompressed(server.getWorldPath(LevelResource.ROOT).resolve("data/spacemod_universe.dat"),
                NbtAccounter.unlimitedHeap()).getCompound("data").getLong("Clock");
    }

    private static void after(ServerLevel space) throws Exception {
        if (ticks == 1 && Files.exists(file(space.getServer()))) {
            CompoundTag root = NbtIo.readCompressed(file(space.getServer()), NbtAccounter.unlimitedHeap());
            Held.read(root.getList("Things", 10));
            Held.readTaken(root.getList("Taken", 11));
        }
        Held.restore(space);
        if (ticks == 60) {
            say("ready=" + (ready(space, A) && ready(space, B)));
            say("block_at_a=" + space.getBlockState(BlockPos.containing(A)).is(Blocks.STONE));
            for (String kind : new String[] {"item", "cow", "chicken"}) {
                say(kind + "_at_a=" + count(space, kind, A) + "\n" + kind + "_at_b=" + count(space, kind, B));
            }
            end(0);
        }
    }

    private static long count(ServerLevel space, String kind, Vec3 near) {
        long n = 0;
        for (Entity e : space.getAllEntities()) {
            if (EntityType.getKey(e.getType()).getPath().equals(kind) && e.position().distanceTo(near) < 200) {
                n++;
            }
        }
        return n;
    }

    // Costs, on the server thread, and how many ticks a new place takes to load in the background.

    private static int asked = -1;
    private static int slot;
    private static long started;

    private static void costs(MinecraftServer server, ServerLevel space) {
        if (ticks < 40) {
            return;
        }
        if (ticks == 40) {
            Universe universe = Universe.of(server);
            for (int i = 0; i < 1000; i++) {
                CraftRecord craft = new CraftRecord(UUID.randomUUID());
                craft.setOrbit(new CoastingOrbit(new AstroState(BodyCatalog.EARTH, universe.micros(),
                        Placement.circular(Bodies.CATALOG.body(BodyCatalog.EARTH), 400_000 + i, i % 90)),
                        Bodies.CATALOG));
                universe.register(craft);
            }
            StringBuilder ms = new StringBuilder();
            for (int i = 0; i < 20; i++) {
                long t = System.nanoTime();
                universe.flush(server);
                ms.append(String.format(Locale.ROOT, " %.1f", (System.nanoTime() - t) / 1e6));
            }
            say("flush_1000_craft_ms=" + ms.toString().trim());
        }
        if (asked < 0) {
            asked = ticks;
            started = System.nanoTime();
        }
        Vec3 at = new Vec3(100_000 * (slot + 2) + 0.5, 128, 100_000.5);
        hold(space, at);
        if (ready(space, at)) {
            say(String.format(Locale.ROOT, "load_%d=%d ticks %.0f ms", slot, ticks - asked,
                    (System.nanoTime() - started) / 1e6));
            asked = -1;
            if (++slot == 10) {
                end(0);
            }
        }
    }

    private static void say(String line) {
        out.append(line).append('\n');
    }

    private static void end(int code) {
        try {
            Files.writeString(Path.of(System.getProperty("region04.out")), out.toString());
        } catch (java.io.IOException e) {
            LogUtils.getLogger().error("no result", e);
        }
        Runtime.getRuntime().halt(code);
    }

    private Probe() {}
}
