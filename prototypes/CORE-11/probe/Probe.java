import java.util.*;
import java.util.function.LongFunction;
import spacemod.orbit.*;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.*;

public class Probe {
    static final double EPS = 0x1p-53;
    static final double MU_E = 3.98600435507e14, MU_M = 4.902800118e12, MU_S = 1.3271244e20;
    static final double R_E = 6_371_008.8, R_M = 1_737_400, R_S = 695_700_000;
    static final long HOP = 2_592_000_000_000L, DAY = 86_400_000_000L, YEAR = 31_557_600_000_000L;
    static final long[] DELTAS = {1,2,3,5,10,30,100,300,1000,3000,10_000,100_000,1_000_000,10_000_000,600_000_000L};

    /** Worst J and B2 excess, both in units of eps*distance. */
    static final class Worst {
        double j, b; String jw = "", bw = ""; long n, fail;
        void merge(Worst o) { if (o.j > j) { j = o.j; jw = o.jw; } if (o.b > b) { b = o.b; bw = o.bw; } n += o.n; fail += o.fail; }
    }

    /** f gives {state, mu, extraAccel, scaleDistance}; samples J at t and B2 from t. */
    interface Path { StateVector at(long t); }

    static void sample(Worst w, Path path, double mu, double thrust, long t, long lo, long hi, String what, Random rnd) {
        StateVector a = path.at(t - 1), m = path.at(t), c = path.at(t + 1);
        if (a == null || m == null || c == null) { w.fail++; return; }
        w.n++;
        double d = m.position().norm();
        double j = c.position().minus(m.position()).minus(m.position().minus(a.position())).norm() / (EPS * d);
        if (j > w.j) { w.j = j; w.jw = what + " t=" + t + " d=" + d; }
        long delta = DELTAS[rnd.nextInt(DELTAS.length)];
        if (rnd.nextBoolean()) delta = -delta;
        long u = t + delta;
        if (u < lo || u > hi) return;
        StateVector o = path.at(u);
        if (o == null) { w.fail++; return; }
        double near = Math.min(d, o.position().norm()), far = Math.max(d, o.position().norm());
        if (mu > 0 && thrust == 0) {
            var span = new KeplerPropagator().propagate(delta > 0 ? m : o, mu, Math.abs(delta) / 1e6);
            if (span instanceof PropagationResult.Success ss) near = Math.min(near, ss.diagnostics().minimumDistanceInSpan());
        }
        double acc = (mu > 0 ? mu / (near * near) : 0) + thrust;
        double tau = delta / 1e6;
        double e = o.position().minus(m.position()).minus(m.velocity().scale(tau)).norm() - acc * tau * tau / 2;
        e /= EPS * far;
        if (e > w.b) { w.b = e; w.bw = what + " t=" + t + " delta=" + delta + " d=" + d; }
    }

    static Path coast(StateVector s0, double mu) {
        return t -> Exact.propagate(s0, mu, t) instanceof PropagationResult.Success ok ? ok.state() : null;
    }

    static double[][] rotation(Random r) {
        double[] a = unit(r), b = unit(r);
        double dot = a[0]*b[0]+a[1]*b[1]+a[2]*b[2];
        for (int i = 0; i < 3; i++) b[i] -= dot * a[i];
        double n = Math.sqrt(b[0]*b[0]+b[1]*b[1]+b[2]*b[2]);
        for (int i = 0; i < 3; i++) b[i] /= n;
        return new double[][] {a, b};
    }
    static double[] unit(Random r) {
        double x = r.nextGaussian(), y = r.nextGaussian(), z = r.nextGaussian(), n = Math.sqrt(x*x+y*y+z*z);
        return new double[] {x/n, y/n, z/n};
    }

