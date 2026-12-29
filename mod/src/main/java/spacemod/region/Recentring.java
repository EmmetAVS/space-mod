package spacemod.region;

import spacemod.orbit.Vector3;

/**
 * When a region is recentred: each region holds its own, so that one entering an atmosphere can be
 * given a shorter interval (REGION-04 R3).
 *
 * @param ticks least time between two recentrings
 * @param horizontal distance (blocks) of the members' mean from the anchor beyond which one is due
 * @param vertical the same, for height
 */
public record Recentring(int ticks, double horizontal, double vertical) {
    public static final Recentring DEFAULT = new Recentring(40, 64, 32);

    public Recentring {
        if (ticks < 1) {
            throw new IllegalArgumentException("the interval must be at least 1 tick: " + ticks);
        }
    }

    public Recentring withTicks(int interval) {
        return new Recentring(interval, horizontal, vertical);
    }

    /** @param offset the members' mean position less the anchor, in Minecraft's axes */
    public boolean due(Vector3 offset, long ticksSinceLast) {
        return ticksSinceLast >= ticks
                && (Math.hypot(offset.x(), offset.z()) > horizontal || Math.abs(offset.y()) > vertical);
    }
}
