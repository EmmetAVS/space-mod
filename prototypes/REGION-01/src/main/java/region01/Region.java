package region01;

import java.util.LinkedHashMap;
import java.util.Map;
import region01.math.Origin;
import spacemod.craft.CraftEntity;
import spacemod.orbit.Vector3;

/** One shared patch of the space dimension (CORE-02 §6): an anchor, an origin and its members. */
public final class Region {
    public enum Method { OFF, JUMP, DRIFT, COORDINATED }

    /** What the last recentring did, as measured around it (spec R3, R6). */
    public record Result(String cause, boolean statesIdentical, double pairwiseChange, boolean seatsSame,
            Vector3 shift, Vector3 velocity) {}

    final String name;
    final Vector3 anchor;
    /** Null until the region has a member. */
    Origin origin;
    /** Craft ID to the entity last seen with it, which may since have been unloaded. */
    final Map<String, CraftEntity> members = new LinkedHashMap<>();
    /** Each member's tick count at the end of the last server tick, to tell which did not tick. */
    final Map<String, Integer> tickCounts = new java.util.HashMap<>();
    /** Floating players within this horizontal distance of the anchor are in the region. */
    double radius = 512;
    Method auto = Method.OFF;
    double autoHorizontal = 64;
    double autoVertical = 32;
    /** The speed of the drift under way, blocks per second; 0 for none. */
    double drifting;
    Result last;
    /** The largest mapping error of a loaded member since the last {@link #resetError}. */
    double largestError;

    Region(String name, Vector3 anchor) {
        this.name = name;
        this.anchor = anchor;
    }

    public String name() {
        return name;
    }

    public Vector3 anchor() {
        return anchor;
    }

    public Result last() {
        return last;
    }

    public boolean drifting() {
        return drifting > 0;
    }

    public double largestError() {
        return largestError;
    }

    public void resetError() {
        largestError = 0;
    }

    public java.util.Set<String> memberIds() {
        return members.keySet();
    }
}
