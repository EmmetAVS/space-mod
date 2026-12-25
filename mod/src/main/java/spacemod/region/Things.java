package spacemod.region;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.region.Transfer.Mover;
import spacemod.universe.CraftRecord;
import spacemod.universe.LeftGroup;
import spacemod.universe.Place;
import spacemod.universe.StructureRecord;
import spacemod.universe.Universe;

/**
 * Every entity of the space dimension that is neither a craft nor a player, with whatever rides it
 * (REGION-04 R6). The universe file is the only place where they are saved: they are written there
 * from the world while they are in it, and kept in left groups while they are not. Minecraft's chunk
 * files get none of them, because handing one over between files of different moments can lose it.
 */
public final class Things {
    private static final Logger LOG = LogUtils.getLogger();
    private static final double GROUP_REACH = 64;
    /** m/s */
    private static final double GROUP_SPEED = 1;

    private final RegionManager manager;
    private final ServerLevel space;
    private final Universe universe;
    /** Things in a left group that is looked at in every tick. */
    private static final int FEW = 100;

    /** Left groups that are in a region but not all in the world. */
    private final Map<UUID, Region> joined = new HashMap<>();
    /** Moved into a chunk that is not loaded, or made there, where Minecraft keeps them without showing them. */
    private final Set<Entity> hidden = new LinkedHashSet<>();
    /** The chunk whose file each thing in {@code Taken} was found in since the start. */
    private final Map<UUID, Long> takenFrom = new HashMap<>();
    /** Whether something has been taken over from a chunk that the universe file does not hold yet. */
    private boolean unwritten;
    /** Left things whose entity type does not exist, which are kept and not tried again. */
    private final Set<LeftGroup.Thing> unknown = new HashSet<>();

    Things(RegionManager manager, ServerLevel space, Universe universe) {
        this.manager = manager;
        this.space = space;
        this.universe = universe;
    }

    /** Whether it is saved here: not a craft, a player, a passenger, or a vehicle saved with its player. */
    private static boolean isThing(Entity entity) {
        return !(entity instanceof CraftEntity) && !(entity instanceof Player) && entity.shouldBeSaved();
    }

    private List<Entity> loaded() {
        List<Entity> found = new ArrayList<>();
        for (Entity entity : space.getAllEntities()) {
            if (isThing(entity)) {
                found.add(entity);
            }
        }
        for (Entity entity : hidden) {
            if (isHidden(entity) && isThing(entity)) {
                found.add(entity);
            }
        }
        return found;
    }

    private boolean isHidden(Entity entity) {
        return !entity.isRemoved() && entity.level() == space && space.getEntity(entity.getUUID()) != entity;
    }

    /** At each write of the universe file: the things in the world, as if they were left now. */
    List<LeftGroup> live() {
        unwritten = false;
        List<LeftGroup> groups = new ArrayList<>();
        loaded().forEach(entity -> leave(entity, groups, null));
        return groups;
    }

    // Leaving the world.

