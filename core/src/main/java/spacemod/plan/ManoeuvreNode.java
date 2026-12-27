package spacemod.plan;

import java.util.Objects;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * An instant and a change of velocity applied at that instant.
 *
 * @param time universe time, µs
 * @param deltaV the change of velocity in m/s in node axes: x prograde, y normal, z radial. The
 *     axes are those of the state just before the node: prograde {@code v/|v|}, normal
 *     {@code (r × v)/|r × v|} and radial {@code prograde × normal}
 */
public record ManoeuvreNode(long time, Vector3 deltaV) {
    public ManoeuvreNode {
        Objects.requireNonNull(deltaV, "deltaV");
        if (!deltaV.isFinite()) {
            throw new IllegalArgumentException("deltaV must be finite: " + deltaV);
        }
    }

    /**
     * The node at {@code time} that changes the velocity of {@code before} to
     * {@code velocityAfter}.
     *
     * @throws IllegalArgumentException if {@code before} has no node axes ({@code v} or
     *     {@code r × v} is zero) or a number is not finite
     */
    public static ManoeuvreNode between(long time, StateVector before, Vector3 velocityAfter) {
        NodeAxes axes = NodeAxes.require(before);
        Objects.requireNonNull(velocityAfter, "velocityAfter");
        return new ManoeuvreNode(time, axes.fromInertial(velocityAfter.minus(before.velocity())));
    }

    /**
     * The change of velocity in astronomical axes, for a node applied to {@code before}.
     *
     * @throws IllegalArgumentException if {@code before} has no node axes
     */
    public Vector3 inertial(StateVector before) {
        return NodeAxes.require(before).toInertial(deltaV);
    }
}
