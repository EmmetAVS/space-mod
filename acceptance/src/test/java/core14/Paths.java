package core14;

import java.util.List;
import java.util.Random;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The paths and instants of acceptance criterion 1, drawn from seeds, and calls to the engine. */
final class Paths {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final String[] BODIES = {BodyCatalog.SUN, BodyCatalog.EARTH, BodyCatalog.MOON};
    /** The last group stands for bodies that are not in the catalog. */
    static final String[] GROUPS = {"Sun", "Earth", "Moon", "other"};

    static final long LIMIT = 1L << 62;
    static final long YEAR = 31_557_600_000_000L;
    static final long DAY = 86_400_000_000L;
    static final long HOP = 30 * DAY;

    /** Eccentricity ranges, by the exact eccentricity of the doubles drawn. */
    enum Family {
        CIRCULAR("circular and nearly", 0, 1e-3),
        ORDINARY("ordinary, to 0.72", 1e-3, 0.72),
        ELONGATED("0.72 to 0.99", 0.72, 0.99),
        VERY_ELONGATED("0.99 to 1 - 1e-12", 0.99, 1),
        PARABOLIC("within 1e-9 of 1, and exactly 1", 1 - 1e-9, 1 + 1e-9),
        HYPERBOLIC("1 to 10", 1 + 1e-9, 10),
        NEAR_RADIAL("near-radial", 0.9, 10);

        final String text;
        final double least;
        final double most;

        Family(String text, double least, double most) {
            this.text = text;
            this.least = least;
            this.most = most;
        }

        boolean holds(Orbit o) {
            double e = o.e.value();
            return e >= least && e <= most && (this != NEAR_RADIAL || o.q.div(o.r0).value() < 1e-2)
                && (this != VERY_ELONGATED || Big.ONE.sub(o.e).value() >= 1e-12);
        }
    }

    private Paths() {}

    static Random rng(String name, long i) {
        long seed = Long.getLong("core14.seed", 14);
        return new Random(seed * 1_000_003 + name.hashCode() * 31L + i * 7_919L);
    }

    static int count(int n) {
        return (int) Math.max(1, n * Double.parseDouble(System.getProperty("core14.effort", "0.1")));
    }

    static double log(Random g, double lo, double hi) {
        return Math.min(hi, Math.max(lo, lo * Math.exp(g.nextDouble() * Math.log(hi / lo))));
    }

    static double mu(int group) {
        return CATALOG.body(BODIES[group]).mu();
    }

    static double radius(int group) {
        return CATALOG.body(BODIES[group]).radius();
    }

