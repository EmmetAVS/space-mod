package spacemod.universe;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.time.UniverseClock;

/**
 * The persistent state of one world save that does not belong to any chunk or player: the
 * astronomical clock (CORE-02 section 2), the craft records and the IDs of destroyed craft, the
 * structures, where absent players are, and every thing in the space dimension. One file, so that
 * they are always from the same moment. Server thread only.
 */
public final class Universe extends SavedData {
    /** Saved as {@code <world>/data/spacemod_universe.dat}. */
    public static final String NAME = "spacemod_universe";
    /** The clock stops here, about 285 years on (PERSIST-01 R9). */
    public static final long MAX_CLOCK_MICROS = 1L << 53;
    private static final Logger LOG = LogUtils.getLogger();

    /** What is in the world rather than here, and is asked for at each write. */
    public interface Live {
        /** The places of the connected players who are floating in a region. */
        Map<UUID, Place> players();

        /** The things that are in the world. */
        List<LeftGroup> things();
    }

    public static final Factory<Universe> FACTORY =
            new Factory<>(() -> new Universe(new UniverseClock()), (tag, registries) -> UniverseFile.read(tag));

    private final UniverseClock clock;
    private final Map<UUID, CraftRecord> crafts = new LinkedHashMap<>();
    private final Set<UUID> retired = new LinkedHashSet<>();
    private final Map<UUID, StructureRecord> structures = new LinkedHashMap<>();
    /** Where players who are away, and were not aboard a craft, left from. */
    private final Map<UUID, Place> players = new LinkedHashMap<>();
    /** The things that are not in the world. */
    private final List<LeftGroup> left = new ArrayList<>();
    /** Things taken over from chunk files that may still hold a copy. */
    private final Set<UUID> taken = new LinkedHashSet<>();
    private Live live;
    private CompletableFuture<Boolean> writing = CompletableFuture.completedFuture(true);

    Universe(UniverseClock clock) {
        this.clock = clock;
    }

    /**
     * The world's universe, loaded from the save or created empty for a new world.
     *
     * @throws IllegalStateException if there is a file that cannot be read, rather than replace it
     */
    public static Universe of(MinecraftServer server) {
        DimensionDataStorage storage = server.overworld().getDataStorage();
        Universe universe = storage.get(FACTORY, NAME);
        if (universe != null) {
            return universe;
        }
        Path file = file(server);
        if (Files.exists(file)) {
            throw new IllegalStateException("Cannot read " + file + "; refusing to replace it");
        }
        return storage.computeIfAbsent(FACTORY, NAME);
    }

    public long micros() {
        return clock.micros();
    }

    public void advanceClock() {
        long step = Math.min(UniverseClock.NORMAL_TICK_MICROS, MAX_CLOCK_MICROS - clock.micros());
        if (step > 0) {
            clock.advance(step);
        }
    }

    /** Moves every anchor by the hops due at the clock's current value. */
    public void advanceAnchors() {
        long now = clock.micros();
        for (CraftRecord craft : crafts.values()) {
            if (craft.orbit() != null) {
                craft.orbit().advanceTo(now);
            }
        }
        structures.values().forEach(structure -> structure.orbit().advanceTo(now));
        players.values().forEach(place -> advance(place, now));
        left.forEach(group -> advance(group.place(), now));
    }

    private static void advance(Place place, long now) {
        if (place instanceof Place.Coasting coasting) {
            coasting.orbit().advanceTo(now);
        }
    }

    public void setLive(Live newLive) {
        live = newLive;
    }

    Live live() {
        return live;
    }

    /** By ID. A structure whose last block has gone stays until its emptied chunks are written. */
    public Map<UUID, StructureRecord> structures() {
        return structures;
    }

    /** By player. */
    public Map<UUID, Place> players() {
        return players;
    }

    public List<LeftGroup> left() {
        return left;
    }

    public Set<UUID> taken() {
        return taken;
    }

    public Collection<CraftRecord> crafts() {
        return Collections.unmodifiableCollection(crafts.values());
    }

    public Optional<CraftRecord> craft(UUID id) {
        return Optional.ofNullable(crafts.get(id));
    }

    /** @throws IllegalStateException if the ID is in use or retired */
    public void register(CraftRecord craft) {
        if (retired.contains(craft.id()) || crafts.putIfAbsent(craft.id(), craft) != null) {
            throw new IllegalStateException("Craft ID already used: " + craft.id());
        }
    }

