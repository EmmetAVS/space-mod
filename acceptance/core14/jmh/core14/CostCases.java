package core14;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;

/** The mix of R10: supported ellipses and hyperbolas about any body, half of them about the catalog's. */
public final class CostCases {
    public static final int N = 2000;
    public final AstroState[] anchors = new AstroState[N];
    public final double[] mu = new double[N];
    public final Coast[] coasts = new Coast[N];
    public final long[] near = new long[N];
    public final long[] far = new long[N];
    public final long[] any = new long[N];

    public CostCases() {
        Random g = new Random(14);
        for (int n = 0; n < N; ) {
            Orbit o = Paths.draw(g, g.nextBoolean() ? 3 : g.nextInt(3), Paths.Family.values()[g.nextInt(7)]);
            // A coast that fails costs nothing to answer; leave those out.
            if (o == null || o.q.div(o.r0).value() < 1e-6) {
                continue;
            }
            anchors[n] = Paths.anchor("spacemod:body", 0, o.s);
            mu[n] = o.mu;
            coasts[n] = Coast.of(anchors[n], o.mu);
            near[n] = (long) ((2 * g.nextDouble() - 1) * Paths.HOP);
            far[n] = 100_000 * Paths.YEAR + (long) (g.nextDouble() * Paths.HOP);
            any[n] = Paths.elapsed(g, o);
            n++;
        }
    }

    /** Inputs of every kind for the slowest single call: supported, just outside, and anything at all. */
    public static List<Object[]> inputs(int n) {
        List<Object[]> out = new ArrayList<>();
        Random g = new Random(15);
        while (out.size() < n) {
            double[] s = new double[6];
            double mu;
            long t;
            if (out.size() % 2 == 0) {
                Orbit o = Paths.draw(g, g.nextInt(4), Paths.Family.values()[g.nextInt(7)]);
                if (o == null) {
                    continue;
                }
                s = o.s;
                mu = o.mu;
                t = Paths.elapsed(g, o);
                if (g.nextInt(4) == 0) {
                    s = s.clone();
                    s[g.nextInt(6)] *= Math.pow(10, g.nextInt(12) - 6);
                }
            } else {
                int extent = 1 + g.nextInt(300);
                for (int j = 0; j < 6; j++) {
                    s[j] = g.nextInt(20) == 0 ? 0 : g.nextGaussian() * Math.pow(10, extent * (2 * g.nextDouble() - 1));
                }
                mu = Math.pow(10, extent * (2 * g.nextDouble() - 1));
                t = g.nextLong();
            }
            out.add(new Object[] {Paths.anchor("spacemod:body", 0, s), mu, t});
        }
        return out;
    }
}
