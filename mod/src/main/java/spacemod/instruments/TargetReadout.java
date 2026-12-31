package spacemod.instruments;

import spacemod.orbit.Vector3;

/**
 * How far a target is and how fast the two are closing (UI-05).
 *
 * @param distance metres
 * @param closingSpeed m/s, positive while the distance shrinks
 */
public record TargetReadout(double distance, double closingSpeed) {
    /**
     * @param separation the target's position minus the observer's (m)
     * @param relativeVelocity the target's velocity minus the observer's (m/s), in the same axes
     */
    public static TargetReadout of(Vector3 separation, Vector3 relativeVelocity) {
        double distance = separation.norm();
        return new TargetReadout(distance, distance == 0 ? 0 : -separation.dot(relativeVelocity) / distance);
    }
}
