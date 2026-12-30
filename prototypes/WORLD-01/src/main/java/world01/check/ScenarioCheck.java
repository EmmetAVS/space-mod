package world01.check;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.universe.CraftRecord;
import world01.FakeClient;
import world01.FakeClient.Heard;
import world01.ScenarioRun;
import world01.math.Rule.Side;
import world01.math.SurfaceState;
import world01.server.Bundles;
import world01.server.Crossing;
import world01.server.Flight;
import world01.server.Waits;

/**
 * Plays scenarios with players without a window on a real server at its real speed, looks at everything after every
 * tick, writes what it found and stops the server. {@code -Dworld01.check=up:50,down:250}; a scenario ending in
 * {@code :late} is flown without sending chunks ahead, and has to fail; after one ending in {@code :sprint} crosses,
 * the server runs 200 ticks as fast as it can. Started by tools/scenarios.py.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class ScenarioCheck {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int HOLD = 40;
    private static final Deque<String> TODO = new ArrayDeque<>();
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static boolean started;
    private static List<FakeClient> clients;
    private static ScenarioCheck current;

    private final String name;
    private final ScenarioRun run;
    /** What, with when it was first seen. */
    private final Map<String, String> problems = new LinkedHashMap<>();
    private final List<String> crossings = new ArrayList<>();
    private final List<String> watching = new ArrayList<>();
    private final Map<UUID, SurfaceState> last = new HashMap<>();
    private final Map<UUID, Double> fuel = new HashMap<>();
    private final List<Integer> craftIds = new ArrayList<>();
    private int seen;
    private int waits = -1;
    private double worstStep;
    private double lowest = Double.POSITIVE_INFINITY;
    private int notTicking;
    private int waitsOfBlocks;
    private int surfaceTicks;

    private ScenarioCheck(MinecraftServer server, String name) {
        this.name = name;
        String[] parts = name.split(":");
        run = new ScenarioRun(server, parts[0], Double.parseDouble(parts[1]),
                clients.stream().map(c -> c.player.getUUID()).toList(), HOLD);
        run.flight().sendAhead = !name.endsWith(":late");
        if (name.endsWith(":sprint")) {
            // As a server that catches up after a pause: ticks pass, but no time for chunks to load.
            run.flight().after = crossing -> server.tickRateManager().requestGameToSprint(200);
        }
        clients.forEach(c -> c.known().stream().filter(k -> k.type() == CraftEntities.CRAFT.get())
                .forEach(k -> craftIds.add(k.id())));
        run.craft().forEach(c -> fuel.put(c.id(), c.fuelKg()));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeTick(ServerTickEvent.Pre event) throws Exception {
        String wanted = System.getProperty("world01.check");
        if (wanted == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (!started) {
            started = true;
            TODO.addAll(List.of(wanted.split(",")));
            clients = List.of(new FakeClient(server, "PlayerA"), new FakeClient(server, "PlayerB"));
        }
        // Everything the last tick sent, before anything of this one.
        clients.forEach(FakeClient::listen);
        if (current != null) {
            try {
                current.look(server);
                if (!current.run.done()) {
                    current.run.tick();
                    return;
                }
            } catch (RuntimeException e) {
                LOG.error("{} ended", current.name, e);
                current.problem("ended early: " + e);
            }
            REPORT.put(current.name, current.result());
            LOG.info("WORLD-01 {}: {}", current.name, current.problems.isEmpty() ? "ok" : current.problems.values());
            current = null;
        }
        if (!TODO.isEmpty()) {
            current = new ScenarioCheck(server, TODO.poll());
        } else if (server.isRunning()) {
            Files.writeString(Path.of("check.json"), GSON.toJson(REPORT));
            server.halt(false);
        }
    }

    private void problem(String what) {
        problems.computeIfAbsent(what, k -> String.format("%s (first at %.2f s, clock %d)", what, run.elapsed(),
                run.flight().lastTick()));
    }

    private Map<String, Object> result() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("problems", problems.values());
        out.put("crossings", crossings);
        out.put("seen by others", watching);
        out.put("largest departure from smooth flight in a tick, m", worstStep);
        out.put("lowest height over sea, m", lowest);
        out.put("craft ticks on the surface", surfaceTicks);
        out.put("of these in a chunk not running entities", notTicking);
        out.put("times a block made the server wait", waitsOfBlocks);
        return out;
    }

    private void look(MinecraftServer server) {
        List<Crossing.Result> results = run.flight().results();
        while (seen < results.size()) {
            crossed(server, results.get(seen++));
        }
        if (!run.flying()) {
            return;
        }
        if (waits < 0) {
            waits = Waits.count();
            Waits.takeRecent();
        } else if (Waits.count() > waits) {
            for (String wait : Waits.takeRecent()) {
                if (Waits.ofABlock(wait)) {
                    waitsOfBlocks++;
                } else {
                    problem("the server waited " + wait.replaceFirst("^[0-9]+ ms", ""));
                }
            }
            waits = Waits.count();
        }
        for (CraftRecord craft : run.craft()) {
            everyTick(server, craft);
        }
        for (int i = 0; i < clients.size(); i++) {
            FakeClient client = clients.get(i);
            int seat = run.plan().seat().get(i);
            if (seat < 0) {
                watch(client);
                continue;
            }
            CraftEntity own = CraftPresence.loaded(run.craft().get(seat));
            if (own == null || client.riding() == null || client.riding().id() != own.getId()) {
                problem(client.player.getScoreboardName() + "'s client does not have them in their craft");
            }
            if (client.player.getVehicle() != own) {
                problem(client.player.getScoreboardName() + " is not in their craft");
            }
        }
    }

    private void everyTick(MinecraftServer server, CraftRecord craft) {
        int count = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (CraftEntity entity : level.getEntities(CraftEntities.CRAFT.get(), e -> !e.isRemoved())) {
                if (entity.craftId().equals(craft.id())) {
                    count++;
                    if (level.dimension() != run.flight().dimension(craft.place().side())) {
                        problem("a craft's entity on the side its record is not");
                    }
                    if (entity.position().distanceTo(new net.minecraft.world.phys.Vec3(craft.position().x(),
                            craft.position().y(), craft.position().z())) > 1e-6) {
                        problem("a craft's entity away from its record");
                    }
                }
            }
        }
        if (count != 1) {
            problem(count + " entities for a craft");
        }
        if (craft.fuelKg() != fuel.get(craft.id())) {
            problem("fuel changed");
        }
        SurfaceState now = run.flight().relative(craft, run.flight().lastTick());
        SurfaceState before = last.put(craft.id(), now);
        if (before != null && run.elapsed() > 0.2) {
            // Without a jump in a crossing's tick either: a mistake of one tick there is 12 m at 250 m/s. What
            // one tick's acceleration does is left over: 0.012 m of gravity, or scripted.
            double expected = (before.velocity().y() + now.velocity().y()) / 2 * 0.05;
            double departure = Math.abs(now.position().y() - before.position().y() - expected);
            worstStep = Math.max(worstStep, departure);
            // On the way to a high orbit by more, up to 500 km/s.
            if (departure > (now.position().y() > 12_000 ? 1e-4 * now.position().y() : 0.1)) {
                problem("a jump in height");
            }
        }
        lowest = Math.min(lowest, now.position().y() - 63);
        if (craft.place().side() == Side.SURFACE) {
            surfaceTicks++;
            if (!server.overworld().isPositionEntityTicking(net.minecraft.core.BlockPos.containing(
                    craft.position().x(), craft.position().y(), craft.position().z()))) {
                notTicking++;
            }
        }
    }

    /** What somebody on the ground was sent about the craft. */
    private void watch(FakeClient client) {
        for (Heard heard : client.heard) {
            boolean appears = heard.what().startsWith("craft ");
            if (appears) {
                craftIds.add(Integer.parseInt(heard.what().substring(6)));
            }
            if (appears || heard.what().startsWith("remove ")
                    && craftIds.stream().anyMatch(id -> heard.what().matches(".*\\b" + id + "\\b.*"))) {
                SurfaceState craft = run.flight().relative(run.craft().getFirst());
                watching.add(String.format("%s at %.2f s, craft %.0f m up", heard.what(), run.elapsed(),
                        craft.position().y() - 63));
            }
        }
    }

    private void crossed(MinecraftServer server, Crossing.Result r) {
        crossings.add(String.format("to %s after waiting %.2f s, chunks ready in %.2f s, height %.1f m, climb %.1f "
                + "m/s, along %.1f m/s, server %.2f ms, packets %s", r.to(), r.waited(), r.ready(),
                r.surface().getFirst().position().y() - 63, r.surface().getFirst().velocity().y(),
                Math.hypot(r.surface().getFirst().velocity().x(), r.surface().getFirst().velocity().z()),
                r.serverMillis(), r.sent().values().stream().map(Bundles.Sent::packets).toList()));
        if (!r.refused().isEmpty()) {
            problem("riders refused");
        }
        for (UUID id : r.craft()) {
            CraftRecord craft = run.craft().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
            if (!craft.aboard().equals(r.seatsBefore().get(id))) {
                problem("seats changed from " + r.seatsBefore().get(id) + " to " + craft.aboard());
            }
            if (craft.fuelKg() != r.fuelBefore().get(id)) {
                problem("fuel changed in a crossing");
            }
        }
        for (FakeClient client : clients) {
            if (r.sent().containsKey(client.player.getUUID())) {
                heard(server, client, r);
            }
        }
    }

    private void heard(MinecraftServer server, FakeClient client, Crossing.Result r) {
        String who = client.player.getScoreboardName();
        Bundles.Sent sent = r.sent().get(client.player.getUUID());
        if (!sent.bundled() || sent.outside() != 0) {
            problem(who + " was sent something of the crossing outside its bundle");
        }
        if (!(client.player.getVehicle() instanceof CraftEntity own)) {
            problem(who + " came through without a seat");
            return;
        }
        ChunkPos chunk = client.player.chunkPosition();
        List<String> order = new ArrayList<>(List.of("crossing 1", "respawn "
                + run.flight().dimension(r.to()).location(), "position", "chunk " + chunk.x + " " + chunk.z,
                "craft " + own.getId(), "passengers " + own.getId(), "crossing 2"));
        if (r.to() == Side.SPACE) {
            order.add(3, "clock");
        }
        List<Heard> bundle = client.heard.stream().filter(h -> h.bundle() != 0 && h.bundle() == client.heard.stream()
                .filter(x -> x.what().equals("crossing 1")).mapToInt(Heard::bundle).findFirst().orElse(-1)).toList();
        int from = 0;
        for (String wanted : order) {
            int at = from;
            while (at < bundle.size() && !bundle.get(at).what().equals(wanted)) {
                at++;
            }
            if (at == bundle.size()) {
                problem(who + " was not sent '" + wanted.replaceAll("[-0-9]+$", "") + "' in its place");
                return;
            }
            from = at + 1;
        }
        // The other craft of the group, and whoever is in the same one, are there at once too.
        for (UUID id : r.craft()) {
            CraftRecord craft = run.craft().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
            CraftEntity entity = CraftPresence.loaded(craft);
            if (entity == null || bundle.stream().noneMatch(h -> h.what().equals("craft " + entity.getId()))) {
                problem(who + " was not sent a craft of the group with the crossing");
            }
            for (ServerPlayer other : Flight.ridersOf(craft)) {
                if (other != client.player && !client.sees(other.getUUID())) {
                    problem(who + " was not sent the other rider");
                }
            }
        }
        if (client.heard.stream().anyMatch(h -> h.what().startsWith("remove")
                && h.what().matches(".*\\b" + own.getId() + "\\b.*"))) {
            problem(who + " had their new craft taken away");
        }
        if (bundle.size() > 4094) {
            problem("a bundle of " + bundle.size());
        }
        wire(server, bundle);
    }

    /** Packets here are handed over as objects; a real connection writes and reads them. */
    private void wire(MinecraftServer server, List<Heard> bundle) {
        StreamCodec<? super io.netty.buffer.ByteBuf, Packet<? super ClientGamePacketListener>> codec =
                GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(server.registryAccess(),
                        ConnectionType.NEOFORGE)).codec();
        for (Heard heard : bundle) {
            var buffer = Unpooled.buffer();
            try {
                @SuppressWarnings("unchecked")
                Packet<? super ClientGamePacketListener> packet =
                        (Packet<? super ClientGamePacketListener>) heard.packet();
                codec.encode(buffer, packet);
                codec.decode(buffer);
                if (buffer.isReadable()) {
                    problem("left over after reading " + heard.what());
                }
            } catch (RuntimeException e) {
                problem("cannot be sent: " + heard.what() + ": " + e);
            } finally {
                buffer.release();
            }
        }
    }
}
