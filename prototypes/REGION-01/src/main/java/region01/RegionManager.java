package region01;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import region01.math.Origin;
import region01.math.RegionMath;
import region01.math.Scenarios;
import region01.net.Payloads;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/**
 * The regions of one server, held in memory only. Members' Minecraft positions are set from their
 * astronomical states inside their own ticks (the hook in the replaced {@link CraftEntity});
 * nothing is ever derived from a native position.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RegionManager implements CraftEntity.NativePositioner {
    /** Holds a recentring's destinations until the players' own chunk loading has caught up. */
    private static final TicketType<ChunkPos> ARRIVAL =
            TicketType.create("region01_arrival", Comparator.comparingLong(ChunkPos::toLong), 200);

    /** A replacement of a region's origin, applied at the start of the next tick. */
    public sealed interface Request {}

    /** To the members' mean state; with {@code blocks}, a shift of that length towards the anchor. */
    public record Jump(Double blocks, boolean coordinated) implements Request {}

    /** An origin change that moves everything by {@code shift}, velocities unchanged. */
    public record Shift(Vector3 shift, boolean coordinated) implements Request {}

    /** Only the velocity changes: the members' mean makes for the anchor at {@code speed}. */
    public record Drift(double speed) implements Request {}

    /** A new coasting reference through the members' mean. */
    public record Coast() implements Request {}

    /** The origin is that member's own state from now on. */
    public record Follow(String craft) implements Request {}

    private record Queued(Region region, Request request, String cause) {}

    private record Snapshot(Map<String, AstroState> states, Map<String, Vec3> positions, Map<String, String> seats) {}

    private static RegionManager current;

    private final MinecraftServer server;
    private final Map<String, Region> regions = new LinkedHashMap<>();
    private final Queue<Queued> queue = new ArrayDeque<>();
    private final RegionLog log = new RegionLog();

    private RegionManager(MinecraftServer server) {
        this.server = server;
    }

    public static RegionManager of(MinecraftServer server) {
        if (current == null || current.server != server) {
            throw new IllegalStateException("no regions for this server");
        }
        return current;
    }

    @SubscribeEvent
    static void onStarting(ServerStartingEvent event) {
        current = new RegionManager(event.getServer());
        CraftEntity.positioner = current;
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        if (current != null) {
            current.log.stop();
        }
        current = null;
        CraftEntity.positioner = null;
    }

    public RegionLog log() {
        return log;
    }

    public MinecraftServer server() {
        return server;
    }

    public Collection<Region> regions() {
        return regions.values();
    }

    public long now() {
        return WorldClock.of(server).micros();
    }

    private ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    public void event(Region region, String type, String details) {
        log.event(now(), server.getTickCount(), region == null ? "-" : region.name, type, details);
    }

    // Regions and members.

    public Region create(String name, Vec3 anchor) {
        if (regions.containsKey(name)) {
            throw new Refused("there is already a region " + name);
        }
        Region region = new Region(name, vector(anchor));
        regions.put(name, region);
        event(region, "create", "anchor=" + format(region.anchor));
        return region;
    }

    public Region region(String name) {
        Region region = regions.get(name);
        if (region == null) {
            throw new Refused("there is no region " + name);
        }
        return region;
    }

    public void remove(String name) {
        Region region = region(name);
        regions.remove(name);
        queue.removeIf(queued -> queued.region == region);
        event(region, "remove", "");
    }

    private Region regionOf(String craft) {
        for (Region region : regions.values()) {
            if (region.members.containsKey(craft)) {
                return region;
            }
        }
        return null;
    }

    /** Makes an orbiting craft a member; the first one starts a coasting reference. */
    public void add(Region region, CraftEntity craft) {
        String id = craft.craftId().toString();
        AstroState state = craft.astroState(now())
                .orElseThrow(() -> new Refused("craft " + craft.shortId() + " is not orbiting"));
        if (craft.level().dimension() != SpaceDimension.KEY) {
            throw new Refused("craft " + craft.shortId() + " is not in the space dimension");
        }
        if (regionOf(id) != null) {
            throw new Refused("craft " + craft.shortId() + " is already in a region");
        }
        for (String member : region.members.keySet()) {
            if (stateOf(region, member, now()).map(other -> !other.body().equals(state.body())).orElse(false)) {
                throw new Refused("craft " + craft.shortId() + " orbits a different body");
            }
        }
        region.members.put(id, craft);
        if (region.origin == null) {
            region.origin = Origin.coasting(state);
        }
        event(region, "add", "member=" + id);
    }

    /** Places two craft on a scenario's orbits and makes them the region's members. */
    public void scenario(Region region, String scenario, CraftEntity a, CraftEntity b) {
        for (CraftEntity craft : List.of(a, b)) {
            Region other = regionOf(craft.craftId().toString());
            if (other != null && other != region) {
                throw new Refused("craft " + craft.shortId() + " is in region " + other.name);
            }
        }
        if (a == b) {
            throw new Refused("a scenario needs two different craft");
        }
        Scenarios.Pair pair;
        try {
            pair = Scenarios.of(scenario, Bodies.CATALOG, now());
        } catch (IllegalArgumentException unknown) {
            throw new Refused(unknown.getMessage());
        }
        a.placeInOrbit(pair.a());
        b.placeInOrbit(pair.b());
        region.members.clear();
        region.members.put(a.craftId().toString(), a);
        region.members.put(b.craftId().toString(), b);
        region.origin = Origin.coasting(RegionMath.mean(List.of(pair.a(), pair.b())));
        region.drifting = 0;
        region.resetError();
        queue.removeIf(queued -> queued.region == region);
        event(region, "scenario", "name=" + scenario + ";a=" + a.craftId() + ";b=" + b.craftId()
                + ";a_state=" + format(pair.a().state()) + ";b_state=" + format(pair.b().state()));
    }

    /** An instantaneous change of velocity, in m/s along native x, y and z. */
    public void kick(CraftEntity craft, Vector3 nativeVelocity) {
        long now = now();
        AstroState state = craft.astroState(now)
                .orElseThrow(() -> new Refused("craft " + craft.shortId() + " is not orbiting"));
        if (!nativeVelocity.isFinite() || nativeVelocity.norm() > 1_000) {
            throw new Refused("the kick must be a finite velocity of at most 1000 m/s");
        }
        craft.placeInOrbit(new AstroState(state.body(), now, new StateVector(state.state().position(),
                state.state().velocity().plus(NativeAxes.toAstro(nativeVelocity)))));
        event(regionOf(craft.craftId().toString()), "kick",
                "member=" + craft.craftId() + ";velocity=" + format(nativeVelocity));
    }

    public void request(Region region, Request request, String cause) {
        queue.add(new Queued(region, request, cause));
    }

    public void auto(Region region, Region.Method method, double horizontal, double vertical) {
        region.auto = method;
        region.autoHorizontal = horizontal;
        region.autoVertical = vertical;
        event(region, "auto", "method=" + method + ";horizontal=" + horizontal + ";vertical=" + vertical);
    }

    /** The entity last seen for a member, looked for again if that one has gone. */
    public CraftEntity member(Region region, String id) {
        CraftEntity craft = region.members.get(id);
        if (craft != null && !craft.isRemoved()) {
            return craft;
        }
        ServerLevel space = space();
        for (CraftEntity found : space.getEntities(CraftEntities.CRAFT.get(),
                c -> !c.isRemoved() && c.craftId().toString().equals(id))) {
            region.members.put(id, found);
            return found;
        }
        // Unloaded: the old object still knows its orbit, which nothing can have changed since.
        return craft;
    }

    private Optional<AstroState> stateOf(Region region, String id, long t) {
        CraftEntity craft = member(region, id);
        return craft == null ? Optional.empty() : craft.astroState(t);
    }

    public Optional<AstroState> origin(Region region, long t) {
        return region.origin == null ? Optional.empty()
                : region.origin.at(t, id -> stateOf(region, id, t));
    }

    private List<AstroState> states(Region region, long t) {
        List<AstroState> states = new ArrayList<>();
        for (String id : region.members.keySet()) {
            stateOf(region, id, t).ifPresent(states::add);
        }
        return states;
    }

    /** Where a member belongs: {@code A + M (r − r_O)}. */
    public Optional<Vec3> mapped(Region region, String id, long t) {
        Optional<AstroState> origin = origin(region, t);
        Optional<AstroState> state = stateOf(region, id, t);
        if (origin.isEmpty() || state.isEmpty() || !origin.get().body().equals(state.get().body())) {
            return Optional.empty();
        }
        Vector3 n = RegionMath.nativePosition(region.anchor, origin.get(), state.get());
        return Optional.of(new Vec3(n.x(), n.y(), n.z()));
    }

    @Override
    public Optional<Vec3> nativePosition(CraftEntity craft, long now) {
        if (craft.getServer() != server || craft.level().dimension() != SpaceDimension.KEY) {
            return Optional.empty();
        }
        String id = craft.craftId().toString();
        Region region = regionOf(id);
        if (region == null) {
            return Optional.empty();
        }
        region.members.put(id, craft);
        return mapped(region, id, now);
    }

    // Ticking. Origins are replaced before any level ticks, so that every member and rider moves in
    // the same tick and their new positions leave the server together.

    @SubscribeEvent
    static void onTickStart(ServerTickEvent.Pre event) {
        if (current != null && current.server == event.getServer()) {
            current.beforeTick();
        }
    }

    // Before the clock advances (ClockTicks listens at LOWEST), so "now" is still the tick's time.
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onTickEnd(ServerTickEvent.Post event) {
        if (current != null && current.server == event.getServer()) {
            current.afterTick();
        }
    }

    private void beforeTick() {
        long now = now();
        for (Region region : regions.values()) {
            // A destroyed craft is no longer a member; an unloaded one still is.
            region.members.values().removeIf(c -> c.getRemovalReason() != null && c.getRemovalReason().shouldDestroy());
            if (region.origin != null) {
                region.origin.advanceTo(now);
            }
        }
        for (Queued queued; (queued = queue.poll()) != null; ) {
            try {
                apply(queued.region, queued.request, queued.cause);
            } catch (Refused refused) {
                event(queued.region, "refused", "cause=" + queued.cause + ";reason=" + refused.getMessage());
            }
        }
        if (!server.tickRateManager().runsNormally()) {
            return;
        }
        for (Region region : regions.values()) {
            automatic(region, now);
        }
    }

    private void automatic(Region region, long now) {
        List<AstroState> states = states(region, now);
        Optional<AstroState> origin = origin(region, now);
        if (states.isEmpty() || origin.isEmpty() || region.origin.followed() != null) {
            return;
        }
        AstroState mean = RegionMath.mean(states);
        Vector3 at = RegionMath.nativePosition(region.anchor, origin.get(), mean);
        if (region.drifting > 0) {
            Vector3 velocity = RegionMath.nativeVelocity(region.anchor, origin.get(), mean);
            if (RegionMath.driftArrived(region.anchor, at, velocity, region.drifting)) {
                replace(region, RegionMath.driftStop(origin.get(), velocity), null, false, "drift-arrived");
                region.drifting = 0;
            }
        } else if (region.auto != Region.Method.OFF && server.getTickCount() % 20 == 0
                && RegionMath.tooFar(region.anchor, at, region.autoHorizontal, region.autoVertical)) {
            apply(region, switch (region.auto) {
                case DRIFT -> new Drift(1);
                case COORDINATED -> new Jump(null, true);
                default -> new Jump(null, false);
            }, "auto-" + region.auto.name().toLowerCase(Locale.ROOT));
        }
    }

    private void apply(Region region, Request request, String cause) {
        if (!regions.containsValue(region)) {
            return;
        }
        long now = now();
        AstroState from = origin(region, now).orElseThrow(() -> new Refused("the region has no origin"));
        List<AstroState> states = states(region, now);
        if (states.isEmpty()) {
            throw new Refused("the region has no member with a state");
        }
        AstroState mean = RegionMath.mean(states);
        if (request instanceof Follow follow) {
            AstroState to = stateOf(region, follow.craft, now)
                    .orElseThrow(() -> new Refused("that craft has no state"));
            region.drifting = 0;
            replace(region, to, follow.craft, false, cause);
            return;
        }
        if (request instanceof Coast) {
            region.drifting = 0;
            replace(region, mean, null, false, cause);
            return;
        }
        if (region.origin.followed() != null) {
            throw new Refused("a region that follows a member is not recentred");
        }
        Vector3 at = RegionMath.nativePosition(region.anchor, from, mean);
        Vector3 velocity = RegionMath.nativeVelocity(region.anchor, from, mean);
        if (request instanceof Drift drift) {
            if (!(drift.speed > 0)) {
                throw new Refused("the drift speed must be positive");
            }
            region.drifting = drift.speed;
            replace(region, RegionMath.driftStart(from, region.anchor, at, velocity, drift.speed), null, false, cause);
        } else if (request instanceof Shift shift) {
            region.drifting = 0;
            replace(region, RegionMath.changed(from, shift.shift, Vector3.ZERO), null, shift.coordinated, cause);
        } else if (request instanceof Jump jump) {
            region.drifting = 0;
            AstroState to = mean;
            if (jump.blocks != null) {
                Vector3 back = region.anchor.minus(at);
                Vector3 direction = back.norm() > 1e-6 ? back.scale(1 / back.norm()) : new Vector3(1, 0, 0);
                to = RegionMath.changed(from, direction.scale(jump.blocks), velocity.scale(-1));
            }
            replace(region, to, null, jump.coordinated, cause);
        }
    }

    /** CORE-02 H3: the origin becomes {@code to}; no astronomical state changes. */
    private void replace(Region region, AstroState to, String follow, boolean coordinated, String cause) {
        long now = now();
        AstroState from = origin(region, now).orElseThrow();
        RegionMath.Change change = RegionMath.Change.between(from, to);
        Snapshot before = snapshot(region, now);
        List<ServerPlayer> floating = floating(region);
        List<ServerPlayer> affected = new ArrayList<>(floating);
        List<CraftEntity> loaded = loaded(region);
        loaded.forEach(craft -> craft.getPassengers().forEach(rider -> {
            if (rider instanceof ServerPlayer player) {
                affected.add(player);
            }
        }));
        if (follow != null) {
            region.origin = Origin.follow(follow);
        } else {
            region.origin.replace(to);
        }
        Vector3 shift = change.shift();
        Vector3 velocity = change.velocity().scale(0.05);
        Payloads.Shift message = new Payloads.Shift(shift.x(), shift.y(), shift.z(), velocity.x(), velocity.y(),
                velocity.z(), coordinated, loaded.stream().map(Entity::getId).toList(),
                floating.stream().map(Entity::getId).toList());
        // Sent before anything moves, so that it reaches the client ahead of the new positions.
        affected.forEach(player -> Payloads.send(player, message));
        if (shift.norm() > 0) {
            // Loaded before it moves: a craft moved into an unloaded chunk is hidden from clients and can
            // be saved away with it, and then nothing positions it. The players' own chunk loading would
            // only follow once their clients had answered.
            for (CraftEntity craft : loaded) {
                load(craft.position().add(shift.x(), shift.y(), shift.z()));
            }
            for (CraftEntity craft : loaded) {
                craft.setPos(craft.getX() + shift.x(), craft.getY() + shift.y(), craft.getZ() + shift.z());
                craft.getPassengers().forEach(craft::positionRider);
            }
            for (ServerPlayer player : floating) {
                // Relative, so that the client keeps its own motion and interpolation through it.
                player.connection.teleport(player.getX() + shift.x(), player.getY() + shift.y(),
                        player.getZ() + shift.z(), player.getYRot(), player.getXRot(), RelativeMovement.ALL);
            }
            affected.forEach(player -> space().getChunkSource().move(player));
        }
        // The server's view of a floating player's velocity; the client was told in the message.
        floating.forEach(player -> player.setDeltaMovement(
                player.getDeltaMovement().add(velocity.x(), velocity.y(), velocity.z())));
        Snapshot after = snapshot(region, now);
        region.last = new Region.Result(cause, before.states.equals(after.states),
                pairwiseChange(before, after), before.seats.equals(after.seats), shift, change.velocity());
        event(region, "recentre", "cause=" + cause + ";coordinated=" + coordinated
                + ";delta_r=" + format(to.state().position().minus(from.state().position()))
                + ";delta_v=" + format(to.state().velocity().minus(from.state().velocity()))
                + ";shift=" + format(shift) + ";floating=" + floating.size()
                + ";states_identical=" + region.last.statesIdentical()
                + ";pairwise_change_m=" + region.last.pairwiseChange()
                + ";seats_same=" + region.last.seatsSame()
                + ";states_before=" + formatStates(before) + ";states_after=" + formatStates(after)
                + ";seats_before=" + before.seats + ";seats_after=" + after.seats);
    }

    private List<CraftEntity> loaded(Region region) {
        List<CraftEntity> loaded = new ArrayList<>();
        for (String id : region.members.keySet()) {
            CraftEntity craft = member(region, id);
            if (craft != null && !craft.isRemoved()) {
                loaded.add(craft);
            }
        }
        return loaded;
    }

    /** Loads the chunks around a place a member is about to be, for long enough for players to follow. */
    private void load(Vec3 at) {
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        space().getChunkSource().addRegionTicket(ARRIVAL, chunk, 2, chunk);
        space().getChunk(chunk.x, chunk.z);
    }

    /** Players in the space dimension near the region who are not seated. */
    public List<ServerPlayer> floating(Region region) {
        // Near the anchor or near a member: after a long jump the region is, for a while, far from its
        // anchor, and whoever floats with it has to come back with it.
        List<CraftEntity> members = loaded(region);
        return space().players().stream()
                .filter(p -> !(p.getVehicle() instanceof CraftEntity)
                        && (Math.hypot(p.getX() - region.anchor.x(), p.getZ() - region.anchor.z()) <= region.radius
                                || members.stream().anyMatch(craft ->
                                        Math.hypot(p.getX() - craft.getX(), p.getZ() - craft.getZ()) <= region.radius)))
                .toList();
    }

    private Snapshot snapshot(Region region, long t) {
        Map<String, AstroState> states = new LinkedHashMap<>();
        Map<String, Vec3> positions = new LinkedHashMap<>();
        Map<String, String> seats = new LinkedHashMap<>();
        for (String id : region.members.keySet()) {
            stateOf(region, id, t).ifPresent(state -> states.put(id, state));
            CraftEntity craft = member(region, id);
            if (craft != null && !craft.isRemoved()) {
                positions.put(id, craft.position());
                seats.put(id, seats(craft));
            }
        }
        return new Snapshot(states, positions, seats);
    }

    /** Who is in each seat and actually riding. */
    private static String seats(CraftEntity craft) {
        StringBuilder out = new StringBuilder();
        for (int seat = 0; seat < CraftDesign.SEATS.size(); seat++) {
            java.util.UUID occupant = craft.occupant(seat);
            if (occupant != null) {
                boolean riding = craft.getPassengers().stream().anyMatch(p -> p.getUUID().equals(occupant));
                out.append(seat).append(':').append(occupant).append(riding ? "" : "(not riding)").append('/');
            }
        }
        return out.toString();
    }

    /** The largest change in any member-to-member native difference. */
    private static double pairwiseChange(Snapshot before, Snapshot after) {
        double largest = 0;
        for (String a : before.positions.keySet()) {
            for (String b : before.positions.keySet()) {
                if (after.positions.containsKey(a) && after.positions.containsKey(b)) {
                    Vec3 was = before.positions.get(b).subtract(before.positions.get(a));
                    Vec3 is = after.positions.get(b).subtract(after.positions.get(a));
                    largest = Math.max(largest, was.distanceTo(is));
                }
            }
        }
        return largest;
    }

    private void afterTick() {
        long now = now();
        long wall = RegionLog.wallMicros();
        for (Region region : regions.values()) {
            Optional<AstroState> origin = origin(region, now);
            if (origin.isEmpty()) {
                continue;
            }
            StateVector o = origin.get().state();
            for (String id : region.members.keySet()) {
                CraftEntity craft = member(region, id);
                Optional<AstroState> state = stateOf(region, id, now);
                Optional<Vec3> wanted = mapped(region, id, now);
                if (craft == null || state.isEmpty() || wanted.isEmpty()) {
                    continue;
                }
                boolean loaded = !craft.isRemoved();
                // A craft whose chunk does not tick entities never reaches the hook in its own tick,
                // and R2 has every member positioned in every tick the clock advances.
                Integer before = region.tickCounts.put(id, craft.tickCount);
                boolean ticking = loaded && (before == null || before != craft.tickCount);
                if (loaded && !ticking && server.tickRateManager().runsNormally()) {
                    craft.setPos(wanted.get());
                    craft.getPassengers().forEach(craft::positionRider);
                }
                Vec3 actual = craft.position();
                double error = actual.distanceTo(wanted.get());
                if (loaded) {
                    region.largestError = Math.max(region.largestError, error);
                }
                if (log.running()) {
                    StateVector s = state.get().state();
                    log.row(wall + "," + now + "," + server.getTickCount() + "," + region.name + ","
                            + region.origin.rule() + "," + origin.get().body() + "," + csv(o.position()) + ","
                            + csv(o.velocity()) + "," + csv(region.anchor) + "," + id + "," + csv(s.position()) + ","
                            + csv(s.velocity()) + "," + csv(vector(actual)) + "," + error + ","
                            + (ticking ? 1 : loaded ? 0 : -1) + "," + seats(craft) + ","
                            + (server.tickRateManager().runsNormally() ? 1 : 0));
                }
            }
        }
    }

    public String describe(Region region) {
        long now = now();
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "Region %s: anchor %s, origin %s",
                region.name, format(region.anchor), region.origin == null ? "none" : region.origin.rule()));
        if (region.auto != Region.Method.OFF) {
            out.append(", auto ").append(region.auto.name().toLowerCase(Locale.ROOT));
        }
        if (region.drifting > 0) {
            out.append(", drifting at ").append(region.drifting);
        }
        origin(region, now).ifPresent(o -> out.append("\norigin state ").append(format(o.state())));
        Vec3 first = null;
        for (String id : region.members.keySet()) {
            CraftEntity craft = member(region, id);
            Optional<Vec3> wanted = mapped(region, id, now);
            if (craft == null || wanted.isEmpty()) {
                out.append("\n").append(id, 0, 8).append(": no state");
                continue;
            }
            first = first == null ? craft.position() : first;
            out.append(String.format(Locale.ROOT, "\n%s: at %.3f %.3f %.3f, %.3f m from the first, error %.6f m%s",
                    id.substring(0, 8), craft.getX(), craft.getY(), craft.getZ(), craft.position().distanceTo(first),
                    craft.position().distanceTo(wanted.get()), craft.isRemoved() ? " (not loaded)" : ""));
        }
        return out.toString();
    }

    private static Vector3 vector(Vec3 v) {
        return new Vector3(v.x, v.y, v.z);
    }

    private static String csv(Vector3 v) {
        return v.x() + "," + v.y() + "," + v.z();
    }

    static String format(Vector3 v) {
        return v.x() + " " + v.y() + " " + v.z();
    }

    private static String format(StateVector s) {
        return format(s.position()) + " " + format(s.velocity());
    }

    private static String formatStates(Snapshot snapshot) {
        StringBuilder out = new StringBuilder();
        snapshot.states.forEach((id, state) ->
                out.append(id, 0, 8).append(':').append(format(state.state())).append('/'));
        return out.toString();
    }
}
