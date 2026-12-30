package spacemod.universe;

import java.util.Objects;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Vec;

/**
 * Where a craft is: at a place in a Minecraft dimension, or in space on an orbit, never both
 * (REGION-04 R10). Where an orbiting craft appears in Minecraft follows from its region and is not
 * part of what is known about it.
 */
public sealed interface Location {
    /** Today always the space dimension's parking area; WORLD-04 adds others. */
    record InDimension(ResourceKey<Level> dimension, Vec position) implements Location {
        public InDimension {
            Objects.requireNonNull(dimension);
            // NBT writes -0.0 as 0.0, and a restart must give the same doubles back.
            position = new Vec(position.x() + 0.0, position.y() + 0.0, position.z() + 0.0);
        }
    }

    record Orbiting(CoastingOrbit orbit) implements Location {
        public Orbiting {
            Objects.requireNonNull(orbit);
        }
    }
}
