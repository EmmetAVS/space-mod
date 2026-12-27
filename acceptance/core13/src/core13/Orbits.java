package core13;

import java.util.Random;

/** Seeded states and spans. A state is six numbers. */
final class Orbits {
    private Orbits() {}

    static final double DAYS30 = 2_592_000;
    static final double[] MU = {1.3271244e20, 3.98600435507e14, 4.902800118e12};
    static final double[] R = {695_700_000, 6_371_008.8, 1_737_400};

    /** One propagation input. */
    record Span(double[] s, double mu, double dt) {
        String describe() {
            return "mu=" + mu + " r0=[" + s[0] + ", " + s[1] + ", " + s[2] + "] v0=[" + s[3] + ", " + s[4] + ", "
                + s[5] + "] dt=" + dt;
        }

        /** A line for {@code generate.py --confirm}. */
        String line(double[] out) {
            var b = new StringBuilder().append(mu);
            for (double x : s) {
                b.append(' ').append(x);
            }
            b.append(' ').append(dt);
            for (double x : out) {
                b.append(' ').append(x);
            }
            return b.toString();
        }
    }

    static Random rng(String name, long n) {
        long seed = Long.getLong("core13.seed", 13);
        return new Random(seed * 1_000_003 + name.hashCode() * 31L + n * 7_919_317L);
    }

    static double log(Random g, double lo, double hi) {
        return lo * Math.exp(g.nextDouble() * Math.log(hi / lo));
    }

    static double norm(double[] s, int from) {
        return Math.sqrt(s[from] * s[from] + s[from + 1] * s[from + 1] + s[from + 2] * s[from + 2]);
    }

    /** CORE-01's supported range, with the eccentricity from the exact state. */
    static boolean supported(double[] s, double mu, double dt) {
        double r = norm(s, 0);
        if (!(mu >= 1e-2 && mu <= 2e20 && r >= 10 && r <= 1.5e13 && Math.abs(dt) <= DAYS30 && dt != 0)) {
            return false;
        }
        Ref.Conic c = Ref.conic(s, mu);
        return c.e() <= 10 && c.q().hi() > 0;
    }

    /** The state at distance {@code r0}, true anomaly {@code nu}, in a random plane. */
    static double[] state(Random g, double mu, double r0, double e, double nu) {
        double p = r0 * (1 + e * Math.cos(nu));
        double k = Math.sqrt(mu / p);
        return place(g, r0 * Math.cos(nu), r0 * Math.sin(nu), -k * Math.sin(nu), k * (e + Math.cos(nu)));
    }

    /** The state at distance {@code ratio} times periapsis {@code q}, inbound or outbound. */
    static double[] fromPeriapsis(Random g, double mu, double q, double e, double ratio, boolean inbound) {
        double r0 = q * ratio;
        double p = q * (1 + e);
        double cos = (p / r0 - 1) / e;
        if (!(cos >= -1 && cos <= 1)) {
            return null;
        }
        // 1 - cos without cancellation near periapsis.
        double less = (1 + e) * (ratio - 1) / (ratio * e);
        double sin = Math.sqrt(Math.max(0, less * (2 - less))) * (inbound ? -1 : 1);
        double k = Math.sqrt(mu / p);
        return place(g, r0 * cos, r0 * sin, -k * sin, k * (e + cos));
    }

    private static double[] place(Random g, double x, double y, double vx, double vy) {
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
            b[i] /= n;
            s[i] = x * a[i] + y * b[i];
            s[i + 3] = vx * a[i] + vy * b[i];
        }
        return s;
    }

    private static double[] unit(Random g) {
        double x = g.nextGaussian();
        double y = g.nextGaussian();
        double z = g.nextGaussian();
        double n = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / n, y / n, z / n};
    }

    static double eccentricity(Random g) {
        return switch (g.nextInt(7)) {
            case 0 -> log(g, 1e-8, 1e-1);
            case 1 -> g.nextDouble();
            case 2 -> 1 - log(g, 1e-14, 1e-1);
            case 3 -> 1 + log(g, 1e-14, 1e-1);
            case 4 -> 1 + g.nextDouble();
            default -> 1 + log(g, 1e-6, 8.99);
        };
    }

    /** Families for R2. Returns null when the draw leaves the supported range. */
    static Span draw(Random g, String family) {
        boolean corner = family.equals("corner") || !family.equals("range") && g.nextBoolean();
        double mu = corner ? log(g, 1e18, 2e20) : log(g, 1e-2, 2e20);
        double r0 = corner ? log(g, 10, 1000) : log(g, 10, 1.5e13);
        double e = switch (family) {
            case "flyby" -> 1 + log(g, 1e-9, 8.99);
            case "revolutions" -> g.nextBoolean() ? g.nextDouble() : 1 - log(g, 1e-8, 0.5);
            case "bound" -> 1 - log(g, 1e-15, 1e-3);
            default -> eccentricity(g);
        };
        double ratio = switch (g.nextInt(4)) {
            case 0 -> 1 + log(g, 1e-12, 1);
            case 1 -> 1;
            default -> 1 + log(g, 1e-2, 9e5);
        };
        double[] s = fromPeriapsis(g, mu, r0 / ratio, e, ratio, g.nextInt(3) > 0);
        if (s == null) {
            if (e >= 1) {
                return null;
            }
            s = state(g, mu, r0, e, (g.nextDouble() - 0.5) * 2 * Math.PI);
        }
        double unit = Math.sqrt(r0 * r0 * r0 / mu);
        double dt = switch (g.nextInt(4)) {
            case 0 -> g.nextDouble() * DAYS30;
            case 1 -> log(g, 1e-3, DAYS30);
            case 2 -> Math.min(unit * log(g, 1e-3, 1e3), DAYS30);
            default -> log(g, Math.min(unit, 1e6), DAYS30);
        };
        Span span = new Span(s, mu, g.nextInt(5) > 0 ? dt : -dt);
        return supported(s, mu, span.dt) ? span : null;
    }
}
