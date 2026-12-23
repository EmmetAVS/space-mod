package core07;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import spacemod.bodies.BodyCatalog;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** Constants and builders shared by the CORE-07 suite. */
final class K {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final String SUN = BodyCatalog.SUN;
    static final String EARTH = BodyCatalog.EARTH;
    static final String MOON = BodyCatalog.MOON;
    static final double MU_SUN = CATALOG.body(SUN).mu();
    static final double MU_EARTH = CATALOG.body(EARTH).mu();
    static final double MU_MOON = CATALOG.body(MOON).mu();
    static final double R_EARTH = CATALOG.body(EARTH).radius();
    static final double R_MOON = CATALOG.body(MOON).radius();
    static final double ATMOSPHERE = R_EARTH + CATALOG.body(EARTH).atmosphereLimit();
    static final double EPS = 0x1p-53;

    static final long S = 1_000_000L;
    static final long DAY = 86_400L * S;
    static final long HOP = 2_592_000_000_000L;

    private static final AtomicLong IDS = new AtomicLong();

    private K() {}

    /** Ids whose text order is the order of {@code n}. */
    static UUID uuid(long n) {
        return new UUID(0x1111_1111_1111_4111L, 0x8000_0000_0000_0000L | n);
    }

    static UUID nextUuid() {
        return uuid(1000 + IDS.incrementAndGet());
    }

    static Subject object(long n, Trajectory t) {
        return Subject.object(uuid(n), t);
    }

    static Subject centre(String body) {
        return Subject.body(CATALOG, body);
    }

    static EventSearch search() {
        return new EventSearch(CATALOG, new EventSearch.Limits(30_000_000L));
    }

    static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    static StateVector sv(double x, double y, double z, double vx, double vy, double vz) {
        return new StateVector(v(x, y, z), v(vx, vy, vz));
    }

    static StateVector propagate(StateVector s, double mu, double seconds) {
        PropagationResult r = new KeplerPropagator().propagate(s, mu, seconds);
        if (r instanceof PropagationResult.Success ok) {
            return ok.state();
        }
        throw new AssertionError("suite setup: propagation failed: " + r);
    }

    static KeplerCoast coast(String body, long t0, StateVector s) {
        return new KeplerCoast(CATALOG, new AstroState(body, t0, s), false);
    }

    /** A coast anchored at {@code anchorTime} that is in state {@code at} at instant {@code when}. */
    static KeplerCoast coastThrough(String body, long anchorTime, long when, StateVector at) {
        double mu = CATALOG.body(body).mu();
        return coast(body, anchorTime, propagate(at, mu, (anchorTime - when) / 1e6));
    }

    /** A Keplerian state from elements; angles in radians, {@code nu} the true anomaly. */
    static StateVector elements(double mu, double a, double e, double nu, double incl, double raan,
                                double argp) {
        double p = a * (1 - e * e);
        double r = p / (1 + e * Math.cos(nu));
        double s = Math.sqrt(mu / p);
        double[] pos = {r * Math.cos(nu), r * Math.sin(nu), 0};
        double[] vel = {-s * Math.sin(nu), s * (e + Math.cos(nu)), 0};
        double[] rp = rotate(pos, incl, raan, argp);
        double[] rv = rotate(vel, incl, raan, argp);
        return sv(rp[0], rp[1], rp[2], rv[0], rv[1], rv[2]);
    }

    private static double[] rotate(double[] x, double incl, double raan, double argp) {
        double x1 = Math.cos(argp) * x[0] - Math.sin(argp) * x[1];
        double y1 = Math.sin(argp) * x[0] + Math.cos(argp) * x[1];
        double y2 = Math.cos(incl) * y1;
        double z2 = Math.sin(incl) * y1;
        return new double[] {
            Math.cos(raan) * x1 - Math.sin(raan) * y2,
            Math.sin(raan) * x1 + Math.cos(raan) * y2,
            z2};
    }

    static TrajectoryResult.Success ok(Trajectory t, long instant) {
        TrajectoryResult r = t.at(instant);
        if (r instanceof TrajectoryResult.Success s) {
            return s;
        }
        throw new AssertionError("expected a state at " + instant + " but got " + r);
    }

    static boolean fails(Trajectory t, long instant) {
        return t.at(instant) instanceof TrajectoryResult.Failure;
    }

    static StateVector state(Trajectory t, long instant) {
        return ok(t, instant).state().state();
    }

    /** First instant in (lo, hi] at which {@code at} fails, given that it succeeds at lo and fails at hi. */
    static long firstFailure(Trajectory t, long lo, long hi) {
        while (hi - lo > 1) {
            long m = lo + (hi - lo) / 2;
            if (fails(t, m)) {
                hi = m;
            } else {
                lo = m;
            }
        }
        return hi;
    }

    static <T> List<T> list(Iterable<T> it) {
        List<T> out = new ArrayList<>();
        it.forEach(out::add);
        return out;
    }
}
