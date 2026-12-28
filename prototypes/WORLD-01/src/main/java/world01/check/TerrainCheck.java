package world01.check;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import world01.FakeClient;
import world01.math.Rule.Side;
import world01.math.Scenarios;
import world01.math.Site;
import world01.math.SurfaceState;
import world01.server.Crossing;
import world01.server.Flight;
import world01.server.Waits;

/**
 * Spec R8's measurements of how far terrain keeps up, driven by tools/terrain.py. {@code -Dworld01.terrain=} lists
 * {@code new:<speed>}, {@code old:<speed>} (the same track as the {@code new} before it, unloaded since) and
 * {@code arrive:<speed>}, done in turn by one craft with one rider.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class TerrainCheck {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int FLIGHT = 200;
    /** Between tracks, so that none finds chunks another has made. */
    private static final int APART = 2048;

    private static Deque<String> todo;
    private static final List<Map<String, Object>> results = new ArrayList<>();
    private static final Map<Integer, Integer> tracks = new LinkedHashMap<>();
    private static FakeClient client;
    private static TerrainCheck current;

    private final String kind;
    private final int speed;
    private final int z;
    private final Flight flight;
    private CraftRecord craft;
    private int ticks;
    private int idle;
    private int flown = -1;
    private int waits;
    private double waitedMillis;
    private int ownNotRunning;
    private int ownNotSent;
    private int withoutCraft;
    private final LongArrayList nanos = new LongArrayList();
    private final List<Double> ahead = new ArrayList<>();
    private Crossing.Result crossing;
    private double viewAfter = -1;
    private double viewHeight = -1;
    private final Map<String, Double> braking = new LinkedHashMap<>();
    private double ground;

    private TerrainCheck(MinecraftServer server, String name) {
        kind = name.split(":")[0];
        speed = Integer.parseInt(name.split(":")[1]);
        flight = Flight.of(server);
        flight.clear();
        int track = kind.equals("old") ? tracks.get(speed) : results.size() + 1;
        if (kind.equals("new")) {
            tracks.put(speed, track);
        }
        z = track * APART;
        flight.crossings = false;
        Vector3 at = new Vector3(0, 1000 + Site.SEA_LEVEL, z);
        if (kind.equals("arrive")) {
            craft = flight.launchInSpace(falling(), null).getFirst();
            flight.targetX = 0;
            flight.targetZ = z;
        } else {
            craft = flight.launch(List.of(new SurfaceState(at, Vector3.ZERO, Quat.IDENTITY)), null).getFirst();
        }
        craft.aboard().put(client.player.getUUID(), 0);
    }

    /** At {@code speed} 7 s later, at 2.5 km. */
    private List<SurfaceState> falling() {
        double climb = -speed + 9.8 * 7;
        return List.of(new SurfaceState(new Vector3(0, 2500 - climb * 7 + 4.9 * 49 + Site.SEA_LEVEL, 0),
                new Vector3(0, climb, 0), Quat.IDENTITY));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeTick(ServerTickEvent.Pre event) throws Exception {
        String wanted = System.getProperty("world01.terrain");
        if (wanted == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (todo == null) {
            todo = new ArrayDeque<>(Arrays.asList(wanted.split(",")));
            client = new FakeClient(server, "PlayerA");
        }
        client.listen();
        if (current != null && !current.tick(server)) {
            return;
        }
        if (current != null) {
            results.add(current.result());
            LOG.info("WORLD-01 terrain {}", results.getLast());
        }
        current = null;
        if (!todo.isEmpty()) {
            current = new TerrainCheck(server, todo.poll());
        } else if (server.isRunning()) {
            Files.writeString(Path.of("terrain.json"), new Gson().toJson(results));
            server.halt(false);
        }
    }

    /** @return whether it is over */
    private boolean tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (++ticks > 6000) {
            throw new IllegalStateException(kind + " " + speed + " did not finish");
        }
        boolean arriving = kind.equals("arrive");
        if (flown < 0) {
            if (arriving) {
                flight.put(List.of(craft), falling(), Side.SPACE);
            } else {
                flight.put(List.of(craft), List.of(new SurfaceState(
                        new Vector3(0, 1000 + Site.SEA_LEVEL, z), Vector3.ZERO, Quat.IDENTITY)), Side.SURFACE);
            }
            boolean settled = client.riding() != null && viewComplete() && level.getChunkSource().getPendingTasksCount() == 0
                    && client.player.serverLevel().getChunkSource().getPendingTasksCount() == 0
                    && (!kind.equals("old") || level.getChunkSource().getChunkNow(1500 >> 4, z >> 4) == null);
            idle = settled ? idle + 1 : 0;
            if (idle == 40) {
                if (arriving) {
                    ground = level.getChunkSource().getGenerator().getBaseHeight(0, z,
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, level,
                            level.getChunkSource().randomState()) - Site.SEA_LEVEL;
                    flight.crossings = true;
                    flight.scripts.put(craft.id(), this::land);
                } else {
                    flight.scripts.put(craft.id(), (c, dt) -> new Vec(speed, 0, 0));
                }
                flown = 0;
                waits = Waits.count();
                Waits.takeRecent();
                waitedMillis = Waits.millis();
            }
            return false;
        }
        flown++;
        nanos.add(server.getTickTimesNanos()[(server.getTickCount() + 99) % 100]);
        if (arriving) {
            return arrived();
        }
        BlockPos at = BlockPos.containing(craft.position().x(), craft.position().y(), craft.position().z());
        if (!level.isPositionEntityTicking(at)) {
            ownNotRunning++;
        }
        int x = at.getX() >> 4;
        int reach = 0;
        while (reach < 40 && client.chunks.contains(ChunkPos.asLong(x + reach, z >> 4))) {
            reach++;
        }
        if (reach == 0) {
            ownNotSent++;
        }
        ahead.add(reach == 0 ? 0 : ((x + reach) << 4) - craft.position().x());
        var entity = CraftPresence.loaded(craft);
        if (entity == null || client.riding() == null || client.riding().id() != entity.getId()) {
            withoutCraft++;
        }
        return flown >= FLIGHT;
    }

    private boolean arrived() {
        if (crossing == null) {
            if (!flight.results().isEmpty()) {
                crossing = flight.results().getFirst();
            }
            return false;
        }
        double after = (flight.lastTick() - crossing.t()) / 1e6;
        if (viewAfter < 0 && viewComplete()) {
            viewAfter = after;
            viewHeight = craft.position().y() - Site.SEA_LEVEL - ground;
        }
        return viewAfter >= 0 || after > 60;
    }

    private Vec land(CraftRecord c, double dt) {
        Vector3 v = new Vector3(c.place().velocity().x(), c.place().velocity().y(), c.place().velocity().z());
        double distance = c.position().y() - ground - Site.SEA_LEVEL - Scenarios.HOVER;
        Vector3 next = Scenarios.land(distance,
                braking.computeIfAbsent("", k -> Scenarios.braking(-v.y(), distance)), v, dt);
        return new Vec(next.x(), next.y(), next.z());
    }

    /** Whether the client has every chunk its view should have. */
    private static boolean viewComplete() {
        boolean[] complete = {true};
        int[] count = {0};
        client.player.getChunkTrackingView().forEach(chunk -> {
            count[0]++;
            complete[0] &= client.chunks.contains(chunk.toLong());
        });
        return complete[0] && count[0] > 0;
    }

    private Map<String, Object> result() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", kind);
        out.put("speed", speed);
        long[] sorted = nanos.toLongArray();
        Arrays.sort(sorted);
        out.put("tick_ms_median", sorted[sorted.length / 2] / 1e6);
        out.put("tick_ms_max", sorted[sorted.length - 1] / 1e6);
        out.put("waits", Waits.count() - waits);
        out.put("waited_for", Waits.takeRecent());
        out.put("waited_ms", Waits.millis() - waitedMillis);
        if (kind.equals("arrive")) {
            out.put("ready_s", crossing.ready());
            out.put("waited_s", crossing.waited());
            out.put("crossing_height", crossing.surface().getFirst().position().y() - Site.SEA_LEVEL);
            out.put("view_s", viewAfter);
            out.put("view_height", viewHeight);
            out.put("server_ms", crossing.serverMillis());
        } else {
            out.put("not_running", (double) ownNotRunning / flown);
            out.put("not_sent", (double) ownNotSent / flown);
            out.put("without_craft", (double) withoutCraft / flown);
            out.put("ahead_min", ahead.stream().mapToDouble(d -> d).min().orElse(0));
            out.put("ahead_last", ahead.subList(ahead.size() - 40, ahead.size()).stream().mapToDouble(d -> d)
                    .average().orElse(0));
        }
        return out;
    }
}