    /** Deletes the record and retires its ID, so that nothing carrying it brings the craft back. */
    public void destroy(UUID id) {
        CraftRecord craft = crafts.remove(id);
        if (craft == null) {
            return;
        }
        retired.add(id);
        AstroState state = craft.orbit() != null && craft.orbit().stateAt(clock.micros())
                instanceof CoastingOrbit.At at ? at.state() : null;
        if (state != null) {
            // Everyone still aboard is away, or was on the way to their seat.
            for (UUID player : craft.aboard().keySet()) {
                players.put(player, new Place.Coasting(new CoastingOrbit(state, Bodies.CATALOG)));
            }
        }
        endPlaces(id, state, craft.rotation(), craft.position());
    }

    /** A structure has ended: whoever and whatever had a place there coasts on from it. */
    public void endPlaces(UUID structure) {
        StructureRecord record = structures.get(structure);
        AstroState state = record.orbit().stateAt(clock.micros()) instanceof CoastingOrbit.At at ? at.state() : null;
        endPlaces(structure, state, Quat.IDENTITY, new Vec(record.anchor().x(), record.anchor().y(), record.anchor().z()));
    }

    /**
     * @param state of the point that offsets are from, or null if there is none
     * @param position of that point in Minecraft, for what then stays there; null if there is none
     */
    private void endPlaces(UUID object, AstroState state, Quat rotation, Vec position) {
        players.replaceAll((player, place) -> place instanceof Place.With with && with.object().equals(object)
                && state != null ? new Place.Coasting(new CoastingOrbit(
                        Place.beside(state, rotation.apply(with.offset())), Bodies.CATALOG)) : place);
        players.values().removeIf(place -> place instanceof Place.With with && with.object().equals(object));
        for (LeftGroup group : left) {
            if (!(group.place() instanceof Place.With with) || !with.object().equals(object)) {
                continue;
            }
            group.setPlace(state != null ? new Place.Coasting(new CoastingOrbit(state, Bodies.CATALOG))
                    : new Place.At(position == null ? Vec.ZERO : position));
            group.things().replaceAll(thing -> new LeftGroup.Thing(rotation.apply(thing.offset()), thing.entity()));
        }
    }

    public boolean retired(UUID id) {
        return retired.contains(id);
    }

    Set<UUID> retiredIds() {
        return retired;
    }

    /** The craft {@code player} is aboard. */
    public Optional<CraftRecord> craftAboard(UUID player) {
        return crafts.values().stream().filter(craft -> craft.aboard().containsKey(player)).findFirst();
    }

    /** Ends the player's being aboard anything. @return whether they were */
    public boolean release(UUID player) {
        boolean released = false;
        for (CraftRecord craft : crafts.values()) {
            released |= craft.aboard().remove(player) != null;
        }
        return released;
    }

    // Written at every world save: simpler than marking each change, and it cannot miss one.
    @Override
    public boolean isDirty() {
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return UniverseFile.write(this, tag);
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        write(file.toPath());
    }

    /** Writes the file as things are now, in the background. @return completes with whether it is on disk */
    public CompletableFuture<Boolean> write(MinecraftServer server) {
        return write(file(server));
    }

    /** Waits for the last write that was started. @return whether it is on disk */
    public boolean awaitWrite() {
        return writing.join();
    }

    private CompletableFuture<Boolean> write(Path file) {
        CompoundTag root = UniverseFile.root(this);
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        writing = done;
        IOUtilities.withIOWorker(() -> {
            // Nothing may escape: a failed task would silently stop every later save.
            try {
                Files.createDirectories(file.getParent());
                UniverseFile.replace(file, root);
                done.complete(true);
            } catch (Throwable failure) {
                LOG.error("Could not save {}", file, failure);
                done.complete(false);
            }
        });
        return done;
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
    }

    /** Writes the file now, on this thread. @return whether it is on disk */
    public boolean flush(MinecraftServer server) {
        IOUtilities.waitUntilIOWorkerComplete();
        Path file = file(server);
        try {
            Files.createDirectories(file.getParent());
            UniverseFile.replace(file, UniverseFile.root(this));
            return true;
        } catch (IOException failure) {
            LOG.error("Could not save {}", file, failure);
            return false;
        }
    }
}