    static double[] unit(Random g) {
        double x = g.nextGaussian();
        double y = g.nextGaussian();
        double z = g.nextGaussian();
        double n = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / n, y / n, z / n};
    }

    /**
     * The doubles nearest a state at distance {@code r} on a conic of periapsis {@code q}, moving in
     * or out ({@code sign}), in a random plane or (one time in four) along the axes. {@code f} is
     * 1 - e, kept apart so that it can be tiny. Null if the conic does not reach {@code r}.
     */
    static double[] state(Random g, double mu, double r, double q, double f, int sign) {
        double e = 1 - f;
        if (!(r >= q)) {
            return null;
        }
        // v^2 = mu (2/r - (1-e)/q), and the transverse part is h/r with h^2 = mu q (1+e).
        double v2 = mu * (2 / r - f / q);
        double vt = Math.sqrt(mu * q * (1 + e)) / r;
        double vr2 = v2 - vt * vt;
        if (!(v2 > 0)) {
            return null;
        }
        if (vr2 < 0) {
            if (vr2 < -1e-9 * v2) {
                return null;
            }
            vr2 = 0;
        }
        double vr = sign * Math.sqrt(vr2);
        if (g.nextInt(4) == 0) {
            return new double[] {r, 0, 0, vr, vt, 0};
        }
        double[] a = unit(g);
        double[] b = unit(g);
        double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        double n = 0;
        for (int i = 0; i < 3; i++) {
            b[i] -= d * a[i];
            n += b[i] * b[i];
        }
        n = Math.sqrt(n);
        double[] s = new double[6];
        for (int i = 0; i < 3; i++) {
            s[i] = r * a[i];
            s[i + 3] = vr * a[i] + vt * b[i] / n;
        }
        return s;
    }

    /** An exactly parabolic state: |r| is a whole number of units, and mu = v^2 |r| / 2 has no rounding. */
    private static Orbit parabola(Random g) {
        int[][] triples = {{3, 4, 0, 5}, {5, 12, 0, 13}, {2, 3, 6, 7}, {1, 4, 8, 9}, {8, 15, 0, 17}, {1, 0, 0, 1}};
        int[] w = triples[g.nextInt(triples.length)];
        double unit = Math.scalb(1 + g.nextInt(1000), g.nextInt(30));
        double speed = Math.scalb(1.0, g.nextInt(20) - 14);
        int[] v = {g.nextInt(999) - 499, g.nextInt(999) - 499, g.nextInt(999) - 499};
        double v2 = (double) v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
        if (v2 == 0) {
            return null;
        }
        double mu = v2 * speed * speed * (w[3] * unit) / 2;
        Orbit o = new Orbit(new double[] {w[0] * unit, w[1] * unit, w[2] * unit, v[0] * speed, v[1] * speed,
            v[2] * speed}, mu);
        if (o.alpha.signum() != 0) {
            throw new IllegalStateException("suite defect: not a parabola");
        }
        return o;
    }

    /** A supported coast of a family, or null if this draw gave none. */
    static Orbit draw(Random g, int group, Family family) {
        if (family == Family.PARABOLIC && group == 3 && g.nextInt(3) == 0) {
            Orbit o = parabola(g);
            return o != null && !o.radial && o.supported(1e-9) == 1 ? o : null;
        }
        double mu = group < 3 ? mu(group) : log(g, 1e-2, 2e20);
        double least = Math.max(10, Math.cbrt(1e4 * mu)) * 1.0001;
        double most = 1.5e13 * 0.9999;
        // Half the coasts about a catalog body are where craft are: up to a thousand radii.
        double r = group < 3 && g.nextBoolean() ? log(g, least, 1000 * radius(group)) : log(g, least, most);
        double f = switch (family) {
            case CIRCULAR -> g.nextInt(5) == 0 ? 0 : log(g, 1e-17, 1e-3);
            case ORDINARY -> 1e-3 + 0.719 * g.nextDouble();
            case ELONGATED -> 0.72 + 0.27 * g.nextDouble();
            case VERY_ELONGATED -> 1 - log(g, 1e-12, 1e-2);
            default -> 0;
        };
        f = switch (family) {
            case CIRCULAR, ORDINARY, ELONGATED -> 1 - f;
            case VERY_ELONGATED -> log(g, 1.01e-12, 0.99e-2);
            case PARABOLIC -> g.nextInt(6) == 0 ? 0 : (g.nextBoolean() ? 1 : -1) * log(g, 1e-17, 0.9e-9);
            case HYPERBOLIC -> g.nextBoolean() ? -log(g, 1.1e-9, 1) : -9 * g.nextDouble() * 0.9999;
            case NEAR_RADIAL -> switch (g.nextInt(3)) {
                case 0 -> log(g, 1e-6, 0.1);
                case 1 -> (g.nextBoolean() ? 1 : -1) * log(g, 1e-14, 1e-6);
                default -> -log(g, 1e-6, 8.9);
            };
        };
        double ratio;               // r / q
        if (family == Family.NEAR_RADIAL) {
            // Up to paths so straight that the angular momentum is lost in the rounding of a double.
            ratio = log(g, 101, g.nextInt(4) == 0 ? 1e18 : 0.999e6);
        } else if (f > 0) {
            double top = (2 - f) / f;                           // apoapsis / periapsis
            ratio = switch (g.nextInt(4)) {
                case 0 -> 1 + (top - 1) * g.nextDouble();
                case 1 -> Math.max(1, top * (1 - log(g, 1e-12, 0.5)));
                default -> log(g, 1, Math.min(top, 1e5));
            };
        } else {
            ratio = g.nextInt(4) == 0 ? 1 + log(g, 1e-12, 1) : log(g, 1, 1e5);
        }
        double[] s = state(g, mu, r, r / ratio, f, g.nextBoolean() ? 1 : -1);
        if (s == null) {
            return null;
        }
        Orbit o = new Orbit(s, mu);
        return o.supported(1e-9) == 1 && family.holds(o) ? o : null;
    }

    static final long[] MARKS = {YEAR, 100 * YEAR, 1000 * YEAR, 100_000 * YEAR, LIMIT};

    /** An elapsed time in microseconds, at most the clock limit in either direction. */
    static long elapsed(Random g, Orbit o) {
        int sign = g.nextInt(3) == 0 ? -1 : 1;
        double span = switch (g.nextInt(4)) {
            case 0 -> MARKS[g.nextInt(MARKS.length)];
            case 1 -> g.nextDouble() * LIMIT;
            default -> log(g, 1, LIMIT);
        };
        long t = sign * (long) Math.min(span, LIMIT);
        int kind = g.nextInt(8);
        if (kind < 3 || o.period == null && o.periapsis(0).abs().value() * 1e6 > 0.9 * LIMIT) {
            return t;
        }
        // Near a passage, or half a period from one or from the anchor.
        double turns = o.period == null ? 0 : Math.rint(t / 1e6 / o.period.value());
        if (Math.abs(turns) > 9e15) {
            return t;
        }
        Big at = o.periapsis((long) turns);
        if (o.period != null && kind == 6) {
            at = at.add(o.period.shift(-1));
        } else if (o.period != null && kind == 7) {
            at = o.period.mul((long) turns).add(o.period.shift(-g.nextInt(2)));
        }
        double scale = Orbit.timeScale(kind < 6 ? o.q.value() : o.r0.value(), o.mu) * 1e6;
        double offset = (g.nextBoolean() ? 1 : -1) * log(g, 1, Math.max(10, 100 * scale));
        Big micros = at.mul(1_000_000).add(Big.of(offset));
        return micros.abs().compareTo(Big.of(LIMIT)) <= 0 ? micros.rint().longValueExact() : t;
    }

    static AstroState anchor(String body, long t, double[] s) {
        return new AstroState(body, t,
            new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5])));
    }

    static Coast coast(Orbit o, long t0) {
        return Coast.of(anchor("spacemod:body", t0, o.s), o.mu);
    }

    static double[] six(StateVector s) {
        return new double[] {s.position().x(), s.position().y(), s.position().z(), s.velocity().x(),
            s.velocity().y(), s.velocity().z()};
    }

    /** The result for comparison bit for bit; failures by reason. */
    static List<Object> bits(CoastResult r) {
        if (r instanceof CoastResult.Failure f) {
            return List.of(f.reason());
        }
        var s = (CoastResult.Success) r;
        double[] x = six(s.state().state());
        return List.of(s.state().body(), s.state().t(), Double.doubleToRawLongBits(x[0]),
            Double.doubleToRawLongBits(x[1]), Double.doubleToRawLongBits(x[2]), Double.doubleToRawLongBits(x[3]),
            Double.doubleToRawLongBits(x[4]), Double.doubleToRawLongBits(x[5]), s.accuracyGuaranteed());
    }

    static String describe(Orbit o) {
        return "mu=" + o.mu + " state=" + java.util.Arrays.toString(o.s) + " (e=" + o.e + ", q=" + o.q + " m)";
    }
}
