package spacemod.plan;

import java.util.Objects;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The axes a manoeuvre node is given in, at a state {@code (r, v)}: prograde {@code v/|v|}, normal
 * {@code (r × v)/|r × v|} and radial {@code prograde × normal}, which points away from the body on
 * a circular orbit.
 */
record NodeAxes(Vector3 prograde, Vector3 normal, Vector3 radial) {

    /** The axes at {@code state}, or null if {@code v} or {@code r × v} is zero or not finite. */
    static NodeAxes of(StateVector state) {
        Vector3 r = scaled(state.position());
        Vector3 v = scaled(state.velocity());
        if (r == null || v == null) {
            return null;
        }
        Vector3 prograde = unit(v);
        Vector3 normal = unit(r.cross(v));
        if (normal == null) {
            return null;
        }
        return new NodeAxes(prograde, normal, prograde.cross(normal));
    }

    static NodeAxes require(StateVector state) {
        NodeAxes axes = of(Objects.requireNonNull(state, "state"));
        if (axes == null) {
            throw new IllegalArgumentException("no node axes: velocity or r × v is zero: " + state);
        }
        return axes;
    }

    /** {@code (p, n, q)} in node axes as a vector in the frame of the state. */
    Vector3 toInertial(Vector3 components) {
        return prograde.scale(components.x())
                .plus(normal.scale(components.y()))
                .plus(radial.scale(components.z()));
    }

    Vector3 fromInertial(Vector3 vector) {
        return new Vector3(vector.dot(prograde), vector.dot(normal), vector.dot(radial));
    }

    /** The unit vector along {@code v}, or null if it is zero or not finite. */
    static Vector3 unit(Vector3 v) {
        Vector3 s = scaled(v);
        return s == null ? null : s.scale(1 / s.norm());
    }

    /**
     * {@code v} divided by a power of two, which is exact, so that its largest component is near 1
     * and no product overflows or underflows; null if it is zero or not finite.
     */
    private static Vector3 scaled(Vector3 v) {
        double big = Math.max(Math.abs(v.x()), Math.max(Math.abs(v.y()), Math.abs(v.z())));
        if (!(big > 0 && big < Double.POSITIVE_INFINITY)) {
            return null;
        }
        int e = -Math.getExponent(big);
        return new Vector3(Math.scalb(v.x(), e), Math.scalb(v.y(), e), Math.scalb(v.z(), e));
    }
}
