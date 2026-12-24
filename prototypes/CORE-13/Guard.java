package spacemod.orbit;

import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Finding 5: how each threshold, degraded, shows in the error measured in roundings of the final
 * distance or speed, beyond the kappa allowance: (error - 8 kappa) / (2^-53 |r| or |v|). About the
 * Sun, Earth and Moon, outside half a radius. -Dcount, -Dseed, -Dpops, -Dtop, -Ddump=file.
 */
public final class Guard {
    static final KeplerPropagator K = new KeplerPropagator();
    static final double[] SHIPPED = {KeplerPropagator.ANOMALY_FORM_GAIN, KeplerPropagator.REFINE_ULPS,
        KeplerPropagator.RESTART_CANCELLATION, KeplerPropagator.RESTART_RATIO, KeplerPropagator.LEG_LOSS,
        KeplerPropagator.LATE_LOSS, KeplerPropagator.PHASE_LOSS};
    static final double OFF = 1e300;
    static final Object[][] VARIANTS = {{"shipped", 0, SHIPPED[0]}, {"anomaly/2", 0, 2.0}, {"anomaly*2", 0, 8.0},
        {"anomaly off", 0, OFF}, {"refine*2", 1, 4.0}, {"refine*8", 1, 16.0}, {"refine off", 1, OFF},
        {"cancel/2", 2, 32.0}, {"cancel*2", 2, 128.0}, {"cancel*4", 2, 256.0}, {"cancel off", 2, OFF}};

    static void set(int which, double value) {
        double[] v = SHIPPED.clone();
        v[which] = value;
        KeplerPropagator.ANOMALY_FORM_GAIN = v[0];
        KeplerPropagator.REFINE_ULPS = v[1];
        KeplerPropagator.RESTART_CANCELLATION = v[2];
        KeplerPropagator.RESTART_RATIO = v[3];
        KeplerPropagator.LEG_LOSS = v[4];
        KeplerPropagator.LATE_LOSS = v[5];
        KeplerPropagator.PHASE_LOSS = v[6];
    }

    /** Roundings beyond the allowance; infinity for a failure; NaN when out of scope. */
    static double loss(Sweep.Case c, double radius) {
        PropagationResult res = K.propagate(c.s(), c.mu(), c.dt());
        if (res instanceof PropagationResult.Failure f) {
            return f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE ? Double.NaN : Double.POSITIVE_INFINITY;
        }
        PropagationResult.Success s = (PropagationResult.Success) res;
        if (!s.diagnostics().accuracyGuaranteed() || s.state().position().norm() < radius / 2) {
            return Double.NaN;
        }
        Ref o = Ref.of(c.mu(), c.s().position(), c.s().velocity(), c.dt(), Double.NaN);
        double p = Ref.dist(o.r, s.state().position()) / Ref.norm(o.r);
        double v = Ref.dist(o.v, s.state().velocity()) / Ref.norm(o.v);
        if (Math.max(p, v) < 0x1p-50) {
            return Math.max(p, v) * 0x1p53;
        }
        double[] q = Ref.score(c.mu(), c.s(), c.dt(), s.state(), 0);
        return Math.max(p - 8 * q[2] / q[4], v - 8 * q[3] / q[5]) * 0x1p53;
    }

    public static void main(String[] a) throws Exception {
        int count = Integer.getInteger("count", 100_000);
        long seed = Long.getLong("seed", 1);
        int top = Integer.getInteger("top", 0);
        String dump = System.getProperty("dump");
        StringBuilder out = new StringBuilder();
        for (String pop : System.getProperty("pops", "general,radial,hyp,flyout,ell,near1").split(",")) {
            Sweep.Case[] c = new Sweep.Case[count];
            double[] radius = new double[count];
            Random r = new Random(seed);
            for (int i = 0; i < count; i++) {
                double[] b = Diff.BODIES[i % 3];
                radius[i] = b[1];
                while (c[i] == null) {
                    c[i] = Sweep.draw(r, pop, b[0], b[0], b[1] / 2, 1.5e13);
                }
            }
            double[] base = null;
            System.out.println(pop);
            for (Object[] v : VARIANTS) {
                set((Integer) v[1], (Double) v[2]);
                double[] q = IntStream.range(0, count).parallel().mapToDouble(i -> loss(c[i], radius[i])).toArray();
                base = base == null ? q : base;
                double[] b0 = base;
                double[] s = Arrays.stream(q).filter(x -> !Double.isNaN(x)).sorted().toArray();
                long over = Arrays.stream(s).filter(x -> x > 256).count();
                System.out.printf("  %-12s n %d, 99.9%% %.1f, worst %.4g, >64: %d, >256: %d, >1024: %d, infinite %d%n", v[0],
                        s.length, s[(int) (s.length * 0.999)], s[s.length - 1],
                        Arrays.stream(s).filter(x -> x > 64).count(), over, Arrays.stream(s).filter(x -> x > 1024).count(),
                        Arrays.stream(s).filter(Double::isInfinite).count());
                IntStream.range(0, count).boxed().filter(i -> q[i] > 4 * Math.max(b0[i], 16))
                        .sorted((i, j) -> Double.compare(q[j], q[i])).limit(top).forEach(i -> out.append(v[0] + "," + pop
                                + "," + b0[i] + "," + q[i] + "," + c[i].mu() + "," + Climb.csv(c[i].s()) + "," + c[i].dt() + "\n"));
            }
        }
        if (dump != null) {
            java.nio.file.Files.writeString(java.nio.file.Path.of(dump), out);
        }
    }
}
