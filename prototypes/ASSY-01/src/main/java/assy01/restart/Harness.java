package assy01.restart;

import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.world.level.material.Fluids;
import assy01.Assy01;
import assy01.Chunks;
import assy01.Contents;
import assy01.Crafts;
import assy01.Faults;
import assy01.Fit;
import assy01.HeldCraft;
import assy01.Mover;
import assy01.Operation;
import assy01.Relocate;
import assy01.Stamps;
import assy01.census.Census;
import assy01.mods.Modded;
import assy01.modtest.Build;
import assy01.modtest.Setup;
import assy01.test.Fixture;
import assy01.test.Players;
import assy01.test.Plots;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The server's side of tools/restarts.py (R6). With {@code -Dassy01.case=operation:step:how:subject} it
 * builds a structure across four chunks, writes down what is there, performs the operation and ends the
 * process as the case says. With {@code -Dassy01.verify} it checks, after recovery and before the first
 * tick, what became of it. {@code -Dassy01.caseOut} is the result file.
 */
@EventBusSubscriber(modid = Assy01.MOD_ID)
public final class Harness {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String CASE = System.getProperty("assy01.case");
    private static final boolean VERIFY = Boolean.getBoolean("assy01.verify");
    private static final String RECOVER_HALT = System.getProperty("assy01.recoverHalt");

    /** The corner of a chunk far from spawn, on the flat world's ground. */
    private static final BlockPos AT = new BlockPos(4096, -60, 4096);
    /** The fixture straddles the corner, so that it lies in four chunks. */
    private static final BlockPos FIXTURE = AT.offset(-7, 0, -7);
    private static final BlockPos PLAIN = AT.offset(-12, 0, 9);
    private static final BlockPos SETUP = AT.offset(9, 0, -6);
    /** A block outside the structure, changed just before the operation. */
    private static final BlockPos OUTSIDE = AT.offset(-14, 0, -14);
    private static final GameProfile PLAYER = new GameProfile(UUID.nameUUIDFromBytes("crew".getBytes()), "crew");

    private static final int BUILD = 5;
    private static final int LOAD = 40;
    private static final int ACT = 90;

    private static int ticks;
    private static Setup setup;
    private static final BlockPos TANK = SETUP.offset(5, 2, 1);
    private static StringBuilder result;
    private static String expectedTank;
    private static Build build;

    private static boolean cutsWire() {
        return parts()[0].equals("assemble") && parts()[1].equals("DROP")
                && parts()[3].equals("immersiveengineering");
    }

    private static String[] parts() {
        return CASE.split(":");
    }

    private static Path stateFile(MinecraftServer server) {
        return Path.of("case.nbt").toAbsolutePath();
    }

    private static List<ChunkPos> area() {
        ChunkPos centre = new ChunkPos(AT);
        return ChunkPos.rangeClosed(new ChunkPos(centre.x - 3, centre.z - 3), new ChunkPos(centre.x + 3, centre.z + 3))
                .toList();
    }

