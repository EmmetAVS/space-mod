package spacemod.plan;

import java.util.Objects;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

public record ManoeuvreNode(long time, Vector3 deltaV) {
    public ManoeuvreNode {
        Objects.requireNonNull(deltaV, "deltaV");
        if (!deltaV.isFinite()) {
            throw new IllegalArgumentException("deltaV " + deltaV);
        }
    }

    /** Prograde, normal and radial, or null. */
    static Vector3[] axes(StateVector s) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        if (!r.isFinite() || !v.isFinite()) {
            return null;
        }
        double kr = Math.max(Math.abs(r.x()), Math.max(Math.abs(r.y()), Math.abs(r.z())));
        double kv = Math.max(Math.abs(v.x()), Math.max(Math.abs(v.y()), Math.abs(v.z())));
        if (kr == 0 || kv == 0) {
            return null;
        }
        r = new Vector3(r.x() / kr, r.y() / kr, r.z() / kr);
        v = new Vector3(v.x() / kv, v.y() / kv, v.z() / kv);
        Vector3 h = r.cross(v);
        if (!(h.norm() > 0)) {
            return null;
        }
        Vector3 p = v.scale(1 / v.norm());
        Vector3 n = h.scale(1 / h.norm());
        return new Vector3[] {p, n, p.cross(n)};
    }

    private static Vector3[] need(StateVector s) {
        Vector3[] a = axes(Objects.requireNonNull(s, "before"));
        if (a == null) {
            throw new IllegalArgumentException("no node axes at " + s);
        }
        return a;
    }

    public static ManoeuvreNode between(long time, StateVector before, Vector3 velocityAfter) {
        Objects.requireNonNull(velocityAfter, "velocityAfter");
        Vector3[] a = need(before);
        if (!velocityAfter.isFinite()) {
            throw new IllegalArgumentException("velocityAfter " + velocityAfter);
        }
        Vector3 d = velocityAfter.minus(before.velocity());
        return new ManoeuvreNode(time, new Vector3(d.dot(a[0]), d.dot(a[1]), d.dot(a[2])));
    }

    public Vector3 inertial(StateVector before) {
        Vector3[] a = need(before);
        return a[0].scale(deltaV.x()).plus(a[1].scale(deltaV.y())).plus(a[2].scale(deltaV.z()));
    }
}
