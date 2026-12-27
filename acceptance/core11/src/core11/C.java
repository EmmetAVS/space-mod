package core11;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Shared constants, vector helpers, orbit construction and reporting. */
final class C {
    private C() {}

    static final double EPS = 0x1p-53;
    static final double K = 2048;
    static final long HOP = 2_592_000_000_000L;
    static final long S = 1_000_000L;
    static final long DAY = 86_400 * S;

    static final double SUN = 1.3271244e20;
    static final double EARTH = 3.98600435507e14;
    static final double MOON = 4.902800118e12;
    static final double R_SUN = 695_700_000;
    static final double R_EARTH = 6_371_008.8;
    static final double R_MOON = 1_737_400;

    record Body(String id, double mu, double radius) {
        double minDistance() {
            return radius / 2;
        }
    }

    static final Body SUN_BODY = new Body(BodyCatalog.SUN, SUN, R_SUN);
    static final Body EARTH_BODY = new Body(BodyCatalog.EARTH, EARTH, R_EARTH);
    static final Body MOON_BODY = new Body(BodyCatalog.MOON, MOON, R_MOON);

    static long seed() {
        return Long.parseLong(System.getProperty("core11.seed", "11"));
    }

    static Random rng(String name) {
        return new Random(seed() * 1_000_003L + name.hashCode());
    }

    static double logUniform(Random g, double lo, double hi) {
        return Math.exp(Math.log(lo) + g.nextDouble() * (Math.log(hi) - Math.log(lo)));
    }

    static long logMicros(Random g, long lo, long hi) {
        return Math.min(hi, Math.max(lo, (long) logUniform(g, lo, hi)));
    }

    // Vectors.

