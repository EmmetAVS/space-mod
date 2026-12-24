package rend05.server;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import region02.Region;
import region02.RegionManager;
import rend05.net.Messages;
import rend05.view.Coast;
import rend05.view.CraftRecord;
import rend05.view.FrameGate;
import rend05.view.TrackTable;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.universe.Universe;

/**
 * The server's table of craft: one record each, refreshed every tick from loaded entities and, for a saved
 * craft with no entity, from the product's record (PERSIST-01). A craft put here with neither simply coasts.
 * At the end of each tick, after the regions have placed their members and before the clock moves on, each
 * player in space is sent what changed. A craft is destroyed only when the universe has retired its ID:
 * the product also discards the entity of a craft that it keeps.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class StateTable {
    /** Where messages go; a test catches them. */
    public interface Sink {
        void send(ServerPlayer player, CustomPacketPayload payload);
    }

    private static StateTable current;

    private final MinecraftServer server;
    private final TrackTable table = new TrackTable();
    private final Map<UUID, CraftEntity> entities = new HashMap<>();
    /** The orbit anchor last written to the log for each craft. */
    private final Map<UUID, AstroState> logged = new HashMap<>();
    private final Map<UUID, FrameSent> frames = new HashMap<>();
    private final ServerLog log;
    private int sequence;
    public Sink sink = Messages::send;

    /** A frame as sent: its region and what it says. */
    private record FrameSent(UUID region, FrameGate.Frame frame) {}

    private StateTable(MinecraftServer server) {
        this.server = server;
        String output = System.getProperty("rend05.output");
        this.log = output == null ? null : new ServerLog(Path.of(output));
    }

    public static StateTable of(MinecraftServer server) {
        if (current == null || current.server != server) {
            current = new StateTable(server);
        }
        return current;
    }

    public ServerLog log() {
        return log;
    }

    public long now() {
        return WorldClock.of(server).micros();
    }

    public TrackTable table() {
        return table;
    }

    /** A craft that the server holds with no entity: it coasts from the record. */
    public void put(CraftRecord record) {
        table.observe(record);
        logOrbit(record, false);
    }

    public void remove(UUID id, boolean destroyed) {
        if (table.current(id).isPresent()) {
            table.remove(id, now(), destroyed);
            if (log != null) {
                log.row("life", "t_us,craft,event", now(), id, destroyed ? "destroyed" : "left");
            }
        }
        entities.remove(id);
        logged.remove(id);
    }

    /** Forgets every craft, telling those who have them. */
    public void clear() {
        List.copyOf(table.ids()).forEach(id -> remove(id, true));
    }

    /** Everything a player has been sent is forgotten: they are sent it again. */
    public void forget(UUID player) {
        table.forget(player);
        frames.remove(player);
    }

    private static CraftRecord record(CraftEntity craft, CoastingOrbit orbit, long now) {
        Optional<FlightTelemetry> flight = craft.flightTelemetry();
        Vec steering = flight.map(FlightTelemetry::appliedSteering).orElse(Vec.ZERO);
        Vec spin = steering.equals(Vec.ZERO) ? craft.motion().localAngularVelocity() : steering;
        return new CraftRecord(craft.craftId(), orbit.anchor(), now, craft.pose().rotation(), spin,
                flight.map(FlightTelemetry::throttle).orElse(0.0),
                flight.map(FlightTelemetry::thrusting).orElse(false), steering);
    }

    private void logOrbit(CraftRecord record, boolean entity) {
        if (log != null && logged.put(record.id(), record.anchor()) != record.anchor()) {
            log.row("orbits", "t_us,craft,thrusting,entity," + ServerLog.STATE_HEADER, record.t(), record.id(),
                    record.thrusting() ? 1 : 0, entity ? 1 : 0, ServerLog.columns(record.anchor()));
        }
    }

    /** What the loaded craft are doing now. */
    private void refresh(ServerLevel space) {
        long now = now();
        for (CraftEntity craft : space.getEntities(CraftEntities.CRAFT.get(), c -> !c.isRemoved())) {
            craft.orbit().ifPresent(orbit -> {
                entities.put(craft.craftId(), craft);
                CraftRecord record = record(craft, orbit, now);
                table.observe(record);
                logOrbit(record, true);
            });
        }
        Universe universe = Universe.of(server);
        for (spacemod.universe.CraftRecord saved : universe.crafts()) {
            CoastingOrbit orbit = saved.orbit();
            if (orbit != null && CraftPresence.loaded(saved) == null) {
                CraftRecord record = new CraftRecord(saved.id(), orbit.anchor(), now, saved.rotation(), Vec.ZERO,
                        0, false, Vec.ZERO);
                table.observe(record);
                logOrbit(record, false);
            }
        }
        for (CraftEntity craft : List.copyOf(entities.values())) {
            UUID id = craft.craftId();
            if (universe.retired(id)) {
                remove(id, true);
            } else if (universe.craft(id).map(saved -> saved.orbit() == null).orElse(false)) {
                remove(id, false);
            }
        }
    }

    /** Where a player is, astronomically: their craft's state, or their place in their region's frame. */
    private Optional<AstroState> viewer(ServerPlayer player, long now) {
        if (player.getVehicle() instanceof CraftEntity craft && craft.orbit().isPresent()) {
            return craft.astroState(now);
        }
        return region(player).flatMap(region -> region.originAt(now).map(origin -> {
            Vec3 p = player.position();
            return new RegionFrame(region.anchor(), origin)
                    .toAstro(new NativeState(new Vector3(p.x, p.y, p.z), Vector3.ZERO));
        }));
    }

    private Optional<Region> region(ServerPlayer player) {
        return RegionManager.of(server).regionAt(player.position());
    }

    private void send(ServerPlayer player, CustomPacketPayload payload) {
        sink.send(player, payload);
    }

    private static Vec vec(Vec3 v) {
        return new Vec(v.x, v.y, v.z);
    }

    private static Vec vec(Vector3 v) {
        return new Vec(v.x(), v.y(), v.z());
    }

    /** A floating player is about to be moved into another frame: called from inside the transfer. */
    public static void moving(ServerPlayer player, UUID region, Vector3 anchor, AstroState origin, Vec3 to) {
        StateTable table = current;
        if (table == null || table.server != player.server) {
            return;
        }
        table.frame(player, region, new FrameGate.Frame(++table.sequence, vec(anchor), origin, vec(to),
                vec(to.subtract(player.position()))));
    }

    private void frame(ServerPlayer player, UUID region, FrameGate.Frame frame) {
        frames.put(player.getUUID(), new FrameSent(region, frame));
        send(player, new Messages.Frame(frame));
        if (log != null) {
            Vec a = frame.anchor() == null ? Vec.ZERO : frame.anchor();
            log.row("frames", "t_us,player,sequence,region,ax,ay,az," + ServerLog.STATE_HEADER, now(),
                    player.getScoreboardName(), frame.sequence(), region, a.x(), a.y(), a.z(),
                    frame.origin() == null ? ",,,,,,," : ServerLog.columns(frame.origin()));
        }
    }

    /** Sends a floating player their region's frame when it is not the one they have. */
    private void checkFrame(ServerPlayer player, long now) {
        if (player.getVehicle() instanceof CraftEntity) {
            frames.remove(player.getUUID());
            return;
        }
        Optional<Region> region = region(player);
        FrameSent sent = frames.get(player.getUUID());
        if (region.isEmpty()) {
            if (sent != null && sent.region() != null) {
                frame(player, null, new FrameGate.Frame(++sequence, null, null, vec(player.position()), Vec.ZERO));
            }
            return;
        }
        Region in = region.get();
        Optional<AstroState> origin = in.originAt(now);
        if (origin.isEmpty()) {
            return;
        }
        if (sent != null && in.id().equals(sent.region()) && vec(in.anchor()).equals(sent.frame().anchor())
                && same(sent.frame().origin(), origin.get())) {
            return;
        }
        frame(player, in.id(), new FrameGate.Frame(++sequence, vec(in.anchor()), origin.get(), vec(player.position()),
                Vec.ZERO));
    }

    /** Whether two orbits give the same state at the second's time. */
    private static boolean same(AstroState a, AstroState b) {
        Optional<AstroState> then = Coast.at(a, b.t());
        return then.isPresent() && a.body().equals(b.body())
                && then.get().state().position().minus(b.state().position()).norm() < 1e-3
                && then.get().state().velocity().minus(b.state().velocity()).norm() < 1e-6;
    }

    private void sendChanges(ServerLevel space) {
        long now = now();
        for (ServerPlayer player : space.players()) {
            long started = System.nanoTime();
            int bytes = 0;
            int records = 0;
            int ends = 0;
            Optional<AstroState> from = viewer(player, now);
            if (from.isPresent()) {
                TrackTable.Update update = table.updateFor(player.getUUID(), from.get(), now);
                if (!update.isEmpty()) {
                    Messages.States message = new Messages.States(update);
                    send(player, message);
                    records = update.records().size();
                    ends = update.ends().size();
                    if (log != null) {
                        bytes = Messages.size(message);
                        for (TrackTable.Entry entry : update.records()) {
                            log.row("records", "t_us,player,craft,thrusting,record_t_us", now,
                                    player.getScoreboardName(), entry.record().id(),
                                    entry.record().thrusting() ? 1 : 0, entry.record().t());
                        }
                    }
                }
            }
            checkFrame(player, now);
            if (log != null) {
                Entity vehicle = player.getVehicle();
                log.row("viewers", "t_us,player,craft,x,y,z,records,ends,bytes,work_ns," + ServerLog.STATE_HEADER,
                        now, player.getScoreboardName(),
                        vehicle instanceof CraftEntity craft ? craft.craftId() : "", player.getX(), player.getY(),
                        player.getZ(), records, ends, bytes, System.nanoTime() - started,
                        from.map(ServerLog::columns).orElse(",,,,,,,"));
            }
        }
    }

    // After the regions have placed their members (HIGH) and before the clock advances (LOWEST), so that
    // the states leave before the clock value that lets a client draw their time.
    @SubscribeEvent(priority = EventPriority.LOW)
    static void afterTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        if (space == null) {
            return;
        }
        StateTable table = of(server);
        long started = System.nanoTime();
        table.refresh(space);
        long refreshed = System.nanoTime() - started;
        table.sendChanges(space);
        if (table.log != null) {
            table.log.row("work", "t_us,tick,crafts,refresh_ns,total_ns", table.now(), server.getTickCount(),
                    table.table.ids().size(), refreshed, System.nanoTime() - started);
            if (server.getTickCount() % 20 == 0) {
                table.log.flush();
            }
        }
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (current != null && event.getEntity() instanceof CraftEntity craft && craft.getServer() == current.server
                && craft.level().dimension() == SpaceDimension.KEY
                && Universe.of(current.server).retired(craft.craftId())) {
            current.remove(craft.craftId(), true);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (current != null) {
            current.forget(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        // A client that leaves space forgets everything it had of it.
        if (current != null) {
            current.forget(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (current != null) {
            current.forget(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        if (current != null && current.log != null) {
            current.log.close();
        }
        current = null;
    }
}
