package spacemod.client.craft;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import spacemod.craft.CraftEntity;

/**
 * Exempts seated riders from frustum culling. The game tests a rider's current-tick bounds but draws
 * the model between its previous and current positions, which a fast craft puts blocks apart.
 *
 * <p>Names no client-only class, so that a GameTest can run it.
 */
public final class RiderCulling {
    /** The entities exempted here, so that no one else's {@code noCulling} is ever cleared. */
    private static final Set<Entity> EXEMPTED = Collections.newSetFromMap(new WeakHashMap<>());

    public static boolean isExempt(Entity entity) {
        return entity instanceof LivingEntity && entity.getVehicle() instanceof CraftEntity;
    }

    /** Sets {@code noCulling} on riders, and clears it on those that have since got up. */
    public static void update(Iterable<? extends Entity> entities) {
        for (Entity entity : entities) {
            if (isExempt(entity)) {
                if (!entity.noCulling) {
                    entity.noCulling = true;
                    EXEMPTED.add(entity);
                }
            } else if (EXEMPTED.remove(entity)) {
                entity.noCulling = false;
            }
        }
    }

    private RiderCulling() {}
}
