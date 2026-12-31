package spacemod.region;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftEvents;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Cells.Cell;
import spacemod.region.Halt.Kind;
import spacemod.region.Halt.Step;
import spacemod.region.Transfer.Mover;
import spacemod.space.SpaceDimension;
import spacemod.target.Targets;
import spacemod.universe.CraftRecord;
import spacemod.universe.LeftGroup;
import spacemod.universe.Location;
import spacemod.universe.Place;
import spacemod.universe.StructureRecord;
import spacemod.universe.Universe;

/**
 * Decides which regions there are and who is in them (REGION-04), once a tick from the states alone.
 * A transfer that has to wait for chunks is forgotten and decided again in the next tick, so there
 * is never anything half done to finish. Server thread only.
 */
public final class RegionManager {
    private static final Logger LOG = LogUtils.getLogger();
    /** From a structure's blocks: what is this near keeps its place there while nobody is around. */
    private static final double AT_STRUCTURE = 5;
    /** Within this of a craft's hull, a new structure starts with the craft's velocity. */
    private static final double BESIDE = 32;
    /** Floating players within this of a craft go with it when a command puts it elsewhere. */
    private static final double TAKEN_ALONG = 128;
    /** Least room between a parked craft's hull and the next, and the entry point. */
    private static final double PARKING_ROOM = 16;
    private static final double PARKING_HEIGHT = 64;
    private static final int OCCUPIED_TICKS = 200;
    /** How far ahead of a craft with riders chunks are loaded. */
    private static final double AHEAD_SECONDS = 2;
    /** How often something that nobody waits for is looked at. */
    private static final int SELDOM = 10;
    private static final Vector3 PLAYER_MIDDLE = new Vector3(0, 0.9, 0);

    private static RegionManager current;

    /** Changes region together. */
    private record Party(List<CraftRecord> craft, List<Walker> players) {
        static Party of(CraftRecord craft) {
            return new Party(List.of(craft), List.of());
        }

        static Party of(Walker player) {
            return new Party(List.of(), List.of(player));
        }
    }

    /** @param velocity in Minecraft before the transfer (m/s) */
    private record Walker(ServerPlayer player, AstroState state, Vector3 velocity) {}

    /** A cell chosen for a region that is waiting for its chunks. */
    private static final class Draft {
        Cell cell;
        long asked;
    }

    private final MinecraftServer server;
    private final ServerLevel space;
    private final Universe universe;
    private final RegionChunks chunks = new RegionChunks();
    private final Things things;
    private final Structures structures;
    private final Map<UUID, Region> regions = new LinkedHashMap<>();
    /** Structures without a region, each as the region it would have. By structure. */
    private final Map<UUID, Region> dormant = new HashMap<>();
    private final Map<UUID, Region> craftIn = new LinkedHashMap<>();
    private final Map<UUID, Floater> floaters = new LinkedHashMap<>();
    /** Craft that a command has put elsewhere, and where Minecraft still shows them. */
    private final Map<UUID, Vec3> commanded = new LinkedHashMap<>();
    /** Craft parked where the chunks were not loaded, so that there may be a block in the way. */
    private final Set<UUID> unchecked = new LinkedHashSet<>();
    /** Players who have just logged in, and have not been looked at since. */
    private final Set<UUID> arriving = new HashSet<>();
    private final Map<String, Draft> drafts = new HashMap<>();
    /** Cells whose centre was found to hold something, and until when that is believed. */
    private final Map<Cell, Long> occupied = new HashMap<>();
    private long made;
    private long tick;
    private long now;
    /** Whether what moves in space has moved in this tick, and the clock not yet. */
    private boolean moved;

    private RegionManager(MinecraftServer server, ServerLevel space) {
        this.server = server;
        this.space = space;
        this.universe = Universe.of(server);
        this.things = new Things(this, space, universe);
        this.structures = new Structures(this, space, universe);
        this.now = universe.micros();
        universe.setLive(new Universe.Live() {
            @Override
            public Map<UUID, Place> players() {
                return livePlaces();
            }

            @Override
            public List<LeftGroup> things() {
                return things.live();
            }
        });
    }

    /** Null in a world without the space dimension. */
    public static RegionManager of(MinecraftServer server) {
        if (current == null || current.server != server) {
            ServerLevel space = server.getLevel(SpaceDimension.KEY);
            current = space == null ? null : new RegionManager(server, space);
        }
        return current;
    }

    static void forget() {
        current = null;
    }

    Things things() {
        return things;
    }

    Structures structures() {
        return structures;
    }

    // What there is.

    /** In the order of their IDs as text. */
    public List<Region> regions() {
        return regions.values().stream().sorted(Comparator.comparing(region -> region.id().toString())).toList();
    }

    /** The craft's region, or null. */
    public Region regionOf(CraftRecord craft) {
        return craftIn.get(craft.id());
    }

    /** The region a connected player is aboard or floating in, or null. */
    public Region regionOf(ServerPlayer player) {
        Floater floater = floaters.get(player.getUUID());
        if (floater != null) {
            return floater.region;
        }
        return universe.craftAboard(player.getUUID()).map(this::regionOf).orElse(null);
    }

    /** The structure's region, or null while nobody is there. */
    public Region regionOf(StructureRecord structure) {
        return regions.values().stream().filter(region -> region.structure() == structure).findFirst().orElse(null);
    }

    /** Only craft that still have a record: one can be destroyed between ticks. */
    public List<UUID> craftOf(Region region) {
        return craftIn.entrySet().stream().filter(entry -> entry.getValue() == region).map(Map.Entry::getKey)
                .filter(id -> universe.craft(id).isPresent())
                .sorted(Comparator.comparing(UUID::toString)).toList();
    }

    /** The connected players aboard a craft of the region or floating in it. */
    public List<UUID> playersOf(Region region) {
        return Stream.concat(floatersOf(region).map(floater -> floater.player.getUUID()),
                        craftOf(region).stream().flatMap(id -> connectedAboard(universe.craft(id).orElseThrow())
                                .map(ServerPlayer::getUUID)))
                .sorted(Comparator.comparing(UUID::toString)).toList();
    }

    List<ServerPlayer> floatingIn(Region region) {
        return floatersOf(region).map(floater -> floater.player).toList();
    }

    /** Whether a left group that is in the region is still near enough to one of its members. */
    boolean isLinked(Region region, Member group) {
        double split = RegionRule.splitDistance(viewDistance());
        return members(region).stream().anyMatch(member -> member.gap(group, now) <= split);
    }

