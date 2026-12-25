package spacemod.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Cells;
import spacemod.region.Coordinates;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.LeftGroup;
import spacemod.universe.Location;
import spacemod.universe.Place;
import spacemod.universe.StructureRecord;
import spacemod.universe.Universe;

/**
 * The server's side of tools/region/restarts.py: a server that is killed, and one that looks at what
 * is left (REGION-04 R6, R7, R11). Does nothing without {@code -Dspacemod.restart.phase}.
 *
 * <p>{@code make} builds a world and stops. {@code run} has the players come back, makes the
 * transfer named by {@code -Dspacemod.restart.do} happen and expects to be killed by
 * {@code -Dspacemod.region.haltAt}, or kills itself {@code -Dspacemod.restart.killAfter} ticks after
 * that began. {@code check} counts everything. {@code old} turns the world into one of the build
 * before, with its things in chunk files. {@code cost} measures ticks and writes with many things.
 * {@code stop} stops the server while chunks that players have just left are being unloaded.
 * {@code again} has a floating player come back to such chunks.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RestartCases {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String PHASE = System.getProperty("spacemod.restart.phase");
    private static final String WHAT = System.getProperty("spacemod.restart.do", "none");
    private static final int KILL_AFTER = Integer.getInteger("spacemod.restart.killAfter", -1);
    /** A world of the build before knows of no places, and only has the parked things. */
    private static final boolean OLD = WHAT.equals("old");
    private static final boolean OLD_WORLD = "old".equals(PHASE);
    private static final int GIVE_UP = 1200;
    private static final double RADIUS = 7_371_008.8;
    private static final double MU = 3.98600435507e14;

    private static final UUID A = id("craft A");
    private static final UUID B = id("craft B");
    private static final UUID C = id("craft C");
    private static final UUID D = id("craft D");
    /** Everything that must exist once, but for the riders, which are looked for on their mounts. */
    private static final List<String> THINGS =
            List.of("cabin item", "item", "cow", "station item", "frame", "parked item", "parked cow",
                    "lone item", "lone parked item", "last item", "far item", "far cow", "far parked item", "late item");
    private static final Map<String, String> RIDERS =
            Map.of("chicken", "cow", "parked chicken", "parked cow", "far chicken", "far cow");
    /** Of those, what "run" makes. It must exist once if the server lived to write it, and never twice. */
    private static final Set<String> LATE =
            Set.of("far item", "far cow", "far chicken", "far parked item", "late item");
    /** From a craft or the parked things to where no chunk is ever loaded. */
    private static final Vec3 FAR = new Vec3(3000, 0, 0);
    private static final BlockPos PARKED = new BlockPos(200, 64, 200);

    private static final Map<String, ServerPlayer> players = new LinkedHashMap<>();
    private static int ticks;
    private static int stage;
    private static int since;
    private static BlockPos station;

    // After the mod has moved the clock and everything with it.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tick(ServerTickEvent.Post event) {
        if (PHASE == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        ticks++;
        since++;
        try {
            if (ticks > GIVE_UP) {
                finish(server, List.of("stage " + stage + " of " + PHASE + " was never over"));
            } else if (ticks > 20) {
                switch (PHASE) {
                    case "make", "old" -> make(server);
                    case "run" -> run(server);
                    case "check" -> check(server);
                    case "cost" -> cost(server);
                    case "stop" -> stop(server);
                    case "again" -> again(server);
                    default -> throw new IllegalArgumentException(PHASE);
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("The restart case failed", failure);
            finish(server, List.of("failed: " + failure + " at " + failure.getStackTrace()[0]));
        }
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private static ServerLevel space(MinecraftServer server) {
        return server.getLevel(SpaceDimension.KEY);
    }

    private static void next() {
        stage++;
        since = 0;
    }

    private static ServerPlayer join(MinecraftServer server, String name) {
        ServerPlayer player = TestSupport.join(server, server.overworld(), new GameProfile(id(name), name));
        player.setGameMode(GameType.CREATIVE);
        TestClient.of(player);
        players.put(name, player);
        return player;
    }

    private static void command(MinecraftServer server, String command) {
        try {
            server.getCommands().getDispatcher().execute(command,
                    server.createCommandSourceStack().withLevel(space(server)));
        } catch (CommandSyntaxException wrong) {
            throw new IllegalStateException(command, wrong);
        }
    }

    private static boolean seated(String player, UUID craft) {
        return players.get(player).getVehicle() instanceof CraftEntity c && c.craftId().equals(craft);
    }

    // The world.

    private static void craft(Universe universe, UUID id, Vector3 offset) {
        double w = Math.sqrt(MU / RADIUS) / RADIUS;
        double a = w * universe.micros() / 1e6 + offset.y() / RADIUS;
        CraftRecord craft = new CraftRecord(id);
        // Ahead on the same orbit by y, out of its plane by z.
        craft.setLocation(new Location.Orbiting(new CoastingOrbit(new AstroState(BodyCatalog.EARTH, universe.micros(),
                new StateVector(new Vector3(RADIUS * Math.cos(a), RADIUS * Math.sin(a), offset.z()),
                        new Vector3(-RADIUS * w * Math.sin(a), RADIUS * w * Math.cos(a), 0))), Bodies.CATALOG)));
        universe.register(craft);
    }

    private static void make(MinecraftServer server) {
        Universe universe = Universe.of(server);
        ServerLevel space = space(server);
        switch (stage) {
            case 0 -> {
                craft(universe, A, Vector3.ZERO);
                craft(universe, B, new Vector3(0, 180, 0));
                craft(universe, C, new Vector3(0, -180, 0));
                craft(universe, D, new Vector3(0, 9000, 0));
                for (Map.Entry<String, UUID> pilot : Map.of("one", A, "two", B, "four", D).entrySet()) {
                    join(server, pilot.getKey()).teleportTo(space, 0.5, 64, 0.5, 0, 0);
                    command(server, "spacemod craft seat " + pilot.getKey() + " " + pilot.getValue() + " 0");
                }
                join(server, "five").teleportTo(space, PARKED.getX(), PARKED.getY() + 3, PARKED.getZ(), 0, 0);
                next();
            }
            case 1 -> {
                if (seated("one", A) && seated("two", B) && seated("four", D) && since > 60) {
                    Vec3 b = players.get("two").getVehicle().position();
                    join(server, "three").teleportTo(space, b.x - 12, b.y, b.z, 0, 0);
                    item(space, "cabin item", players.get("one").getVehicle().position().add(1, 0, -2));
                    item(space, "item", b.add(10, 2, 0));
                    pair(space, "cow", "chicken", b.add(-6, 3, 4));
                    item(space, "parked item", Vec3.atCenterOf(PARKED));
                    pair(space, "parked cow", "parked chicken", Vec3.atCenterOf(PARKED.offset(30, 0, 0)));
                    station = BlockPos.containing(players.get("four").getVehicle().position().add(20, 0, 0));
                    space.setBlockAndUpdate(station, Blocks.STONE.defaultBlockState());
                    space.setBlockAndUpdate(station.above(), Blocks.CHEST.defaultBlockState());
                    ((Container) space.getBlockEntity(station.above())).setItem(3, new ItemStack(Items.DIAMOND, 11));
                    item(space, "station item", Vec3.atCenterOf(station).add(2, 0, 0));
                    ItemFrame frame = new ItemFrame(space, station.west(), Direction.WEST);
                    frame.setItem(new ItemStack(Items.CLOCK));
                    add(space, frame, "frame");
                    players.get("four").stopRiding();
                    next();
                }
            }
            case 2 -> {
                if (since == 2) {
                    players.get("four").connection.teleport(station.getX() + 0.5, station.getY() + 3,
                            station.getZ() + 0.5, 0, 0);
                } else if (since == 40) {
                    if (!OLD_WORLD) {
                        // In the tick in which the region ends; and in the last before the server stops.
                        lone(space, "lone item", players.get("two").getVehicle().position().add(FAR));
                        lone(space, "lone parked item", Vec3.atCenterOf(PARKED).add(FAR));
                    }
                    List.copyOf(server.getPlayerList().getPlayers()).forEach(server.getPlayerList()::remove);
                } else if (since == 60) {
                    if (!OLD_WORLD) {
                        lone(space, "last item", Vec3.atCenterOf(PARKED).add(FAR.scale(2)));
                    }
                    finish(server, List.of());
                }
            }
            default -> { }
        }
    }

    private static void add(ServerLevel space, Entity entity, String name) {
        entity.setUUID(id(name));
        if (!space.addFreshEntity(entity)) {
            throw new IllegalStateException("could not add " + name);
        }
    }

    private static void item(ServerLevel space, String name, Vec3 at) {
        ItemEntity item = new ItemEntity(space, at.x, at.y, at.z, new ItemStack(Items.IRON_INGOT, 7), 0, 0, 0);
        item.setUnlimitedLifetime();
        item.setNeverPickUp();
        add(space, item, name);
    }

    /** An item where no chunk is loaded. */
    private static void lone(ServerLevel space, String name, Vec3 at) {
        unloaded(space, at);
        item(space, name, at);
    }

    private static void unloaded(ServerLevel space, Vec3 at) {
        if (space.isLoaded(BlockPos.containing(at))) {
            throw new IllegalStateException("a chunk is loaded at " + at);
        }
    }

    private static void pair(ServerLevel space, String mount, String rider, Vec3 at) {
        Entity cow = EntityType.COW.create(space);
        cow.moveTo(at.x, at.y, at.z, 0, 0);
        add(space, cow, mount);
        Entity chicken = EntityType.CHICKEN.create(space);
        chicken.moveTo(at.x, at.y, at.z, 0, 0);
        add(space, chicken, rider);
        chicken.startRiding(cow, true);
    }

    // What is interrupted.

    private static boolean allBack(MinecraftServer server) {
        RegionManager regions = RegionManager.of(server);
        return seated("one", A) && seated("two", B)
                && regions.regionOf(players.get("three")) != null && regions.regionOf(players.get("four")) != null;
    }

    private static void joinAll(MinecraftServer server) {
        for (String name : List.of("one", "two", "three", "four", "five")) {
            join(server, name);
        }
    }

    private static void run(MinecraftServer server) {
        if (stage == 0) {
            joinAll(server);
            next();
            stage += OLD ? 1 : 0; // The things are taken over while everyone is coming back.
        } else if (stage == 1 && allBack(server) && since > 20) {
            LOG.info("Everyone is back after {} ticks; now {}", since, WHAT);
            Vec3 far = players.get("two").getVehicle().position().add(FAR).add(0, 0, 500);
            lone(space(server), "far item", far);
            pair(space(server), "far cow", "far chicken", far.add(3, 0, 0));
            lone(space(server), "far parked item", Vec3.atCenterOf(PARKED).add(FAR).add(0, 0, 500));
            write(server, "far item", "far cow", "far chicken", "far parked item");
            next();
        } else if (stage >= 2) {
            if (KILL_AFTER >= 0 && (OLD ? since % 4 == 1 : since % 25 == 5)) {
                server.saveEverything(true, false, true);
            }
            if (since == KILL_AFTER) {
                LOG.info("Killing the server {} ticks after it began", since);
                Runtime.getRuntime().halt(86);
            }
            for (String what : WHAT.split(",")) {
                interrupt(server, what);
            }
            if (since == 1 && !OLD) {
                // The next tick's transfer finds it before it is left.
                Entity b = CraftPresence.loaded(Universe.of(server).craft(B).orElseThrow());
                Vec3 beside = b == null ? Vec3.atCenterOf(PARKED) : b.position();
                lone(space(server), "late item", beside.add(FAR).add(0, 0, -500));
                write(server, "late item");
            }
        }
    }

    /** Writes the universe file. From here on these must be there once after a kill. */
    private static void write(MinecraftServer server, String... things) {
        if (!Universe.of(server).flush(server)) {
            throw new IllegalStateException("could not write the universe file");
        }
        for (String thing : things) {
            note("written=" + thing);
        }
    }

    /** Called every tick, so that what needs several steps can go on. */
    private static void interrupt(MinecraftServer server, String what) {
        Universe universe = Universe.of(server);
        RegionManager regions = RegionManager.of(server);
        ServerLevel space = space(server);
        boolean first = since == 1;
        switch (what) {
            case "none", "return", "old" -> { }
            case "merge" -> {
                if (first) {
                    push(universe, B, new Vector3(0, -10, 0)); // Any faster, and it would only pass.
                }
            }
            case "split" -> {
                if (first) {
                    push(universe, B, new Vector3(0, -10, 0)); // Any faster, and it would only pass.
                } else if (stage == 2 && regions.regionOf(universe.craft(A).orElseThrow())
                        == regions.regionOf(universe.craft(B).orElseThrow())) {
                    push(universe, B, new Vector3(0, 45, 0));
                    stage++;
                }
            }
            case "join" -> {
                if (first) {
                    push(universe, C, new Vector3(0, 10, 0));
                }
            }
            case "leave" -> {
                if (first) {
                    // With all that is there: the player in the open and the pilot.
                    server.getPlayerList().remove(players.get("three"));
                    server.getPlayerList().remove(players.get("two"));
                }
            }
            case "recentre" -> {
                if (first) {
                    push(universe, B, new Vector3(60, 0, 0));
                }
            }
            case "command" -> {
                if (first) {
                    command(server, "spacemod craft orbit " + B + " earth circular 1500 40");
                }
            }
            case "clear" -> {
                if (first) {
                    command(server, "spacemod craft orbit " + B + " clear");
                }
            }
            case "anchor" -> {
                if (first) {
                    BlockPos at = BlockPos.containing(players.get("two").getVehicle().position().add(0, 0, 15));
                    note("block=" + at.getX() + " " + at.getY() + " " + at.getZ());
                    space.setBlockAndUpdate(at, Blocks.GOLD_BLOCK.defaultBlockState());
                    space.setBlockAndUpdate(at.above(), Blocks.GOLD_BLOCK.defaultBlockState());
                }
            }
            case "end" -> {
                if (first) {
                    StructureRecord there = regions.regionOf(players.get("four")).structure();
                    BlockPos at = Coordinates.block(there.anchor());
                    space.removeBlock(at.above(), false);
                    space.removeBlock(at, false);
                }
            }
            default -> throw new IllegalArgumentException(what);
        }
    }

    private static void push(Universe universe, UUID id, Vector3 faster) {
        CraftRecord craft = universe.craft(id).orElseThrow();
        AstroState state = ((CoastingOrbit.At) craft.orbit().stateAt(universe.micros())).state();
        craft.setLocation(new Location.Orbiting(new CoastingOrbit(new AstroState(state.body(), state.t(),
                new StateVector(state.state().position(), state.state().velocity().plus(faster))), Bodies.CATALOG)));
    }

    // What is left.

    private static void check(MinecraftServer server) {
        if (stage == 0) {
            joinAll(server);
            next();
            return;
        }
        if (stage == 1) {
            Universe universe = Universe.of(server);
            boolean back = allPlaced(server);
            if (back && since > 60) {
                next();
                List<String> wrong = new ArrayList<>();
                look(server, universe, wrong);
                finish(server, wrong);
            } else if (since > 600) {
                finish(server, players.entrySet().stream().map(player -> player.getKey() + " is at "
                        + player.getValue().position() + " in " + RegionManager.of(server).regionOf(player.getValue()))
                        .collect(Collectors.toCollection(ArrayList::new)));
            }
        }
    }

    /** "two" and "three" may be in the parking area, where B was put by "clear". */
    private static boolean allPlaced(MinecraftServer server) {
        RegionManager regions = RegionManager.of(server);
        return seated("one", A) && seated("two", B) && (OLD || regions.regionOf(players.get("four")) != null)
                && Universe.of(server).players().isEmpty();
    }

    private static void look(MinecraftServer server, Universe universe, List<String> wrong) {
        ServerLevel space = space(server);
        Map<UUID, Integer> found = new LinkedHashMap<>();
        for (Entity entity : space.getAllEntities()) {
            found.merge(entity.getUUID(), 1, Integer::sum);
            if (entity.isPassenger()) {
                String mount = RIDERS.entrySet().stream().filter(e -> id(e.getKey()).equals(entity.getUUID()))
                        .map(Map.Entry::getValue).findFirst().orElse(null);
                if (mount != null && !entity.getVehicle().getUUID().equals(id(mount))) {
                    wrong.add(entity + " rides " + entity.getVehicle());
                }
            }
        }
        universe.left().forEach(group -> group.things().forEach(thing -> count(thing.entity(), found)));
        for (String thing : OLD ? THINGS.subList(5, 7) : THINGS) {
            int copies = found.getOrDefault(id(thing), 0);
            // A frame falls off when the block it hangs on is removed, and is another entity then.
            if (!(copies == 0 && (thing.equals("frame") && WHAT.contains("end") || isUnwritten(thing)))) {
                expect(wrong, thing, copies);
            }
        }
        for (String rider : OLD ? List.of("parked chicken") : RIDERS.keySet()) {
            int copies = found.getOrDefault(id(rider), 0);
            if (!(copies == 0 && isUnwritten(rider))) {
                expect(wrong, rider, copies);
            }
        }
        Map<UUID, Long> craft = new LinkedHashMap<>();
        for (Entity entity : space.getAllEntities()) {
            if (entity instanceof CraftEntity c) {
                craft.merge(c.craftId(), 1L, Long::sum);
            }
        }
        for (UUID id : List.of(A, B, C, D)) {
            if (universe.craft(id).isEmpty()) {
                wrong.add("craft " + id + " is gone");
            }
            if (craft.getOrDefault(id, 0L) > 1) {
                wrong.add("craft " + id + " is there " + craft.get(id) + " times");
            }
        }
        if (universe.crafts().size() != 4) {
            wrong.add(universe.crafts().size() + " craft instead of 4");
        }
        if (!OLD) {
            blocks(server, universe, space, wrong);
        }
    }

    private static boolean isUnwritten(String thing) {
        return LATE.contains(thing) && !notes().contains("written=" + thing);
    }

    private static void count(CompoundTag entity, Map<UUID, Integer> found) {
        found.merge(entity.getUUID("UUID"), 1, Integer::sum);
        entity.getList("Passengers", 10).forEach(rider -> count((CompoundTag) rider, found));
    }

    private static void expect(List<String> wrong, String thing, int found) {
        if (found != 1) {
            wrong.add(thing + " is there " + found + " times");
        }
    }

    private static void blocks(MinecraftServer server, Universe universe, ServerLevel space, List<String> wrong) {
        Set<Cells.Cell> built = universe.structures().values().stream().filter(structure -> !structure.ended())
                .map(structure -> Cells.of(structure.anchor())).collect(Collectors.toSet());
        for (String line : notes()) {
            if (line.startsWith("block=")) {
                String[] at = line.substring(6).split(" ");
                BlockPos pos = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
                boolean there = !space.getBlockState(pos).isAir();
                if (there && !built.contains(Cells.of(pos.getX(), pos.getZ()))) {
                    wrong.add("a block on disk belongs to no structure");
                }
                LOG.info("The new block is {}", there ? "there" : "not there");
            }
        }
        for (StructureRecord structure : universe.structures().values()) {
            if (structure.ended()) {
                continue;
            }
            StructureRecord.Box box = structure.box();
            for (BlockPos pos : List.of(new BlockPos(box.minX(), box.minY(), box.minZ()),
                    new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
                if (space.getBlockState(pos).isAir()) {
                    wrong.add("no block at the corner " + pos + " of a structure");
                }
            }
        }
        Region region = RegionManager.of(server).regionOf(players.get("four"));
        if (region.structure() == null) {
            if (!WHAT.contains("end")) {
                wrong.add("the station is gone");
            }
            return;
        }
        BlockPos at = Coordinates.block(region.structure().anchor());
        // Where "make" left them, above the block that has never moved.
        Vec3 stood = new Vec3(at.getX() + 0.5, at.getY() + 3, at.getZ() + 0.5);
        if (players.get("four").position().distanceTo(stood) > 0.01) {
            wrong.add("the builder is at " + players.get("four").position() + " instead of " + stood);
        }
        if (!(space.getBlockEntity(at.above()) instanceof Container chest)
                || chest.getItem(3).getCount() != 11) {
            if (!WHAT.contains("end")) {
                wrong.add("the chest or what was in it is gone");
            }
        }
    }

    // A world of the build before: Format 1, and its things in chunk files.

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        if (!OLD_WORLD) {
            return;
        }
        Path world = event.getServer().getWorldPath(LevelResource.ROOT);
        Path file = world.resolve("data/spacemod_universe.dat");
        try {
            CompoundTag root = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            CompoundTag data = root.getCompound("data");
            Map<ChunkPos, ListTag> chunks = new LinkedHashMap<>();
            for (var group : data.getList("Left", 10)) {
                CompoundTag left = (CompoundTag) group;
                if (!left.contains("Position")) {
                    continue; // The build before had no region for it to be in.
                }
                for (var one : left.getList("Things", 10)) {
                    CompoundTag thing = ((CompoundTag) one).getCompound("Entity");
                    ListTag pos = thing.getList("Pos", 6);
                    chunks.computeIfAbsent(new ChunkPos(BlockPos.containing(pos.getDouble(0), 0, pos.getDouble(2))),
                            chunk -> new ListTag()).add(thing);
                }
            }
            data.putInt("Format", 1);
            List.of("Structures", "Players", "Left", "Taken").forEach(data::remove);
            for (var one : data.getList("Craft", 10)) {
                CompoundTag craft = (CompoundTag) one;
                craft.putString("Dimension", "spacemod:space");
                ListTag position = new ListTag();
                for (double at : new double[] {8 + 40 * data.getList("Craft", 10).indexOf(one), 64, 80}) {
                    position.add(net.minecraft.nbt.DoubleTag.valueOf(at));
                }
                craft.put("Position", position);
            }
            NbtIo.writeCompressed(root, file);
            Files.deleteIfExists(world.resolve("data/spacemod_universe.dat_old"));
            Path entities = DimensionType.getStorageFolder(SpaceDimension.KEY, world).resolve("entities");
            Files.createDirectories(entities);
            // Straight into the files: Minecraft's own writers have stopped by now.
            for (Map.Entry<ChunkPos, ListTag> chunk : chunks.entrySet()) {
                ChunkPos pos = chunk.getKey();
                CompoundTag tag = NbtUtils.addCurrentDataVersion(new CompoundTag());
                tag.put("Entities", chunk.getValue());
                tag.put("Position", new IntArrayTag(new int[] {pos.x, pos.z}));
                try (RegionFile region = new RegionFile(
                        new RegionStorageInfo("restart", SpaceDimension.KEY, "entities"),
                        entities.resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca"), entities, true);
                        DataOutputStream out = region.getChunkDataOutputStream(pos)) {
                    NbtIo.write(tag, out);
                }
            }
            LOG.info("Put things into {} chunks of a Format 1 world, data version {}", chunks.size(),
                    SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    // What many things cost.

    private static final int[] MANY = {0, 10_000, 100_000};
    private static final int WRITES = 6;
    private static final java.util.Random RANDOM = new java.util.Random(4);
    private static long began;
    private static double ticking;
    private static final List<String> costs = new ArrayList<>();
    private static final List<Double> onThread = new ArrayList<>();
    private static final List<Double> inAll = new ArrayList<>();
    private static long started;
    private static java.util.concurrent.CompletableFuture<Boolean> writing;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void before(ServerTickEvent.Pre event) {
        began = System.nanoTime();
    }

    /** Half of them beside one craft that is not in the world, half spread over the parking area. */
    private static void cost(MinecraftServer server) {
        Universe universe = Universe.of(server);
        if (writing != null) {
            if (writing.isDone()) {
                inAll.add((System.nanoTime() - started) / 1e6);
                writing = null;
            }
            return; // To within a tick.
        }
        if (since == 1) {
            universe.left().clear();
            universe.left().add(new LeftGroup(new Place.With(D, Vec.ZERO), List.of()));
            for (int i = 0; i < MANY[stage]; i++) {
                LeftGroup.Thing thing = new LeftGroup.Thing(new Vec(RANDOM.nextDouble(), i % 50, 0), someThing(server));
                if (i % 2 == 0) {
                    universe.left().getFirst().things().add(thing);
                } else if (i % 80 == 1) {
                    universe.left().add(new LeftGroup(new Place.At(new Vec(
                            RANDOM.nextInt(40_000), 64, 5000 + RANDOM.nextInt(40_000))), List.of(thing)));
                } else {
                    universe.left().getLast().things().add(thing);
                }
            }
            ticking = 0;
        } else if (since > 40 && since <= 140) {
            ticking += (System.nanoTime() - began) / 1e6 / 100;
        } else if (since > 140 && onThread.size() < WRITES) {
            started = System.nanoTime();
            writing = universe.write(server);
            onThread.add((System.nanoTime() - started) / 1e6);
        } else if (since > 140) {
            // The first of them warm Java up.
            costs.add(String.format(java.util.Locale.ROOT, "%d things: %.2f ms a tick; a write takes %.1f ms on the "
                    + "server thread and %.0f ms in all, at worst; %d kB", MANY[stage], ticking,
                    worst(onThread), worst(inAll), server.getWorldPath(LevelResource.ROOT)
                            .resolve("data/spacemod_universe.dat").toFile().length() / 1000));
            onThread.clear();
            inAll.clear();
            next();
            if (stage == MANY.length) {
                finish(server, costs);
            }
        }
    }

    private static double worst(List<Double> times) {
        return times.stream().skip(2).mapToDouble(time -> time).max().orElseThrow();
    }

    /** Unlike each other, as a player's things are. */
    private static CompoundTag someThing(MinecraftServer server) {
        ServerLevel space = space(server);
        Entity entity;
        if (RANDOM.nextInt(4) == 0) {
            entity = EntityType.COW.create(space);
        } else {
            ItemStack stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .byId(1 + RANDOM.nextInt(1000)), 1 + RANDOM.nextInt(16));
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    net.minecraft.network.chat.Component.literal(Long.toHexString(RANDOM.nextLong())));
            entity = new ItemEntity(space, 0, 64, 0, stack);
        }
        CompoundTag tag = new CompoundTag();
        entity.save(tag);
        return tag;
    }

    // A stop as usual, soon after players have come and gone.

    private static final int STEP_TICKS = Integer.getInteger("spacemod.restart.stepTicks", 3);
    private static final int STOP_AFTER = 30;
    /** Seconds; one takes less than 2. */
    private static final int STOPS_WITHIN = 20;

    private static void stop(MinecraftServer server) {
        if (stage < 6 && since > STEP_TICKS) {
            String name = stage < 3 ? "one" : "two";
            switch (stage % 3) {
                case 0 -> join(server, name);
                case 1 -> command(server, "tp " + name + " 20.5 64 20.5");
                default -> server.getPlayerList().remove(players.remove(name));
            }
            next();
        } else if (stage == 6 && since >= STOP_AFTER) {
            Thread watch = new Thread(() -> {
                try {
                    Thread.sleep(STOPS_WITHIN * 1000L);
                } catch (InterruptedException stopped) {
                    return;
                }
                try {
                    Files.writeString(out(), "still stopping after " + STOPS_WITHIN + " s: " + unloading(server) + "\n");
                } catch (IOException | ReflectiveOperationException failure) {
                    LOG.error("Could not say why the server does not stop", failure);
                }
                Runtime.getRuntime().halt(87);
            });
            watch.setDaemon(true);
            watch.start();
            finish(server, List.of());
        }
    }

    /** R5: back in a region within 100 ticks of joining, also when the server had no time until then. */
    private static void again(MinecraftServer server) {
        Universe universe = Universe.of(server);
        if (stage == 0) {
            craft(universe, A, Vector3.ZERO);
            command(server, "tick freeze");
            command(server, "tp " + join(server, "one").getScoreboardName() + " 0.5 64 0.5");
            universe.craft(A).orElseThrow().aboard().put(id("one"), 0);
            next();
        } else if (stage == 1 && seated("one", A)) {
            players.get("one").stopRiding();
            next();
        } else if (stage == 2 && since > 20) {
            server.getPlayerList().remove(players.remove("one"));
            RegionManager.of(server).destroy(universe.craft(A).orElseThrow());
            command(server, "tick sprint 100");
            next();
        } else if (stage == 3 && !server.tickRateManager().isSprinting()) {
            stage++;
            since = 0;
        }
        if (stage == 4 && since == STEP_TICKS) {
            join(server, "one");
            began = System.nanoTime();
            next();
        } else if (stage == 5 && since == 100) {
            ServerPlayer player = players.get("one");
            boolean back = RegionManager.of(server).regionOf(player) != null;
            finish(server, back ? List.of() : List.of("no region after 100 ticks in "
                    + (System.nanoTime() - began) / 1_000_000 + " ms, at " + player.position()));
        }
    }

    /** The chunks that keep the server from stopping. */
    private static String unloading(MinecraftServer server) throws ReflectiveOperationException {
        StringBuilder all = new StringBuilder();
        for (ServerLevel level : server.getAllLevels()) {
            ChunkMap map = level.getChunkSource().chunkMap;
            for (String name : List.of("updatingChunkMap", "pendingUnloads")) {
                var field = ChunkMap.class.getDeclaredField(name);
                field.setAccessible(true);
                for (Object one : ((Map<?, ?>) field.get(map)).values()) {
                    ChunkHolder chunk = (ChunkHolder) one;
                    all.append("\n").append(level.dimension().location()).append(' ').append(name).append(' ')
                            .append(chunk.getPos()).append(" level ").append(chunk.getTicketLevel())
                            .append(" users ").append(chunk.getGenerationRefCount())
                            .append(" status ").append(chunk.getLatestStatus())
                            .append(" sync ").append(chunk.getSaveSyncFuture().isDone());
                }
            }
        }
        return all.toString();
    }

    // Results.

    private static Path out() {
        return Path.of(System.getProperty("spacemod.restart.out", "restart.txt"));
    }

    private static Path notesFile() {
        return Path.of("notes.txt");
    }

    private static void note(String line) {
        try {
            Files.writeString(notesFile(), line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static List<String> notes() {
        try {
            return Files.exists(notesFile()) ? Files.readAllLines(notesFile()) : List.of();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void finish(MinecraftServer server, List<String> wrong) {
        try {
            Files.writeString(out(), wrong.isEmpty() ? "fine\n" : String.join("\n", wrong) + "\n");
        } catch (IOException failure) {
            LOG.error("Could not write the result", failure);
        }
        ticks = Integer.MIN_VALUE;
        server.halt(false);
    }

    private RestartCases() {}
}
