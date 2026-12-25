package spacemod.motion;

import java.util.SplittableRandom;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Random supported coasts by family, and instants to look at them (CORE-14 acceptance criterion 1). */
final class CoastCases {
    static final double EARTH = 3.98600435507e14;
    static final double MOON = 4.902800118e12;
    static final double SUN = 1.3271244e20;
    /** μ and mean radius. */
    static final double[][] BODIES = {{EARTH, 6_371_008.8}, {MOON, 1_737_400}, {SUN, 695_700_000}};
    static final long YEAR = 31_557_600_000_000L;
    static final long LIMIT = 1L << 62;

    enum Family {
        CIRCULAR, NEARLY_CIRCULAR, ORDINARY, ELONGATED, VERY_ELONGATED, NEAR_PARABOLIC, PARABOLIC, HYPERBOLIC,
        NEAR_RADIAL, FAST_RADIAL;

        double eccentricity(SplittableRandom g) {
            return switch (this) {
                case CIRCULAR -> 0;
                case NEARLY_CIRCULAR -> logUniform(g, 1e-17, 1e-3);
                case ORDINARY -> 0.72 * g.nextDouble();
                case ELONGATED -> 0.72 + 0.27 * g.nextDouble();
                case VERY_ELONGATED -> 1 - logUniform(g, 1e-12, 1e-2);
                case NEAR_PARABOLIC -> 1 + (g.nextBoolean() ? 1 : -1) * logUniform(g, 1e-16, 1e-9);
                case PARABOLIC, NEAR_RADIAL -> 1;
                case HYPERBOLIC, FAST_RADIAL -> 1 + logUniform(g, 1e-6, 8.99);
            };
        }
    }

    record Case(StateVector start, double mu, double scaleAtPeriapsis) {
        Coast coast(long t) {
            return Coast.of(new AstroState("body", t, start), mu);
        }

        CoastReference reference() {
            return new CoastReference(start, mu);
        }
    }

    private CoastCases() {}

    static double logUniform(SplittableRandom g, double lo, double hi) {
        return lo * Math.pow(hi / lo, g.nextDouble());
    }

    static Vector3 unit(SplittableRandom g) {
        while (true) {
            Vector3 v = new Vector3(2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1);
            double n = v.norm();
            if (n > 0.1 && n < 1) {
                return v.scale(1 / n);
            }
        }
    }

    /** The state at true anomaly {@code nu} on a randomly turned conic. */
    static StateVector conic(SplittableRandom g, double mu, double rp, double e, double nu) {
        Vector3 x = unit(g);
        Vector3 o = unit(g);
        Vector3 y = o.minus(x.scale(x.dot(o)));
        y = y.scale(1 / y.norm());
        double p = rp * (1 + e);
        double r = p / (1 + e * Math.cos(nu));
        double w = Math.sqrt(mu / p);
        return new StateVector(x.scale(r * Math.cos(nu)).plus(y.scale(r * Math.sin(nu))),
                x.scale(-w * Math.sin(nu)).plus(y.scale(w * (e + Math.cos(nu)))));
    }

    /**
     * Almost straight towards or away from the centre, with {@code |r₀|·|v₀|²/μ} from 10 to 10³⁰ and
     * eccentricity {@code e}, or null if rounding the velocity would change that much.
     */
    static StateVector fastRadial(SplittableRandom g, double mu, double r0, double e) {
        double k = logUniform(g, 10, 1e30);
        double speed = Math.sqrt(k * mu / r0);
        // e² - 1 = h²·(|v|² - 2μ/r₀)/μ²
        double across = Math.sqrt((e * e - 1) / (k - 2) / k) * speed;
        if (across > 0.9 * speed) {
            return null;
        }
        double v = Math.sqrt(speed * speed - across * across) * (g.nextBoolean() ? 1 : -1);
        double turn = 2 * Math.PI * g.nextDouble();
        if (k < 1e12 && g.nextBoolean()) {
            Vector3 x = unit(g);
            Vector3 o = unit(g);
            Vector3 y = o.minus(x.scale(x.dot(o)));
            StateVector s = new StateVector(x.scale(r0), x.scale(v).plus(y.scale(across / y.norm())));
            // Rounding x tilts the velocity by up to 1e-16.
            return across > 1e-13 * Math.abs(v) ? s : null;
        }
        // Along an axis, or in a plane with coordinates 3 : 4, nothing is lost to rounding.
        Vector3 x = new Vector3(r0, 0, 0);
        Vector3 w = new Vector3(v, across * Math.cos(turn), across * Math.sin(turn));
        if (g.nextBoolean()) {
            double a = (float) (r0 / 5);
            double b = (float) (v / 5);
            x = new Vector3(3 * a, 4 * a, 0);
            w = new Vector3(3 * b, 4 * b, across);
        }
        return switch (g.nextInt(3)) {
            case 0 -> new StateVector(x, w);
            case 1 -> new StateVector(new Vector3(x.y(), x.z(), x.x()), new Vector3(w.y(), w.z(), w.x()));
            default -> new StateVector(new Vector3(x.z(), x.x(), x.y()), new Vector3(w.z(), w.x(), w.y()));
        };
    }

