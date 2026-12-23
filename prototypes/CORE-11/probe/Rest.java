import java.util.*;
import java.util.function.*;
import spacemod.orbit.*;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.*;

public class Rest {
    static final double EPS = Probe.EPS;
    static final long HOP = Probe.HOP;
    static final long[] DELTAS = Probe.DELTAS;
    static double j, b; static String jw = "", bw = "";

    static void reset() { j = 0; b = 0; jw = ""; bw = ""; }
    static void print(String name) {
        System.out.printf("%-58s J=%9.1f B2=%9.1f%n", name, j, b);
        if (j > 900) System.out.println("      J at " + jw);
        if (b > 900) System.out.println("      B2 at " + bw);
    }

    /** J at t and B2 from t for a path; scale(t) is the distance, accel(near) the bound on |p''|. */
    static void sample(LongFunction<StateVector> path, LongToDoubleFunction scale, DoubleUnaryOperator accel, long t, long max, Random r) {
        StateVector a = path.apply(t - 1), m = path.apply(t), c = path.apply(t + 1);
        if (a == null || m == null || c == null) return;
        double d = scale.applyAsDouble(t);
        double v = c.position().minus(m.position()).minus(m.position().minus(a.position())).norm() / (EPS * d);
        if (v > j) { j = v; jw = "t=" + t + " d=" + d; }
        long delta = DELTAS[r.nextInt(DELTAS.length - 3)] * (r.nextBoolean() ? 1 : -1);
        long u = t + delta;
        if (u < 0 || u > max) return;
        StateVector o = path.apply(u);
        if (o == null) return;
        double near = Math.min(m.position().norm(), o.position().norm()), tau = delta / 1e6;
        double e = (o.position().minus(m.position()).minus(m.velocity().scale(tau)).norm() - accel.applyAsDouble(near) * tau * tau / 2) / (EPS * d);
        if (e > b) { b = e; bw = "t=" + t + " delta=" + delta + " d=" + d; }
    }

    public static void main(String[] args) {
        Random r = new Random(7);
        BodyCatalog cat = new BodyCatalog();
        double muE = Probe.MU_E, muM = Probe.MU_M, muS = Probe.MU_S;

        // Bodies on rails, from the epoch to the end of universe time.
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
            double mu = id.equals(BodyCatalog.EARTH) ? muS : muE;
            LongFunction<StateVector> path = t -> cat.state(id, t);
            for (long[] range : new long[][] {{2, HOP}, {HOP, 100 * Probe.YEAR}, {100 * Probe.YEAR, 10_000 * Probe.YEAR}, {10_000 * Probe.YEAR, Long.MAX_VALUE - 2_000_000_000L}}) {
                reset();
                for (int i = 0; i < 200_000; i++) {
                    long t = range[0] + (long) (r.nextDouble() * (range[1] - range[0]));
                    sample(path, x -> path.apply(x).position().norm(), n -> mu / (n * n), t, Long.MAX_VALUE - 2, r);
                }
                sample(path, x -> path.apply(x).position().norm(), n -> mu / (n * n), Long.MAX_VALUE - 1_000_000_000L, Long.MAX_VALUE - 2, r);
                print(id + " t in [" + range[0] + ", " + range[1] + "]");
            }
            // Half-period switches, densely.
            reset();
            double a = id.equals(BodyCatalog.EARTH) ? 149_597_870_700.0 : 384_400_000.0;
            double period = 2 * Math.PI * Math.sqrt(a * a * a / mu) * 1e6;
            for (long n : new long[] {0, 1, 13, 1300, 39_000, 250_000}) {
                double centre = (n + 0.5) * period;
                if (centre > 9.2e18) continue;
                for (long off = -20_000; off <= 20_000; off++) {
                    sample(path, x -> path.apply(x).position().norm(), q -> mu / (q * q), (long) centre + off, Long.MAX_VALUE - 2, r);
                }
            }
            print(id + " dense at half-period switches");
        }

        // Hop boundaries: the anchor moves by whole hops.
        reset();
        for (int k = 0; k < 2000; k++) {
            double mu = k % 2 == 0 ? muE : muM, body = k % 2 == 0 ? Probe.R_E : Probe.R_M;
            double e = k % 3 == 0 ? 0.6 * r.nextDouble() : k % 3 == 1 ? 0.6 + 0.39 * r.nextDouble() : 0.999 * 1;
            StateVector s = Probe.conic(mu, Probe.log(r, 1.05, 5) * body, e, (2 * r.nextDouble() - 1) * 3, r);
            StateVector hop = ((PropagationResult.Success) Exact.propagate(s, mu, HOP)).state();
            LongFunction<StateVector> path = t -> ((PropagationResult.Success) (t <= HOP ? Exact.propagate(s, mu, t) : Exact.propagate(hop, mu, t - HOP))).state();
            for (long off = -40; off <= 40; off++) {
                sample(path, x -> path.apply(x).position().norm(), n -> mu / (n * n), HOP + off, 3 * HOP, r);
            }
        }
        print("hop boundaries, Earth and Moon");

