package region02;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import region02.math.DecisionSimulator;
import region02.math.Decisions;
import region02.math.RegionMath;
import region02.math.Slots;
import region02.math.Thresholds;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.OrbitTag;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/**
 * The regions of one server. Membership, frames and seats are in the {@link Registry}; each craft's
 * astronomical state is on the craft, as in the product. Native positions are computed from the two
 * and nothing is ever derived from a native position.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class RegionManager implements CraftEntity.NativePositioner {
    private static final TicketType<ChunkPos> MEMBER =
            TicketType.create("region02_member", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** Floating players within this distance of a member belong to its region (the sky's range). */
    private static final double NEAR_MEMBER = 128;
    /** Otherwise they belong to the region whose anchor is this near, horizontally. */
    private static final double NEAR_ANCHOR = 512;
    /** Native horizontal distance two regions' contents need so that neither is drawn in the other. */
    public static final double APART = 192;
    /** A near merge that would have to move things further than this is made by a distant transfer. */
    private static final double MAX_STAGED = 1024;
    private static final long HOP_SPACING = 2_000_000;
    private static final double AUTO_HORIZONTAL = 64;
    private static final double AUTO_VERTICAL = 32;
    private static final int PLACES = 64;
    private static final int NEAR_CHUNKS = 2;

    /**
     * A control for the session, not part of the prototype's design: with -Dregion02.baseline=true the
     * regions keep their records and the scenarios still start, but nothing merges, splits, recentres,
     * positions a craft, seats anyone again or sends chunks ahead. What a player sees from a seat then
     * does not depend on the region code that moves things.
     */
    public static final boolean BASELINE = Boolean.getBoolean("region02.baseline");

    private static RegionManager current;

    private final MinecraftServer server;
    private final Registry registry;
    private final RegionLog log = new RegionLog();
    final Occupants occupants;
    private final Recovery recovery;
    private final Map<UUID, CraftEntity> entities = new HashMap<>();
    private final Map<UUID, Long> ticketed = new HashMap<>();
    private final Map<UUID, Integer> tickCounts = new HashMap<>();
    private final Map<UUID, Vec3> lastPositions = new HashMap<>();
    private final Map<UUID, Vector3> velocities = new HashMap<>();
    private final List<ScenarioRun> scenarios = new ArrayList<>();
    private final List<Transfer.Result> results = new ArrayList<>();
    private boolean dirty;
    private HaltPoint halt;
    /** Set once a halt point has stopped everything: positions as they were then. */
    private Map<UUID, Vec3> frozen;
    private Transfer.Step skipWrite;
    private boolean auto = true;
    private boolean stopping;
    /** No decisions, recentring or scripts: a check after a restart looks at what recovery left. */
    private boolean held;

    private RegionManager(MinecraftServer server, Registry registry) {
        this.server = server;
        this.registry = registry;
        this.occupants = new Occupants(this);
        this.recovery = new Recovery(this);
    }

    public static RegionManager of(MinecraftServer server) {
        if (current == null || current.server != server) {
            throw new IllegalStateException("no regions for this server");
        }
        return current;
    }

    static Optional<RegionManager> running(MinecraftServer server) {
        return current != null && current.server == server ? Optional.of(current) : Optional.empty();
    }

    public static java.nio.file.Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("region02").resolve("registry.dat");
    }

    @SubscribeEvent
    static void onStarting(ServerStartingEvent event) {
        open(event.getServer());
    }

    /**
     * Reads the registry afresh and takes over from any manager there was: what a restart does, and
     * what a test does to simulate one.
     */
    public static RegionManager open(MinecraftServer server) {
        if (current != null) {
            current.log.stop();
        }
        current = new RegionManager(server, Registry.load(file(server)));
        CraftEntity.positioner = BASELINE ? null : current;
        CraftEntity.seatListener = BASELINE ? null : current.occupants;
        if (!current.registry.craft.isEmpty() || !current.registry.journal.isEmpty()) {
            current.recovery.begin();
        }
        return current;
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        if (current != null && current.server == event.getServer()) {
            current.prepareStop();
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        if (current != null) {
            current.log.stop();
        }
        current = null;
        CraftEntity.positioner = null;
        CraftEntity.seatListener = null;
    }

    public MinecraftServer server() {
        return server;
    }

    public Registry registry() {
        return registry;
    }

    public RegionLog log() {
        return log;
    }

    public Recovery recovery() {
        return recovery;
    }

    public Occupants occupants() {
        return occupants;
    }

    boolean stopping() {
        return stopping;
    }

    public boolean halted() {
        return frozen != null;
    }

    public long now() {
        return WorldClock.of(server).micros();
    }

    ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    public void event(Region region, String type, String details) {
        log.event(now(), server.getTickCount(), region == null ? "-" : region.shortId(), type, details);
    }

    public List<Transfer.Result> results() {
        return results;
    }

    // Settings.

    public void thresholds(Thresholds thresholds) {
        registry.thresholds = thresholds;
        registry.write();
    }

    public Thresholds thresholds() {
        return registry.thresholds;
    }

    public void procedure(String procedure) {
        if (!procedure.equals("near") && !procedure.equals("distant")) {
            throw new Refused("the procedure is near or distant");
        }
        registry.procedure = procedure;
        registry.write();
    }

    public void mitigation(boolean on) {
        registry.mitigation = on;
        registry.write();
    }

    public void auto(boolean on) {
        auto = on;
    }

    public void hold(boolean on) {
        held = on;
    }

    /** What the server's stop does before it saves: also what a test's simulated stop does. */
    public void prepareStop() {
        stopping = true;
        if (frozen == null && recovery.done()) {
            snapshots();
            registry.write();
        }
    }

    public void haltAt(HaltPoint point) {
        halt = point;
    }

    // Craft.

    /** The loaded entity of a craft, or null. */
    public CraftEntity entity(UUID craft) {
        CraftEntity known = entities.get(craft);
        if (known != null && !known.isRemoved()) {
            return known;
        }
        for (CraftEntity found : space().getEntities(CraftEntities.CRAFT.get(),
                c -> !c.isRemoved() && c.craftId().equals(craft))) {
            entities.put(craft, found);
            return found;
        }
        return null;
    }

    public Optional<AstroState> stateOf(UUID craft, long t) {
        CraftEntity entity = entity(craft);
        if (entity != null) {
            refresh(entity);
            return entity.astroState(t);
        }
        CoastingOrbit orbit = recorded(craft);
        return orbit != null && orbit.stateAt(t) instanceof CoastingOrbit.At at
                ? Optional.of(at.state()) : Optional.empty();
    }

    private CoastingOrbit recorded(UUID craft) {
        Registry.CraftRecord record = registry.craft.get(craft);
        return record == null ? null : OrbitTag.decode(record.orbit);
    }

    /**
     * A saved copy of a craft may be older than the registry's record of its orbit; the later epoch
     * is the current one, and equal epochs are the same state.
     */
    void refresh(CraftEntity entity) {
        Registry.CraftRecord record = registry.craft.get(entity.craftId());
        if (record == null || !record.orbit.contains("Time")) {
            return;
        }
        long recorded = record.orbit.getLong("Time");
        if (entity.orbit().map(o -> o.anchor().t() < recorded).orElse(true)) {
            entity.placeInOrbit(OrbitTag.decode(record.orbit).anchor());
            event(null, "orbit-refreshed", "craft=" + entity.craftId() + ";epoch=" + recorded);
        }
    }

    /** Notes what the craft's entity holds now. */
    void note(CraftEntity entity) {
        Registry.CraftRecord record = registry.craft.computeIfAbsent(entity.craftId(), id -> new Registry.CraftRecord());
        CompoundTag snapshot = new CompoundTag();
        entity.saveWithoutId(snapshot);
        record.snapshot = snapshot;
        record.orbit = entity.orbit().map(OrbitTag::encode).orElse(new CompoundTag());
        place(record, entity.position());
        entities.put(entity.craftId(), entity);
    }

    private void place(Registry.CraftRecord record, Vec3 at) {
        long chunk = new ChunkPos(BlockPos.containing(at)).toLong();
        if (record.places.add(chunk)) {
            dirty = true;
        }
        while (record.places.size() > PLACES) {
            record.places.remove(record.places.iterator().next());
        }
    }

    private void snapshots() {
        for (Region region : registry.regions.values()) {
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                if (craft != null) {
                    note(craft);
                }
            }
        }
    }

    public Optional<Region> regionOf(UUID craft) {
        return registry.regionOf(craft);
    }

    /** Where a member belongs: {@code A + M (r − r_O)}. */
    public Optional<Vec3> mapped(UUID craft, long t) {
        return registry.regionOf(craft).flatMap(region -> mapped(region, craft, t));
    }

    private Optional<Vec3> mapped(Region region, UUID craft, long t) {
        Optional<AstroState> origin = region.originAt(t);
        Optional<AstroState> state = stateOf(craft, t);
        if (origin.isEmpty() || state.isEmpty() || !origin.get().body().equals(state.get().body())) {
            return Optional.empty();
        }
        Vector3 n = RegionMath.nativePosition(region.anchor(), origin.get(), state.get());
        return Optional.of(new Vec3(n.x(), n.y(), n.z()));
    }

    @Override
    public Optional<Vec3> nativePosition(CraftEntity craft, long now) {
        if (craft.getServer() != server || craft.level().dimension() != SpaceDimension.KEY) {
            return Optional.empty();
        }
        if (frozen != null) {
            return Optional.ofNullable(frozen.get(craft.craftId()));
        }
        Optional<Region> region = registry.regionOf(craft.craftId());
        if (region.isEmpty()) {
            return Optional.empty();
        }
        if (!recovery.done()) {
            return Optional.of(craft.position());
        }
        entities.put(craft.craftId(), craft);
        refresh(craft);
        // A member stays where it is while the records cannot say where it belongs.
        return mapped(region.get(), craft.craftId(), now).or(() -> Optional.of(craft.position()));
    }

    /**
     * Puts a craft on the orbit through {@code state} and in a region: the one it is within merging
     * distance of, or a new one at a free anchor slot (spec R2).
     */
    public Region orbit(CraftEntity craft, AstroState state) {
        UUID id = prepare(craft, state);
        long t = now();
        AstroState at = craft.astroState(t).orElseThrow(() -> new Refused("the orbit has no state now"));
        Decisions.RegionView alone = new Decisions.RegionView(new UUID(0, 0), t,
                List.of(new Decisions.Member(id, at, craft.orbit().orElseThrow(), 0)));
        Region region = views(t).stream()
                .filter(view -> Decisions.withinMerge(view, alone, registry.thresholds, t))
                .min(Decisions.survivorOrder())
                .map(view -> registry.regions.get(view.id()))
                .orElse(null);
        if (region == null) {
            region = create(t, freeSlot(), at, true);
        }
        join(region, craft, t);
        return region;
    }

    /**
     * For set-ups of particular cases: a craft in a new region of its own at {@code anchor}, or at a
     * free slot if that is null, however near any other craft is.
     */
    public Region allocate(CraftEntity craft, AstroState state, Vector3 anchor) {
        prepare(craft, state);
        long t = now();
        Region region = create(t, anchor == null ? freeSlot() : anchor, craft.astroState(t).orElseThrow(),
                anchor == null);
        join(region, craft, t);
        return region;
    }

    private UUID prepare(CraftEntity craft, AstroState state) {
        if (craft.level().dimension() != SpaceDimension.KEY) {
            throw new Refused("craft " + craft.shortId() + " is not in the space dimension");
        }
        UUID id = craft.craftId();
        registry.regionOf(id).ifPresent(old -> leave(old, id));
        registry.destroyed.remove(id);
        registry.craft.remove(id);
        craft.placeInOrbit(state);
        // Kept here: a craft just added is not found by searching the level until its chunk's entities are.
        entities.put(id, craft);
        return id;
    }

    private Region create(long t, Vector3 anchor, AstroState origin, boolean distant) {
        Region region = new Region(newId(), t, anchor, origin, distant);
        registry.regions.put(region.id(), region);
        event(region, "create", "anchor=" + format(anchor) + ";distant=" + distant);
        return region;
    }

    private void join(Region region, CraftEntity craft, long t) {
        UUID id = craft.craftId();
        region.members.add(id);
        Vec3 to = mapped(region, id, t).orElseThrow(() -> new Refused("the craft has no place in that region"));
        load(to);
        Chunks.ready(space(), List.of(to));
        Transfer.relocate(space(), craft, to);
        note(craft);
        registry.write();
        event(region, "add", "member=" + id);
    }

    UUID newId() {
        UUID id = UUID.randomUUID();
        while (registry.regions.containsKey(id) || registry.retired.containsKey(id)) {
            id = UUID.randomUUID();
        }
        return id;
    }

    Vector3 freeSlot() {
        return Slots.free(registry.regions.values().stream().map(Region::anchor).toList());
    }

    private void load(Vec3 at) {
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        space().getChunkSource().addRegionTicket(MEMBER, chunk, 3, chunk);
        space().getChunk(chunk.x, chunk.z);
    }

    private void leave(Region region, UUID craft) {
        region.members.remove(craft);
        if (region.members.isEmpty()) {
            reclaim(region);
        }
    }

    /** An emptied region is removed; its ID is retired and its slot is free again. */
    void reclaim(Region region) {
        registry.regions.remove(region.id());
        registry.retired.put(region.id(), region.id());
        registry.merging.remove(region.id());
        event(region, "reclaim", "");
    }

    /** Removes every region and forgets every craft and player: for scripted runs that start over. */
    public void clear() {
        scenarios.clear();
        List.copyOf(registry.regions.values()).forEach(this::reclaim);
        registry.craft.clear();
        registry.seats.clear();
        registry.floating.clear();
        registry.journal.clear();
        registry.merging.clear();
        entities.clear();
        results.clear();
        registry.write();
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
        noteKick(craft, "velocity=" + format(nativeVelocity));
    }

    /** A scenario's kick: the velocity it gives is relative to the turning reference orbit. */
    void kickRelative(CraftEntity craft, long start, Vector3 velocity) {
        AstroState state = craft.astroState(now())
                .orElseThrow(() -> new Refused("craft " + craft.shortId() + " is not orbiting"));
        craft.placeInOrbit(DecisionSimulator.kicked(state, start, velocity));
        noteKick(craft, "relative_velocity=" + format(velocity));
    }

    private void noteKick(CraftEntity craft, String details) {
        note(craft);
        registry.write();
        event(registry.regionOf(craft.craftId()).orElse(null), "kick", "craft=" + craft.craftId() + ";" + details);
    }

    public ScenarioRun scenario(ScenarioRun run) {
        scenarios.add(run);
        return run;
    }

    public void endScenarios() {
        scenarios.clear();
    }

    // Chunks under members.

    /**
     * The game queues a chunk to be sent again each time it promotes it, which can be at any time, and
     * until it has gone the entity tracker treats the player as not having it and removes what is on it,
     * the player's own craft too. So a chunk a member is on, or may fly onto before the queue is
     * emptied, is sent at once. Part of the mitigation: with it off, the game is left as it is.
     */
    @SubscribeEvent
    static void onWatch(ChunkWatchEvent.Watch event) {
        if (BASELINE || current == null || event.getLevel() != current.space() || !current.registry.mitigation) {
            return;
        }
        ChunkPos chunk = event.getPos();
        if (current.entities.values().stream().anyMatch(
                c -> !c.isRemoved() && c.chunkPosition().getChessboardDistance(chunk) <= NEAR_CHUNKS)) {
            Chunks.send(current.space(), event.getPlayer(), chunk);
        }
    }

    /**
     * Written down, for finding out why a craft or a player vanished from another player's view: the game
     * stopped telling the watcher about it. The game's conditions are all here: how far apart they are
     * across (it asks for at most the watcher's view distance in blocks), whether it has the chunk the
     * entity is in (in the watcher's view and not still waiting to be sent), and the tick, to set beside
     * the transfer's.
     */
    @SubscribeEvent
    static void onStopTracking(PlayerEvent.StopTracking event) {
        if (current == null || !(event.getEntity() instanceof ServerPlayer watcher)
                || watcher.level() != current.space()
                || !(event.getTarget() instanceof CraftEntity || event.getTarget() instanceof ServerPlayer)) {
            return;
        }
        net.minecraft.world.entity.Entity target = event.getTarget();
        ChunkPos chunk = target.chunkPosition();
        double across = Math.hypot(watcher.getX() - target.getX(), watcher.getZ() - target.getZ());
        current.event(null, "untracked", "watcher=" + watcher.getGameProfile().getName() + ";target="
                + (target instanceof CraftEntity craft ? "craft=" + craft.craftId()
                        : "player=" + target.getScoreboardName())
                + ";across_m=" + across + ";view_blocks=" + 16 * current.server.getPlayerList().getViewDistance()
                + ";chunk_in_view=" + watcher.getChunkTrackingView().contains(chunk) + ";chunk_pending="
                + watcher.connection.chunkSender.isPending(chunk.toLong()) + ";at=" + target.getX() + " "
                + target.getY() + " " + target.getZ() + ";removed=" + target.isRemoved());
    }

    // Floating players.

    /** The member craft nearest to a place, if within 128 blocks. */
    Optional<UUID> nearestMember(Vec3 at) {
        UUID best = null;
        double least = NEAR_MEMBER;
        for (Region region : registry.regions.values()) {
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                Vec3 p = craft != null ? craft.position() : mapped(region, id, now()).orElse(null);
                if (p != null && p.distanceTo(at) <= least) {
                    least = p.distanceTo(at);
                    best = id;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** The region an unseated player at {@code at} floats in, by the rule of spec R3. */
    public Optional<Region> regionAt(Vec3 at) {
        Optional<Region> near = nearestMember(at).flatMap(registry::regionOf);
        if (near.isPresent()) {
            return near;
        }
        return registry.regions.values().stream()
                .filter(r -> Math.hypot(at.x - r.anchor().x(), at.z - r.anchor().z()) <= NEAR_ANCHOR)
                .min(Comparator.comparingDouble(r -> Math.hypot(at.x - r.anchor().x(), at.z - r.anchor().z())));
    }

    List<ServerPlayer> floatingIn(UUID region) {
        return space().players().stream()
                .filter(p -> !(p.getVehicle() instanceof CraftEntity) && !p.hasDisconnected())
                .filter(p -> regionAt(p.position()).map(r -> r.id().equals(region)).orElse(false))
                .toList();
    }

    /** A floating player's native velocity, m/s, from where they were a tick ago. */
    Vector3 floatingVelocity(ServerPlayer player) {
        return velocities.getOrDefault(player.getUUID(), Vector3.ZERO);
    }

    /** A transfer moved this player: the next tick's difference is not their velocity. */
    void moved(ServerPlayer player) {
        lastPositions.remove(player.getUUID());
    }

    /** The astronomical state a floating player's place stands for. */
    Optional<Registry.Floating> floatingState(ServerPlayer player) {
        if (player.level().dimension() != SpaceDimension.KEY || player.getVehicle() instanceof CraftEntity) {
            return Optional.empty();
        }
        long t = now();
        return regionAt(player.position()).flatMap(region -> region.originAt(t).map(origin -> {
            Vector3 v = floatingVelocity(player);
            Vec3 p = player.position();
            AstroState state = new RegionFrame(region.anchor(), origin).toAstro(
                    new spacemod.frames.NativeState(new Vector3(p.x, p.y, p.z), v));
            return new Registry.Floating(region.id(), state);
        }));
    }

    // Transfers.

    static AstroState at(AstroState state, long t) {
        return state.t() == t ? state
                : ((CoastingOrbit.At) new CoastingOrbit(state, spacemod.coast.Bodies.CATALOG).stateAt(t)).state();
    }

    /** Writes the registry at a transfer's step, unless a halt point wants the records left behind. */
    void write(Transfer transfer, Transfer.Step step) {
        if (halt != null && halt.matches(transfer) && halt.step() == step && halt.mode().equals("records-behind")) {
            return;
        }
        registry.write();
        dirty = false;
    }

    /** Whether a halt point stops the transfer at this boundary; if so, everything stops. */
    boolean halted(Transfer transfer, Transfer.Step step) {
        if (halt == null || !halt.matches(transfer) || halt.step() != step) {
            return false;
        }
        HaltPoint point = halt;
        halt = null;
        freeze();
        event(null, "halt", "procedure=" + point.procedure() + ";kind=" + point.kind() + ";step=" + step + ";mode="
                + point.mode());
        point.action().accept(point, transfer);
        return true;
    }

    /** Nothing moves and nothing is recorded from now on: the state is as the stop is to find it. */
    public void freeze() {
        Map<UUID, Vec3> positions = new HashMap<>();
        for (Region region : registry.regions.values()) {
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                if (craft != null) {
                    positions.put(id, craft.position());
                }
            }
        }
        frozen = positions;
    }

    private Transfer.Result run(Transfer transfer) {
        Transfer.Result result = transfer.run(this);
        if (result != null) {
            results.add(result);
            Region destination = registry.regions.get(transfer.destination());
            for (UUID id : destination.members) {
                CraftEntity craft = entity(id);
                if (craft != null) {
                    note(craft);
                    tickCounts.remove(id);
                }
            }
            dirty = true;
        }
        return result;
    }

    List<Decisions.RegionView> views(long t) {
        List<Decisions.RegionView> out = new ArrayList<>();
        for (Region region : registry.regions.values()) {
            List<Decisions.Member> members = new ArrayList<>();
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                Optional<AstroState> state = stateOf(id, t);
                CoastingOrbit orbit = craft != null ? craft.orbit().orElse(null) : recorded(id);
                if (state.isPresent() && orbit != null) {
                    members.add(new Decisions.Member(id, state.get(), orbit,
                            craft == null ? 0 : craft.getPassengers().size()));
                }
            }
            out.add(new Decisions.RegionView(region.id(), region.createdT(), members));
        }
        return out;
    }

    private void decide(long t) {
        stageMerges(t);
        for (Decisions.Split split : Decisions.splits(views(t), registry.thresholds)) {
            if (frozen != null) {
                return;
            }
            split(split, t);
        }
        for (Decisions.Merge merge : Decisions.merges(views(t), registry.thresholds, t)) {
            if (frozen != null) {
                return;
            }
            if (registry.regions.containsKey(merge.survivor()) && registry.regions.containsKey(merge.absorbed())
                    && !registry.merging.containsKey(merge.absorbed())
                    && !registry.merging.containsKey(merge.survivor())) {
                merge(registry.regions.get(merge.survivor()), registry.regions.get(merge.absorbed()), t);
            }
        }
    }

    /** Native positions of some members of a region in its current frame. */
    private List<Vector3> positions(Region region, Iterable<UUID> craft, long t) {
        List<Vector3> out = new ArrayList<>();
        for (UUID id : craft) {
            mapped(region, id, t).ifPresent(p -> out.add(new Vector3(p.x, p.y, p.z)));
        }
        return out;
    }

    /** Whether any of these places is near enough to another region's members for one to see the other. */
    private boolean overlaps(List<Vector3> places, Set<UUID> except, long t) {
        for (Region region : registry.regions.values()) {
            if (except.contains(region.id())) {
                continue;
            }
            for (Vector3 other : positions(region, region.members, t)) {
                for (Vector3 place : places) {
                    if (Math.hypot(place.x() - other.x(), place.z() - other.z()) < APART) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Vector3 over(Region region, AstroState origin, AstroState mean) {
        Vector3 n = RegionMath.nativePosition(region.anchor(), origin, mean);
        return new Vector3(n.x(), Slots.HEIGHT, n.z());
    }

    private void split(Decisions.Split split, long t) {
        Region source = registry.regions.get(split.region());
        if (source == null || !source.members.containsAll(split.members())) {
            return;
        }
        Optional<AstroState> origin = source.originAt(t);
        List<UUID> staying = source.members.stream().filter(id -> !split.members().contains(id)).toList();
        if (origin.isEmpty()) {
            return;
        }
        AstroState leavingMean = RegionMath.mean(split.members().stream().map(id -> stateOf(id, t).orElseThrow())
                .toList());
        AstroState stayingMean = RegionMath.mean(staying.stream().map(id -> stateOf(id, t).orElseThrow()).toList());
        // Each side's anchor goes over its own members, without moving anything, so that neither is
        // later pulled towards where the other now is.
        Vector3 stayAt = over(source, origin.get(), stayingMean);
        Registry.Frame relabel = new Registry.Frame(stayAt,
                RegionMath.inPlace(origin.get(), source.anchor(), stayAt, stayingMean));
        String procedure = registry.procedure;
        String cause = "split";
        if (procedure.equals("near")) {
            List<Vector3> leaving = positions(source, split.members(), t);
            boolean clear = !overlaps(leaving, Set.of(source.id()), t);
            for (Vector3 a : leaving) {
                for (Vector3 b : positions(source, staying, t)) {
                    clear &= Math.hypot(a.x() - b.x(), a.z() - b.z()) >= APART;
                }
            }
            if (!clear) {
                procedure = "distant";
                cause = "split-fallback-not-apart-horizontally";
            }
        }
        Registry.Frame frame;
        if (procedure.equals("near")) {
            Vector3 anchor = over(source, origin.get(), leavingMean);
            frame = new Registry.Frame(anchor,
                    RegionMath.inPlace(origin.get(), source.anchor(), anchor, leavingMean));
        } else {
            frame = new Registry.Frame(freeSlot(), leavingMean);
        }
        run(new Transfer("split", procedure, source.id(), newId(), t, procedure.equals("distant"), frame, relabel,
                split.members(), cause));
    }

    private void merge(Region survivor, Region absorbed, long t) {
        Optional<AstroState> from = absorbed.originAt(t);
        Optional<AstroState> to = survivor.originAt(t);
        if (from.isEmpty() || to.isEmpty() || !from.get().body().equals(to.get().body())) {
            return;
        }
        Vector3 mismatch = RegionMath.mismatch(absorbed.anchor(), from.get(), survivor.anchor(), to.get());
        String cause = "merge";
        if (registry.procedure.equals("near")) {
            List<Vector3> arriving = positions(absorbed, absorbed.members, t).stream()
                    .map(p -> p.plus(mismatch)).toList();
            if (mismatch.norm() > MAX_STAGED) {
                cause = "merge-fallback-mismatch";
            } else if (overlaps(arriving, Set.of(survivor.id(), absorbed.id()), t)) {
                cause = "merge-fallback-third-region";
            } else if (mismatch.norm() > RegionMath.INVISIBLE_JUMP) {
                registry.merging.put(absorbed.id(), survivor.id());
                hop(absorbed, survivor, from.get(), mismatch, t);
                return;
            } else {
                transferAll("merge", "near", absorbed, survivor, to.get(), cause, t);
                return;
            }
        }
        transferAll("merge", "distant", absorbed, survivor, to.get(), cause, t);
    }

    private void transferAll(String kind, String procedure, Region absorbed, Region survivor, AstroState origin,
            String cause, long t) {
        registry.merging.remove(absorbed.id());
        run(new Transfer(kind, procedure, absorbed.id(), survivor.id(), survivor.createdT(), survivor.distantSlot(),
                new Registry.Frame(survivor.anchor(), origin), null, List.copyOf(absorbed.members), cause));
    }

    /** One stage of a near merge: the absorbed region's anchor goes part of the way, within 128 blocks. */
    private void hop(Region absorbed, Region survivor, AstroState origin, Vector3 mismatch, long t) {
        if (t - absorbed.lastHopT < HOP_SPACING) {
            return;
        }
        Vector3 step = mismatch.scale(1 / Math.ceil(mismatch.norm() / RegionMath.INVISIBLE_JUMP));
        run(new Transfer("hop", "near", absorbed.id(), absorbed.id(), absorbed.createdT(), false,
                new Registry.Frame(absorbed.anchor().plus(step), origin), null, List.copyOf(absorbed.members),
                "towards-" + survivor.shortId()));
    }

    private void stageMerges(long t) {
        for (Map.Entry<UUID, UUID> pending : List.copyOf(registry.merging.entrySet())) {
            Region absorbed = registry.regions.get(pending.getKey());
            Region survivor = registry.regions.get(pending.getValue());
            if (absorbed == null || survivor == null) {
                registry.merging.remove(pending.getKey());
                continue;
            }
            List<Decisions.RegionView> views = views(t);
            boolean close = views.stream().filter(v -> v.id().equals(absorbed.id())).flatMap(v -> v.members().stream())
                    .anyMatch(a -> views.stream().filter(v -> v.id().equals(survivor.id()))
                            .flatMap(v -> v.members().stream())
                            .anyMatch(b -> Decisions.linked(a, b, registry.thresholds)));
            if (close) {
                merge(survivor, absorbed, t);
            } else {
                // They have parted again half way: put the absorbed region somewhere of its own.
                registry.merging.remove(absorbed.id());
                Vector3 slot = freeSlot();
                absorbed.originAt(t).ifPresent(origin -> run(new Transfer("hop", "distant", absorbed.id(),
                        absorbed.id(), absorbed.createdT(), true, new Registry.Frame(slot, origin), null,
                        List.copyOf(absorbed.members), "merge-abandoned")));
            }
            if (frozen != null) {
                return;
            }
        }
    }

    /** REGION-01's coordinated jump, applied by itself when a region's members drift from its anchor. */
    private void recentre(long t) {
        for (Region region : List.copyOf(registry.regions.values())) {
            if (registry.merging.containsKey(region.id()) || region.members.isEmpty()
                    || t - region.lastHopT < HOP_SPACING) {
                continue;
            }
            Optional<AstroState> origin = region.originAt(t);
            List<AstroState> states = region.members.stream().map(id -> stateOf(id, t))
                    .flatMap(Optional::stream).toList();
            if (origin.isEmpty() || states.isEmpty()) {
                continue;
            }
            AstroState mean = RegionMath.mean(states);
            Vector3 at = RegionMath.nativePosition(region.anchor(), origin.get(), mean);
            if (!RegionMath.tooFar(region.anchor(), at, AUTO_HORIZONTAL, AUTO_VERTICAL)) {
                continue;
            }
            Vector3 shift = region.anchor().minus(at);
            if (shift.norm() > RegionMath.INVISIBLE_JUMP) {
                shift = shift.scale(RegionMath.INVISIBLE_JUMP / shift.norm());
            }
            AstroState moved = RegionMath.shifted(origin.get(), shift);
            AstroState to = new AstroState(moved.body(), moved.t(),
                    new StateVector(moved.state().position(), mean.state().velocity()));
            run(new Transfer("recentre", "jump", region.id(), region.id(), region.createdT(), region.distantSlot(),
                    new Registry.Frame(region.anchor(), to), null, List.copyOf(region.members), "auto"));
            if (frozen != null) {
                return;
            }
        }
    }

    // Ticking. Transfers are made before any level ticks, so that every member and rider moves in the
    // same tick and their new positions leave the server together.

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
        if (frozen != null) {
            return;
        }
        if (!recovery.done()) {
            recovery.tick();
            return;
        }
        long now = now();
        for (Region region : registry.regions.values()) {
            region.origin().advanceTo(now);
        }
        if (!server.tickRateManager().runsNormally() || held) {
            return;
        }
        scenarios.removeIf(run -> !run.tick(this));
        if (BASELINE) {
            return;
        }
        decide(now);
        if (frozen == null && auto && server.getTickCount() % 20 == 0) {
            recentre(now);
        }
        readyForThisTick(now);
    }

    /** A craft that flies into a chunk which is not ready drops out of tracking, as a moved one would. */
    private void readyForThisTick(long t) {
        List<Vec3> unready = registry.regions.values().stream()
                .flatMap(region -> region.members.stream().map(id -> mapped(region, id, t)))
                .flatMap(Optional::stream)
                .filter(at -> !space().isPositionEntityTicking(BlockPos.containing(at)))
                .toList();
        if (!unready.isEmpty()) {
            Chunks.ready(space(), unready);
        }
    }

    private void afterTick() {
        if (BASELINE || frozen != null || !recovery.done()) {
            return;
        }
        occupants.tick();
        // A craft destroyed while its chunk was not tracked raises no leave event.
        List.copyOf(entities.values()).stream()
                .filter(c -> c.getRemovalReason() != null && c.getRemovalReason().shouldDestroy())
                .forEach(this::destroyed);
        long now = now();
        long wall = RegionLog.wallMicros();
        boolean running = server.tickRateManager().runsNormally();
        for (Region region : registry.regions.values()) {
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                Optional<Vec3> wanted = mapped(region, id, now);
                if (craft == null || wanted.isEmpty()) {
                    continue;
                }
                // A craft whose chunk does not tick entities never reaches the hook in its own tick.
                Integer before = tickCounts.put(id, craft.tickCount);
                boolean ticking = Ticking.ticked(before, craft.tickCount);
                double error = craft.position().distanceTo(wanted.get());
                // Not placed by its own tick, or moved since by something else (a teleport).
                if (running && (!ticking || error > 1e-6)) {
                    Chunks.ready(space(), List.of(wanted.get()));
                    craft.setPos(wanted.get());
                    craft.getPassengers().forEach(craft::positionRider);
                    // Logged as the tick left it, except where the tick never reaches the craft.
                    if (!ticking) {
                        error = craft.position().distanceTo(wanted.get());
                    }
                }
                Registry.CraftRecord record = registry.craft.get(id);
                if (record == null || craft.orbit().map(o -> !record.orbit.contains("Time")
                        || o.anchor().t() != record.orbit.getLong("Time")).orElse(false)) {
                    note(craft);
                    dirty = true;
                } else {
                    place(record, craft.position());
                }
                // Renewed before it runs out, and moved on as soon as the craft is in another chunk, so
                // that the chunks ahead of it are ready when it gets there.
                ChunkPos chunk = craft.chunkPosition();
                if (!Long.valueOf(chunk.toLong()).equals(ticketed.put(id, chunk.toLong()))
                        || server.getTickCount() % 20 == 0) {
                    space().getChunkSource().addRegionTicket(MEMBER, chunk, 3, chunk);
                }
                if (log.running()) {
                    Vec3 p = craft.position();
                    log.row(wall + "," + now + "," + server.getTickCount() + "," + region.id() + "," + id + "," + p.x
                            + "," + p.y + "," + p.z + "," + error + "," + (ticking ? 1 : 0) + ","
                            + Transfer.seats(craft) + "," + (running ? 1 : 0));
                }
            }
        }
        if (!registry.regions.isEmpty()) {
            space().resetEmptyTime();
        }
        for (ServerPlayer player : space().players()) {
            Vec3 last = lastPositions.put(player.getUUID(), player.position());
            if (last != null && running) {
                Vec3 v = player.position().subtract(last).scale(20);
                // Beyond any flight in a region this is a teleport, not a velocity.
                velocities.put(player.getUUID(),
                        v.length() > 100 ? Vector3.ZERO : new Vector3(v.x, v.y, v.z));
            }
        }
        if (server.getTickCount() % 100 == 0) {
            occupants.recordFloating();
        }
        if (dirty && server.getTickCount() % 20 == 0) {
            registry.write();
            dirty = false;
        }
    }

    void markDirty() {
        dirty = true;
    }

    // A craft destroyed by anything leaves its region; an unloaded one stays a member.
    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (BASELINE || current == null || current.stopping || current.frozen != null || !current.recovery.done()
                || !(event.getEntity() instanceof CraftEntity craft) || craft.getServer() != current.server
                || craft.getRemovalReason() == null || !craft.getRemovalReason().shouldDestroy()) {
            return;
        }
        current.destroyed(craft);
    }

    private void destroyed(CraftEntity craft) {
        registry.regionOf(craft.craftId()).ifPresent(region -> {
            leave(region, craft.craftId());
            registry.craft.remove(craft.craftId());
            registry.destroyed.add(craft.craftId());
            registry.seats.values().removeIf(seat -> seat.craft().equals(craft.craftId()));
            registry.write();
            event(region, "destroyed", "craft=" + craft.craftId());
        });
        entities.remove(craft.craftId());
    }

    // The game is writing its own data: bring the records' copies of the craft up to the same time.
    @SubscribeEvent
    static void onSave(LevelEvent.Save event) {
        if (current != null && event.getLevel() instanceof ServerLevel level && level == current.space()
                && current.frozen == null && current.recovery.done() && !current.registry.regions.isEmpty()) {
            current.snapshots();
            current.registry.write();
        }
    }

    public String describe() {
        long now = now();
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT,
                "%d region(s); procedure %s, mitigation %s; merge %.0f/%.0f m, split %.0f/%.0f m%s",
                registry.regions.size(), registry.procedure, registry.mitigation ? "on" : "off",
                registry.thresholds.mergeHorizontal(), registry.thresholds.mergeVertical(),
                registry.thresholds.splitHorizontal(), registry.thresholds.splitVertical(),
                registry.thresholds.projected() ? ", projected on" : ""));
        for (Region region : registry.regions.values()) {
            out.append("\nregion ").append(region.id()).append(region.distantSlot() ? " (distant slot)" : "")
                    .append(" anchor ").append(format(region.anchor()));
            for (UUID id : region.members) {
                CraftEntity craft = entity(id);
                out.append("\n  craft ").append(id.toString(), 0, 8);
                if (craft == null) {
                    out.append(" not loaded");
                } else {
                    double error = mapped(region, id, now).map(craft.position()::distanceTo).orElse(Double.NaN);
                    out.append(String.format(Locale.ROOT, " at %.1f %.1f %.1f, error %.6f m, seats %s",
                            craft.getX(), craft.getY(), craft.getZ(), error, Transfer.seats(craft)));
                }
            }
        }
        return out.toString();
    }

    public Set<UUID> memberIds() {
        Set<UUID> out = new LinkedHashSet<>();
        registry.regions.values().forEach(r -> out.addAll(r.members));
        return out;
    }

    static String format(Vector3 v) {
        return v.x() + " " + v.y() + " " + v.z();
    }
}
