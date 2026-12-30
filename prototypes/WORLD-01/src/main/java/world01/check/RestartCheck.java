package world01.check;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.Quat;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import spacemod.universe.Place;
import spacemod.universe.Universe;
import world01.FakeClient;
import world01.math.Rule.Side;
import world01.math.Site;
import world01.math.SurfaceState;
import world01.server.Flight;

/**
 * Spec R6, driven by tools/restarts.py. {@code -Dworld01.restart=up:kill-after} flies two linked craft, each with a
 * rider, to a crossing and ends the server as the case says; {@code -Dworld01.restart=verify} on the same world
 * writes what the next start made of it.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RestartCheck {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String CASE = System.getProperty("world01.restart");
    private static final boolean VERIFY = "verify".equals(CASE);
    private static final List<String> NAMES = List.of("PlayerA", "PlayerB");
    /** Not the seats a new boarding would give. */
    private static final List<Integer> SEATS = List.of(2, 1);

    private static final Map<String, Object> out = new LinkedHashMap<>();
    private static final List<FakeClient> clients = new ArrayList<>();
    /** What the file said before anything ticked: side, seats, fuel, link, by craft. */
    private static Map<UUID, Place> places;
    private static List<CraftRecord> craft = List.of();
    private static List<SurfaceState> start;
    private static int ticks;
    private static int seated;
    private static int crossed = -1;
    private static boolean stopping;
    private static boolean refusing;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void starting(ServerStartingEvent event) {
        if (!VERIFY) {
            return;
        }
        Flight.of(event.getServer()).crossings = false;
        Universe universe = Universe.of(event.getServer());
        craft = List.copyOf(universe.crafts());
        places = new HashMap<>();
        Map<String, Object> saved = new LinkedHashMap<>();
        for (CraftRecord c : craft) {
            places.put(c.id(), c.place());
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("side", c.place().side());
            one.put("fuel", c.fuelKg());
            one.put("seats", names(c.aboard()));
            one.put("linked", c.link() != null);
            saved.put(c.id().toString(), one);
        }
        out.put("saved", saved);
    }

    @SubscribeEvent
    static void travel(EntityTravelToDimensionEvent event) {
        if (refusing && event.getEntity() instanceof ServerPlayer player
                && player.getScoreboardName().equals("PlayerB")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeTick(ServerTickEvent.Pre event) {
        if (CASE == null || stopping) {
            return;
        }
        MinecraftServer server = event.getServer();
        ticks++;
        clients.forEach(FakeClient::listen);
        try {
            if (VERIFY) {
                verify(server);
            } else {
                fly(server);
            }
            if (ticks > 2400) {
                throw new IllegalStateException("not finished after 2400 ticks");
            }
        } catch (RuntimeException e) {
            LOG.error("The case failed", e);
            out.put("error", e.toString());
            finish(server);
        }
    }

    private static void fly(MinecraftServer server) {
        Flight flight = Flight.of(server);
        if (CASE.equals("stop-flying")) {
            stopFlying(server, flight);
            return;
        }
        boolean up = CASE.startsWith("up:");
        String how = CASE.substring(CASE.indexOf(':') + 1);
        if (ticks == 1) {
            flight.clear();
            NAMES.forEach(name -> clients.add(new FakeClient(server, name)));
            double height = up ? 2700 : 2750;
            Vector3 at = new Vector3(0, height + Site.SEA_LEVEL, 0);
            Vector3 v = new Vector3(20, up ? 60 : -40, 0);
            start = List.of(new SurfaceState(at, v, Quat.ofYaw(20)),
                    new SurfaceState(at.plus(new Vector3(10, 1, 28)), v, Quat.ofYaw(-70)));
            craft = up ? flight.launch(start, null) : flight.launchInSpace(start, null);
            for (int i = 0; i < 2; i++) {
                craft.get(i).setFuelKg(123.25 + i);
                craft.get(i).aboard().put(clients.get(i).player.getUUID(), SEATS.get(i));
            }
        }
        Side from = up ? Side.SURFACE : Side.SPACE;
        if (seated < 20) {
            flight.crossings = false;
            flight.put(craft, start, from);
            if (clients.stream().allMatch(c -> c.player.getVehicle() instanceof CraftEntity) && ++seated == 20) {
                server.saveEverything(true, true, true); // What a kill goes back to.
                flight.before = crossing -> before(server, how);
                flight.after = crossing -> after(server, how);
                flight.crossings = true;
            }
            return;
        }
        if (how.equals("leave-before") && seated++ == 60) {
            clients.getFirst().disconnect();
        }
        if (crossed >= 0 && ticks == crossed + 40 && how.startsWith("leave")) {
            out.put("while away", Map.of("aboard", names(craft.getFirst().aboard()), "riders",
                    Flight.ridersOf(craft.getFirst()).size()));
            clients.set(0, new FakeClient(server, NAMES.getFirst()));
        }
        if (crossed >= 0 && ticks == crossed + 90) {
            describe(server);
            finish(server);
        }
    }

    /** An orderly stop while terrain is being made as fast as it can be. */
    private static void stopFlying(MinecraftServer server, Flight flight) {
        if (ticks == 1) {
            flight.clear();
            flight.crossings = false;
            clients.add(new FakeClient(server, NAMES.getFirst()));
            craft = flight.launch(List.of(new SurfaceState(new Vector3(3000, 1000, 3000),
                    new Vector3(250, 0, 0), Quat.IDENTITY)), null);
            craft.getFirst().aboard().put(clients.getFirst().player.getUUID(), 0);
        } else if (ticks == 60 + Integer.getInteger("world01.repeat", 0)) {
            finish(server);
        }
    }

    private static boolean before(MinecraftServer server, String how) {
        switch (how) {
            case "stop-before" -> {
                finish(server);
                return false;
            }
            case "kill-before" -> kill(server);
            case "refuse" -> refusing = true;
            default -> { }
        }
        return true;
    }

    private static void after(MinecraftServer server, String how) {
        crossed = ticks;
        refusing = false;
        switch (how) {
            case "stop-after" -> finish(server);
            case "kill-after" -> kill(server);
            case "kill-universe" -> {
                if (!Universe.of(server).flush(server)) {
                    out.put("error", "the universe file was not written");
                }
                kill(server);
            }
            case "kill-players" -> {
                server.getPlayerList().saveAll();
                kill(server);
            }
            case "leave-during" -> clients.getFirst().disconnect();
            default -> { }
        }
    }

    private static void verify(MinecraftServer server) {
        if (ticks == 1) {
            for (CraftRecord c : craft) {
                if (!c.place().equals(places.get(c.id()))) {
                    throw new IllegalStateException("a craft moved before the first tick");
                }
            }
            return;
        }
        if (ticks == 20) {
            NAMES.forEach(name -> clients.add(new FakeClient(server, name)));
        }
        // Everyone aboard gets a while to be brought to their craft.
        boolean all = clients.size() == 2 && clients.stream().allMatch(c -> c.player.getVehicle() instanceof CraftEntity
                || Universe.of(server).craftAboard(c.player.getUUID()).isEmpty());
        if (all && ++seated == 40) {
            describe(server);
            finish(server);
        }
    }

    /** What is there now. */
    private static void describe(MinecraftServer server) {
        List<Map<String, Object>> now = new ArrayList<>();
        for (CraftRecord c : Universe.of(server).crafts()) {
            Map<String, Object> one = new LinkedHashMap<>();
            CraftEntity entity = CraftPresence.loaded(c);
            one.put("id", c.id());
            one.put("side", c.place().side());
            one.put("fuel", c.fuelKg());
            one.put("aboard", names(c.aboard()));
            one.put("linked", c.link() != null);
            Map<String, Integer> sitting = new LinkedHashMap<>();
            Flight.ridersOf(c).forEach(p -> sitting.put(p.getScoreboardName(), entity.seatOf(p)));
            one.put("sitting", sitting);
            int entities = 0;
            for (ServerLevel level : server.getAllLevels()) {
                entities += level.getEntities(CraftEntities.CRAFT.get(), e -> !e.isRemoved()
                        && e.craftId().equals(c.id())).size();
            }
            one.put("entities", entities);
            now.add(one);
        }
        out.put("craft", now);
        int total = 0;
        for (ServerLevel level : server.getAllLevels()) {
            total += level.getEntities(CraftEntities.CRAFT.get(), e -> !e.isRemoved()).size();
        }
        out.put("entities in all", total);
        Map<String, Object> players = new LinkedHashMap<>();
        for (FakeClient client : clients) {
            CraftEntity own = client.player.getVehicle() instanceof CraftEntity c ? c : null;
            players.put(client.player.getScoreboardName(), Map.of(
                    "dimension", client.player.level().dimension().location().toString(),
                    "client agrees", (own == null ? client.riding() == null
                            : client.riding() != null && client.riding().id() == own.getId())));
        }
        out.put("players", players);
        out.put("distance", craft.size() == 2 ? craft.get(0).position().sub(craft.get(1).position()).length() : -1);
    }

    private static Map<String, Integer> names(Map<UUID, Integer> seats) {
        Map<String, Integer> named = new LinkedHashMap<>();
        for (String name : NAMES) {
            Integer seat = seats.get(FakeClient.id(name));
            if (seat != null) {
                named.put(name, seat);
            }
        }
        return named;
    }

    private static void write() {
        try {
            Files.writeString(Path.of(VERIFY ? "verify.json" : "case.json"), new Gson().toJson(out));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void finish(MinecraftServer server) {
        stopping = true;
        write();
        server.halt(false);
    }

    /** Ends the process with nothing more written, as a crash or a power cut would. */
    private static void kill(MinecraftServer server) {
        write();
        Runtime.getRuntime().halt(17);
    }

    private RestartCheck() {}
}