    /** A floating player's state, or null for any other player. */
    public AstroState floatingState(ServerPlayer player) {
        Floater floater = floaters.get(player.getUUID());
        RegionFrame frame = floater == null ? null : floater.region.frame(universe.micros());
        return frame == null ? null : floater.state(frame);
    }

    /** The state of a player in a craft's seat, or null for any other player. */
    public AstroState seatedState(ServerPlayer player) {
        Region region = player.getVehicle() instanceof CraftEntity ? regionOf(player) : null;
        RegionFrame frame = region == null ? null : region.frame(universe.micros());
        CraftRecord craft = universe.craftAboard(player.getUUID()).orElse(null);
        AstroState state = frame == null || craft == null ? null : state(craft.orbit(), universe.micros());
        return state == null ? null : frame.toAstro(new NativeState(
                Coordinates.vector(player.position()), place(frame, state).velocity()));
    }

    public int viewDistance() {
        return server.getPlayerList().getViewDistance();
    }

    /**
     * Where a craft is in the space dimension: its place in the parking area, or the one that its
     * state now has in its region. Null for an orbiting craft in no region.
     */
    public Vec position(CraftRecord craft) {
        if (craft.orbit() == null) {
            return craft.position();
        }
        Region region = regionOf(craft);
        RegionFrame frame = region == null ? null : region.frame(universe.micros());
        AstroState state = state(craft.orbit(), universe.micros());
        return frame == null || state == null ? null
                : Coordinates.vec(place(frame, state).position());
    }

    /** Whether the craft's entity stays where it is although the craft has been put elsewhere. */
    public boolean isWaiting(CraftRecord craft) {
        return commanded.containsKey(craft.id());
    }

    /** The region in this cell, or the one its structure would have; null if there is neither. */
    Region at(Cell cell) {
        for (Region region : regions.values()) {
            if (region.cell().equals(cell)) {
                return region;
            }
        }
        for (Region region : dormant.values()) {
            if (region.cell().equals(cell)) {
                return region;
            }
        }
        return null;
    }

    boolean isLive(Region region) {
        return regions.containsKey(region.id());
    }

    /** Whether a transfer waited for chunks in the last tick. */
    public boolean isWaitingForChunks() {
        return chunks.isAsked();
    }

    // The tick.

    /** After the clock has moved, so that positions and states are of one moment. */
    public void tick() {
        tick++;
        moved = false;
        now = universe.micros();
        chunks.tick(server.getTickCount());
        drafts.values().removeIf(draft -> draft.asked < tick - 1);
        occupied.values().removeIf(until -> until < tick);
        structures.tick();
        wakeStructures();
        dropGone();
        follow();
        withoutState();
        findPlayers();
        commands();
        split();
        changeStructures();
        merge();
        join();
        end();
        begin();
        recentre();
        things.tick();
        floaters.values().forEach(floater -> {
            RegionFrame frame = floater.region.frame(now);
            if (frame != null) {
                floater.state = floater.state(frame);
            }
        });
        CraftPresence.tick(server, this);
        keepLoaded();
        RegionMessage.send(this, space);
        Targets.tick(server, this);
    }

    /** After the space dimension has ticked. */
    void spaceTicked() {
        moved = true;
    }

    /**
     * The time that places in space are of. Between two ticks, and in {@link #tick}, that is the
     * clock's. What runs within a tick, after the space dimension's, finds them one tick further on:
     * the clock moves only at the end.
     */
    private long timeOfPlaces() {
        return moved && server.tickRateManager().runsNormally() ? universe.nextMicros() : universe.micros();
    }

    /** Every structure is a region or could become one. */
    private void wakeStructures() {
        dormant.values().removeIf(region -> universe.structures().get(region.structure().id())
                != region.structure() || region.structure().ended());
        for (StructureRecord structure : universe.structures().values()) {
            if (!structure.ended() && !dormant.containsKey(structure.id()) && regionOf(structure) == null) {
                dormant.put(structure.id(), new Region(made++, structure, recentring()));
            }
        }
    }

    private static Recentring recentring() {
        return Recentring.DEFAULT.withTicks(Integer.getInteger("spacemod.region.recentreTicks",
                Recentring.DEFAULT.ticks()));
    }

    private void dropGone() {
        craftIn.keySet().removeIf(id -> universe.craft(id).map(craft -> craft.orbit() == null).orElse(true));
        commanded.keySet().removeIf(id -> universe.craft(id).isEmpty());
        floaters.values().removeIf(floater -> {
            ServerPlayer player = server.getPlayerList().getPlayer(floater.player.getUUID());
            if (player == null || CraftEvents.isLeaving(player)) {
                return true;
            }
            floater.player = player; // A new one after dying.
            if (player.level() != space || player.getVehicle() instanceof CraftEntity || isAboard(player)
                    || !floater.region.cell().contains(player.getX(), player.getZ())) {
                return true;
            }
            floater.look();
            return false;
        });
    }

    private boolean isAboard(ServerPlayer player) {
        return universe.craftAboard(player.getUUID()).isPresent();
    }

    /** Puts every craft where its state is now. */
    private void follow() {
        craftIn.forEach((id, region) -> {
            CraftRecord craft = universe.craft(id).orElseThrow();
            CraftEntity entity = CraftPresence.loaded(craft);
            Vec to = entity == null ? null : position(craft);
            if (to == null) {
                return;
            }
            boolean ridden = !entity.getPassengers().isEmpty();
            if (ridden) {
                // A craft that enters a chunk without running entities misses a tick, which cuts its
                // engine. Minecraft loads around the riders, but only once they are there.
                RegionFrame frame = region.frame(now);
                Vector3 ahead = place(frame, state(craft.orbit(), now)).velocity().scale(AHEAD_SECONDS);
                Vector3 at = Coordinates.vector(to);
                chunks.keep(space, List.of(at, at.plus(ahead.scale(0.5)), at.plus(ahead)));
            }
            if (space.getChunkSource().getChunkNow((int) Math.floor(to.x()) >> 4, (int) Math.floor(to.z()) >> 4)
                    == null) {
                // Minecraft would wait for the chunk. Where the craft is needs no entity.
                if (!ridden) {
                    entity.discard();
                }
                return;
            }
            entity.placeAt(to);
        });
    }

