package session;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

/** What is particular to the mod under test. {@code project.json} names the class. All of it is optional. */
public interface AddOn {
    /** Adds the mod's channels, with {@link Recording#value}. They are on unless a session turns them off. */
    default void channels(Recording r) {}

    /** Called when a step begins, before the step itself. */
    default void begin(Stage s) {}

    /** Called every tick after the channels, to write what has changed as events. */
    default void events(Stage s) {}

    /** The name of a thing of this mod in the recording, or null. Asked on the server and in the clients. */
    default String name(Entity entity) {
        return null;
    }

    /** A simulated player that knows this mod's keys, or null. */
    default SimulatedPlayer simulate(MinecraftServer server, String name) {
        return null;
    }
}
