package spacemod.orbit;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;

/**
 * Accuracy of whichever KeplerPropagator is on the class path, over seeded populations covering
 * the whole supported range, against {@link Ref}. Prints the share over the limit and the worst
 * cases. -Dcount, -Dseed, -Dpops, -Dshow, -Ddump=file.
 */
public final class Sweep {
    record Case(double mu, StateVector s, double dt) {}

    record Hit(double ratio, Case c, double[] score, String pop) {}

    static final double DAY = 86400;

    static double logU(Random r, double lo, double hi) {
        return lo * Math.pow(hi / lo, r.nextDouble());
    }

    static Vector3 unit(Random r) {
        Vector3 v = new Vector3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
        return v.scale(1 / v.norm());
    }

    static double sign(Random r) {
        return r.nextBoolean() ? 1 : -1;
    }

    static StateVector state(Random r, double r0, double vr, double vt) {
        Vector3 x = unit(r);
        Vector3 y = x.cross(unit(r));
        y = y.scale(1 / y.norm());
        return new StateVector(x.scale(r0), x.scale(vr).plus(y.scale(vt)));
    }

    /** From periapsis fraction q = rp/r0 and eccentricity; null when r0 is beyond apoapsis. */
    static StateVector fromShape(Random r, double mu, double r0, double q, double em1, double side) {
        double p = q * r0 * (2 + em1);
        double h2 = mu * p;
        // 1/a * r0 = -em1/q
        double vt2 = h2 / r0 / r0;
        double vr2 = mu / r0 * (2 + em1 / q) - vt2;
        return vr2 < 0 ? null : state(r, r0, side * Math.sqrt(vr2), Math.sqrt(vt2));
    }

    static Case draw(Random r, String pop) {
        boolean corner = pop.endsWith("-corner");
        String kind = corner ? pop.substring(0, pop.length() - 7) : pop;
        return corner ? draw(r, kind, 1e18, 2e20, 10, 1000) : draw(r, kind, 1e-2, 2e20, 10, 1.5e13);
    }

    static Case draw(Random r, String kind, double muLo, double muHi, double rLo, double rHi) {
        double mu = logU(r, muLo, muHi);
        double r0 = logU(r, rLo, rHi);
        double esc = Math.sqrt(2 * mu / r0);
        double cross = Math.sqrt(r0 * r0 * r0 / mu);
        double dt = sign(r) * Math.min(30 * DAY,
                r.nextBoolean() ? cross * logU(r, 1e-4, 1e6) : logU(r, 1e-3, 30 * DAY));
        switch (kind) {
            case "general": {
                double sp = esc * logU(r, 0.03, 6);
                double c = 2 * r.nextDouble() - 1;
                return new Case(mu, state(r, r0, sp * c, sp * Math.sqrt(1 - c * c)), dt);
            }
            case "radial": { // the audit's near-radial population
                double sp = esc * logU(r, 0.05, 3);
                double off = logU(r, 1e-6, 0.3);
                return new Case(mu, state(r, r0, sign(r) * sp * Math.cos(off), sp * Math.sin(off)), dt);
            }
            case "hyp": { // every hyperbola shape, mostly inbound
                StateVector s = fromShape(r, mu, r0, logU(r, 1e-6, 1), logU(r, 1e-12, 9),
                        r.nextInt(4) == 0 ? -Math.signum(-dt) : -Math.signum(dt));
                return s == null ? null : new Case(mu, s, dt);
            }
            case "flyout": { // through periapsis and as far out as 30 days allow
                double d = sign(r) * logU(r, 3600, 30 * DAY);
                StateVector s = fromShape(r, mu, r0, logU(r, 1e-6, 1), logU(r, 1e-12, 9), -Math.signum(d));
                return s == null ? null : new Case(mu, s, d);
            }
            case "away": { // outbound for as far as 30 days allow, at any speed e <= 10 permits
                double d = sign(r) * logU(r, 3600, 30 * DAY);
                double sp = esc * logU(r, 1, 1e4);
                double off = Math.min(1, 3 * mu / r0 / sp / sp) * logU(r, 1e-6, 1);
                return new Case(mu, state(r, r0, Math.signum(d) * sp * Math.cos(off), sp * Math.sin(off)), d);
            }
            case "ellout": { // inbound ellipses through periapsis, for days
                double d = sign(r) * logU(r, 86400, 30 * DAY);
                double q = logU(r, 1e-6, 0.5);
                StateVector s = fromShape(r, mu, r0, q, -logU(r, 1e-12, 2 * q), -Math.signum(d));
                return s == null ? null : new Case(mu, s, d);
            }
            case "ell": {
                double q = logU(r, 1e-6, 1);
                StateVector s = fromShape(r, mu, r0, q, -logU(r, 1e-12, 2 * q), sign(r));
                return s == null ? null : new Case(mu, s, dt);
            }
            default: { // near-one
                double q = logU(r, 1e-6, 1);
                StateVector s = fromShape(r, mu, r0, q, sign(r) * q * logU(r, 1e-14, 1e-2), sign(r));
                return s == null ? null : new Case(mu, s, dt);
            }
        }
    }