    /** State at true anomaly nu on a conic with periapsis distance rp. */
    static StateVector conic(double mu, double rp, double e, double nu, Random r) {
        double p = rp * (1 + e), d = p / (1 + e * Math.cos(nu)), v = Math.sqrt(mu / p);
        double[][] q = rotation(r);
        double px = d * Math.cos(nu), py = d * Math.sin(nu), vx = -v * Math.sin(nu), vy = v * (e + Math.cos(nu));
        return new StateVector(new Vector3(px*q[0][0]+py*q[1][0], px*q[0][1]+py*q[1][1], px*q[0][2]+py*q[1][2]),
                new Vector3(vx*q[0][0]+vy*q[1][0], vx*q[0][1]+vy*q[1][1], vx*q[0][2]+vy*q[1][2]));
    }

    static double log(Random r, double a, double b) { return a * Math.pow(b / a, r.nextDouble()); }

    interface Ecc { double of(Random r); }

    static Worst coasts(double mu, double body, double rpLo, double rpHi, Ecc ecc, int orbits, int times, long seed) {
        Worst w = new Worst();
        Random r = new Random(seed);
        for (int k = 0; k < orbits; k++) {
            double e = ecc.of(r), rp = log(r, rpLo, rpHi) * body;
            double limit = e < 1 ? Math.PI : Math.acos(-1 / e) * 0.98;
            if (e >= 1) limit = Math.min(limit, Math.PI * 0.9);
            double nu = (2 * r.nextDouble() - 1) * limit;
            StateVector s = conic(mu, rp, e, nu, r);
            Path path = coast(s, mu);
            String what = "rp/R=" + rp / body + " e=" + e + " nu=" + nu;
            for (int i = 0; i < times; i++) {
                long t = switch (i % 4) {
                    case 0 -> 2 + (long) (r.nextDouble() * (HOP - 4));
                    case 1 -> HOP - 2 - (long) (r.nextDouble() * DAY);
                    case 2 -> 2 + (long) log(r, 1, DAY);
                    default -> 2 + (long) (r.nextDouble() * 6 * 3_600_000_000L);
                };
                sample(w, path, mu, 0, t, 0, HOP, what, r);
                if (w.j > 1e7) return w;
            }
        }
        return w;
    }

    static void report(String name, Worst w) {
        System.out.printf("%-52s n=%7d fail=%5d J=%9.1f B2=%9.1f%n", name, w.n, w.fail, w.j, w.b);
        if (w.j > 256) System.out.println("      J at " + w.jw);
        if (w.b > 256) System.out.println("      B2 at " + w.bw);
    }

    public static void main(String[] args) {
        Exact.remainder = args.length == 0;
        double[][] bodies = {{MU_E, R_E}, {MU_M, R_M}, {MU_S, R_S}};
        String[] names = {"Earth", "Moon", "Sun"};
        Map<String, Ecc> eccs = new LinkedHashMap<>();
        eccs.put("near-circular", r -> r.nextBoolean() ? 0 : log(r, 1e-9, 0.05));
        eccs.put("eccentric", r -> 0.05 + 0.9 * r.nextDouble());
        eccs.put("near-parabolic", r -> r.nextInt(5) == 0 ? 1 : 1 + (r.nextBoolean() ? 1 : -1) * log(r, 1e-14, 1e-2));
        eccs.put("hyperbolic", r -> 1.01 + 8.99 * r.nextDouble());
        for (int b = 0; b < 3; b++) {
            for (var en : eccs.entrySet()) {
                double hi = b == 2 ? 2000 : 30;
                report(names[b] + " " + en.getKey() + " rp 0.5R..", coasts(bodies[b][0], bodies[b][1], 0.5, hi, en.getValue(), 1500, 200, 11 + b));
            }
        }
        for (double[] range : new double[][] {{0.1, 0.5}, {0.01, 0.1}, {1e-4, 0.01}}) {
            for (var en : eccs.entrySet()) {
                report("Earth " + en.getKey() + " rp " + range[0] + "R.." + range[1] + "R",
                        coasts(MU_E, R_E, range[0], range[1], en.getValue(), 300, 200, 31));
            }
        }
    }
}
