package world01.server;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.slf4j.Logger;
import spacemod.clock.ClockSync;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.CrossingAccess;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import spacemod.universe.Place;
import world01.math.Landing;
import world01.math.Mapping;
import world01.math.Rule;
import world01.math.Rule.Side;
import world01.math.Site;
import world01.math.SpaceState;
import world01.math.SurfaceState;
import world01.mixin.ChunkMapInvoker;
import world01.net.Messages;

/** One crossing of one linked group: ask for chunks, wait for them while flying on, then move all in one tick. */
public final class Crossing {
    /**
     * @param surface the craft relative to the ground at the crossing, in the surface dimension's blocks
     * @param seatsBefore who was in which seat, by craft
     * @param waited seconds from the first tick in which the crossing was due
     * @param ready seconds from asking for the chunks until they could be used
     * @param refused riders who stayed behind
     */
    public record Result(int number, Side to, long t, List<UUID> craft, List<SurfaceState> surface,
            List<SpaceState> space, Map<UUID, Map<UUID, Integer>> seatsBefore, Map<UUID, Double> fuelBefore,
            double waited, double ready, double serverMillis, Map<UUID, Bundles.Sent> sent, List<UUID> refused) {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final TicketType<ChunkPos> ARRIVAL =
            TicketType.create("world01_arrival", Comparator.comparingLong(ChunkPos::toLong), 40);
    /** Seconds ahead for which chunks are asked. */
    static final double ASK = 5;
    /** Seconds ahead at which the riders' clients are told. */
    static final double TELL = 2;
    private static final int AHEAD = 3;
    private static final double GRAVITY = 9.8;

    private final Flight flight;
    private List<CraftRecord> craft = List.of();
    private Side to;
    /** The grid place promised to this group, if it makes a new region. */
    Vec anchor;
    private long asked = -1;
    private long readyAt = -1;
    private long due = -1;
    private boolean told;

    Crossing(Flight flight) {
        this.flight = flight;
    }

    public List<CraftRecord> craft() {
        return craft;
    }

    public Side to() {
        return to;
    }

    /** Where everyone would be if they crossed now. */
    private record Arrival(List<SurfaceState> surface, List<SpaceState> space, List<Place> places,
            Place.Region region, Landing landing) {}

    /** @return whether the crossing has been made */
    boolean tick(List<CraftRecord> group, long now, double dt) {
        craft = group;
        Side from = group.getFirst().place().side();
        to = from == Side.SURFACE ? Side.SPACE : Side.SURFACE;
        double time = timeToCrossing(from, dt);
        if (time > ASK) {
            if (told) {
                tell(Messages.Crossing.OFF);
            }
            asked = readyAt = due = -1;
            told = false;
            anchor = null;
            return false;
        }
        if (asked < 0) {
            asked = now;
        }
        Arrival arrival = arrival(from, now);
        ServerLevel level = flight.level(to);
        for (Place place : arrival.places) {
            ChunkPos chunk = Convert.chunk(place.position());
            level.getChunkSource().addRegionTicket(ARRIVAL, chunk, AHEAD, chunk);
        }
        if (!told && time <= TELL) {
            told = true;
            tell(Messages.Crossing.SOON);
        }
        boolean ready = arrival.places.stream().allMatch(place -> ready(level, place.position()));
        if (!ready) {
            readyAt = -1;
        } else if (readyAt < 0) {
            readyAt = now;
        }
        if (time > 0) {
            return false;
        }
        if (due < 0) {
            due = now;
        }
        if (!ready) {
            return false;
        }
        if (!flight.before.test(this)) {
            return false;
        }
        cross(arrival, now);
        flight.after.accept(this);
        return true;
    }

    /** Seconds until the first of the group is due, 0 if one is, infinite if none will be soon. */
    private double timeToCrossing(Side from, double dt) {
        double first = Double.POSITIVE_INFINITY;
        for (CraftRecord c : craft) {
            SurfaceState now = flight.relative(c);
            Vector3 v = now.velocity();
            Vec before = flight.lastVelocity.get(c.id());
            Vector3 a = from == Side.SPACE ? new Vector3(0, -GRAVITY, 0)
                    : before == null ? Vector3.ZERO : v.minus(Convert.vector(before)).scale(1 / dt);
            for (double s = 0; s <= ASK; s += 0.25) {
                double height = now.position().y() - Site.SEA_LEVEL + v.y() * s + a.y() * s * s / 2;
                double along = Math.hypot(v.x() + a.x() * s, v.z() + a.z() * s);
                if (Rule.next(from, height, along, flight.limits) != from) {
                    first = Math.min(first, s);
                    break;
                }
            }
        }
        return first;
    }

    private Arrival arrival(Side from, long now) {
        if (from == Side.SURFACE) {
            List<SurfaceState> surface = craft.stream().map(flight::relative).toList();
            List<SpaceState> space = Mapping.up(surface, now);
            Place.Region region = Regions.near(flight.universe().crafts(), space, now);
            if (region == null) {
                if (anchor == null) {
                    anchor = Regions.freeAnchor(flight.universe().crafts(), flight.promised());
                }
                region = Regions.create(anchor, space);
            }
            Place.Region chosen = region;
            return new Arrival(surface, space,
                    space.stream().map(s -> Flight.inRegion(s, chosen, now)).toList(), region, null);
        }
        List<SpaceState> space = craft.stream().map(c -> Flight.space(c, now)).toList();
        Vector3 below = Mapping.down(space, now, 0, 0).below();
        Landing landing = flight.landing != null ? flight.landing
                : new Landing(below.x(), below.z(), flight.targetX, flight.targetZ);
        Vector3 block = landing.block(below);
        List<SurfaceState> surface = Mapping.down(space, now, block.x(), block.z()).craft();
        return new Arrival(surface, space, surface.stream().map(s -> Place.surface(Convert.vec(s.position()),
                s.rotation(), Convert.vec(s.velocity()))).toList(), null, landing);
    }

    private static boolean ready(ServerLevel level, Vec at) {
        long chunk = Convert.chunk(at).toLong();
        return level.isPositionEntityTicking(Convert.block(at)) && level.areEntitiesLoaded(chunk)
                && level.getChunkSource().chunkMap.getChunkToSend(chunk) != null;
    }

    private void tell(int phase) {
        for (CraftRecord c : craft) {
            for (ServerPlayer rider : Flight.riders(CraftPresence.loaded(c))) {
                tell(rider, c, phase);
            }
        }
    }

    private void tell(ServerPlayer rider, CraftRecord c, int phase) {
        Messages.send(rider, new Messages.Crossing(phase, flight.way.ordinal(), to == Side.SPACE, flight.number,
                c.id(), flight.lean));
    }

    private void cross(Arrival arrival, long now) {
        long began = System.nanoTime();
        flight.number++;
        ServerLevel level = flight.level(to);
        List<CraftEntity> old = new ArrayList<>();
        Map<ServerPlayer, CraftRecord> riders = new LinkedHashMap<>();
        Map<ServerPlayer, Integer> seats = new LinkedHashMap<>();
        Map<UUID, Map<UUID, Integer>> seatsBefore = new LinkedHashMap<>();
        Map<UUID, Double> fuelBefore = new LinkedHashMap<>();
        for (CraftRecord c : craft) {
            CraftEntity entity = CraftPresence.loaded(c);
            old.add(entity);
            seatsBefore.put(c.id(), Map.copyOf(c.aboard()));
            fuelBefore.put(c.id(), c.fuelKg());
            for (ServerPlayer rider : Flight.riders(entity)) {
                if (!CrossingAccess.leaving(rider)) {
                    riders.put(rider, c);
                    seats.put(rider, entity.seatOf(rider));
                }
            }
        }
        for (Map.Entry<ServerPlayer, CraftRecord> rider : riders.entrySet()) {
            Bundles.open(rider.getKey().connection);
            rider.getKey().connection.suspendFlushing();
            tell(rider.getKey(), rider.getValue(), Messages.Crossing.BEGIN);
        }
        List<UUID> refused = new ArrayList<>();
        Map<UUID, Bundles.Sent> sent = new LinkedHashMap<>();
        try {
            if (arrival.landing != null) {
                flight.landing = arrival.landing;
            }
            List<CraftEntity> made = new ArrayList<>();
            for (int i = 0; i < craft.size(); i++) {
                craft.get(i).setPlace(arrival.places.get(i)); // The craft changes sides here.
                if (old.get(i) != null) {
                    CrossingAccess.handOver(old.get(i));
                }
                made.add(CrossingAccess.represent(level, craft.get(i)));
            }
            riders.forEach((rider, c) -> {
                CraftEntity entity = made.get(craft.indexOf(c));
                int seat = seats.get(rider);
                Vec eye = new CraftPose(c.position(), c.rotation()).toWorld(CraftDesign.eye(seat));
                CrossingAccess.moving(rider, () -> rider.teleportTo(level, eye.x(), eye.y() - rider.getEyeHeight(),
                        eye.z(), rider.getYRot(), rider.getXRot()));
                rider.setDeltaMovement(Vec3.ZERO);
                rider.resetFallDistance();
                if (rider.level() != level) {
                    // Another mod refused: they stay behind as an ordinary player, and the craft goes on.
                    refused.add(rider.getUUID());
                    flight.universe().release(rider.getUUID());
                    return;
                }
                String problem = CrossingAccess.seat(entity, rider, seat);
                if (problem != null) {
                    LOG.warn("Not seated after a crossing, to be tried again: {}", problem);
                }
            });
            for (CraftEntity entity : old) {
                if (entity != null) {
                    entity.discard();
                }
            }
            riders.forEach((rider, c) -> {
                if (rider.level() != level) {
                    return;
                }
                if (to == Side.SPACE && rider.connection.hasChannel(ClockSync.TYPE)) {
                    Messages.send(rider, new ClockSync(now));
                }
                if (flight.sendAhead) {
                    sendAhead(level, rider);
                    level.getChunkSource().move(rider);
                }
            });
        } finally {
            riders.forEach((rider, c) -> {
                tell(rider, c, Messages.Crossing.END);
                sent.put(rider.getUUID(), Bundles.close(rider.connection));
                rider.connection.resumeFlushing();
            });
        }
        double millis = (System.nanoTime() - began) / 1e6;
        Result result = new Result(flight.number, to, now, craft.stream().map(CraftRecord::id).toList(),
                arrival.surface, arrival.space, seatsBefore, fuelBefore, (now - due) / 1e6,
                (readyAt - asked) / 1e6, millis, sent, refused);
        flight.results.add(result);
        log(result, arrival);
    }

    /** Sends the chunks around the rider now, because an entity is shown only where the chunk has been sent. */
    private static void sendAhead(ServerLevel level, ServerPlayer player) {
        ChunkMap map = level.getChunkSource().chunkMap;
        ((ChunkMapInvoker) map).world01$updateChunkTracking(player);
        ChunkPos centre = player.chunkPosition();
        // From the middle outwards: a client lights ten chunks a frame, in the order in which they came.
        for (ChunkPos at : ChunkPos.rangeClosed(centre, AHEAD)
                .sorted(Comparator.comparingInt(centre::distanceSquared)).toList()) {
            LevelChunk chunk = map.getChunkToSend(at.toLong());
            if (chunk == null || !player.connection.chunkSender.isPending(at.toLong())) {
                continue;
            }
            player.connection.chunkSender.dropChunk(player, at); // Takes it off the list of those to send.
            player.connection.send(chunk.getAuxLightManager(at).sendLightDataTo(
                    new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)));
            EventHooks.fireChunkSent(player, chunk, level);
        }
    }

