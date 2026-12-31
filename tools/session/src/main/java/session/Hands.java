package session;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;

/**
 * What a player does where a person would act. One implementation plays a simulated player on the server, the other
 * acts in a real client through the game's own keys. What either cannot do is recorded as "not-done".
 */
public interface Hands {
    /** Degrees, as in the game: yaw 0 is south (+Z), pitch 90 is down. */
    void look(float yaw, float pitch);

    void look(Target at);

    /** Presses a key by its name, such as {@code key.sneak} or {@code key.mymod.fire}, and holds it for some ticks. */
    void key(String name, int ticks);

    /** Uses what is in the main hand on the side of a block, as a right click there. */
    void use(BlockPos block, Direction side);

    /** Right-clicks an entity. */
    void use(Entity entity);

    /** Hits or, in creative mode, breaks a block. */
    void attack(BlockPos block);

    void attack(Entity entity);

    /** Drops one of what is in the main hand, or all of it, the way the player looks. */
    void drop(boolean all);

    void sneak(boolean on);

    /** Chooses a slot of the hotbar, from 0. */
    void slot(int slot);

    /** Goes there in a straight line and stops. An entity that moves is followed until it is reached. */
    void move(Target to);
}