    /**
     * Adds a thing to one of {@code groups}, or to a new one.
     *
     * @param in is given the region of a new group with an orbit, or null
     */
    private boolean leave(Entity entity, List<LeftGroup> groups, Map<UUID, Region> in) {
        CompoundTag tag = new CompoundTag();
        try {
            if (!entity.save(tag)) {
                return false; // Minecraft does not save it either.
            }
        } catch (RuntimeException failure) {
            // As Minecraft does with it in a chunk.
            LOG.error("Could not save {}; it will be lost", entity, failure);
            return false;
        }
        long now = universe.micros();
        Vector3 at = Coordinates.vector(entity.position());
        Vector3 velocity = Coordinates.vector(entity.getDeltaMovement()).scale(20);
        Region region = manager.at(Cells.of(at));
        RegionFrame frame = region == null ? null : region.frame(now);
        if (region != null && frame == null) {
            frame = region.lastFrame();
        }
        if (frame == null) {
            Vec position = Coordinates.vec(at);
            LeftGroup group = groups.stream().filter(g -> g.place() instanceof Place.At p
                    && p.position().sub(position).length() <= GROUP_REACH).findFirst().orElse(null);
            if (group == null) {
                group = add(groups, new Place.At(position));
            }
            put(group, position.sub(((Place.At) group.place()).position()), tag, velocity);
            return true;
        }
        Place.With with = manager.placeOf(region, at, at);
        if (with != null) {
            CraftRecord craft = universe.craft(with.object()).orElse(null);
            LeftGroup group = groups.stream().filter(g -> g.place() instanceof Place.With w
                    && w.object().equals(with.object())).findFirst().orElse(null);
            if (group == null) {
                group = add(groups, new Place.With(with.object(), Vec.ZERO));
            }
            AstroState moving = craft == null ? null : RegionManager.state(craft.orbit(), frame.origin().t());
            Vector3 base = moving == null ? Vector3.ZERO : RegionManager.place(frame, moving).velocity();
            put(group, with.offset(), tag, velocity.minus(base));
            return true;
        }
        for (LeftGroup group : groups) {
            AstroState state = group.place() instanceof Place.Coasting coasting
                    ? RegionManager.state(coasting.orbit(), frame.origin().t()) : null;
            if (state == null) {
                continue;
            }
            NativeState point = RegionManager.place(frame, state);
            if (point.position().minus(at).norm() <= GROUP_REACH
                    && point.velocity().minus(velocity).norm() <= GROUP_SPEED) {
                put(group, Coordinates.vec(at.minus(point.position())), tag, velocity.minus(point.velocity()));
                return true;
            }
        }
        LeftGroup group = add(groups, new Place.Coasting(new CoastingOrbit(
                frame.toAstro(new NativeState(at, velocity)), Bodies.CATALOG)));
        put(group, Vec.ZERO, tag, Vector3.ZERO);
        if (in != null && manager.isLive(region)) {
            in.put(group.id(), region);
        }
        return true;
    }

    private static LeftGroup add(List<LeftGroup> groups, Place place) {
        LeftGroup group = new LeftGroup(place, List.of());
        groups.add(group);
        return group;
    }

    private static void put(LeftGroup group, Vec offset, CompoundTag tag, Vector3 velocity) {
        Vec3 perTick = Transfer.perTick(velocity);
        ListTag motion = new ListTag();
        motion.add(DoubleTag.valueOf(perTick.x));
        motion.add(DoubleTag.valueOf(perTick.y));
        motion.add(DoubleTag.valueOf(perTick.z));
        tag.put("Motion", motion);
        group.things().add(new LeftGroup.Thing(offset, tag));
    }

