package spacemod.frames;

import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * The frame that rotates with a body at a constant rate about a fixed axis (CORE-02 §4).
 * Immutable.
 */
public final class BodyFixedFrame {

    private final String body;
    private final Vector3 k;
    private final Vector3 i0;
    private final Vector3 j0;
    private final double rate;
    private final double angleAtZero;

    /**
     * @param spinAxis unit vector (to within 1e-6) in astronomical axes
     * @param referenceDirection unit vector (to within 1e-6), perpendicular to the axis to within
     *     1e-6; its component along the axis is removed
     * @param angularRate rad/s, positive by the right-hand rule about the axis
     * @param angleAtZero radians from the reference direction at universe time 0
     */
    public BodyFixedFrame(String body, Vector3 spinAxis, Vector3 referenceDirection,
                          double angularRate, double angleAtZero) {
        this.body = Objects.requireNonNull(body, "body");
        Objects.requireNonNull(spinAxis, "spinAxis");
        Objects.requireNonNull(referenceDirection, "referenceDirection");
        Checks.finite(spinAxis, "spinAxis");
        Checks.finite(referenceDirection, "referenceDirection");
        Checks.finite(angularRate, "angularRate");
        Checks.finite(angleAtZero, "angleAtZero");
        if (!Checks.nearlyUnit(spinAxis.x(), spinAxis.y(), spinAxis.z())
                || !Checks.nearlyUnit(
                        referenceDirection.x(), referenceDirection.y(), referenceDirection.z())
                || !Checks.nearlyPerpendicular(spinAxis, referenceDirection)) {
            throw new IllegalArgumentException("spin axis " + spinAxis + " and reference direction "
                    + referenceDirection + " are not perpendicular unit vectors");
        }
        k = unit(spinAxis);
        i0 = unit(referenceDirection.minus(k.scale(referenceDirection.dot(k))));
        j0 = k.cross(i0);
        rate = angularRate;
        this.angleAtZero = angleAtZero;
    }

    private static Vector3 unit(Vector3 v) {
        double norm = v.norm();
        return new Vector3(v.x() / norm, v.y() / norm, v.z() / norm);
    }

    /** The rotating basis at universe time {@code t}, in microseconds. */
    public BodyAxes axes(long t) {
        Vector3 i = Checks.result(xAxis(angle(t)));
        return new BodyAxes(i, Checks.result(k.cross(i)), k);
    }

    /** {@code state} in this frame, at the state's own instant. */
    public FixedState toFixed(AstroState state) {
        if (!Objects.requireNonNull(state, "state").body().equals(body)) {
            throw new IllegalArgumentException(
                    "state is about " + state.body() + ", frame is of " + body);
        }
        BodyAxes basis = axes(state.t());
        Vector3 i = basis.primeMeridian();
        Vector3 j = basis.east();
        Vector3 r = state.state().position();
        Vector3 w = state.state().velocity().minus(k.cross(r).scale(rate));
        return new FixedState(
                Checks.result(new Vector3(i.dot(r), j.dot(r), k.dot(r))),
                Checks.result(new Vector3(i.dot(w), j.dot(w), k.dot(w))));
    }

    /** {@code state}, taken to hold at universe time {@code t}, in the body's inertial frame. */
    public AstroState toInertial(FixedState state, long t) {
        Objects.requireNonNull(state, "state");
        BodyAxes basis = axes(t);
        Vector3 i = basis.primeMeridian();
        Vector3 j = basis.east();
        Vector3 r = combine(i, j, state.position());
        Vector3 v = combine(i, j, state.velocity()).plus(k.cross(r).scale(rate));
        return Checks.astro(body, t, r, v);
    }

    private Vector3 combine(Vector3 i, Vector3 j, Vector3 c) {
        return i.scale(c.x()).plus(j.scale(c.y())).plus(k.scale(c.z()));
    }

    private double angle(long t) {
        return Math.fma(rate, t / 1e6, angleAtZero);
    }

    private Vector3 xAxis(double theta) {
        // StrictMath, so that results are bit-identical however the JIT treats Math.sin.
        return i0.scale(StrictMath.cos(theta)).plus(j0.scale(StrictMath.sin(theta)));
    }
}
