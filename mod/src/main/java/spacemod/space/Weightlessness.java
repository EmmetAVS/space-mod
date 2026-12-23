package spacemod.space;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Which things are weightless, for the mixins in {@code spacemod.mixin}; requirement numbers refer
 * to the SPACE-02 task spec. Everything is decided from the current dimension when it is asked, so
 * nothing is stored on an entity and nothing needs undoing when it leaves space.
 */
public final class Weightlessness {
    /** The most a released item or a new orb moves, in blocks per tick (R7). */
    public static final double RELEASE_SPEED = 0.02;

    public static boolean inSpace(Level level) {
        return level.dimension() == SpaceDimension.KEY;
    }

    /** True for a non-player entity in space that the server's list does not leave alone. */
    public static boolean applies(Entity entity) {
        return inSpace(entity.level())
                && !(entity instanceof Player)
                && !SpaceConfig.leftAlone(entity.getType());
    }

    /**
     * True when air would slow the entity elsewhere and must not here: it touches neither ground
     * nor fluid. The Ender Dragon and the Wither keep the drag that is part of their flight (R5).
     */
    public static boolean coasts(Entity entity) {
        return applies(entity)
                && !entity.onGround()
                && !entity.isInFluidType()
                && !(entity instanceof EnderDragon)
                && !(entity instanceof WitherBoss);
    }

    /** True for a mob with nothing to push against (R4). */
    public static boolean adrift(Entity entity) {
        return entity instanceof Mob mob && coasts(mob) && !mob.onClimbable();
    }

    /** Gives a newly released item or orb a slow drift in a random direction (R7). */
    public static void release(Entity entity) {
        Vec3 direction = new Vec3(
                entity.getRandom().nextGaussian(),
                entity.getRandom().nextGaussian(),
                entity.getRandom().nextGaussian()).normalize();
        entity.setDeltaMovement(direction.scale(RELEASE_SPEED * entity.getRandom().nextDouble()));
    }

    private Weightlessness() {}
}
