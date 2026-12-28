package world01.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import spacemod.SpaceMod;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Place;
import spacemod.universe.Universe;
import world01.Way;
import world01.math.Landing;
import world01.math.Mapping;
import world01.math.Rule;
import world01.math.Rule.Side;
import world01.math.SpaceState;
import world01.math.SurfaceState;

/**
 * Moves craft on both sides, before the levels tick, and starts their crossings. On the surface a craft follows a
 * script, and its place is moved here and not by its entity, which stops ticking where terrain is not ready. In
 * space its place follows from its orbit through a region. Server thread only.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class Flight {
    /** What moves a craft on the surface. */
    public interface Script {
        /** @return the velocity relative to the ground for the next {@code dt} seconds */
        Vec velocity(CraftRecord craft, double dt);
    }

    private static final TicketType<ChunkPos> AHEAD =
            TicketType.create("world01_ahead", Comparator.comparingLong(ChunkPos::toLong), 20);

    private static Flight current;

    public final MinecraftServer server;
    public final Map<UUID, Script> scripts = new HashMap<>();
    public Rule.Limits limits = Rule.Limits.RMAP_5;
    public Way way = Way.HOLD;
    public boolean lean;
    /** Off for the control test, which shows that the checks notice a rider without a craft. */
    public boolean sendAhead = true;
    /** Seconds of flight ahead for which fast craft on the surface ask for the chunks on their line; 0 for none. */
    public double strip = Double.parseDouble(System.getProperty("world01.strip", "0"));
    /** Off to keep craft on the side they are on. */
    public boolean crossings = true;
    /** Where craft come down when none has yet. */
    public double targetX;
    public double targetZ;
    Landing landing;
    /** For the checks: called when a crossing is about to be made, and says whether it is; and just after one. */
    public Predicate<Crossing> before = crossing -> true;
    public Consumer<Crossing> after = crossing -> { };
    public final Csv log = Csv.ofProperty();
    private final Map<UUID, Crossing> pending = new LinkedHashMap<>();
    final List<Crossing.Result> results = new ArrayList<>();
    final Map<UUID, Vec> lastVelocity = new HashMap<>();
    private long last = -1;
    int number;

    private Flight(MinecraftServer server) {
        this.server = server;
    }

    public static Flight of(MinecraftServer server) {
        if (current == null || current.server != server) {
            current = new Flight(server);
        }
        return current;
    }

    public Universe universe() {
        return Universe.of(server);
    }

    public List<Crossing.Result> results() {
        return results;
    }

    public ResourceKey<Level> dimension(Side side) {
        return side == Side.SURFACE ? Level.OVERWORLD : SpaceDimension.KEY;
    }

    ServerLevel level(Side side) {
        return side == Side.SURFACE ? server.overworld() : server.getLevel(SpaceDimension.KEY);
    }

    /** Destroys every craft and forgets everything about earlier flights. */
    public void clear() {
        Universe universe = universe();
        for (CraftRecord craft : List.copyOf(universe.crafts())) {
            CraftEntity entity = CraftPresence.loaded(craft);
            universe.destroy(craft.id());
            if (entity != null) {
                entity.discard();
            }
        }
        scripts.clear();
        pending.clear();
        results.clear();
        lastVelocity.clear();
        landing = null;
        before = crossing -> true;
        after = crossing -> { };
        sendAhead = true;
        crossings = true;
        limits = Rule.Limits.RMAP_5;
    }

    /** New craft on the surface, linked if there is more than one. */
    public List<CraftRecord> launch(List<SurfaceState> states, Script script) {
        List<CraftRecord> out = new ArrayList<>();
        UUID link = states.size() > 1 ? UUID.randomUUID() : null;
        for (SurfaceState state : states) {
            CraftRecord craft = new CraftRecord(UUID.randomUUID());
            craft.setPlace(Place.surface(Convert.vec(state.position()), state.rotation(),
                    Convert.vec(state.velocity())));
            craft.setLink(link);
            universe().register(craft);
            if (script != null) {
                scripts.put(craft.id(), script);
            }
            out.add(craft);
        }
        return out;
    }

    /** New craft in space, moving over the ground as {@code states} say, in a region of their own. */
    public List<CraftRecord> launchInSpace(List<SurfaceState> states, Script script) {
        long t = universe().micros();
        List<SpaceState> mapped = Mapping.up(states, t);
        Place.Region region = Regions.near(universe().crafts(), mapped, t);
        if (region == null) {
            region = Regions.create(Regions.freeAnchor(universe().crafts(), List.of()), mapped);
        }
        List<CraftRecord> out = launch(states, script);
        for (int i = 0; i < out.size(); i++) {
            out.get(i).setPlace(inRegion(mapped.get(i), region, t));
        }
        return out;
    }

    /** Puts craft of one group at {@code states}; in space their region stays where it is drawn. */
    public void put(List<CraftRecord> group, List<SurfaceState> states, Side side) {
        long t = universe().micros();
        if (side == Side.SURFACE) {
            for (int i = 0; i < group.size(); i++) {
                SurfaceState s = states.get(i);
                group.get(i).setPlace(Place.surface(Convert.vec(s.position()), s.rotation(),
                        Convert.vec(s.velocity())));
            }
            return;
        }
        List<SpaceState> mapped = Mapping.up(states, t);
        Place.Region region = Regions.create(group.getFirst().place().region().anchor(), mapped);
        for (int i = 0; i < group.size(); i++) {
            group.get(i).setPlace(inRegion(mapped.get(i), region, t));
        }
    }

    static Place inRegion(SpaceState state, Place.Region region, long t) {
        return Place.space(Convert.vec(Regions.frame(region, t).toNative(state.state()).position()),
                state.rotation(), new CoastingOrbit(state.state(), Bodies.CATALOG), region);
    }

    /** What a flown craft is doing relative to the ground; its x and z say nothing if it is in space. */
    public SurfaceState relative(CraftRecord craft) {
        return relative(craft, universe().micros());
    }

    /** The clock at the last tick, which is the time a surface craft's place belongs to until the next. */
    public long lastTick() {
        return last;
    }

    public SurfaceState relative(CraftRecord craft, long t) {
        Place place = craft.place();
        return place.side() == Side.SURFACE
                ? new SurfaceState(Convert.vector(place.position()), Convert.vector(place.velocity()), place.rotation())
                : Mapping.relative(space(craft, t));
    }

    static SpaceState space(CraftRecord craft, long t) {
        return new SpaceState(Regions.at(craft.orbit(), t), craft.rotation());
    }

    public static List<ServerPlayer> ridersOf(CraftRecord craft) {
        return riders(CraftPresence.loaded(craft));
    }

    /** The players connected and in the seats of the craft's entity. */
    static List<ServerPlayer> riders(CraftEntity craft) {
        return craft == null ? List.of() : craft.getPassengers().stream()
                .filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void beforeTick(ServerTickEvent.Pre event) {
        if (event.getServer().getLevel(SpaceDimension.KEY) != null) {
            of(event.getServer()).tick();
        }
    }

    private static long tickBegan;
    private static int numberBefore;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tickBegins(ServerTickEvent.Pre event) {
        tickBegan = System.nanoTime();
        numberBefore = current == null ? 0 : current.number;
    }

    /** How long the whole tick of a crossing took, with everything else the server did in it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tickEnds(ServerTickEvent.Post event) {
        if (current != null && current.log != null && current.number > numberBefore) {
            current.log.row("server-ticks", "number,ms", current.number, (System.nanoTime() - tickBegan) / 1e6);
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        if (current != null && current.log != null) {
            current.log.flush();
        }
        current = null;
    }

    private void tick() {
        long now = universe().micros();
        // By the clock, which stands still while the game is frozen.
        double dt = last < 0 ? 0 : (now - last) / 1e6;
        last = now;
        if (dt <= 0) {
            return;
        }
        Map<UUID, List<CraftRecord>> groups = new LinkedHashMap<>();
        for (CraftRecord craft : universe().crafts()) {
            if (craft.place().flown()) {
                move(craft, now, dt);
                groups.computeIfAbsent(craft.link() == null ? craft.id() : craft.link(), k -> new ArrayList<>())
                        .add(craft);
            }
        }
        pending.keySet().retainAll(groups.keySet());
        if (crossings) {
            groups.forEach((key, craft) -> {
                Crossing crossing = pending.computeIfAbsent(key, k -> new Crossing(this));
                if (crossing.tick(craft, now, dt)) {
                    pending.remove(key);
                }
            });
        }
        groups.values().forEach(group -> group.forEach(craft ->
                lastVelocity.put(craft.id(), Convert.vec(relative(craft).velocity()))));
        track(groups.values(), now);
    }

    private void move(CraftRecord craft, long now, double dt) {
        Place place = craft.place();
        if (place.side() == Side.SURFACE) {
            Script script = scripts.get(craft.id());
            Vec velocity = script == null ? place.velocity() : script.velocity(craft, dt);
            craft.setPlace(Place.surface(place.position().add(velocity.scale(dt)), place.rotation(), velocity));
        } else {
            AstroState state = Regions.at(place.orbit(), now);
            Vector3 at = Regions.frame(place.region(), now).toNative(state).position();
            craft.setPlace(Place.space(Convert.vec(at), place.rotation(), place.orbit(), place.region()));
        }
        if (strip > 0 && place.side() == Side.SURFACE) {
            askAhead(craft.place());
        }
        CraftEntity entity = CraftPresence.loaded(craft);
        if (entity == null) {
            return;
        }
        entity.placeAt(craft.position(), craft.rotation());
        // The game moves a seated player's chunk tickets only when their client next sends something, and a client
        // that is busy with a new world sends nothing.
        riders(entity).forEach(rider -> rider.serverLevel().getChunkSource().move(rider));
    }

    private void askAhead(Place place) {
        double length = Math.hypot(place.velocity().x(), place.velocity().z()) * strip;
        ChunkPos last = null;
        for (double d = 0; d <= length; d += 8) {
            ChunkPos at = Convert.chunk(place.position().add(place.velocity().scale(strip * d / Math.max(length, 1))));
            if (!at.equals(last)) {
                server.overworld().getChunkSource().addRegionTicket(AHEAD, at, 2, at);
                last = at;
            }
        }
    }

    /** Anchors promised to crossings that have not happened yet. */
    Collection<Vec> promised() {
        return pending.values().stream().map(c -> c.anchor).filter(a -> a != null).toList();
    }

    private void track(Collection<List<CraftRecord>> groups, long now) {
        if (log == null) {
            return;
        }
        for (List<CraftRecord> group : groups) {
            for (CraftRecord craft : group) {
                SurfaceState relative = relative(craft);
                Vec at = craft.position();
                log.row("server-track", "t_us,craft,side,x,y,z,height,along,climb,ticking,riders", now, craft.id(),
                        craft.place().side(), at.x(), at.y(), at.z(), relative.position().y() - 63,
                        Math.hypot(relative.velocity().x(), relative.velocity().z()), relative.velocity().y(),
                        level(craft.place().side()).isPositionEntityTicking(Convert.block(at)) ? 1 : 0,
                        riders(CraftPresence.loaded(craft)).size());
            }
        }
    }
}