        // Burns: fixed and turning thrust, tank dry part-way, then coasting.
        String[] names = {"supported range (<= 6 h)", "long low-thrust burns (up to 29 days)", "tank dry, coast up to 6 h", "tank dry, coast up to 29 days"};
        for (int kind = 0; kind < 4; kind++) {
            for (boolean turning : new boolean[] {false, true}) {
                reset();
                int paths = kind == 1 ? 12 : 200;
                for (int k = 0; k < paths; k++) {
                    double mu = new double[] {muE, muM, muS}[k % 3];
                    double rad = new double[] {Probe.R_E, Probe.R_M, 100 * Probe.R_S}[k % 3];
                    StateVector s = Probe.conic(mu, Probe.log(r, 1.1, 4) * rad, 0.3 * r.nextDouble(), (2 * r.nextDouble() - 1) * 3, r);
                    double dry = 1000, fuel = kind >= 2 ? 20 : 5000;
                    double force = kind == 1 ? 0.05 : Probe.log(r, 100, 60_000), ve = kind == 1 ? 40_000 : 3000;
                    double thr = 0.2 + 0.8 * r.nextDouble();
                    long length = kind == 1 ? 29 * Probe.DAY : kind == 3 ? 29 * Probe.DAY : 6 * 3_600_000_000L;
                    double[] u = Probe.unit(r), w = Probe.unit(r);
                    double rate = turning ? (kind == 1 ? 1e-5 : Probe.log(r, 1e-4, 0.04)) : 0;
                    Burn burn = new Burn(0, length, thr, new Vector3(u[0], u[1], u[2]), new Vector3(w[0] * rate, w[1] * rate, w[2] * rate));
                    FlightPath fp = new FlightPath(mu, new Propulsion(dry, force, ve), new FlightState(0, s, fuel), List.of(burn));
                    LongFunction<StateVector> path = t -> fp.at(t) instanceof FlightResult.Success ok ? ok.state().state() : null;
                    double accel = thr * force / dry;
                    long dryAt = fp.propellantExhaustedAt().orElse(length);
                    long[] times = new long[kind == 1 ? 40 : 60];
                    for (int i = 0; i < times.length; i++) {
                        times[i] = kind >= 2 && i % 3 == 0 ? dryAt + (long) ((r.nextDouble() - 0.5) * 2000) : kind == 1 && i % 2 == 0 ? length - (long) (r.nextDouble() * Probe.DAY) : 2 + (long) (r.nextDouble() * (length - 4));
                    }
                    Arrays.sort(times);
                    for (long t : times) {
                        if (t < 2 || t > length - 2) continue;
                        sample(path, x -> path.apply(x).position().norm(), n -> mu / (n * n) + accel, t, length, r);
                    }
                }
                print("burn " + names[kind] + (turning ? ", turning" : ", fixed"));
            }
        }

        // Relative positions of objects about different bodies, through the Earth's frame.
        reset();
        for (int k = 0; k < 2000; k++) {
            StateVector m = Probe.conic(muM, Probe.log(r, 1.05, 20) * Probe.R_M, 0.5 * r.nextDouble(), (2 * r.nextDouble() - 1) * 3, r);
            StateVector e = Probe.conic(muE, Probe.log(r, 1.05, 60) * Probe.R_E, 0.5 * r.nextDouble(), (2 * r.nextDouble() - 1) * 3, r);
            LongFunction<double[]> parts = t -> null;
            LongFunction<StateVector> moonCraft = t -> ((PropagationResult.Success) Exact.propagate(m, muM, t)).state();
            LongFunction<StateVector> earthCraft = t -> ((PropagationResult.Success) Exact.propagate(e, muE, t)).state();
            for (int i = 0; i < 100; i++) {
                long t = 2 + (long) (r.nextDouble() * (HOP - 4));
                Vector3[] p = new Vector3[3];
                double d = 0;
                for (int q = 0; q < 3; q++) {
                    Vector3 mc = moonCraft.apply(t - 1 + q).position(), moon = cat.state(BodyCatalog.MOON, t - 1 + q).position(), ec = earthCraft.apply(t - 1 + q).position();
                    p[q] = mc.plus(moon).minus(ec);
                    d = mc.norm() + moon.norm() + ec.norm();
                }
                double v = p[2].minus(p[1]).minus(p[1].minus(p[0])).norm() / (EPS * d);
                if (v > j) { j = v; jw = "t=" + t + " d=" + d; }
            }
        }
        print("relative: craft about Moon against craft about Earth");
    }
}
