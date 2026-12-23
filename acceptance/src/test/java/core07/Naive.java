package core07;

import java.util.ArrayList;
import java.util.List;
import spacemod.events.Subject;
import spacemod.orbit.Vector3;

/**
 * Searches with the defects CORE-04 names, written by the suite's author so that the contrast cases
 * can show that they give wrong answers where a conforming search does not.
 */
final class Naive {
    private Naive() {}

    /** Sign sampling at a fixed step: a change is noticed only between samples. */
    static List<Long> sampled(Subject a, Subject b, double threshold, long from, long to, long step) {
        List<Long> out = new ArrayList<>();
        boolean inside = Ref.distance(a, b, from) <= threshold;
        for (long t = from + step; t <= to; t += step) {
            boolean now = Ref.distance(a, b, t) <= threshold;
            if (now != inside) {
                out.add(t);
                inside = now;
            }
        }
        return out;
    }

    /**
     * Bisection with the second-order enclosure about the midpoint, for suite trajectories with no
     * gravity. {@code margin} is delta; {@code floorHalf} takes the half-width as (b - a) / 2.
     */
    static List<Long> bisect(Subject a, Subject b, double threshold, long from, long to, double margin,
                             boolean floorHalf) {
        List<Long> out = new ArrayList<>();
        recurse(a, b, threshold, from, to, margin, floorHalf, out);
        return out;
    }

    private static void recurse(Subject a, Subject b, double threshold, long lo, long hi, double margin,
                                boolean floorHalf, List<Long> out) {
        if (hi - lo == 1) {
            if ((Ref.distance(a, b, lo) <= threshold) != (Ref.distance(a, b, hi) <= threshold)) {
                out.add(hi);
            }
            return;
        }
        long m = lo + (hi - lo) / 2;
        long half = floorHalf ? (hi - lo) / 2 : Math.max(m - lo, hi - m);
        double h = half / 1e6;
        var sa = K.state(a.trajectory(), m);
        var sb = K.state(b.trajectory(), m);
        Vector3 p = sa.position().minus(sb.position());
        Vector3 v = sa.velocity().minus(sb.velocity());
        double acceleration = a.trajectory().bound(lo, hi).orElseThrow().otherAcceleration()
            + b.trajectory().bound(lo, hi).orElseThrow().otherAcceleration();
        double vv = v.dot(v);
        double closest = vv == 0 ? 0 : Math.max(-h, Math.min(h, -p.dot(v) / vv));
        double curve = acceleration * h * h / 2;
        double low = p.plus(v.scale(closest)).norm() - curve;
        double high = Math.max(p.plus(v.scale(-h)).norm(), p.plus(v.scale(h)).norm()) + curve;
        if (high <= threshold - margin || low > threshold + margin) {
            return;
        }
        recurse(a, b, threshold, lo, m, margin, floorHalf, out);
        recurse(a, b, threshold, m, hi, margin, floorHalf, out);
    }
}
