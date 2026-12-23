package spacemod.clock;

import net.minecraft.server.MinecraftServer;
import spacemod.universe.Universe;

/**
 * The one astronomical clock of a world save (CORE-02 section 2). Read it with
 * {@code WorldClock.of(server).micros()}, on the server thread. It is saved in the
 * {@link Universe}, with the craft records. Only {@link ClockTicks} advances it.
 *
 * <p>Not in {@code spacemod.time} with {@code UniverseClock}: core is embedded as its own jar,
 * and two jars loaded as Java modules cannot share a package.
 */
public final class WorldClock {
    private final Universe universe;

    private WorldClock(Universe universe) {
        this.universe = universe;
    }

    public static WorldClock of(MinecraftServer server) {
        return new WorldClock(Universe.of(server));
    }

    public long micros() {
        return universe.micros();
    }
}
