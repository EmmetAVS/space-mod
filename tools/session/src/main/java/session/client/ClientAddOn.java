package session.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** What is particular to the mod under test in a client. {@code project.json} names the class. All of it is optional. */
public interface ClientAddOn extends ClientSession {
    /** Where this frame draws a thing of the mod, or null for where the game itself would. */
    default Vec3 drawn(Entity entity, float partialTick) {
        return null;
    }

    /** What the places of the frame are measured from, or null for what the player rides, or else the player. */
    default Entity viewpoint(LocalPlayer player) {
        return null;
    }

    /** Turns a direction in the world into one of the player's own look, for vehicles that turn their riders. */
    default Vec3 look(LocalPlayer player, Vec3 direction, float partialTick) {
        return direction;
    }

    @Override
    default void values(ClientValues v) {}
}