    /** A rider's client says nothing about where they are, so their chunks must follow from here. */
    private void keepLoaded() {
        for (UUID id : craftIn.keySet()) {
            universe.craft(id).map(CraftPresence::loaded).ifPresent(entity -> entity.getPassengers().forEach(rider -> {
                if (rider instanceof ServerPlayer player
                        && !player.chunkPosition().equals(player.getLastSectionPos().chunk())) {
                    space.getChunkSource().move(player);
                }
            }));
        }
    }

    /** REGION-04 R12. Nothing is deleted for lack of a state. */
    private void withoutState() {
        for (CraftRecord craft : List.copyOf(universe.crafts())) {
            if (craft.orbit() == null || !concerns(craft) || state(craft.orbit(), now) != null) {
                continue;
            }
            craftIn.remove(craft.id());
            commanded.remove(craft.id());
            for (ServerPlayer player : connectedAboard(craft).toList()) {
                toEntry(player);
            }
        }
        for (Region region : regions()) {
            if (region.frame(now) != null) {
                continue;
            }
            List<Walker> walkers = new ArrayList<>();
            for (Floater floater : floatersOf(region).toList()) {
                AstroState state = floater.state == null ? null
                        : state(new CoastingOrbit(floater.state, Bodies.CATALOG), now);
                if (state == null) {
                    toEntry(floater.player);
                } else {
                    walkers.add(new Walker(floater.player, state, floater.velocity()));
                }
            }
            List<CraftRecord> craft = craftOf(region).stream().map(id -> universe.craft(id).orElseThrow()).toList();
            boolean anyone = !walkers.isEmpty() || craft.stream().anyMatch(this::hasConnected);
            if (!anyone) {
                leave(region, new Party(craft, List.of()), true);
                close(region);
            } else if (transfer(Kind.SPLIT, "stateless:" + region.id(), new Party(craft, walkers), region, null)) {
                things.leaveAll(region);
                close(region);
            }
        }
    }

    /** Whether a craft's lack of a state must be seen at once. */
    private boolean concerns(CraftRecord craft) {
        return craftIn.containsKey(craft.id()) || commanded.containsKey(craft.id()) || !craft.aboard().isEmpty()
                || CraftPresence.loaded(craft) != null;
    }