    /** Takes things out of the world. */
    private void leave(Collection<Entity> entities) {
        for (Entity entity : entities) {
            if (entity.isRemoved() || !isThing(entity)) {
                continue;
            }
            leave(entity, universe.left(), joined);
            // Riders first, as Minecraft does when it unloads a chunk, so that none is dismounted.
            entity.getPassengersAndSelf().forEach(e -> e.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK));
        }
    }

    /** Before Minecraft unloads the entities of a chunk. */
    public static void unloading(ServerLevel level, List<Entity> entities) {
        RegionManager manager = manager(level);
        if (manager != null) {
            manager.things().leave(entities);
        }
    }

    /** Everything in the region's cell, because nobody is there any more. */
    void leaveAll(Region region) {
        leave(in(region));
    }

    /** What is nearest to these craft. */
    void leaveWith(Region region, Collection<UUID> craft) {
        leave(nearest(region, craft, List.of()));
    }

    private List<Entity> in(Region region) {
        return loaded().stream().filter(entity -> region.cell().contains(entity.getX(), entity.getZ())).toList();
    }

    /** The things for which one of these is the nearest craft or floating player of the region. */
    private List<Entity> nearest(Region region, Collection<UUID> craft, Collection<ServerPlayer> players) {
        Map<Vector3, Boolean> goes = new HashMap<>();
        for (UUID id : manager.craftOf(region)) {
            Vec at = manager.position(universe.craft(id).orElseThrow());
            if (at != null) {
                goes.put(Coordinates.vector(at), craft.contains(id));
            }
        }
        for (ServerPlayer player : manager.floatingIn(region)) {
            goes.put(Coordinates.vector(player.position()), players.contains(player));
        }
        StructureRecord structure = region.structure();
        List<Entity> found = new ArrayList<>();
        for (Entity entity : in(region)) {
            Vector3 at = Coordinates.vector(entity.position());
            if (structure != null && RegionManager.isAt(structure, at)) {
                continue;
            }
            boolean go = false;
            double least = Double.POSITIVE_INFINITY;
            for (Map.Entry<Vector3, Boolean> entry : goes.entrySet()) {
                double distance = entry.getKey().minus(at).norm();
                if (distance < least) {
                    least = distance;
                    go = entry.getValue();
                }
            }
            if (go) {
                found.add(entity);
            }
        }
        return found;
    }

    /** What moves with these members when they leave their place in the region. */
    List<Mover> goingWith(Region region, Collection<UUID> craft, Collection<ServerPlayer> players) {
        RegionFrame known = region.frame(universe.micros());
        RegionFrame frame = known == null ? region.lastFrame() : known;
        if (frame == null) {
            return List.of();
        }
        return nearest(region, craft, players).stream().map(entity -> {
            Vector3 velocity = Coordinates.vector(entity.getDeltaMovement()).scale(20);
            AstroState state = frame.toAstro(new NativeState(Coordinates.vector(entity.position()), velocity));
            if (known == null) {
                state = RegionManager.state(new CoastingOrbit(state, Bodies.CATALOG), universe.micros());
            }
            return state == null ? null : new Mover(entity, state, velocity);
        }).filter(mover -> mover != null).toList();
    }

    // Coming back.


    void closed(Region region) {
        joined.values().removeIf(r -> r == region);
    }

    /** Lets left groups on an orbit join a region, or drop out of one they have parted from. */
    void join(BiFunction<Member, Boolean, Region> rule) {
        for (LeftGroup group : universe.left()) {
            if (!(group.place() instanceof Place.Coasting coasting) || !manager.seldom(group.id())) {
                continue;
            }
            Vector3 min = new Vector3(0, 0, 0);
            Vector3 max = min;
            for (LeftGroup.Thing thing : group.things()) {
                Vec o = thing.offset();
                min = new Vector3(Math.min(min.x(), o.x()), Math.min(min.y(), o.y()), Math.min(min.z(), o.z()));
                max = new Vector3(Math.max(max.x(), o.x()), Math.max(max.y(), o.y()), Math.max(max.z(), o.z()));
            }
            Member member = Member.left(group.id(), RegionManager.coast(coasting.orbit()), min, max);
            Region region = joined.get(group.id());
            if (region != null && !manager.isLinked(region, member)) {
                joined.remove(group.id());
                region = null;
            }
            if (region == null) {
                region = rule.apply(member, false);
                if (region != null) {
                    joined.put(group.id(), region);
                }
            }
        }
    }

    /** Once a tick. */
    void tick() {
        hidden.removeIf(entity -> !isHidden(entity));
        leave(hidden.stream().map(Entity::getRootVehicle).filter(root -> isHidden(root)).distinct().toList());
        hidden.clear();
        for (LeftGroup group : List.copyOf(universe.left())) {
            // Those at Minecraft's own places are many, and so is a store of things at a station.
            if ((group.place() instanceof Place.At || group.things().size() > FEW) && !manager.seldom(group.id())) {
                continue;
            }
            bringBack(group);
        }
        universe.left().removeIf(group -> group.things().isEmpty());
        Set<UUID> kept = new HashSet<>();
        universe.left().forEach(group -> kept.add(group.id()));
        joined.keySet().retainAll(kept);
    }

    private void bringBack(LeftGroup group) {
        long now = universe.micros();
        NativeState point = null;
        CraftRecord craft = null;
        if (group.place() instanceof Place.At at) {
            point = new NativeState(Coordinates.vector(at.position()), Vector3.ZERO);
        } else if (group.place() instanceof Place.Coasting coasting) {
            Region region = joined.get(group.id());
            RegionFrame frame = region == null ? null : region.frame(now);
            AstroState state = frame == null ? null : RegionManager.state(coasting.orbit(), now);
            point = state == null ? null : RegionManager.place(frame, state);
        } else if (group.place() instanceof Place.With with) {
            StructureRecord structure = universe.structures().get(with.object());
            craft = universe.craft(with.object()).orElse(null);
            if (structure != null) {
                point = new NativeState(structure.anchor(), Vector3.ZERO);
            } else if (craft != null && !manager.isWaiting(craft)) {
                Vec at = manager.position(craft);
                Region region = manager.regionOf(craft);
                Vector3 velocity = Vector3.ZERO;
                if (at != null && region != null) {
                    velocity = RegionManager.place(region.frame(now),
                            RegionManager.state(craft.orbit(), now)).velocity();
                }
                point = at == null ? null : new NativeState(Coordinates.vector(at), velocity);
            }
        }
        if (point == null) {
            return;
        }
        for (Iterator<LeftGroup.Thing> all = group.things().iterator(); all.hasNext();) {
            LeftGroup.Thing thing = all.next();
            Vec offset = craft == null ? thing.offset() : craft.rotation().apply(thing.offset());
            Vector3 at = point.position().plus(Coordinates.vector(offset));
            ChunkPos chunk = Coordinates.chunk(at);
            if (space.hasChunk(chunk.x, chunk.z) && space.areEntitiesLoaded(chunk.toLong())
                    && !unknown.contains(thing) && add(thing, at, point.velocity())) {
                all.remove();
            }
        }
    }

    /** @return whether the thing is in the world now, by this or already */
    private boolean add(LeftGroup.Thing thing, Vector3 at, Vector3 velocity) {
        if (!isKnown(thing.entity())) {
            LOG.warn("Keeping a thing of an unknown type, {}, as it is", thing.entity().getString("id"));
            unknown.add(thing);
            return false;
        }
        Entity entity = EntityType.loadEntityRecursive(thing.entity().copy(), space, e -> e);
        if (entity == null) {
            unknown.add(thing);
            return false;
        }
        if (space.getEntity(entity.getUUID()) != null) {
            LOG.warn("{} is in the world already; dropping the copy that was left", entity);
            return true;
        }
        Vec3 to = Coordinates.vec3(at);
        // What hangs on a block has its place from the block, and has not moved.
        if (entity.position().distanceToSqr(to) > 1e-12) {
            entity.moveTo(to.x, to.y, to.z, entity.getYRot(), entity.getXRot());
            placeRiders(entity);
        }
        entity.setDeltaMovement(entity.getDeltaMovement().add(Transfer.perTick(velocity)));
        if (space.tryAddFreshEntityWithPassengers(entity) && space.getEntity(entity.getUUID()) == entity) {
            return true;
        }
        // Taken in, but the chunk is not shown yet: out again, or it would be there and left as well.
        entity.getPassengersAndSelf().forEach(e -> e.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK));
        return false;
    }

    private static void placeRiders(Entity vehicle) {
        for (Entity rider : vehicle.getPassengers()) {
            vehicle.positionRider(rider);
            rider.setOldPosAndRot();
            placeRiders(rider);
        }
    }

    private static boolean isKnown(CompoundTag tag) {
        if (EntityType.by(tag).isEmpty()) {
            return false;
        }
        for (Tag rider : tag.getList("Passengers", Tag.TAG_COMPOUND)) {
            if (!isKnown((CompoundTag) rider)) {
                return false;
            }
        }
        return true;
    }

    /** Whether something is left at a fixed place in this chunk. */
    boolean anyLeftIn(ChunkPos chunk) {
        for (LeftGroup group : universe.left()) {
            if (group.place() instanceof Place.At at) {
                for (LeftGroup.Thing thing : group.things()) {
                    if (Coordinates.chunk(Coordinates.vector(at.position().add(thing.offset()))).equals(chunk)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // Chunk files.

    /** An entity enters the space dimension. @return false if it must not */
    boolean joins(Entity entity, boolean fromChunk) {
        if (!fromChunk || entity instanceof CraftEntity || entity instanceof Player) {
            return true;
        }
        // Only a world of an earlier build has any there, or one killed before a chunk was written again.
        UUID id = entity.getUUID();
        takenFrom.put(id, entity.chunkPosition().toLong());
        if (universe.taken().contains(id) || isLeft(id) || space.getEntity(id) != null) {
            return false;
        }
        universe.taken().add(id);
        unwritten = true;
        return true;
    }

    private boolean isLeft(UUID id) {
        return universe.left().stream().flatMap(group -> group.things().stream())
                .anyMatch(thing -> ids(thing.entity()).anyMatch(id::equals));
    }

    private static Stream<UUID> ids(CompoundTag tag) {
        return Stream.concat(tag.hasUUID("UUID") ? Stream.of(tag.getUUID("UUID")) : Stream.empty(),
                tag.getList("Passengers", Tag.TAG_COMPOUND).stream().flatMap(rider -> ids((CompoundTag) rider)));
    }

    /** An entity is shown no more. If it is still there, it has gone where no chunk is loaded. */
    void leaves(Entity entity) {
        if (!entity.isRemoved() && !(entity instanceof Player) && !(entity instanceof CraftEntity)) {
            hidden.add(entity);
        }
    }

    /** After Minecraft has taken an entity in. No event tells of one that nobody is shown. */
    public static void added(ServerLevel level, Entity entity) {
        RegionManager manager = manager(level);
        if (manager != null && manager.things().isHidden(entity)) {
            manager.things().leaves(entity);
        }
    }

    /**
     * What is written to a chunk file of entities: only craft that an earlier build saved there and
     * that the universe file does not hold yet, and never a thing. The file is first given what has
     * been taken over from chunks, so that it is always in one of them.
     */
    public static ChunkEntities<Entity> toChunk(ServerLevel level, ChunkEntities<Entity> chunk) {
        RegionManager manager = manager(level);
        if (manager == null) {
            return chunk;
        }
        Things things = manager.things();
        // One that has started may not have finished, and must come first.
        boolean behind = things.unwritten || !things.takenFrom.isEmpty() && !things.universe.awaitWrite();
        if (behind && !things.universe.flush(level.getServer())) {
            things.unwritten = true;
            return chunk; // Better twice than not at all.
        }
        return new ChunkEntities<>(chunk.getPos(),
                chunk.getEntities().filter(entity -> entity instanceof CraftEntity).toList());
    }

    /** That chunk's file holds no thing any more once {@code written} is complete. */
    public static void written(ServerLevel level, ChunkPos chunk, CompletableFuture<?> written) {
        RegionManager manager = manager(level);
        if (manager == null) {
            return;
        }
        Things things = manager.things();
        List<UUID> gone = things.takenFrom.entrySet().stream()
                .filter(entry -> entry.getValue() == chunk.toLong()).map(Map.Entry::getKey).toList();
        if (!gone.isEmpty()) {
            written.thenRunAsync(() -> {
                things.universe.taken().removeAll(gone);
                things.takenFrom.keySet().removeAll(gone);
            }, level.getServer());
        }
    }

    private static RegionManager manager(ServerLevel level) {
        return level.dimension() == spacemod.space.SpaceDimension.KEY ? RegionManager.of(level.getServer()) : null;
    }
}