    @SubscribeEvent
    static void aboutToStart(ServerAboutToStartEvent event) {
        ticks = 0;
        if (RECOVER_HALT != null) {
            Faults.halt = (operation, step, chunks) -> {
                if (operation.startsWith("recover") && step.name().equals(RECOVER_HALT)) {
                    LOG.info("ASSY01 restart case stopping: recovery after {}", step);
                    Runtime.getRuntime().halt(17);
                }
            };
        }
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (result != null) {
            readTank(event.getServer());
            return;
        }
        if (CASE == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        ticks++;
        try {
            ServerLevel level = server.overworld();
            if (ticks == BUILD) {
                build(level);
            } else if (ticks == LOAD && setup != null) {
                setup.load(build);
            } else if (ticks == ACT) {
                act(server, level);
            }
        } catch (RuntimeException e) {
            LOG.error("ASSY01 restart case failed", e);
            write("error=" + e);
            server.halt(false);
        }
    }

    private static void build(ServerLevel level) {
        for (ChunkPos c : area()) {
            level.setChunkForced(c.x, c.z, true);
        }
        Chunks.ready(level, area());
        Fixture.build(level, FIXTURE);
        // The fixture's torch outside the structure, which rightly falls when its support goes.
        level.setBlock(FIXTURE.offset(-1, 0, 6), Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        for (BlockPos pos : BlockPos.betweenClosed(PLAIN, PLAIN.offset(11, 2, 7))) {
            level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        String subject = parts()[3];
        setup = Setup.all().stream().filter(one -> one.mod.equals(subject)).findFirst().orElse(null);
        if (setup != null) {
            // Its lowest block on the ground, like the rest.
            int lowest = setup.mod.equals("create") || setup.mod.equals("ae2") ? 1 : 0;
            build = new Build(level, SETUP.below(lowest), FakePlayerFactory.get(level, PLAYER));
            setup.place(build);
        }
        if (cutsWire()) {
            Build wire = new Build(level, AT.offset(28, 0, 12), FakePlayerFactory.get(level, PLAYER));
            wire.wire(10);
        }
        if (subject.equals("players")) {
            ServerPlayer player = Players.join(level, AT.offset(20, 0, 20), "crew");
            player.getInventory().add(new ItemStack(Items.NETHER_STAR));
        }
    }

    private static BoundingBox box() {
        return BoundingBox.fromCorners(AT.offset(-13, 0, -8), AT.offset(30, 12, 18));
    }

    private static List<BlockPos> structure(ServerLevel level) {
        return Plots.positions(box()).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList();
    }

    private static Census census(ServerLevel level) {
        return new Census().chunks(level, area()).entities(level, area());
    }

    /** Every block of the chunks around but for these positions and plants. */
    private static List<String> others(ServerLevel level, Set<BlockPos> but) {
        List<String> out = new ArrayList<>();
        for (ChunkPos c : area()) {
            for (BlockPos pos : BlockPos.betweenClosed(c.getMinBlockX(), -64, c.getMinBlockZ(), c.getMaxBlockX(), -30,
                    c.getMaxBlockZ())) {
                var state = level.getBlockState(pos);
                if (!state.isAir() && !but.contains(pos) && !Fit.givesWay(state)) {
                    out.add(pos.toShortString() + " " + state);
                }
            }
        }
        return out;
    }

    private static List<ItemEntity> items(ServerLevel level) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(AT).inflate(64, 80, 64));
    }

    private static Set<BlockPos> positions(Contents contents) {
        Set<BlockPos> out = new HashSet<>();
        contents.cells().forEach(cell -> out.add(contents.origin().offset(cell.local())));
        return out;
    }

    private static void act(MinecraftServer server, ServerLevel level) {
        String operation = parts()[0];
        String step = parts()[1];
        String how = parts()[2];
        String subject = parts()[3];
        Crafts crafts = Crafts.of(server);
        if (setup != null) {
            setup.topUp(build);
        }
        if (operation.equals("assemble") && subject.equals("lying")) {
            // A structure that has been laid down before.
            int earlier = must(Operation.assemble(level, structure(level)));
            crafts.tilt(crafts.get(earlier), 90, 0, 0, 1);
            crafts.move(crafts.get(earlier), 0, 16, 0);
            must(Operation.disassemble(crafts, earlier, null));
        }
        // A multi-block tank's content is kept outside its blocks, where no census of blocks sees it.
        String tank = subject.equals("mekanism") ? tank(level) : "";
        int craft = 0;
        Fit.Plan plan = null;
        if (operation.equals("disassemble") || operation.equals("none")) {
            craft = must(Operation.assemble(level, structure(level)));
            if (subject.equals("lying")) {
                crafts.tilt(crafts.get(craft), 90, 0, 0, 1);
                crafts.move(crafts.get(craft), 0, 16, 0);
                crafts.savePoses();
            }
        }
        items(level).forEach(ItemEntity::discard);
        // Held and just put down are restarted as they are, so for them the block outside is saved too.
        if (operation.equals("none")) {
            level.setBlock(OUTSIDE, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        }
        // Everything up to here is on disk. What comes now is not, unless SAVE writes it.
        save(server);
        level.setBlock(OUTSIDE, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        if (how.equals("fresh")) {
            // Poured in since the game last saved anything.
            asked(level).fill(TANK, new FluidStack(Fluids.WATER, 1_000));
            tank = tank(level);
        }
        if (operation.equals("assemble")) {
            chest(level).setItem(10, new ItemStack(Items.AMETHYST_SHARD, 3));
        }
        ServerPlayer player = server.getPlayerList().getPlayer(PLAYER.getId());
        if (subject.equals("players") && player != null) {
            // From the player's inventory into the structure, just before it is taken.
            ServerPlayer joined = server.getPlayerList().getPlayers().getFirst();
            moveStar(joined, chest(level));
        } else if (subject.equals("players")) {
            moveStar(server.getPlayerList().getPlayers().getFirst(), chest(level));
        }
        if (step.equals("CHECK")) {
            // Nothing is written before this step ends, so only what the game has saved can be expected.
            save(server);
        }

        CompoundTag state = new CompoundTag();
        state.putString("tank", tank);
        Contents before;
        List<Fit.Drop> drops = new ArrayList<>();
        if (operation.equals("assemble")) {
            // From the lowest corner, as assembly counts.
            List<BlockPos> taken = structure(level);
            BlockPos corner = new BlockPos(taken.stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                    taken.stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                    taken.stream().mapToInt(BlockPos::getZ).min().orElseThrow());
            before = Mover.capture(level, corner, taken);
            drops.addAll(Modded.cut(level, before));
            state.put("original", before.save());
        } else if (operation.equals("disassemble")) {
            HeldCraft held = crafts.get(craft);
            before = held.contents;
            if (!subject.equals("lying")) {
                // A flower where it will come down, so that something is dropped.
                plan = Fit.plan(level, before, held.center, held.attitude, null);
                BlockPos spot = plan.placing().origin().offset(plan.placing().cells().getLast().local());
                level.setBlock(spot, Blocks.POPPY.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (step.equals("CHECK")) {
                    save(server);
                }
            }
            plan = Fit.plan(level, before, held.center, held.attitude, null);
            if (!plan.inTheWay().isEmpty()) {
                throw new IllegalStateException("in the way: " + plan.inTheWay().size());
            }
            drops.addAll(plan.drops());
            state.put("original", before.save());
            state.put("placing", plan.placing().save());
        } else {
            before = crafts.get(craft).contents;
            state.put("original", before.save());
            state.put("placing", before.save());
        }
        Set<BlockPos> mine = new HashSet<>(positions(before));
        if (plan != null) {
            mine.addAll(positions(plan.placing()));
        }
        ListTag others = new ListTag();
        others(level, mine).forEach(line -> others.add(StringTag.valueOf(line)));
        state.put("others", others);
        Census census = census(level);
        if (!operation.equals("assemble")) {
            census = census.plus(new Census().craft(level.registryAccess().lookupOrThrow(Registries.BLOCK), before.save()));
        }
        state.put("census", census.write());
        // With the operation done, what it drops is there as items too.
        Census after = census;
        for (Fit.Drop drop : drops) {
            after = after.plus(new Census().saved(drop.stack().save(level.registryAccess())));
        }
        state.put("censusDone", after.write());
        state.putString("case", CASE);
        ListTag dropped = new ListTag();
        drops.forEach(drop -> dropped.add(StringTag.valueOf(drop.stack().getCount() + " " + drop.stack().getItem())));
        state.put("drops", dropped);
        state.putString("wires", Modded.describe(level, box(), AT));
        try {
            NbtIo.writeCompressed(state, stateFile(server));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        if (operation.equals("none")) {
            if (step.equals("disassembled")) {
                must(Operation.disassemble(crafts, craft, null));
            }
            LOG.info("ASSY01 restart case stopping: {}", how);
            if (how.equals("orderly")) {
                server.halt(false);
            } else {
                Runtime.getRuntime().halt(17);
            }
            return;
        }
        Faults.skipPlayers = how.equals("playersnotsaved");
        Faults.halt = (name, reached, chunks) -> {
            if (name.equals(operation) && reached.name().equals(step)) {
                if (how.startsWith("chunks")) {
                    // As though the game had written some of the changed chunks before the process ended.
                    Mover.store(level, chunks.stream().limit(Integer.parseInt(how.substring(6))).toList());
                }
                LOG.info("ASSY01 restart case stopping: {} {} {} chunks {}", operation, step, how, chunks.size());
                Runtime.getRuntime().halt(17);
            }
        };
        Operation.Result result = operation.equals("assemble") ? Operation.assemble(level, structure(level))
                : Operation.disassemble(crafts, craft, null);
        write("error=the halt point was never reached: " + result.message());
        server.halt(false);
    }

    private static Build asked(ServerLevel level) {
        return new Build(level, SETUP, FakePlayerFactory.get(level, PLAYER));
    }

    private static String tank(ServerLevel level) {
        return asked(level).holds(TANK);
    }

    /**
     * What the tank holds once its parts have formed again: the structure left standing, or the held craft
     * put back where it came from.
     */
    private static void readTank(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ++ticks;
        if (ticks == 20) {
            Crafts crafts = Crafts.of(server);
            crafts.all().stream().findFirst().ifPresent(craft -> must(Operation.disassemble(crafts, craft.id, null)));
        } else if (ticks == 60) {
            String now = tank(level);
            result.append("tank=").append(now.equals(expectedTank) ? "" : "holds " + now + ", not " + expectedTank)
                    .append('\n');
            write(result.toString());
            server.halt(false);
        }
    }

    /** The fixture's first chest, or wherever an earlier turn has taken a chest to. */
    private static Container chest(ServerLevel level) {
        if (level.getBlockEntity(FIXTURE.above()) instanceof Container first) {
            return first;
        }
        return structure(level).stream().map(level::getBlockEntity)
                .filter(e -> e instanceof net.minecraft.world.level.block.entity.ChestBlockEntity)
                .map(e -> (Container) e).findFirst().orElseThrow();
    }

    private static void moveStar(ServerPlayer player, Container chest) {
        int slot = player.getInventory().findSlotMatchingItem(new ItemStack(Items.NETHER_STAR));
        if (slot < 0) {
            throw new IllegalStateException("the player has no star");
        }
        chest.setItem(11, player.getInventory().removeItemNoUpdate(slot));
    }

    /**
     * Everything to disk. A pending tick that runs does not by itself mark its chunk to be saved, so without
     * this a tick already run could come back after a restart, which is the game's way and not ours.
     */
    private static void save(MinecraftServer server) {
        ServerLevel level = server.overworld();
        area().forEach(c -> level.getChunk(c.x, c.z).setUnsaved(true));
        server.saveEverything(true, true, true);
    }

    private static int must(Operation.Result result) {
        if (!result.done()) {
            throw new IllegalStateException(result.message());
        }
        return result.craft();
    }

    /** After recovery, which runs at the same event at the usual priority, and before the first tick. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void started(ServerStartedEvent event) {
        if (!VERIFY) {
            return;
        }
        MinecraftServer server = event.getServer();
        try {
            verify(server);
            if (result != null) {
                return;
            }
        } catch (RuntimeException | IOException e) {
            LOG.error("ASSY01 restart check failed", e);
            write("error=" + e);
        }
        server.halt(false);
    }

    private static void verify(MinecraftServer server) throws IOException {
        ServerLevel level = server.overworld();
        Chunks.ready(level, area());
        CompoundTag state = NbtIo.readCompressed(stateFile(server), NbtAccounter.unlimitedHeap());
        Contents original = Contents.load(state.getCompound("original"), server.registryAccess());
        Contents placing = state.contains("placing")
                ? Contents.load(state.getCompound("placing"), server.registryAccess()) : null;
        Crafts crafts = Crafts.of(server);
        var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        String[] parts = state.getString("case").split(":");
        String operation = parts[0];
        String subject = parts[3];
        boolean vanilla = !List.of("mekanism", "create", "ae2", "immersiveengineering").contains(subject);
        Map<String, String> found = new LinkedHashMap<>();

        // Which of the two it is: blocks, or a held craft.
        Contents blocks = placing != null ? placing : original;
        Set<BlockPos> at = positions(blocks);
        at.addAll(positions(original));
        long standing = at.stream().map(level::getBlockState).filter(b -> !b.isAir() && !Fit.givesWay(b)).count();
        int held = crafts.all().size();
        String is = held == 0 && standing > 0 ? "blocks" : held == 1 && standing == 0 ? "craft" : "neither";
        found.put("state", is);
        String once = is.equals("neither") ? held + " crafts and " + standing + " of " + blocks.cells().size()
                + " blocks" : "";

        // What it holds.
        String contents = "";
        String data = "";
        if (is.equals("craft")) {
            Contents kept = crafts.all().iterator().next().contents;
            List<String> difference = Plots.differences(describe(original), describe(kept));
            contents = difference.isEmpty() ? "" : difference.size() + " lines differ: " + difference.getFirst();
        } else if (is.equals("blocks")) {
            List<BlockPos> where = positions(blocks).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList();
            Contents now = Mover.capture(level, blocks.origin(), where);
            List<String> states = Plots.differences(states(blocks), states(now));
            contents = states.isEmpty() ? "" : states.size() + " states differ: " + states.getFirst();
            List<String> saved = Plots.differences(describe(blocks).stream().filter(l -> !l.contains(" tick ")).toList(),
                    describe(now).stream().filter(l -> !l.contains(" tick ")).toList());
            if (vanilla) {
                List<String> all = Plots.differences(describe(blocks), describe(now));
                if (!all.isEmpty() && contents.isEmpty()) {
                    contents = all.size() + " lines differ: " + all.getFirst();
                }
            } else {
                // A mod may write its data anew when a chunk loads; how much it did is noted, contents are
                // judged by the census.
                data = saved.isEmpty() ? "" : String.valueOf(saved.size() / 2);
            }
        }

        // The census: the world and the craft together hold what was there, and the dropped items.
        boolean happened = operation.equals("assemble") ? is.equals("craft")
                : operation.equals("disassemble") ? is.equals("blocks")
                        : parts[1].equals("disassembled") && is.equals("blocks");
        Census before = Census.read(state.getCompound(happened ? "censusDone" : "census"));
        Census now = census(level);
        for (HeldCraft craft : crafts.all()) {
            now = now.plus(new Census().craft(lookup, craft.contents.save()));
        }
        List<String> lost = new ArrayList<>();
        List<String> gained = new ArrayList<>();
        compare("item", before.items, now.items, lost, gained);
        compare("substance", before.substances, now.substances, lost, gained);
        compare("energy", before.energy, now.energy, lost, gained);
        if (!subject.equals("lying")) {
            compare("block", before.blocks, now.blocks, lost, gained);
            // The flower that gave way, and is now an item.
            lost.removeIf(line -> happened && line.startsWith("block Block{minecraft:poppy}"));
        }
        List<String> expected = new ArrayList<>();
        state.getList("drops", Tag.TAG_STRING).forEach(tag -> expected.add(tag.getAsString()));
        List<String> dropped = items(level).stream()
                .map(e -> e.getItem().getCount() + " " + e.getItem().getItem()).sorted().toList();
        List<String> wanted = happened ? expected.stream().sorted().toList() : List.of();
        String drops = dropped.equals(wanted) ? "" : "dropped " + dropped + ", not " + wanted;
        found.put("once", once);
        found.put("contents", contents);
        found.put("lost", String.join("; ", lost.stream().limit(4).toList()));
        found.put("gained", String.join("; ", gained.stream().limit(4).toList()));

        // Everything else.
        Set<BlockPos> mine = new HashSet<>(at);
        List<String> was = new ArrayList<>();
        state.getList("others", Tag.TAG_STRING).forEach(tag -> was.add(tag.getAsString()));
        List<String> others = Plots.differences(was, others(level, mine));
        // A craft that was never put down leaves the places it would have gone as they were.
        found.put("others", others.isEmpty() ? "" : others.size() + " blocks differ: " + others.getFirst());
        found.put("drops", drops);
        String unfinished = "";
        for (String name : crafts.store.names()) {
            if (name.endsWith(".placing")) {
                unfinished += name + " is left; ";
            } else if (name.endsWith(".state")
                    && !crafts.store.read(name).getString("phase").equals(Operation.HELD)) {
                unfinished += name + " is " + crafts.store.read(name).getString("phase") + "; ";
            }
        }
        found.put("unfinished", unfinished);
        // A closed operation's mark stays on disk if the chunk was not saved again; nothing reads it.
        found.put("stale", String.valueOf(area().stream()
                .filter(c -> !level.getChunk(c.x, c.z).getData(Assy01.STAMPS).isEmpty()).count()));
        // Wires with both ends on the structure are with it, wherever it is.
        String wires = Modded.describe(level, box(), AT);
        boolean cut = operation.equals("assemble") && is.equals("craft");
        boolean wired = subject.equals("immersiveengineering") && is.equals("blocks") && !operation.equals("assemble");
        found.put("wires", cut && !wires.equals("[]") || wired && wires.equals("[]") ? wires : "");
        found.put("data", data);
        if (subject.equals("players")) {
            ServerPlayer player = Players.join(level, AT.offset(20, 0, 20), "crew");
            long stars = now.items.getOrDefault("minecraft:nether_star", 0L)
                    + player.getInventory().countItem(Items.NETHER_STAR);
            found.put("stars", String.valueOf(stars));
        }
        StringBuilder out = new StringBuilder();
        found.forEach((part, wrong) -> out.append(part).append('=').append(wrong.replace('\n', ' ')).append('\n'));
        if (subject.equals("mekanism")) {
            // It takes ticks to tell; finished by readTank.
            result = out;
            expectedTank = state.getString("tank");
            ticks = 0;
            return;
        }
        write(out.toString());
    }

    private static List<String> describe(Contents contents) {
        return Plots.describe(Relocate.move(contents, contents.dimension(), BlockPos.ZERO));
    }

    private static List<String> states(Contents contents) {
        return contents.cells().stream().map(c -> c.local().toShortString() + " " + c.state()).toList();
    }

    private static void compare(String kind, Map<String, Long> before, Map<String, Long> now, List<String> lost,
            List<String> gained) {
        Set<String> keys = new java.util.TreeSet<>(before.keySet());
        keys.addAll(now.keySet());
        for (String key : keys) {
            long a = before.getOrDefault(key, 0L);
            long b = now.getOrDefault(key, 0L);
            if (b != a) {
                (b < a ? lost : gained).add(kind + " " + (key.length() > 60 ? key.substring(0, 60) : key) + ": " + a
                        + " -> " + b);
            }
        }
    }

    private static void write(String text) {
        try {
            Files.writeString(Path.of(System.getProperty("assy01.caseOut", "case.txt")), text);
        } catch (IOException e) {
            LOG.error("cannot write the case's result", e);
        }
    }

    private Harness() {}
}
