package spacemod.universe;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;
import spacemod.time.UniverseClock;

/**
 * The persistent state of one world save that does not belong to any chunk or player: the
 * astronomical clock (CORE-02 section 2), the craft records and the IDs of destroyed craft. One
 * file, so that they are always from the same moment. Server thread only.
 */
public final class Universe extends SavedData {
    /** Saved as {@code <world>/data/spacemod_universe.dat}. */
    public static final String NAME = "spacemod_universe";
    /** The clock stops here, about 285 years on (PERSIST-01 R9). */
    public static final long MAX_CLOCK_MICROS = 1L << 53;
    private static final Logger LOG = LogUtils.getLogger();

    public static final Factory<Universe> FACTORY =
            new Factory<>(() -> new Universe(new UniverseClock()), (tag, registries) -> UniverseFile.read(tag));

    private final UniverseClock clock;
    private final Map<UUID, CraftRecord> crafts = new LinkedHashMap<>();
    private final Set<UUID> retired = new LinkedHashSet<>();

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
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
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
        for (CraftRecord craft : crafts.values()) {
            if (craft.orbit() != null) {
                craft.orbit().advanceTo(clock.micros());
            }
        }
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
        if (crafts.remove(id) != null) {
            retired.add(id);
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
        CompoundTag root = UniverseFile.root(this);
        IOUtilities.withIOWorker(() -> {
            // Nothing may escape: a failed task would silently stop every later save.
            try {
                UniverseFile.replace(file.toPath(), root);
            } catch (Throwable failure) {
                LOG.error("Could not save {}", file, failure);
            }
        });
    }

    /** Writes the file now, on this thread. @return whether it is on disk */
    public boolean flush(MinecraftServer server) {
        IOUtilities.waitUntilIOWorkerComplete();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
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