    private void toEntry(ServerPlayer player) {
        CraftEvents.release(player);
        floaters.remove(player.getUUID());
        universe.players().remove(player.getUUID());
        player.stopRiding();
        Vec3 entry = SpaceDimension.ENTRY;
        player.teleportTo(space, entry.x, entry.y, entry.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        space.getChunkSource().move(player);
    }

    private void findPlayers() {
        for (ServerPlayer player : List.copyOf(space.players())) {
            UUID id = player.getUUID();
            find(player, false);
            if (player.isAlive() && arriving.remove(id) && !floaters.containsKey(id) && !isAboard(player)
                    && !universe.players().containsKey(id)
                    && !Cells.of(player.getX(), player.getZ()).equals(Cell.PARKING)) {
                toEntry(player);
            }
        }
    }

    /** Makes a player in plain Minecraft who is near something that is in a region a member of it. */
    private void find(ServerPlayer player, boolean leaving) {
        UUID id = player.getUUID();
        Region region = at(Cells.of(player.getX(), player.getZ()));
        RegionFrame frame = region == null ? null : region.frame(universe.micros());
        if (frame == null || player.isRemoved() || !player.isAlive()
                || !leaving && CraftEvents.isLeaving(player) || floaters.containsKey(id) || universe.players().containsKey(id)
                || player.getVehicle() instanceof CraftEntity || isAboard(player)
                || distance(region, Coordinates.vector(player.position())) - Member.PLAYER_RADIUS
                > RegionRule.mergeDistance(viewDistance())) {
            return;
        }
        open(region);
        floaters.put(id, new Floater(player, region));
    }

    /** A connected player has left their seat and floats beside the craft, moving as it does. */
    public void gotUp(ServerPlayer player, CraftRecord craft) {
        Region region = craftIn.get(craft.id());
        RegionFrame frame = region == null ? null : region.frame(universe.micros());
        AstroState state = frame == null ? null : state(craft.orbit(), universe.micros());
        if (state != null) {
            Floater floater = new Floater(player, region);
            floater.setVelocity(place(frame, state).velocity());
            floaters.put(player.getUUID(), floater);
        }
    }

    /** Destroys a craft. Those in its seats float where they are; the absent coast on from there. */
    public void destroy(CraftRecord craft) {
        if (craft.entity() instanceof CraftEntity entity) {
            for (Entity rider : entity.getPassengers()) {
                if (rider instanceof ServerPlayer player && !CraftEvents.isLeaving(player)
                        && craft.aboard().remove(player.getUUID()) != null) {
                    gotUp(player, craft);
                }
            }
        }
        universe.destroy(craft.id());
    }

    /** From a Minecraft position to the nearest craft's bounding sphere or the structure's box. */
    private double distance(Region region, Vector3 at) {
        double least = Double.POSITIVE_INFINITY;
        if (region.structure() != null) {
            StructureRecord.Box box = region.structure().box();
            least = box.distance(at.x(), at.y(), at.z());
        }
        for (UUID id : craftOf(region)) {
            Vec craft = position(universe.craft(id).orElseThrow());
            if (craft != null) {
                least = Math.min(least, Coordinates.vector(craft).minus(at).norm() - Member.CRAFT_RADIUS);
            }
        }
        return least;
    }

    // The rule (R2).

    private void split() {
        double split = RegionRule.splitDistance(viewDistance());
        for (Region region : regions()) {
            List<List<Member>> groups = RegionRule.linkedGroups(members(region), split, now);
            if (groups.size() < 2) {
                continue;
            }
            List<Member> stays = Collections.min(groups, Comparator.comparing(
                    group -> RegionRule.side(group, 0, RegionRule.least(group)), RegionRule.STAYS));
            for (List<Member> group : groups) {
                if (group == stays) {
                    continue;
                }
                Party party = party(region, group);
                if (group.stream().mapToInt(Member::connected).sum() == 0) {
                    leave(region, party, false);
                } else {
                    transfer(Kind.SPLIT, "split:" + RegionRule.least(group), party, region, null);
                }
            }
        }
    }

    /** Members between two structures belong to the nearer. */
    private void changeStructures() {
        double split = RegionRule.splitDistance(viewDistance());
        List<Region> built = Stream.concat(regions().stream(), dormant.values().stream())
                .filter(region -> region.structure() != null && region.frame(now) != null).toList();
        if (built.size() < 2) {
            return;
        }
        for (Region region : built) {
            if (!isLive(region)) {
                continue;
            }
            Member own = member(region.structure());
            for (Member member : members(region)) {
                if (member.kind() == Member.Kind.STRUCTURE || member.at(now) == null) {
                    continue;
                }
                double here = member.gap(own, now);
                Region nearest = null;
                double there = Double.POSITIVE_INFINITY;
                for (Region other : built) {
                    double gap = other == region ? Double.NaN : member.gap(member(other.structure()), now);
                    if (gap < there && RegionRule.changesStructure(here, gap, split)) {
                        nearest = other;
                        there = gap;
                    }
                }
                if (nearest != null && (isLive(nearest) || member.connected() > 0)) {
                    transfer(Kind.JOIN, "change:" + member.id(), party(region, List.of(member)), region, nearest);
                }
            }
        }
    }

    private void merge() {
        double merge = RegionRule.mergeDistance(viewDistance());
        List<Region> open = new ArrayList<>(regions());
        List<Region> all = new ArrayList<>(open);
        all.addAll(dormant.values());
        Map<Region, List<Member>> members = new HashMap<>();
        all.forEach(region -> members.put(region, members(region)));
        Set<Region> changed = new HashSet<>();
        for (Region region : open) {
            if (region.structure() != null || changed.contains(region)) {
                continue;
            }
            // A structure first, the nearest if there are several; then any other region.
            Region with = null;
            double least = Double.POSITIVE_INFINITY;
            for (Region other : all) {
                if (other == region || changed.contains(other) || with != null && with.structure() != null
                        && other.structure() == null) {
                    continue;
                }
                double gap = gap(members.get(region), members.get(other), merge);
                if (gap < least || !Double.isNaN(gap) && with != null && with.structure() == null
                        && other.structure() != null) {
                    with = other;
                    least = gap;
                }
            }
            if (with == null) {
                continue;
            }
            Region stays = Stream.of(region, with).min(Comparator.comparing(
                    r -> RegionRule.side(members.get(r), r.age(), r.id()), RegionRule.STAYS)).orElseThrow();
            Region goes = stays == region ? with : region;
            if (stays.frame(now) != null && move(Kind.MERGE, "merge:" + goes.id(), party(goes, members.get(goes)),
                    goes, stays, stays.frame(now), List.of(), () -> {
                        open(stays);
                        close(goes);
                    })) {
                changed.add(region);
                changed.add(with);
            }
        }
    }

    /** The least gap between members that are to share a region, or NaN if none are. */
    private double gap(List<Member> some, List<Member> others, double merge) {
        double least = Double.NaN;
        for (Member a : some) {
            for (Member b : others) {
                double gap = a.gap(b, now);
                if (gap <= merge && !(gap >= least) && RegionRule.staysWithin(a, b, merge, now)) {
                    least = gap;
                }
            }
        }
        return least;
    }

    /** The region that a member in none is to join: a structure's first, then the nearest; or null. */
    private Region toJoin(Member member, boolean withDormant) {
        double merge = RegionRule.mergeDistance(viewDistance());
        Region nearest = null;
        double least = Double.POSITIVE_INFINITY;
        Collection<Region> all = new ArrayList<>(regions());
        if (withDormant) {
            all.addAll(dormant.values());
        }
        for (Region region : all) {
            if (region.frame(now) == null) {
                continue;
            }
            double gap = gap(List.of(member), members(region), merge);
            if (Double.isNaN(gap)) {
                continue;
            }
            boolean built = region.structure() != null;
            boolean nearestBuilt = nearest != null && nearest.structure() != null;
            if (nearest == null || built && !nearestBuilt || built == nearestBuilt && gap < least) {
                nearest = region;
                least = gap;
            }
        }
        return nearest;
    }

    /** Craft and left things that nobody is waiting for. */
    private void join() {
        if (regions.isEmpty()) {
            return;
        }
        for (CraftRecord craft : List.copyOf(universe.crafts())) {
            if (craft.orbit() == null || craftIn.containsKey(craft.id()) || commanded.containsKey(craft.id())
                    || hasConnected(craft) || !seldom(craft.id())) {
                continue;
            }
            Region region = toJoin(member(craft), false);
            if (region != null) {
                craftIn.put(craft.id(), region);
                Halt.at(Kind.JOIN, Step.DONE);
            }
        }
        things.join(this::toJoin);
    }

    /** Whether something that is looked at now and then is due in this tick. */
    boolean seldom(UUID id) {
        return Math.floorMod(id.hashCode() + tick, SELDOM) == 0;
    }

    /** Regions that the last connected player has left. */
    private void end() {
        for (Region region : regions()) {
            if (playersOf(region).isEmpty()) {
                leave(region, new Party(craftOf(region).stream().map(id -> universe.craft(id).orElseThrow()).toList(),
                        List.of()), true);
                close(region);
            }
        }
    }

    /** Regions for the connected players who should be in one and are not. */
    private void begin() {
        for (CraftRecord craft : List.copyOf(universe.crafts())) {
            if (craft.orbit() == null || craftIn.containsKey(craft.id()) || commanded.containsKey(craft.id())
                    || !hasConnected(craft)) {
                continue;
            }
            transfer(Kind.RETURN, "craft:" + craft.id(), Party.of(craft), null, toJoin(member(craft), true));
        }
        for (UUID id : List.copyOf(universe.players().keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player.isAlive() && !CraftEvents.isLeaving(player) && !player.isRemoved()) {
                bringBack(player, universe.players().get(id));
            }
        }
    }

    /** Takes a connected player to the place they left from. */
    private void bringBack(ServerPlayer player, Place place) {
        UUID id = player.getUUID();
        arriving.remove(id);
        if (player.level() != space || isAboard(player)) {
            universe.players().remove(id);
            return;
        }
        String key = "player:" + id;
        AstroState state = null;
        Region region = null;
        CraftRecord craft = null;
        if (place instanceof Place.Coasting coasting) {
            state = state(coasting.orbit(), now);
        } else if (place instanceof Place.With with) {
            craft = universe.craft(with.object()).orElse(null);
            StructureRecord structure = universe.structures().get(with.object());
            if (craft != null && craft.orbit() == null) {
                Vec to = craft.position().add(craft.rotation().apply(with.offset()));
                if (chunks.ready(space, key, List.of(Coordinates.vector(to)), Kind.RETURN)) {
                    CraftPresence.move(space, player, new Vec3(to.x(), to.y(), to.z()));
                    universe.players().remove(id);
                    Halt.at(Kind.RETURN, Step.DONE);
                }
                return;
            }
            if (craft != null) {
                region = regionOf(craft);
                state = Place.beside(state(craft.orbit(), now), craft.rotation().apply(with.offset()));
            } else if (structure != null) {
                region = regionOf(structure);
                region = region == null ? dormant.get(structure.id()) : region;
                state = Place.beside(state(structure.orbit(), now), with.offset());
            }
        }
        if (state == null) {
            toEntry(player);
            return;
        }
        Walker walker = new Walker(player, state, Vector3.ZERO);
        Party party = craft != null && region == null && !commanded.containsKey(craft.id())
                ? new Party(List.of(craft), List.of(walker)) : Party.of(walker);
        if (region == null) {
            AstroState from = state;
            region = toJoin(Member.player(id, coast(new CoastingOrbit(from, Bodies.CATALOG))), true);
        }
        transfer(Kind.RETURN, key, party, null, region);
    }

    private void recentre() {
        for (Region region : regions()) {
            RegionFrame frame = region.frame(now);
            if (region.structure() != null || frame == null) {
                continue;
            }
            Party party = party(region, members(region));
            CoastingOrbit mean = mean(party, region.origin().anchor().body());
            if (mean == null) {
                continue;
            }
            Vector3 offset = place(frame, mean.anchor()).position().minus(region.anchor());
            // From the centre of the cell, to which the anchor returns after a structure has ended.
            Vector3 centre = region.anchor().minus(region.cell().centre());
            boolean displaced = centre.norm() > 1; // Else it is as near the centre as R1 asks.
            if (region.recentring().due(offset, tick - region.recentredAt())
                    || displaced && region.recentring().due(offset.plus(centre), tick - region.recentredAt())) {
                Vector3 anchor = region.cell().anchor(frame, mean.anchor());
                move(Kind.RECENTRE, "recentre:" + region.id(), party, region, region,
                        new RegionFrame(anchor, mean.anchor()), List.of(),
                        () -> region.recentre(anchor, mean, tick));
            }
        }
    }

    // Commands (R8). The record has changed already.

    /** The players who go with a craft that a command puts elsewhere, besides those aboard. */
    private List<ServerPlayer> companions(Vec3 centre) {
        List<ServerPlayer> found = new ArrayList<>();
        for (ServerPlayer player : space.players()) {
            if (player.isAlive() && !CraftEvents.isLeaving(player) && !(player.getVehicle() instanceof CraftEntity)
                    && !isAboard(player) && !universe.players().containsKey(player.getUUID())
                    && player.position().distanceTo(centre) <= TAKEN_ALONG) {
                found.add(player);
            }
        }
        return found;
    }

    /** Puts the craft on an orbit, and with it, as soon as the chunks are there, whoever is around. */
    public void placeInOrbit(CraftRecord craft, AstroState state) {
        CraftEntity entity = CraftPresence.loaded(craft);
        Vec from = position(craft);
        if (entity != null) {
            entity.placeInOrbit(state);
        } else {
            craft.setLocation(new Location.Orbiting(new CoastingOrbit(state, Bodies.CATALOG)));
        }
        moveByCommand(craft, entity, from);
    }

    /** Takes the craft off its orbit and puts it in the parking area. */
    public void clearOrbit(CraftRecord craft) {
        CraftEntity entity = CraftPresence.loaded(craft);
        Vec from = position(craft);
        Location parked = new Location.InDimension(space.dimension(), parkingSpot(craft));
        if (entity != null) {
            entity.clearOrbit(parked);
        } else {
            craft.setLocation(parked);
        }
        unchecked.add(craft.id());
        moveByCommand(craft, entity, from);
    }

    private void moveByCommand(CraftRecord craft, CraftEntity entity, Vec from) {
        craftIn.remove(craft.id());
        Vec3 at = entity != null ? entity.position()
                : from == null ? null : new Vec3(from.x(), from.y(), from.z());
        if (at != null && (entity != null && hasConnected(craft) || !companions(at).isEmpty())) {
            commanded.put(craft.id(), at);
        } else {
            stopWaiting(craft, entity);
        }
    }

    private void stopWaiting(CraftRecord craft, CraftEntity entity) {
        commanded.remove(craft.id());
        if (entity != null && !entity.needsDiskCopy()) {
            entity.discard(); // Made again where the craft now is, if anyone is there.
        }
    }

    private void commands() {
        for (UUID id : List.copyOf(unchecked)) {
            CraftRecord craft = universe.craft(id).orElse(null);
            if (craft == null || craft.orbit() != null) {
                unchecked.remove(id);
            } else if (blocked(craft.position())) {
                craft.setLocation(new Location.InDimension(space.dimension(), parkingSpot(craft)));
            } else if (chunks.ready(space, "park:" + id, List.of(Coordinates.vector(craft.position())), Kind.COMMAND)) {
                unchecked.remove(id);
            }
        }
        for (Map.Entry<UUID, Vec3> entry : List.copyOf(commanded.entrySet())) {
            UUID id = entry.getKey();
            Vec3 at = entry.getValue();
            CraftRecord craft = universe.craft(id).orElseThrow();
            CraftEntity entity = CraftPresence.loaded(craft);
            List<ServerPlayer> companions = companions(at);
            if (companions.isEmpty() && (entity == null || !hasConnected(craft))) {
                stopWaiting(craft, entity); // Nobody left to go with it.
                continue;
            }
            boolean orbiting = craft.orbit() != null;
            // Where the craft is parked is no region; the same arithmetic takes it there all the same.
            AstroState state = orbiting ? state(craft.orbit(), now) : new AstroState(BodyCatalog.EARTH, now,
                    new StateVector(new Vector3(1e7, 0, 0), Vector3.ZERO));
            if (state == null) {
                continue; // withoutState() deals with it.
            }
            RegionFrame here = new RegionFrame(Coordinates.vector(at), state);
            List<Walker> players = new ArrayList<>();
            for (ServerPlayer player : companions) {
                Floater floater = floaters.get(player.getUUID());
                players.add(new Walker(player, here.toAstro(new NativeState(
                        Coordinates.vector(player.position()), Vector3.ZERO)),
                        floater == null ? Coordinates.vector(player.getKnownMovement()).scale(20)
                                : floater.velocity()));
            }
            Party party = new Party(List.of(craft), players);
            String key = "command:" + id;
            boolean done = orbiting
                    ? transfer(Kind.COMMAND, key, party, null, here, toJoin(member(craft), true))
                    : !unchecked.contains(id) && move(Kind.COMMAND, key, party, null, null,
                            new RegionFrame(Coordinates.vector(craft.position()), state), List.of(),
                            () -> players.forEach(walker -> floaters.remove(walker.player.getUUID())));
            if (done) {
                commanded.remove(id);
            }
        }
    }

    /**
     * A place in the parking area with room for the craft, as far as is known without its chunks:
     * along x from the entry point outwards, on both sides of it.
     */
    private Vec parkingSpot(CraftRecord craft) {
        double reach = Member.CRAFT_RADIUS;
        for (int step = 0; ; step++) {
            for (int side = 0; side < 4; side++) {
                double along = Math.ceil(reach + PARKING_ROOM) + step * 8;
                Vec spot = switch (side) {
                    case 0 -> new Vec(0.5 + along, PARKING_HEIGHT, 0.5);
                    case 1 -> new Vec(0.5 - along, PARKING_HEIGHT, 0.5);
                    case 2 -> new Vec(0.5, PARKING_HEIGHT, 0.5 + along);
                    default -> new Vec(0.5, PARKING_HEIGHT, 0.5 - along);
                };
                boolean room = universe.crafts().stream().filter(other -> other != craft && other.orbit() == null)
                        .allMatch(other -> other.position().sub(spot).length() >= 2 * reach + PARKING_ROOM);
                if (room && !blocked(spot)) {
                    return spot;
                }
            }
        }
    }

    /** Whether there is a block where a craft would be, in any attitude; false where nothing is loaded. */
    private boolean blocked(Vec spot) {
        int reach = (int) Math.ceil(Member.CRAFT_RADIUS);
        int minX = (int) Math.floor(spot.x()) - reach;
        int minY = (int) Math.floor(spot.y()) - reach;
        int minZ = (int) Math.floor(spot.z()) - reach;
        var at = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int x = minX; x <= minX + 2 * reach; x++) {
            for (int z = minZ; z <= minZ + 2 * reach; z++) {
                LevelChunk chunk = space.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) {
                    continue;
                }
                for (int y = minY; y <= minY + 2 * reach; y++) {
                    if (!chunk.getBlockState(at.set(x, y, z)).isAir()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** A craft just made in a region at rest relative to it, or null if there is no region there. */
    public AstroState stateAt(Vec3 position) {
        Region region = at(Cells.of(position.x, position.z));
        RegionFrame frame = region == null || !isLive(region) ? null : region.frame(universe.micros());
        return frame == null ? null : frame.toAstro(new NativeState(Coordinates.vector(position), Vector3.ZERO));
    }

    public void spawned(UUID craft, Vec3 position) {
        craftIn.put(craft, at(Cells.of(position.x, position.z)));
    }

    /** Whether the chunks a player is to be put in are there; ask every tick until they are. */
    public boolean readyFor(ServerPlayer player, Vec to) {
        return chunks.ready(space, "seat:" + player.getUUID(), List.of(Coordinates.vector(to)), Kind.RETURN);
    }

    // Transfers.

    /**
     * Moves the party into a region, or into a new one.
     *
     * @param source the region they are in, whose things go with whoever is nearest; null for none
     * @param target null for a new region
     * @return whether it is done; otherwise nothing has changed
     */
    private boolean transfer(Kind kind, String key, Party party, Region source, Region target) {
        return transfer(kind, key, party, source, source == null ? null : source.frame(now), target);
    }

    /**
     * @param from what the party's places stand for now, so that a new region keeps what is on the
     *     block grid in its place; or null if nothing is to be kept
     */
    private boolean transfer(Kind kind, String key, Party party, Region source, RegionFrame from,
            Region target) {
        if (target != null) {
            RegionFrame to = target.frame(now);
            return to != null && move(kind, key, party, source, target, to, List.of(), () -> open(target));
        }
        CoastingOrbit origin = mean(party, null);
        if (origin == null) {
            return false;
        }
        Draft draft = drafts.computeIfAbsent(key, k -> new Draft());
        draft.asked = tick;
        if (draft.cell == null) {
            draft.cell = Cells.nearest(this::mayBeFree);
        }
        Region region = new Region(made++, draft.cell, origin, recentring());
        Vector3 centre = draft.cell.anchor();
        if (!chunks.ready(space, key, List.of(centre), kind)) {
            return false;
        }
        if (!isEmpty(Coordinates.chunk(centre))) {
            occupied.put(draft.cell, tick + OCCUPIED_TICKS);
            draft.cell = null;
            return false;
        }
        if (from != null) {
            // A split or a command: what was on the block grid stays on it.
            region.anchorAt(draft.cell.anchor(from, origin.anchor()));
        }
        boolean done = move(kind, key, party, source, region, region.frame(now), List.of(centre),
                () -> regions.put(region.id(), region));
        if (done) {
            drafts.remove(key);
        }
        return done;
    }

    private boolean mayBeFree(Cell cell) {
        return !occupied.containsKey(cell)
                && regions.values().stream().noneMatch(region -> region.cell().equals(cell))
                && drafts.values().stream().noneMatch(draft -> cell.equals(draft.cell))
                && universe.structures().values().stream()
                        .noneMatch(structure -> Cells.of(structure.anchor()).equals(cell))
                && universe.crafts().stream().noneMatch(craft -> craft.orbit() == null
                        && Cells.of(craft.position().x(), craft.position().z()).equals(cell));
    }

    /** Whether there is no block and no entity in a loaded chunk, nor one that would return to it. */
    private boolean isEmpty(ChunkPos pos) {
        LevelChunk chunk = space.getChunk(pos.x, pos.z);
        if (!chunk.isYSpaceEmpty(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight() - 1)) {
            return false;
        }
        for (Entity entity : space.getAllEntities()) {
            if (entity.chunkPosition().equals(pos)) {
                return false;
            }
        }
        return !things.anyLeftIn(pos);
    }

    /** The one place where members change their region, or their region its anchor and origin. */
    private boolean move(Kind kind, String key, Party party, Region source, Region target, RegionFrame to,
            List<Vector3> alsoReady, Runnable commit) {
        List<Mover> movers = new ArrayList<>();
        Map<Entity, Walker> walking = new LinkedHashMap<>();
        for (CraftRecord craft : party.craft) {
            CraftEntity entity = CraftPresence.loaded(craft);
            AstroState state = craft.orbit() == null ? to.origin() : state(craft.orbit(), now);
            if (entity != null && state != null) {
                movers.add(new Mover(entity, state, Vector3.ZERO));
            }
        }
        for (Walker walker : party.players) {
            // Whoever rides something goes where it goes.
            Entity root = walker.player.getRootVehicle();
            if (walking.putIfAbsent(root, walker) == null) {
                Vec3 from = root.position().subtract(walker.player.position());
                movers.add(new Mover(root, Place.beside(walker.state, Coordinates.vec(from)), walker.velocity));
            }
        }
        if (source != null) {
            movers.addAll(things.goingWith(source, party.craft.stream().map(CraftRecord::id).toList(),
                    party.players.stream().map(walker -> walker.player).toList(), now));
        }
        Transfer transfer = new Transfer(new Destination(space, to), movers, kind);
        List<Vector3> arrivals = new ArrayList<>(transfer.arrivals());
        arrivals.addAll(alsoReady);
        if (!arrivals.isEmpty() && !chunks.ready(space, key, arrivals, kind)) {
            return false;
        }
        transfer.run(chunks, target != null, target == null ? null : target.structure());
        commit.run();
        for (CraftRecord craft : party.craft) {
            if (target != null && craft.orbit() != null) {
                craftIn.put(craft.id(), target);
            }
        }
        for (Walker walker : party.players) {
            universe.players().remove(walker.player.getUUID());
            arriving.remove(walker.player.getUUID());
            if (target != null) {
                Floater floater = floaters.computeIfAbsent(walker.player.getUUID(),
                        id -> new Floater(walker.player, target));
                floater.arrived(target, place(to, walker.state).velocity());
                floater.state = walker.state;
            }
        }
        LOG.debug("{} {}: {} craft, {} players, {} moved", kind, key, party.craft.size(), party.players.size(),
                movers.size());
        Halt.at(kind, Step.DONE);
        return true;
    }

    /** Lets craft go on without a region. */
    private void leave(Region region, Party party, boolean everything) {
        if (everything) {
            things.leaveAll(region);
        } else {
            things.leaveWith(region, party.craft.stream().map(CraftRecord::id).toList());
        }
        Halt.at(Kind.LEAVE, Step.MOVING);
        for (CraftRecord craft : party.craft) {
            craftIn.remove(craft.id());
            CraftEntity entity = CraftPresence.loaded(craft);
            if (entity != null && !entity.needsDiskCopy()) {
                entity.discard();
            }
        }
        Halt.at(Kind.LEAVE, Step.DONE);
    }

    private void close(Region region) {
        regions.remove(region.id());
        craftIn.values().removeIf(r -> r == region);
        floaters.values().removeIf(floater -> floater.region == region);
        things.closed(region);
        wakeStructures();
    }

    /** Makes the region of a structure one that is there. */
    private void open(Region region) {
        if (regions.putIfAbsent(region.id(), region) == null && region.structure() != null) {
            dormant.remove(region.structure().id());
        }
    }

    /**
     * Makes the first block of a region the region's anchor and a structure's beginning (R7).
     * Everything stays where it is; only what velocities are measured from changes.
     */
    void begin(Region region, StructureRecord.Box block, long chunk) {
        // A block appears at any moment, as by a command typed at the console.
        now = timeOfPlaces();
        RegionFrame frame = region.frame(now);
        if (frame == null) {
            return;
        }
        Vector3 anchor = new Vector3(block.minX() + 0.5, block.minY() + 0.5, block.minZ() + 0.5);
        Vector3 velocity = Vector3.ZERO;
        double nearest = BESIDE;
        for (UUID id : craftOf(region)) {
            CraftRecord craft = universe.craft(id).orElseThrow();
            Vec at = position(craft);
            double distance = at == null ? Double.NaN
                    : hullDistance(new CraftPose(at, craft.rotation()), Coordinates.vec(anchor));
            if (distance <= nearest) {
                nearest = distance;
                velocity = place(frame, state(craft.orbit(), now)).velocity();
            }
        }
        AstroState state = frame.toAstro(new NativeState(anchor, velocity));
        Party party = party(region, members(region));
        StructureRecord structure = new StructureRecord(UUID.randomUUID(),
                new CoastingOrbit(state, Bodies.CATALOG), anchor);
        structure.setBlocks(chunk, block);
        structures.add(structure);
        Region before = region;
        List<Mover> movers = new ArrayList<>();
        for (Walker walker : party.players) {
            Entity root = walker.player.getRootVehicle();
            movers.add(new Mover(root, Place.beside(walker.state, Coordinates.vec(
                    root.position().subtract(walker.player.position()))), walker.velocity));
        }
        movers.addAll(things.goingWith(before, party.craft.stream().map(CraftRecord::id).toList(),
                party.players.stream().map(walker -> walker.player).toList(), now));
        region.begin(structure);
        RegionFrame to = new RegionFrame(anchor, state);
        new Transfer(new Destination(space, to), movers, Kind.ANCHOR).run(chunks, true, structure);
        party.players.forEach(walker -> floaters.get(walker.player.getUUID())
                .arrived(region, place(to, walker.state).velocity()));
        Halt.at(Kind.ANCHOR, Step.DONE);
    }

    /** The structure's last block has gone. */
    void end(StructureRecord structure) {
        Region region = regionOf(structure);
        if (region != null) {
            region.endStructure();
        }
        dormant.remove(structure.id());
        universe.endPlaces(structure.id());
        Halt.at(Kind.END, Step.DONE);
    }

    // Players coming and going.

    void loggedIn(ServerPlayer player) {
        if (player.level() != space) {
            universe.players().remove(player.getUUID());
        } else {
            arriving.add(player.getUUID());
        }
    }

    /** Before their data is saved. */
    void loggedOut(ServerPlayer player) {
        arriving.remove(player.getUUID());
        if (player.level() == space) {
            find(player, true);
        }
        Floater floater = floaters.remove(player.getUUID());
        if (floater != null && player.isAlive() && player.level() == space) {
            Place place = placeOf(floater);
            if (place != null) {
                universe.players().put(player.getUUID(), place);
            }
        }
    }

    private Map<UUID, Place> livePlaces() {
        Map<UUID, Place> places = new LinkedHashMap<>();
        // Whoever has got up since the last tick is aboard no more and not found yet.
        List.copyOf(space.players()).forEach(player -> find(player, false));
        for (Floater floater : floaters.values()) {
            Place place = floater.player.isAlive() && floater.player.level() == space && !isAboard(floater.player)
                    ? placeOf(floater) : null;
            if (place != null) {
                places.put(floater.player.getUUID(), place);
            }
        }
        return places;
    }

    private Place placeOf(Floater floater) {
        Vector3 at = floater.position();
        Place place = placeOf(floater.region, at, at.plus(PLAYER_MIDDLE));
        if (place != null) {
            return place;
        }
        RegionFrame frame = floater.region.frame(universe.micros());
        AstroState state = frame == null ? floater.state : floater.state(frame);
        return state == null ? null : new Place.Coasting(new CoastingOrbit(state, Bodies.CATALOG));
    }

    /**
     * The craft or structure that keeps something in its place, or null if it is on an orbit of its
     * own.
     *
     * @param middle also looked for in a hull, for what is taller than its position says
     */
    Place.With placeOf(Region region, Vector3 at, Vector3 middle) {
        for (UUID id : craftOf(region)) {
            CraftRecord craft = universe.craft(id).orElseThrow();
            Vec centre = position(craft);
            if (centre == null) {
                continue;
            }
            CraftPose pose = new CraftPose(centre, craft.rotation());
            if (hullDistance(pose, Coordinates.vec(at)) == 0 || hullDistance(pose, Coordinates.vec(middle)) == 0) {
                return new Place.With(id, craft.rotation().conjugate().apply(Coordinates.vec(at).sub(centre)));
            }
        }
        StructureRecord structure = region.structure();
        if (structure != null && isAt(structure, at)) {
            return new Place.With(structure.id(), Coordinates.vec(at.minus(structure.anchor())));
        }
        return null;
    }

    static boolean isAt(StructureRecord structure, Vector3 position) {
        return structure.distance(position.x(), position.y(), position.z()) <= AT_STRUCTURE;
    }

    private static double hullDistance(CraftPose pose, Vec point) {
        return CraftDesign.distance(pose.toLocal(point));
    }

    // Members and their states.

    private Stream<Floater> floatersOf(Region region) {
        return floaters.values().stream().filter(floater -> floater.region == region);
    }

    private Stream<ServerPlayer> connectedAboard(CraftRecord craft) {
        return craft.aboard().keySet().stream().map(id -> server.getPlayerList().getPlayer(id))
                .filter(player -> player != null && !CraftEvents.isLeaving(player));
    }

    private boolean hasConnected(CraftRecord craft) {
        return !craft.aboard().isEmpty() && connectedAboard(craft).findAny().isPresent();
    }

    /** The craft, floating players and structure of a region. */
    private List<Member> members(Region region) {
        List<Member> members = new ArrayList<>();
        for (UUID id : craftOf(region)) {
            members.add(member(universe.craft(id).orElseThrow()));
        }
        RegionFrame frame = region.frame(now);
        if (frame != null) {
            floatersOf(region).forEach(floater -> {
                AstroState state = floater.state(frame);
                CoastingOrbit coasting = new CoastingOrbit(state, Bodies.CATALOG);
                members.add(Member.player(floater.player.getUUID(),
                        t -> t == now ? state : state(coasting, t)));
            });
        }
        if (region.structure() != null) {
            members.add(member(region.structure()));
        }
        return members;
    }

    private Member member(CraftRecord craft) {
        return Member.craft(craft.id(), coast(craft.orbit()), (int) connectedAboard(craft).count());
    }

    private Member member(StructureRecord structure) {
        StructureRecord.Box box = structure.box();
        Vector3 anchor = structure.anchor();
        return Member.structure(structure.id(), coast(structure.orbit()),
                new Vector3(box.minX(), box.minY(), box.minZ()).minus(anchor),
                new Vector3(box.maxX() + 1.0, box.maxY() + 1.0, box.maxZ() + 1.0).minus(anchor));
    }

    private Party party(Region region, Collection<Member> members) {
        List<CraftRecord> craft = new ArrayList<>();
        List<Walker> players = new ArrayList<>();
        for (Member member : members) {
            switch (member.kind()) {
                case CRAFT -> craft.add(universe.craft(member.id()).orElseThrow());
                case PLAYER -> {
                    Floater floater = floaters.get(member.id());
                    players.add(new Walker(floater.player, member.at(now), floater.velocity()));
                }
                default -> { }
            }
        }
        return new Party(craft, players);
    }

    /** The mean of the party's states, about {@code body} if it is not null; null if nobody has a state. */
    private CoastingOrbit mean(Party party, String body) {
        List<AstroState> states = new ArrayList<>();
        party.craft.stream().filter(craft -> craft.orbit() != null).map(craft -> state(craft.orbit(), now))
                .filter(state -> state != null).forEach(states::add);
        party.players.forEach(walker -> states.add(walker.state));
        if (states.isEmpty()) {
            return null;
        }
        String about = states.stream().anyMatch(state -> state.body().equals(body)) ? body : states.get(0).body();
        StateVector first = Member.in(about, states.get(0)).state();
        Vector3 r = Vector3.ZERO;
        Vector3 v = Vector3.ZERO;
        // From the first, so that one alone gives exactly itself.
        for (AstroState state : states) {
            StateVector s = Member.in(about, state).state();
            r = r.plus(s.position().minus(first.position()));
            v = v.plus(s.velocity().minus(first.velocity()));
        }
        double share = 1.0 / states.size();
        return new CoastingOrbit(new AstroState(about, now, new StateVector(
                first.position().plus(r.scale(share)), first.velocity().plus(v.scale(share)))), Bodies.CATALOG);
    }

    static AstroState state(CoastingOrbit orbit, long t) {
        return orbit.stateAt(t) instanceof CoastingOrbit.At at ? at.state() : null;
    }

    static LongFunction<AstroState> coast(CoastingOrbit orbit) {
        return t -> state(orbit, t);
    }

    /** Where a state about any body is in a frame. */
    static NativeState place(RegionFrame frame, AstroState state) {
        return frame.toNative(Member.in(frame.origin().body(), state));
    }
}