    static double[] a(double x, double y, double z) {
        return new double[] {x, y, z};
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double norm(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    static double[] cross(double[] a, double[] b) {
        return a(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    static Vector3 vec(double[] a) {
        return new Vector3(a[0], a[1], a[2]);
    }

    static double[] arr(Vector3 v) {
        return a(v.x(), v.y(), v.z());
    }

    static StateVector state(double[] r, double[] v) {
        return new StateVector(vec(r), vec(v));
    }

    /** Position and velocity as six numbers. */
    static double[] six(StateVector s) {
        return new double[] {s.position().x(), s.position().y(), s.position().z(),
            s.velocity().x(), s.velocity().y(), s.velocity().z()};
    }

    static double[] pos(double[] six) {
        return a(six[0], six[1], six[2]);
    }

    static double[] vel(double[] six) {
        return a(six[3], six[4], six[5]);
    }

    static double radius(double[] six) {
        return Math.sqrt(six[0] * six[0] + six[1] * six[1] + six[2] * six[2]);
    }

    static void assertSameBits(StateVector expected, StateVector actual, String what) {
        double[] e = six(expected);
        double[] g = six(actual);
        for (int i = 0; i < 6; i++) {
            if (Double.doubleToLongBits(e[i]) != Double.doubleToLongBits(g[i])) {
                Assertions.fail(what + ": component " + i + " differs, expected " + expected + " but was " + actual);
            }
        }
    }

    static PropagationResult kepler(StateVector s, double mu, double seconds) {
        return new KeplerPropagator().propagate(s, mu, seconds);
    }

    /** True if micros / 10^6 is exactly representable as a double. */
    static boolean exactDuration(long micros) {
        return new BigDecimal(micros / 1e6).movePointRight(6).compareTo(BigDecimal.valueOf(micros)) == 0;
    }

    /** Exact test of |end| >= 0.3 |start|. */
    static boolean endsAtLeast03(double[] start, double[] end) {
        BigDecimal s = BigDecimal.ZERO;
        BigDecimal e = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            s = s.add(new BigDecimal(start[i]).multiply(new BigDecimal(start[i])));
            e = e.add(new BigDecimal(end[i]).multiply(new BigDecimal(end[i])));
        }
        return e.multiply(BigDecimal.valueOf(100)).compareTo(s.multiply(BigDecimal.valueOf(9))) >= 0;
    }

    /**
     * True where CORE-13 R3 keeps the bits of this suite's earlier propagator: an ellipse of
     * eccentricity at most 0.59 about a catalog body whose span starts and ends at least R/2 from
     * the centre, and ends at 0.3 |r0| or more. Closer ends keep the bits of CORE-11's own result,
     * which CORE-13's suite checks. Ends within a millionth of R/2 are left undecided and give false.
     */
    static boolean keptByCore13(double[] start, double[] v, double[] end, double mu) {
        double radius = mu == EARTH ? R_EARTH : mu == MOON ? R_MOON : mu == SUN ? R_SUN : Double.NaN;
        double least = radius / 2 * (1 + 1e-6);
        if (!(norm(start) >= least && norm(end) >= least && endsAtLeast03(start, end))) {
            return false;
        }
        Elements el = elements(start, v, mu);
        return el.alpha() > 0 && el.eccentricity() <= 0.59 - 1e-15;
    }

    // Orbits.

    /** Elements of the conic through a state. {@code period} is +infinity unless elliptic. */
    record Elements(double periapsis, double eccentricity, double period, double alpha) {}

    static Elements elements(double[] r, double[] v, double mu) {
        MathContext mc = new MathContext(50);
        BigDecimal[] rb = new BigDecimal[3];
        BigDecimal[] vb = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            rb[i] = new BigDecimal(r[i]);
            vb[i] = new BigDecimal(v[i]);
        }
        BigDecimal r2 = BigDecimal.ZERO;
        BigDecimal v2 = BigDecimal.ZERO;
        BigDecimal h2 = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            int k = (i + 2) % 3;
            BigDecimal h = rb[j].multiply(vb[k]).subtract(rb[k].multiply(vb[j]));
            h2 = h2.add(h.multiply(h));
            r2 = r2.add(rb[i].multiply(rb[i]));
            v2 = v2.add(vb[i].multiply(vb[i]));
        }
        BigDecimal m = new BigDecimal(mu);
        BigDecimal alpha = BigDecimal.valueOf(2).divide(r2.sqrt(mc), mc).subtract(v2.divide(m, mc));
        BigDecimal p = h2.divide(m, mc);
        BigDecimal e2 = BigDecimal.ONE.subtract(p.multiply(alpha));
        double e = e2.signum() <= 0 ? 0 : e2.sqrt(mc).doubleValue();
        double al = alpha.doubleValue();
        double period = al > 0 ? 2 * Math.PI / Math.sqrt(mu * al * al * al) : Double.POSITIVE_INFINITY;
        return new Elements(p.doubleValue() / (1 + e), e, period, al);
    }

    /** A random proper rotation applied to two in-plane basis vectors. */
    static double[][] basis(Random g) {
        double[] x;
        double[] y;
        while (true) {
            x = a(g.nextGaussian(), g.nextGaussian(), g.nextGaussian());
            y = a(g.nextGaussian(), g.nextGaussian(), g.nextGaussian());
            double nx = norm(x);
            x = a(x[0] / nx, x[1] / nx, x[2] / nx);
            double d = dot(x, y);
            y = a(y[0] - d * x[0], y[1] - d * x[1], y[2] - d * x[2]);
            double ny = norm(y);
            if (ny > 0.1) {
                return new double[][] {x, a(y[0] / ny, y[1] / ny, y[2] / ny)};
            }
        }
    }

    /** State at periapsis distance q with eccentricity e, randomly oriented: six numbers. */
    static double[] periapsisState(Random g, double mu, double q, double e) {
        double[][] b = basis(g);
        double speed = Math.sqrt(mu * (1 + e) / q);
        return new double[] {q * b[0][0], q * b[0][1], q * b[0][2],
            speed * b[1][0], speed * b[1][1], speed * b[1][2]};
    }

    /** The exact state at {@code seconds} from {@code from}, rounded to doubles. */
    static double[] move(double[] from, double mu, double seconds) {
        return Ref.propagate(pos(from), vel(from), mu, DD.of(seconds)).doubles();
    }

    /**
     * Seconds from periapsis until the distance first reaches {@code radius}, or NaN if the orbit
     * never does.
     */
    static double timeToRadius(double[] peri, double mu, double radius) {
        Elements el = elements(pos(peri), vel(peri), mu);
        double hi = 1;
        double limit = el.period() / 2;
        if (el.alpha() > 0 && (2 / el.alpha() - el.periapsis()) < radius) {
            return Double.NaN;
        }
        while (hi < limit && Ref.at(pos(peri), vel(peri), mu, hi).radius() < radius) {
            hi *= 2;
        }
        hi = Math.min(hi, limit);
        double lo = 0;
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            if (Ref.at(pos(peri), vel(peri), mu, mid).radius() < radius) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return hi;
    }

    // Reporting.

    static void report(String file, String text) {
        try {
            Path dir = Path.of(System.getProperty("core11.reportDir", "build/reports/core11"));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file), text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Collects violations so that one test reports several, with their count. */
    static final class Failures {
        private final List<String> first = new ArrayList<>();
        private int count;

        synchronized void add(String message) {
            if (first.size() < 8) {
                first.add(message);
            }
            count++;
        }

        boolean isEmpty() {
            return count == 0;
        }

        void check(String what) {
            if (count > 0) {
                Assertions.fail(what + ": " + count + " violations, first " + first.size() + ":\n  "
                    + String.join("\n  ", first));
            }
        }
    }
}
