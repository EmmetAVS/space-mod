package spacemod.orbit;

import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Adversarial search: from the worst of -Dstarts random cases of each population, repeated small
 * and large random changes that keep a case in the supported range, keeping whatever raises
 * error/limit. Finds peaks that independent sampling misses.
 */
public final class Climb {
    static final KeplerPropagator K = new KeplerPropagator();

    static double ratio(Sweep.Case c) {
        if (!(K.propagate(c.s(), c.mu(), c.dt()) instanceof PropagationResult.Success s)
                || !s.diagnostics().accuracyGuaranteed()) {
            return -1;
        }
        double[] q = Ref.score(c.mu(), c.s(), c.dt(), s.state(), 0);
        return Math.max(q[0], q[1]);
    }

    static Vector3 shake(Random r, Vector3 v, double size) {
        double n = v.norm() * size;
        return new Vector3(v.x() + n * r.nextGaussian(), v.y() + n * r.nextGaussian(),
                v.z() + n * r.nextGaussian());
    }

    static Sweep.Case change(Random r, Sweep.Case c) {
        double size = Math.pow(10, -16 + 15.5 * r.nextDouble());
        int what = r.nextInt(5);
        double f = 1 + size * r.nextGaussian();
        return new Sweep.Case(what == 0 ? c.mu() * f : c.mu(),
                new StateVector(what == 1 ? shake(r, c.s().position(), size) : what == 4 ? c.s().position().scale(f)
                        : c.s().position(), what == 2 ? shake(r, c.s().velocity(), size) : c.s().velocity()),
                what == 3 ? Math.max(-2592000, Math.min(2592000, c.dt() * f)) : c.dt());
    }

    static String csv(StateVector s) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        return r.x() + "," + r.y() + "," + r.z() + "," + v.x() + "," + v.y() + "," + v.z();
    }

    record Found(double ratio, Sweep.Case c, String pop) {}

    public static void main(String[] a) {
        int climbers = Integer.getInteger("climbers", 60);
        int starts = Integer.getInteger("starts", 1000);
        int steps = Integer.getInteger("steps", 4000);
        long seed = Long.getLong("seed", 5);
        for (String pop : System.getProperty("pops", "general,radial,hyp,flyout,away,ell,near1,general-corner,"
                + "radial-corner,hyp-corner,flyout-corner,away-corner,ell-corner,near1-corner").split(",")) {
            List<Found> out = IntStream.range(0, climbers).parallel().mapToObj(j -> {
                Random r = new Random(seed * 7919 + j);
                Sweep.Case best = null;
                double top = -1;
                for (int i = 0; i < starts; i++) {
                    Sweep.Case c = Sweep.draw(r, pop);
                    double q = c == null ? -1 : ratio(c);
                    if (q > top) {
                        top = q;
                        best = c;
                    }
                }
                for (int i = 0; i < steps; i++) {
                    Sweep.Case c = change(r, best);
                    double q = ratio(c);
                    if (q > top) {
                        top = q;
                        best = c;
                    }
                }
                return new Found(top, best, pop);
            }).sorted(Comparator.comparingDouble(f -> -f.ratio())).toList();
            Found w = out.get(0);
            Vector3 p = w.c.s().position();
            Vector3 v = w.c.s().velocity();
            System.out.printf("%-15s climbed to %.3f, next %.3f, median %.3f, over the limit %d of %d | %s,%s,%s,%s%n", pop, w.ratio,
                    out.get(1).ratio, out.get(climbers / 2).ratio, out.stream().filter(f -> f.ratio > 1).count(), climbers,
                    w.c.mu(), p, v, w.c.dt());
            if (System.getProperty("dump") != null) {
                StringBuilder b = new StringBuilder();
                for (Found f : out) {
                    if (f.ratio > Double.parseDouble(System.getProperty("over", "1"))) {
                        StateVector g = ((PropagationResult.Success) K.propagate(f.c.s(), f.c.mu(), f.c.dt())).state();
                        b.append(pop + "," + f.ratio + "," + f.c.mu() + "," + csv(f.c.s()) + "," + f.c.dt() + "," + csv(g) + "\n");
                    }
                }
                try {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("dump")), b,
                            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        }
    }
}