    /** A supported coast about one of the three bodies, or anywhere in the supported range. */
    static Case random(SplittableRandom g, Family family) {
        while (true) {
            int body = g.nextInt(5);
            double mu = body < 3 ? BODIES[body][0] : logUniform(g, 1e-2, 2e20);
            double e = family.eccentricity(g);
            double nu = (2 * g.nextDouble() - 1) * (e < 1 ? Math.PI : Math.acos(-1 / e)) * 0.99999;
            double r0 = body < 3 ? BODIES[body][1] * logUniform(g, 0.5, 2e4) : logUniform(g, 10, 1.5e13);
            if (!(r0 > 10.001 && r0 < 1.4999e13 && r0 * Math.sqrt(r0 / mu) > 100.001)) {
                continue;
            }
            if (family == Family.FAST_RADIAL) {
                StateVector s = fastRadial(g, mu, r0, Math.min(e, 9.9));
                if (s != null) {
                    return new Case(s, mu, 0);
                }
                continue;
            }
            if (family == Family.NEAR_RADIAL) {
                double escape = Math.sqrt(2 * mu / r0);
                double up = g.nextInt(4) == 0 ? 0 : (2 * g.nextDouble() - 1) * 2 * escape;
                Vector3 x = unit(g);
                StateVector s = new StateVector(x.scale(r0),
                        x.scale(up).plus(unit(g).scale(escape * logUniform(g, 1e-20, 1e-3))));
                if (s.position().cross(s.velocity()).norm() > 0) {
                    return new Case(s, mu, 0);
                }
                continue;
            }
            if (family == Family.PARABOLIC) {
                // |r₀| and |v₀|² = 2μ/|r₀| exact: |r₀| = 2^k·5 from a 3-4-5 triangle, |v₀| a power of two.
                double k = Math.scalb(1.0, Math.getExponent(r0));
                double w = Math.scalb(1.0, Math.getExponent(Math.sqrt(2 * mu / (5 * k))));
                double exactMu = w * w * 5 * k / 2;
                if (!(5 * k < 1.4999e13 && exactMu > 0.01001 && exactMu < 1.9999e20 && 5 * k * Math.sqrt(5 * k / exactMu) > 100.001)) {
                    continue;
                }
                StateVector s = new StateVector(new Vector3(3 * k, 4 * k, 0),
                        g.nextBoolean() ? new Vector3(0, w, 0) : new Vector3(-w, 0, 0));
                double cos = s.position().dot(s.velocity()) / (5 * k * w);
                double rp = 5 * k * (1 - cos * cos);
                return new Case(s, exactMu, Math.sqrt(rp * rp * rp / exactMu));
            }
            double rp = r0 * (1 + e * Math.cos(nu)) / (1 + e);
            if (body < 3 && rp < 0.5 * BODIES[body][1]) {
                continue;
            }
            return new Case(conic(g, mu, rp, e, nu), mu, Math.sqrt(rp * rp * rp / mu));
        }
    }

    /**
     * An elapsed time: near one of the spec's spans, anywhere, or close to a periapsis passage or half a
     * period from one.
     */
    static long elapsed(SplittableRandom g, Case c) {
        if (c.scaleAtPeriapsis == 0 && g.nextInt(4) != 0) {
            // While it crosses its first distance to the centre, or right at the start.
            double crossing = c.start.position().norm() / Math.max(1e-3, c.start.velocity().norm());
            double seconds = crossing * (g.nextBoolean() ? 1.01 * g.nextDouble() : logUniform(g, 1e-12, 10));
            long t = (long) Math.min(LIMIT, Math.max(1, seconds * 1e6));
            return g.nextInt(3) == 0 ? -t : t;
        }
        long t = switch (g.nextInt(7)) {
            case 0 -> YEAR;
            case 1 -> 100 * YEAR;
            case 2 -> 1000 * YEAR;
            case 3 -> 100_000 * YEAR;
            case 4 -> LIMIT;
            case 5 -> g.nextLong(LIMIT);
            default -> (long) logUniform(g, 1, LIMIT);
        } - g.nextLong(1000);
        t = Math.max(1, t);
        if (c.scaleAtPeriapsis > 0 && g.nextBoolean()) {
            CoastTimes times = CoastTimes.of(c.start, c.mu);
            double near = c.scaleAtPeriapsis * logUniform(g, 1e-3, 1e3) * (g.nextBoolean() ? 1 : -1);
            double at = times.nearest(t / 1e6, g.nextInt(4) == 0) + near;
            if (at >= 1e-6 && at < LIMIT / 1e6) {
                t = (long) (at * 1e6);
            }
        }
        return g.nextInt(4) == 0 ? -t : t;
    }

    /** Rough times of periapsis passages, good enough to aim at one. */
    private record CoastTimes(double first, double period) {
        static CoastTimes of(StateVector s, double mu) {
            spacemod.orbit.PreparedCoast p = new spacemod.orbit.PreparedCoast(s, mu);
            return new CoastTimes(p.apsis(0, 0) / 1e6,
                    p.elliptic() ? (p.apsis(0, 2) - p.apsis(0, 0)) / 1e6 : Double.NaN);
        }

        double nearest(double t, boolean half) {
            if (!(period > 0)) {
                return first;
            }
            return first + (Math.rint((t - first) / period) + (half ? 0.5 : 0)) * period;
        }
    }
}
