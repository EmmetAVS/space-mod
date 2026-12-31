package session;

import java.util.List;
import net.minecraft.server.MinecraftServer;

/** A node's checks in the running game. {@code session.json} names the class; it needs a constructor without arguments. */
public abstract class Session {
    /** The steps in their order. Called again for every attempt, so that a repeated step starts as a new object. */
    public abstract List<Step> steps();

    /** Changes what is recorded and how often, and adds the session's own values. */
    public void record(Recording r) {}

    /** For {@code "world": "kept"}: makes the world, called every tick until it returns true. Nobody is in it. */
    public boolean makeWorld(Stage s, int t) {
        return true;
    }

    /** A simulated player of the session's own, or null for the add-on's or the tool's. */
    public SimulatedPlayer simulate(MinecraftServer server, String name) {
        return null;
    }
}