    // One row a craft: both sides' true states, for tools/analyze.py to compare with its own arithmetic.
    private void log(Result r, Arrival arrival) {
        LOG.info("WORLD-01 crossing {} to {}: {} craft, {} ms, waited {} s, sent {}", r.number, r.to, craft.size(),
                String.format("%.2f", r.serverMillis), r.waited, r.sent.values());
        if (flight.log == null) {
            return;
        }
        for (int i = 0; i < craft.size(); i++) {
            CraftRecord c = craft.get(i);
            SurfaceState s = r.surface.get(i);
            SpaceState o = r.space.get(i);
            AstroState state = o.state();
            CraftEntity entity = CraftPresence.loaded(c);
            Map<UUID, Integer> after = new LinkedHashMap<>();
            Flight.riders(entity).forEach(p -> after.put(p.getUUID(), entity.seatOf(p)));
            flight.log.row("server-crossings", "t_us,number,to,way,lean,craft,group,waited_s,ready_s,server_ms,"
                            + "fuel_before,fuel_after,seats_before,seats_after,refused,packets,"
                            + "sx,sy,sz,svx,svy,svz,sqx,sqy,sqz,sqw,rx,ry,rz,vx,vy,vz,oqx,oqy,oqz,oqw,nx,ny,nz,lat,lon",
                    r.t, r.number, r.to, flight.way, flight.lean ? 1 : 0, c.id(), craft.getFirst().id(), r.waited,
                    r.ready, r.serverMillis, r.fuelBefore.get(c.id()), c.fuelKg(), seats(r.seatsBefore.get(c.id())),
                    seats(after), r.refused.size(),
                    r.sent.values().stream().map(b -> b.packets() + (b.bundled() && b.outside() == 0 ? "" : "!"))
                            .collect(Collectors.joining(" ")),
                    columns(s.position()), columns(s.velocity()), columns(s.rotation()),
                    columns(state.state().position()), columns(state.state().velocity()), columns(o.rotation()),
                    columns(Convert.vector(c.position())), Math.toDegrees(Site.spot().latitude()),
                    Math.toDegrees(Site.spot().longitude()));
        }
        flight.log.flush();
    }

    private static String seats(Map<UUID, Integer> seats) {
        return seats.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).sorted()
                .collect(Collectors.joining(" "));
    }

    private static String columns(Vector3 v) {
        return v.x() + "," + v.y() + "," + v.z();
    }

    private static String columns(Quat q) {
        return q.x() + "," + q.y() + "," + q.z() + "," + q.w();
    }
}
