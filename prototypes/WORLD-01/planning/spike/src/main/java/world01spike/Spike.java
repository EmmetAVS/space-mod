package world01spike;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/** The planner's spike for WORLD-01. A block display stands in for the craft. See ../README.md. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class Spike {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MODE = System.getProperty("world01.spike", "");
    private static final TicketType<ChunkPos> ARRIVAL =
            TicketType.create("world01_arrival", Comparator.comparingLong(ChunkPos::toLong), 200);
    private static final int AHEAD = 3;
    private static final Method TRACKING;

    static {
        try {
            TRACKING = ChunkMap.class.getDeclaredMethod("updateChunkTracking", ServerPlayer.class);
            TRACKING.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static FakeClient rider;
    private static FakeClient watcher;
    private static Entity vehicle;
    private static int tick;
    private static long tickStart;

    static int vehicleId() {
        return vehicle == null ? -1 : vehicle.getId();
    }

    private static void say(String format, Object... args) {
        LOG.info("SPIKE " + String.format(Locale.ROOT, format, args));
    }

    @SubscribeEvent
    static void before(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
        tick++;
        MinecraftServer server = event.getServer();
        if (tick < 100) {
            return;
        }
        if (tick == 100) {
            rider = new FakeClient(server, "Rider");
            watcher = new FakeClient(server, "Watcher");
        }
        switch (MODE) {
            case "handover" -> handover(server, tick - 100);
            case "terrain" -> terrain(server, tick - 100);
            default -> server.halt(false);
        }
    }

    @SubscribeEvent
    static void after(ServerTickEvent.Post event) {
        if (rider == null) {
            return;
        }
        for (FakeClient client : List.of(rider, watcher)) {
            client.player.connection.tick();
            client.listen();
            if (MODE.equals("handover") && !client.heard.isEmpty() && tick >= 160) {
                say("t%d %s: %s", tick - 100, client == rider ? "rider" : "watcher", client.heard);
            }
        }
        if (MODE.equals("terrain")) {
            afterTerrain();
        }
    }

    // ---- What a client is sent when its craft changes dimension, and in which tick.

    private static void handover(MinecraftServer server, int t) {
        ServerLevel ground = server.overworld();
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        Vec3 up = new Vec3(100000.5, 128, 0.5);
        Vec3 down = new Vec3(3000.5, 2500, 0.5);
        switch (t) {
            case 20 -> {
                board(ground, new Vec3(0.5, 2700, 0.5));
                watcher.player.teleportTo(ground, 20, 2990, 0, 0, 0);
            }
            case 90 -> hold(space, up);
            case 100 -> cross("naive up", space, up, false);
            case 190 -> hold(ground, down);
            case 230 -> cross("naive down", ground, down, false);
            case 290 -> hold(space, up);
            case 300 -> cross("ahead up", space, up, true);
            case 390 -> hold(ground, down);
            case 430 -> cross("ahead down", ground, down, true);
            case 480 -> server.halt(false);
            default -> { }
        }
        if (t == 200) {
            watcher.player.teleportTo(ground, down.x + 20, down.y, down.z, 0, 0);
        }
        if (t > 20 && vehicle != null && vehicle.level() == ground && t % 100 > 30) {
            // 12.5 blocks a tick is 250 m/s.
            moveTo(vehicle.position().add(0, t < 100 ? 12.5 : 0, 0));
        }
    }

    private static void board(ServerLevel level, Vec3 at) {
        level.getChunk(BlockPos.containing(at));
        vehicle = EntityType.BLOCK_DISPLAY.create(level);
        vehicle.setPos(at);
        level.addFreshEntity(vehicle);
        rider.player.teleportTo(level, at.x, at.y, at.z, 0, 0);
        rider.player.startRiding(vehicle, true);
    }

    private static void moveTo(Vec3 to) {
        vehicle.setPos(to);
        vehicle.getPassengers().forEach(vehicle::positionRider);
        // The game moves a seated player's chunk tickets only when their client next sends a packet.
        rider.player.serverLevel().getChunkSource().move(rider.player);
    }

    private static void hold(ServerLevel level, Vec3 at) {
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        level.getChunkSource().addRegionTicket(ARRIVAL, chunk, 3, chunk);
    }

    private static boolean ready(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos))
                && level.getChunkSource().chunkMap.getChunkToSend(ChunkPos.asLong(pos)) != null;
    }

    private static void cross(String name, ServerLevel to, Vec3 at, boolean ahead) {
        boolean ready = ready(to, at);
        long began = System.nanoTime();
        ServerPlayer player = rider.player;
        player.connection.suspendFlushing();
        Entity old = vehicle;
        Entity next = EntityType.BLOCK_DISPLAY.create(to);
        next.setPos(at);
        to.addFreshEntity(next);
        vehicle = next;
        player.teleportTo(to, at.x, at.y, at.z, 0, 0);
        old.discard();
        boolean riding = player.startRiding(next, true);
        if (ahead) {
            sendAhead(to, player);
            to.getChunkSource().move(player);
        }
        player.connection.resumeFlushing();
        say("t%d %s: ready=%s riding=%s vehicle=%d server=%.2f ms", tick - 100, name, ready, riding, next.getId(),
                (System.nanoTime() - began) / 1e6);
    }

    private static void sendAhead(ServerLevel level, ServerPlayer player) {
        try {
            TRACKING.invoke(level.getChunkSource().chunkMap, player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        ChunkPos centre = player.chunkPosition();
        for (int dx = -AHEAD; dx <= AHEAD; dx++) {
            for (int dz = -AHEAD; dz <= AHEAD; dz++) {
                ChunkPos chunk = new ChunkPos(centre.x + dx, centre.z + dz);
                var full = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
                if (full == null) {
                    continue;
                }
                if (player.connection.chunkSender.isPending(chunk.toLong())) {
                    player.connection.chunkSender.dropChunk(player, chunk);
                }
                player.connection.send(new ClientboundLevelChunkWithLightPacket(full, level.getLightEngine(), null, null));
            }
        }
    }

    // ---- How well new terrain keeps up with a craft: along the ground, then arriving from space.

    /** @param strip whether chunks are asked for along the path ahead; @param z the track flown along */
    private record Leg(String name, int speed, boolean strip, double z) {}

    private static final List<Leg> LEGS = List.of(
            new Leg("new terrain", 100, false, 20000.5),
            new Leg("new terrain, strip asked for ahead", 250, true, 40000.5),
            new Leg("the same track again", 250, false, 40000.5));
    private static final int REST = 40;
    private static final int SETTLE_LIMIT = 300;
    private static final int RUN = 120;
    private static int leg = -1;
    private static int legTick;
    private static int startRadius;
    private static int hidden;
    private static final List<Integer> radii = new ArrayList<>();
    private static final List<Double> millis = new ArrayList<>();
    private static int arrival = -1;
    private static long asked;
    private static boolean told;

    private static void terrain(MinecraftServer server, int t) {
        ServerLevel ground = server.overworld();
        if (t < 20) {
            return;
        }
        if (arrival >= 0) {
            arrivals(server, ground);
            return;
        }
        if (leg < 0 || radii.size() == RUN) {
            report();
            radii.clear();
            millis.clear();
            hidden = 0;
            legTick = 0;
            if (vehicle != null) {
                vehicle.discard();
            }
            if (++leg == LEGS.size()) {
                arrival = 0;
                return;
            }
            // Out of the overworld, so that what the last leg asked for is dropped.
            rider.player.teleportTo(server.getLevel(SpaceDimension.KEY), 0.5, 128, 0.5, 0, 0);
            return;
        }
        Leg now = LEGS.get(leg);
        legTick++;
        if (legTick < REST) {
            return;
        }
        if (legTick == REST) {
            board(ground, new Vec3(0.5, 1000, now.z));
            return;
        }
        if (radii.isEmpty()) {
            ground.getChunkSource().move(rider.player);
            startRadius = loadedAround(ground, vehicle.chunkPosition());
            if (startRadius < server.getPlayerList().getViewDistance() && legTick < REST + SETTLE_LIMIT) {
                return;
            }
        }
        double step = now.speed / 20.0;
        if (now.strip) {
            for (int ahead = 0; ahead <= 80; ahead++) {
                ChunkPos chunk = new ChunkPos(BlockPos.containing(vehicle.position().add(step * ahead, 0, 0)));
                ground.getChunkSource().addRegionTicket(ARRIVAL, chunk, 3, chunk);
            }
        }
        moveTo(vehicle.position().add(step, 0, 0));
        flying = true;
    }

    private static boolean flying;

    private static void afterTerrain() {
        if (!flying) {
            return;
        }
        flying = false;
        millis.add((System.nanoTime() - tickStart) / 1e6);
        ServerLevel ground = rider.player.serverLevel();
        if (!ground.isPositionEntityTicking(vehicle.blockPosition())) {
            hidden++;
        }
        radii.add(loadedAround(ground, vehicle.chunkPosition()));
    }

    /** The largest square of loaded chunks around {@code centre}, as chunks from the middle; -1 for none. */
    private static int loadedAround(ServerLevel level, ChunkPos centre) {
        int view = level.getServer().getPlayerList().getViewDistance();
        for (int r = 0; r <= view; r++) {
            for (int d = -r; d <= r; d++) {
                if (level.getChunkSource().getChunkNow(centre.x + d, centre.z - r) == null
                        || level.getChunkSource().getChunkNow(centre.x + d, centre.z + r) == null
                        || level.getChunkSource().getChunkNow(centre.x - r, centre.z + d) == null
                        || level.getChunkSource().getChunkNow(centre.x + r, centre.z + d) == null) {
                    return r - 1;
                }
            }
        }
        return view;
    }

    private static void report() {
        if (leg < 0) {
            return;
        }
        Leg flown = LEGS.get(leg);
        List<Integer> last = new ArrayList<>(radii.subList(RUN / 2, RUN));
        Collections.sort(last);
        Collections.sort(millis);
        say("along %d m/s, %s: craft's chunk not ticking in %d of %d ticks; loaded radius at the start %d, second half"
                        + " least %d, median %d chunks; tick median %.1f ms, 95%% %.1f, longest %.1f", flown.speed,
                flown.name, hidden, RUN, startRadius, last.getFirst(), last.get(last.size() / 2),
                millis.get(millis.size() / 2), millis.get(millis.size() * 95 / 100), millis.getLast());
    }

    /** A place never seen before is asked for, and then a rider arrives there from space. */
    private static void arrivals(MinecraftServer server, ServerLevel ground) {
        Vec3 at = new Vec3(200000.5 + 5000 * arrival, 2500, 0.5);
        if (legTick++ == 0) {
            if (arrival == 1) {
                server.halt(false);
                return;
            }
            vehicle.discard();
            ServerLevel space = server.getLevel(SpaceDimension.KEY);
            board(space, new Vec3(0.5, 128, 0.5));
            asked = System.nanoTime();
            told = false;
            hold(ground, at);
        } else if (!told && ready(ground, at)) {
            told = true;
            say("arrival %d: ready to receive after %.0f ms", arrival, (System.nanoTime() - asked) / 1e6);
            cross("arrive", ground, at, true);
            asked = System.nanoTime();
        } else if (told && loadedAround(ground, new ChunkPos(BlockPos.containing(at))) >= 10
                || legTick > 1200) {
            say("arrival %d: view of 10 chunks loaded %.0f ms after the handover", arrival,
                    (System.nanoTime() - asked) / 1e6);
            arrival++;
            legTick = 0;
        }
    }

    private Spike() {}
}
