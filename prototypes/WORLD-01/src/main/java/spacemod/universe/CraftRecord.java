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
    /**
     * WORLD-01: which side the craft is on and everything that goes with it, in one object, so that a crossing
     * is one assignment and the craft is never on both sides or neither.
     */
    private Place place = Place.NEW;
    /** WORLD-01: craft with the same link cross together. Null for a craft by itself. */
    private UUID link;
    private double fuelKg = FULL_TANK_KG;
    /** While set, burns leave the fuel as it is (CTRL-02 R3). */
    private boolean infiniteFuel;
    private final Map<UUID, Integer> aboard = new LinkedHashMap<>();
    /** The entity standing for this record, or the last one that did. Not saved. */
    private Entity entity;

    public CraftRecord(UUID id) {
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public Place place() {
        return place;
    }

    public void setPlace(Place newPlace) {
        place = newPlace.unsigned();
    }

    public UUID link() {
        return link;
    }

    public void setLink(UUID newLink) {
        link = newLink;
    }

    public Vec position() {
        return place.position();
    }

    public Quat rotation() {
        return place.rotation();
    }

    public void setPose(Vec newPosition, Quat newRotation) {
        setPlace(place.withPose(newPosition, newRotation));
    }

    public double fuelKg() {
        return fuelKg;
    }

    public void setFuelKg(double kg) {
        fuelKg = kg + 0.0; // As for the pose.
    }

    public boolean infiniteFuel() {
        return infiniteFuel;
    }

    public void setInfiniteFuel(boolean on) {
        infiniteFuel = on;
    }

    /** What the command does (CTRL-02 R3): switching on also fills an empty tank. */
    public void switchInfiniteFuel(boolean on) {
        infiniteFuel = on;
        if (on && fuelKg == 0) {
            fuelKg = FULL_TANK_KG;
        }
    }

    /** Null when not orbiting. */
    public CoastingOrbit orbit() {
        return place.orbit();
    }

    public void setOrbit(CoastingOrbit newOrbit) {
        place = place.withOrbit(newOrbit);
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
