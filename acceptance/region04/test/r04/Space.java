package r04;

import static org.junit.jupiter.api.Assertions.assertTrue;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The astronomy the suite computes for itself: CORE-02's rotation and mapping (§5, §6), states on
 * test orbits, coasting through core's shared {@code Coast} (CORE-14 R5), and conversion between bodies.
 */
public final class Space {
    private Space() {}

    public static final String EARTH = "spacemod:earth";
    public static final String SUN = "spacemod:sun";
    public static final String MOON = "spacemod:moon";
    public static final double R = 7_000_000;
    private static final BodyCatalog CATALOG = new BodyCatalog();

    public static double mu(String body) {
        return CATALOG.body(body).mu();
    }

    /** M: astronomical axes to Minecraft axes. */
    public static double[] m(double[] a) {
        return new double[] {a[0], a[2], -a[1]};
    }

    /** M transposed: Minecraft axes to astronomical axes. */
    public static double[] mt(double[] n) {
        return new double[] {n[0], -n[2], n[1]};
    }

    public static double[] add(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] + b[i];
        }
        return out;
    }

    public static double[] sub(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] - b[i];
        }
        return out;
    }

    public static double[] scale(double[] a, double s) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] * s;
        }
        return out;
    }

    public static double norm(double[] a) {
        double sum = 0;
        for (double v : a) {
            sum += v * v;
        }
        return Math.sqrt(sum);
    }

    public static double distance(double[] a, double[] b) {
        return norm(sub(a, b));
    }

    public static double[] pos(double[] state) {
        return new double[] {state[0], state[1], state[2]};
    }

    public static double[] vel(double[] state) {
        return new double[] {state[3], state[4], state[5]};
    }

    public static double[] state(double[] r, double[] v) {
        return new double[] {r[0], r[1], r[2], v[0], v[1], v[2]};
    }

    /** A circular equatorial orbit of radius R about the Earth, at its +X point. */
    public static double[] base() {
        return new double[] {R, 0, 0, 0, Math.sqrt(mu(EARTH) / R), 0};
    }

    /** The state that lies at a Minecraft offset (blocks) and relative velocity (m/s) from another. */
    public static double[] offset(double[] from, double[] blocks, double[] velocity) {
        return state(add(pos(from), mt(blocks)), add(vel(from), mt(velocity)));
    }

    public static double[] offset(double[] from, double x, double y, double z) {
        return offset(from, new double[] {x, y, z}, new double[3]);
    }

    /** A state on a circular orbit of radius R, at phase angle {@code theta} and inclination i. */
    public static double[] circular(double theta, double inclination) {
        double v = Math.sqrt(mu(EARTH) / R);
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        double ci = Math.cos(inclination);
        double si = Math.sin(inclination);
        return new double[] {R * c, R * s * ci, R * s * si, -v * s, v * c * ci, v * c * si};
    }

    public static double[] six(StateVector s) {
        Vector3 p = s.position();
        Vector3 v = s.velocity();
        return new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
    }

    public static StateVector vector(double[] s) {
        return new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]));
    }

    public static CoastResult coast(String body, long t0, double[] s, long t) {
        return Coast.of(new AstroState(body, t0, vector(s)), mu(body)).at(t);
    }

    /** The coasted state, from core's function. */
    public static double[] at(String body, long t0, double[] s, long t) {
        CoastResult r = coast(body, t0, s, t);
        assertTrue(r instanceof CoastResult.Success, "suite case has no state: " + r);
        return six(((CoastResult.Success) r).state().state());
    }

    /** The same state about another body of the catalog (CORE-02 §3). */
    public static double[] convert(double[] s, String from, String to, long t) {
        if (from.equals(to)) {
            return s;
        }
        if (from.equals(MOON) || to.equals(SUN)) {
            return six(CATALOG.toAncestorFrame(vector(s), from, to, t));
        }
        return six(CATALOG.fromAncestorFrame(vector(s), from, to, t));
    }

    /** Where a state is in a region: A + M (r - r_O), then the velocity M (v - v_O) in blocks/s. */
    public static double[] toNative(Out region, double[] s, String body) {
        long t = region.time();
        double[] origin = region.numbers("origin", 6);
        double[] own = convert(s, body, region.get("body"), t);
        double[] n = add(region.numbers("anchor", 3), m(sub(pos(own), pos(origin))));
        double[] u = m(sub(vel(own), vel(origin)));
        return state(n, u);
    }

    /** The state of a Minecraft position and velocity (blocks/s) in a region, about its body. */
    public static double[] toSpace(Out region, double[] blocks, double[] velocity) {
        double[] origin = region.numbers("origin", 6);
        double[] r = add(pos(origin), mt(sub(blocks, region.numbers("anchor", 3))));
        return state(r, add(vel(origin), mt(velocity)));
    }
}