    public static void main(String[] a) throws Exception {
        int count = Integer.getInteger("count", 1_000_000);
        long seed = Long.getLong("seed", 13);
        int show = Integer.getInteger("show", 3);
        KeplerPropagator k = new KeplerPropagator();
        String dump = System.getProperty("dump");
        java.io.PrintWriter out = dump == null ? null : new java.io.PrintWriter(dump);
        for (String pop : System.getProperty("pops", "general,radial,hyp,flyout,away,ell,near1,"
                + "general-corner,radial-corner,hyp-corner,flyout-corner,away-corner,ell-corner,near1-corner").split(",")) {
            ConcurrentLinkedQueue<Hit> hits = new ConcurrentLinkedQueue<>();
            java.util.concurrent.atomic.LongAdder n = new java.util.concurrent.atomic.LongAdder();
            java.util.concurrent.atomic.LongAdder fail = new java.util.concurrent.atomic.LongAdder();
            java.util.concurrent.atomic.LongAdder[] bins = new java.util.concurrent.atomic.LongAdder[5];
            Arrays.setAll(bins, i -> new java.util.concurrent.atomic.LongAdder());
            int block = 1000;
            IntStream.range(0, count / block).parallel().forEach(b -> {
                Random r = new Random(seed * 1_000_003 + b);
                for (int i = 0; i < block; i++) {
                    Case c = draw(r, pop);
                    if (c == null) {
                        continue;
                    }
                    PropagationResult res = k.propagate(c.s, c.mu, c.dt);
                    if (res instanceof PropagationResult.Failure f) {
                        if (f.reason() != FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                            fail.increment();
                        }
                        continue;
                    }
                    PropagationResult.Success s = (PropagationResult.Success) res;
                    if (!s.diagnostics().accuracyGuaranteed()) {
                        continue;
                    }
                    n.increment();
                    double[] q = Ref.score(c.mu, c.s, c.dt, s.state());
                    double ratio = Math.max(q[0], q[1]);
                    bins[ratio > 1 ? 4 : ratio > 0.8 ? 3 : ratio > 0.5 ? 2 : ratio > 0.3 ? 1 : 0].increment();
                    if (ratio > 0.5 || Double.isNaN(ratio)) {
                        hits.add(new Hit(ratio, c, q, pop));
                    }
                }
            });
            List<Hit> top = hits.stream().sorted(Comparator.comparingDouble(h -> -h.ratio)).toList();
            System.out.printf("%-15s %9d guaranteed, %d numeric failures; >0.3: %d, >0.5: %d, >0.8: %d, >1: %d; worst %.3f%n",
                    pop, n.sum(), fail.sum(), bins[1].sum(), bins[2].sum(), bins[3].sum(), bins[4].sum(),
                    top.isEmpty() ? 0 : top.get(0).ratio);
            for (Hit h : top.subList(0, Math.min(show, top.size()))) {
                Vector3 p = h.c.s.position();
                Vector3 v = h.c.s.velocity();
                double r0 = p.norm();
                System.out.printf("   %.3f/%.3f mu %.3g r0 %.3g dt %.3g |r| %.3g |v| %.3g |v0| %.3g alpha*r0 %.3g inbound %b%n",
                        h.score[0], h.score[1], h.c.mu, r0, h.c.dt, h.score[4], h.score[5], v.norm(),
                        2 - v.dot(v) * r0 / h.c.mu, p.dot(v) * h.c.dt < 0);
            }
            if (out != null) {
                for (Hit h : top) {
                    if (h.ratio > Double.parseDouble(System.getProperty("over", "1"))) {
                        Vector3 p = h.c.s.position();
                        Vector3 v = h.c.s.velocity();
                        out.println(pop + "," + h.ratio + "," + h.c.mu + "," + p.x() + "," + p.y() + "," + p.z() + ","
                                + v.x() + "," + v.y() + "," + v.z() + "," + h.c.dt);
                    }
                }
            }
        }
        if (out != null) {
            out.close();
        }
    }
}
