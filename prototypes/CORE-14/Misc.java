package spacemod.orbit;

import java.util.SplittableRandom;
import java.util.stream.IntStream;
import spacemod.motion.ExactPropagation;

/** Cost; how far an existing save's orbit moves; apsis times. */
final class Misc {
    public static void main(String[] args) {
        double[] mu = {Orbits.EARTH, Orbits.MOON, Orbits.SUN};
        double[] radius = {Orbits.R_EARTH, Orbits.R_MOON, Orbits.R_SUN};
        String[] body = {"Earth", "Moon", "Sun"};

        System.out.println("existing saves: largest change of position (m) and velocity (m/s) within 30 days of the saved state");
        for (int b = 0; b < 3; b++) {
            for (int k = 0; k < 3; k++) {
                final int bb = b;
                final int kk = k;
                double[] w = IntStream.range(0, 100_000).parallel().mapToObj(i -> {
                    SplittableRandom g = new SplittableRandom(i * 13L + bb + 3 * kk);
                    double e = Sweep.ecc(g, kk + (kk == 0 ? 0 : 0));
                    double rp = radius[bb] * Orbits.logUniform(g, 1, bb == 2 ? 2000 : 200);
                    if (rp * (1 + e) / (1 - e) > 1e12) {
                        return new double[2];
                    }
                    StateVector s = Orbits.conic(g, mu[bb], rp, e, 2 * Math.PI * g.nextDouble());
                    long t = g.nextLong(2_592_000_000_000L);
                    StateVector old = ((PropagationResult.Success) ExactPropagation.propagate(s, mu[bb], t)).state();
                    StateVector now = new LongCoast(s, mu[bb]).at(t);
                    return new double[] {old.position().minus(now.position()).norm(), old.velocity().minus(now.velocity()).norm()};
                }).reduce(new double[2], (x, y) -> new double[] {Math.max(x[0], y[0]), Math.max(x[1], y[1])});
                System.out.printf("  %-6s %-20s %9.3g  %9.3g%n", body[b], Sweep.NAMES[k], w[0], w[1]);
            }
        }

        double worst = IntStream.range(0, 20_000).parallel().mapToDouble(i -> {
            SplittableRandom g = new SplittableRandom(i * 17L);
            int bb = i % 3;
            double e = i % 2 == 0 ? Orbits.logUniform(g, 1e-3, 0.99) : 1 - Orbits.logUniform(g, 1e-6, 1e-2);
            StateVector s = Orbits.conic(g, mu[bb], radius[bb] * Orbits.logUniform(g, 1, 100), e, 2 * Math.PI * g.nextDouble());
            LongCoast c = new LongCoast(s, mu[bb]);
            double k = Math.floor(g.nextDouble() * 4.6e12 / c.period.hi()) + (g.nextBoolean() ? 0.5 : 0);
            DD x = c.period.times(DD.of(k)).minus(c.start).times(DD.of(1e6));
            if (x.hi() < 1 || x.hi() > 9e18) {
                return 0;
            }
            long t = (long) Math.rint(x.hi()) + Math.round(x.lo() + (x.hi() - Math.rint(x.hi())));
            Ref r = new Ref(s, mu[bb]).at(t);
            double rv = Ref.dot(r.pos, r.vel).doubleValue();
            double sp = r.speed();
            return Math.abs(rv / (sp * sp - mu[bb] / r.distance())) * 1e6;
        }).max().orElse(0);
        System.out.printf("apsis instants: worst distance from the exact apsis %.3f us, up to 146,000 years%n", worst);

        SplittableRandom g = new SplittableRandom(5);
        int n = 2000;
        StateVector[] s = new StateVector[n];
        long[] t = new long[n];
        double[] m = new double[n];
        LongCoast[] c = new LongCoast[n];
        for (int i = 0; i < n; i++) {
            int bb = i % 3;
            m[i] = mu[bb];
            s[i] = Orbits.conic(g, m[i], radius[bb] * Orbits.logUniform(g, 1, 100), g.nextInt(4) == 0 ? 1.0 + 3 * g.nextDouble() : 0.9 * g.nextDouble(), 2 * g.nextDouble() - 1);
            t[i] = g.nextLong(2_592_000_000_000L);
            c[i] = new LongCoast(s[i], m[i]);
        }
        double sink = 0;
        for (int round = 0; round < 6; round++) {
            long a = System.nanoTime();
            for (int j = 0; j < 300; j++) {
                for (int i = 0; i < n; i++) {
                    sink += c[i].at(t[i]).position().x();
                }
            }
            long b = System.nanoTime();
            for (int j = 0; j < 100; j++) {
                for (int i = 0; i < n; i++) {
                    sink += new LongCoast(s[i], m[i]).start.hi();
                }
            }
            long d = System.nanoTime();
            for (int j = 0; j < 300; j++) {
                for (int i = 0; i < n; i++) {
                    sink += ((PropagationResult.Success) ExactPropagation.propagate(s[i], m[i], t[i])).state().position().x();
                }
            }
            long f = System.nanoTime();
            System.out.printf("ns: prepared query %.0f, preparing %.0f, ExactPropagation %.0f%n", (b - a) / 300.0 / n, (d - b) / 100.0 / n, (f - d) / 300.0 / n);
        }
        long[] steps = LongCoast.STEPS.get();
        System.out.printf("mean solver steps %.2f %s%n", (double) steps[0] / steps[1], sink == 0 ? "" : ".");
    }
}
