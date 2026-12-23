package rend05.view;

import java.util.UUID;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;

/**
 * What the server says about one craft from universe time {@code t} on.
 *
 * @param anchor the craft coasts from this state, forwards or backwards in time
 * @param t the time from which the record holds: the last change of motion, or, while thrusting, the
 *     end of the tick the thrust was applied in
 * @param rotation the craft's native rotation at {@code t}
 * @param spin craft-local angular velocity from {@code t} on, rad/s
 * @param thrusting whether thrust was applied in the tick that ends at {@code t}
 * @param steering the pilot's commanded craft-local angular velocity, for the exhaust
 */
public record CraftRecord(UUID id, AstroState anchor, long t, Quat rotation, Vec spin, double throttle,
        boolean thrusting, Vec steering) {

    /** The rotation at {@code at} if the spin does not change. */
    public Quat rotationAt(long at) {
        double rate = spin.length();
        if (rate == 0 || at == t) {
            return rotation;
        }
        // On the right: the axis is fixed to the craft, as in CraftMotion and the product's steering.
        return rotation.mul(Quat.about(spin.scale(1 / rate), rate * ((at - t) / 1e6))).normalized();
    }

    public CraftRecord at(long time, AstroState newAnchor, Quat newRotation) {
        return new CraftRecord(id, newAnchor, time, newRotation, spin, throttle, thrusting, steering);
    }
}
