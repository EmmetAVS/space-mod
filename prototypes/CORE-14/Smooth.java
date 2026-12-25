package spacemod.orbit;

import java.util.SplittableRandom;
import java.util.stream.LongStream;

/** CORE-11's S1 and S2 for the prototype, in units of u x distance (2048 allowed), and what the hops read. */
final class Smooth {
    static final double U = 0x1p-53;
    static final long[] DELTAS = {1, 2, 5, 30, 300, 3000, 100_000, 10_000_000, 600_000_000L, 40_000_000_000L, 5_000_000_000_000L};

    public static void main(String[] args) {
        long n = Long.parseLong(args[0]);
        String[] body = {"Earth", "Moon", "Sun"};
        double[] mu = {Orbits.EARTH, Orbits.MOON, Orbits.SUN};
        double[] radius = {Orbits.R_EARTH, Orbits.R_MOON, Orbits.R_SUN};
        for (int b = 0; b < 3; b++) {
            for (int kind = 0; kind < Sweep.NAMES.length; kind++) {
                final int bb = b;
                final int k = kind;
                double[] w = LongStream.range(0, n).parallel().mapToObj(i -> {
                    SplittableRandom g = new SplittableRandom(i * 7919 + k * 31 + bb);
                    double e = Sweep.ecc(g, k);
                    double rp = radius[bb] * Orbits.logUniform(g, g.nextBoolean() ? 0.5 : 1e-3, bb == 2 ? 2000 : 200);
                    double nu = (2 * g.nextDouble() - 1) * (e < 1 ? Math.PI : Math.acos(-1 / e)) * 0.99999;
                    StateVector s = Orbits.conic(g, mu[bb], rp, e, nu);
                    double[] out = new double[3];
                    if (!(s.position().norm() < 1.5e13)) {
                        return out;
                    }
                    LongCoast c = new LongCoast(s, mu[bb]);
                    for (int j = 0; j < 12; j++) {
                        long t = j < 2 ? j + g.nextLong(3) : (long) Orbits.logUniform(g, 10, 4.6e18);
                        if (c.period != null && j % 2 == 0 && j > 2) {
                            // Round the half-period switch (j % 4 == 0) or a periapsis passage.
                            double p = c.period.hi();
                            double q = Math.rint(t / 1e6 / p) + (j % 4 == 0 ? 0.5 : 0);
                            DD x = c.period.times(DD.of(q)).minus(c.start);
                            t = (long) (x.hi() * 1e6) + g.nextLong(5) - 2 + (g.nextBoolean() ? 0 : (long) (1e6 * p * 1e-3 * g.nextDouble()));
                        }
                        if (t < 1 || t > 4_700_000_000_000_000_000L) {
                            continue;
                        }
                        StateVector h = c.at(t);
                        StateVector a = c.at(t + 1);
                        StateVector z = c.at(t - 1);
                        if (h == null || a == null || z == null) {
                            continue;
                        }
                        double d = h.position().norm();
                        double floor = radius[bb] / 2;
                        if (d < floor || a.position().norm() < floor || z.position().norm() < floor) {
                            continue;
                        }
                        out[2]++;
                        out[0] = Math.max(out[0], a.position().minus(h.position()).minus(h.position().minus(z.position())).norm() / (U * d));
                        long u = t + DELTAS[g.nextInt(DELTAS.length)] * (g.nextBoolean() ? 1 : -1);
                        if (u < 0) {
                            continue;
                        }
                        StateVector o = c.at(u);
                        double f = o.position().norm();
                        double tau = (u - t) / 1e6;
                        double near = Math.min(d, f);
                        double s0 = h.position().dot(h.velocity());
                        double s1 = o.position().dot(o.velocity());
                        // A periapsis between the two instants, or perhaps one: use its distance.
                        if ((u > t ? s0 < 0 && s1 > 0 : s0 > 0 && s1 < 0) || Math.abs(tau) > c.half) {
                            near = c.rp;
                        }
                        if (near < floor) {
                            continue;
                        }
                        double excess = o.position().minus(h.position()).minus(h.velocity().scale(tau)).norm()
                                - mu[bb] / (near * near) * tau * tau / 2;
                        out[1] = Math.max(out[1], excess / (U * Math.max(d, f)));
                    }
                    return out;
                }).reduce(new double[3], (x, y) -> new double[] {Math.max(x[0], y[0]), Math.max(x[1], y[1]), x[2] + y[2]});
                System.out.printf("%-6s %-27s S1 %7.2f  S2 %7.2f  n=%.0f%n", body[b], Sweep.NAMES[kind], w[0], w[1], w[2]);
            }
        }
    }
}
