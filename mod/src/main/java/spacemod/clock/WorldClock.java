package spacemod.clock;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import spacemod.time.UniverseClock;
import com.mojang.serialization.Codec;

/**
 * The one astronomical clock of a world save (CORE-02 section 2), kept in the overworld's saved
 * data. Read it with {@code WorldClock.of(server).micros()}, on the server thread. Only
 * {@link ClockTicks} advances it.
 *
 * <p>Not in {@code spacemod.time} with {@link UniverseClock}: core is embedded as its own jar,
 * and two jars loaded as Java modules cannot share a package.
 */
public final class WorldClock extends SavedData {
    /** Saved as {@code <world>/data/spacemod_clock.dat}. */
    public static final String NAME = "spacemod_clock";

    private static final Codec<UniverseClock> CODEC = Codec.LONG
            .fieldOf("micros")
            .xmap(UniverseClock::ofMicros, UniverseClock::micros)
            .codec();

    public static final Factory<WorldClock> FACTORY = new Factory<>(
            () -> new WorldClock(new UniverseClock()),
            (tag, registries) -> new WorldClock(CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow()));

    private final UniverseClock clock;

    private WorldClock(UniverseClock clock) {
        this.clock = clock;
    }

    /** The world's clock, loaded from the save or created at zero for a new world. */
    public static WorldClock of(MinecraftServer server) {
        return in(server.overworld().getDataStorage());
    }

    /** The clock held by {@code storage}; public so a test can read a save into a fresh one. */
    public static WorldClock in(DimensionDataStorage storage) {
        return storage.computeIfAbsent(FACTORY, NAME);
    }

    public long micros() {
        return clock.micros();
    }

    void advanceOneTick() {
        clock.advance(UniverseClock.NORMAL_TICK_MICROS);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return (CompoundTag) CODEC.encode(clock, NbtOps.INSTANCE, tag).getOrThrow();
    }
}
