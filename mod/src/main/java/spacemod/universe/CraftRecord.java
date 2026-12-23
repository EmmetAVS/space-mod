package spacemod.universe;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/**
 * Everything that is saved about one craft. The craft entity, when there is one, reads and writes
 * through this and keeps no copy of its own. Server thread only.
 *
 * <p>Nothing here needs marking as changed: {@link Universe} is written at every world save.
 */
public final class CraftRecord {
    /** A full tank, which a new craft has. */
    public static final double FULL_TANK_KG = 200;
    public static final int SEATS = 4;

    private final UUID id;
    private Vec position = Vec.ZERO;
    private Quat rotation = Quat.IDENTITY;
    private double fuelKg = FULL_TANK_KG;
    private CoastingOrbit orbit;
    private final Map<UUID, Integer> aboard = new LinkedHashMap<>();
    /** The entity standing for this record, or the last one that did. Not saved. */
    private Entity entity;

    public CraftRecord(UUID id) {
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public Vec position() {
        return position;
    }

    public Quat rotation() {
        return rotation;
    }

    public void setPose(Vec newPosition, Quat newRotation) {
        position = newPosition;
        rotation = newRotation;
    }

    public double fuelKg() {
        return fuelKg;
    }

    public void setFuelKg(double kg) {
        fuelKg = kg;
    }

    /** Null when not orbiting. */
    public CoastingOrbit orbit() {
        return orbit;
    }

    public void setOrbit(CoastingOrbit newOrbit) {
        orbit = newOrbit;
    }

    /** The players aboard, connected or not, and the seat number of each. */
    public Map<UUID, Integer> aboard() {
        return aboard;
    }

    public Entity entity() {
        return entity;
    }

    public void setEntity(Entity newEntity) {
        entity = newEntity;
    }
}
