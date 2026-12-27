package spacemod.orbit;

import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.IntStream;

/**
 * How often and where the change alters a result. With both loss limits switched off the patched
 * engine is the engine on main, bit for bit (checked by UnchangedSpansTest and DeterminismTest).
 * Bodies: the Sun, Earth and Moon; every orbit shape; |r0| from half a body radius outwards.
 */
public final class Diff {
    static final double[][] BODIES = {
        {1.3271244e20, 695_700_000}, {3.98600435507e14, 6_371_008.8}, {4.902800118e12, 1_737_400}};
    static final String[] NAMES = {"Sun", "Earth", "Moon"};
    /** Distances (m) at the start and end below which changes are counted. */
    static final double[] WITHIN = {1e10, 2e10, 5e10, 1e11, 2e11, 1e13};

    public static void main(String[] a) {
        int count = Integer.getInteger("count", 3_000_000);
        double leg = KeplerPropagator.LEG_LOSS;
        double phase = KeplerPropagator.PHASE_LOSS;
        KeplerPropagator k = new KeplerPropagator();
        for (int body = 0; body < 3; body++) {
            double mu = BODIES[body][0];
            double radius = BODIES[body][1];
            int blocks = 24;
            int index = body;
            java.util.concurrent.atomic.AtomicInteger shown = new java.util.concurrent.atomic.AtomicInteger();
            PropagationResult[][] old = new PropagationResult[2][];
            LongAdder[] changed = new LongAdder[WITHIN.length];
            LongAdder[] seen = new LongAdder[WITHIN.length];
            java.util.Arrays.setAll(changed, i -> new LongAdder());
            java.util.Arrays.setAll(seen, i -> new LongAdder());
            AtomicLong smallest = new AtomicLong(Double.doubleToLongBits(1e300));
            int n = count / 3 / blocks;
            for (int b = 0; b < blocks; b++) {
                Sweep.Case[] c = new Sweep.Case[n];
                long seed = Long.getLong("seed", 3) * 1000 + b;
                String[] pops = System.getProperty("pops", "general,radial,hyp,flyout,ell,near1").split(",");
                String pop = pops[b % pops.length];
                IntStream.range(0, 64).parallel().forEach(t -> {
                    Random r = new Random(seed * 64 + t);
                    for (int i = t; i < n; i += 64) {
                        do {
                            c[i] = Sweep.draw(r, pop, mu, mu, radius / 2, 1.5e13);
                        } while (c[i] == null);
                    }
                });
                for (int pass = 0; pass < 2; pass++) {
                    KeplerPropagator.LEG_LOSS = pass == 0 ? 0 : leg;
                    KeplerPropagator.PHASE_LOSS = pass == 0 ? Double.POSITIVE_INFINITY : phase;
                    KeplerPropagator.LATE_LOSS = pass == 0 ? 0 : 8;
                    old[pass] = IntStream.range(0, n).parallel()
                            .mapToObj(i -> k.propagate(c[i].s(), mu, c[i].dt())).toArray(PropagationResult[]::new);
                }
                IntStream.range(0, n).parallel().forEach(i -> {
                    if (!(old[0][i] instanceof PropagationResult.Success s)) {
                        if (!old[0][i].toString().equals(old[1][i].toString())) {
                            System.out.println("failure changed: " + old[0][i] + " -> " + old[1][i]);
                        }
                        return;
                    }
                    if (s.state().position().norm() < radius / 2) {
                        return; // inside the body, where the game never looks
                    }
                    double far = Math.max(c[i].s().position().norm(), s.state().position().norm());
                    if (Boolean.getBoolean("elliptic") && s.diagnostics().conic() != Conic.ELLIPTIC) {
                        return;
                    }
                    boolean same = old[0][i].equals(old[1][i]);
                    for (int w = 0; w < WITHIN.length; w++) {
                        if (far <= WITHIN[w]) {
                            seen[w].increment();
                            if (!same) {
                                changed[w].increment();
                            }
                        }
                    }
                    if (!same && far < 1e10 && shown.getAndIncrement() < 6) {
                        PropagationResult.Success t = (PropagationResult.Success) old[1][i];
                        Vector3 p = c[i].s().position();
                        Vector3 v = c[i].s().velocity();
                        System.out.printf("  %s r0 %.3g v0 %.3g dt %.3g rf %.3g vf %.3g ar0 %.3g rv/|r||v| %.3g revs %d moved %.2g m%n",
                                NAMES[index], p.norm(), v.norm(), c[i].dt(), s.state().position().norm(),
                                s.state().velocity().norm(), 2 - v.dot(v) * p.norm() / mu, p.dot(v) / p.norm() / v.norm(),
                                s.diagnostics().revolutionsSkipped(),
                                s.state().position().minus(t.state().position()).norm());
                    }
                    if (!same) {
                        smallest.accumulateAndGet(Double.doubleToLongBits(far), Math::min);
                    }
                });
            }
            StringBuilder out = new StringBuilder(NAMES[body] + ": nearest changed result reaches "
                    + Double.longBitsToDouble(smallest.get()) + " m;");
            for (int w = 0; w < WITHIN.length; w++) {
                out.append(String.format(" <=%.0e: %d of %d;", WITHIN[w], changed[w].sum(), seen[w].sum()));
            }
            System.out.println(out);
        }
    }
}
