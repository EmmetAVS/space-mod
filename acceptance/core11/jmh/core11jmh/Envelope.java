package core11jmh;

import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-01 P9's envelope workload as this suite generates it: 2000 seeded cases over the supported
 * range, one in five within 1e-3 of e = 1. The earlier propagator runs the same cases in the same
 * process, so a slow machine shows in both.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class Envelope {
    private static final int N = 2000;
    private final KeplerPropagator current = new KeplerPropagator();
    private final core11.earlier.KeplerPropagator before = new core11.earlier.KeplerPropagator();
    private StateVector[] states;
    private core11.earlier.StateVector[] old;
    private double[] mu;
    private double[] dt;
    private int i;

    @Setup
    public void cases() {
        Random g = new Random(726451093L);
        states = new StateVector[N];
        old = new core11.earlier.StateVector[N];
        mu = new double[N];
        dt = new double[N];
        for (int n = 0; n < N; n++) {
            mu[n] = log(g, 1e-2, 2e20);
            double r = log(g, 10, 1.5e13);
            double e = n % 5 == 0 ? 1 + (g.nextDouble() - 0.5) * 2e-3 : g.nextDouble() * 10;
            // A true anomaly the conic reaches at distance r, with periapsis q = r (1 + e cos nu) / (1 + e).
            double limit = e < 1 ? Math.PI : Math.acos(-1 / e) * 0.98;
            double nu = (g.nextDouble() * 2 - 1) * limit;
            double p = r * (1 + e * Math.cos(nu));
            double k = Math.sqrt(mu[n] / p);
            double[] a = unit(g);
            double[] b = unit(g);
            double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
            double len = 0;
            for (int c = 0; c < 3; c++) {
                b[c] -= d * a[c];
                len += b[c] * b[c];
            }
            double[] x = new double[3];
            double[] v = new double[3];
            for (int c = 0; c < 3; c++) {
                double q = b[c] / Math.sqrt(len);
                x[c] = r * (Math.cos(nu) * a[c] + Math.sin(nu) * q);
                v[c] = k * (-Math.sin(nu) * a[c] + (e + Math.cos(nu)) * q);
            }
            states[n] = new StateVector(new Vector3(x[0], x[1], x[2]), new Vector3(v[0], v[1], v[2]));
            old[n] = new core11.earlier.StateVector(new core11.earlier.Vector3(x[0], x[1], x[2]),
                new core11.earlier.Vector3(v[0], v[1], v[2]));
            dt[n] = (g.nextBoolean() ? 1 : -1) * log(g, 1e-3, 2_592_000);
        }
    }

    private static double log(Random g, double lo, double hi) {
        return Math.exp(Math.log(lo) + g.nextDouble() * (Math.log(hi) - Math.log(lo)));
    }

    private static double[] unit(Random g) {
        double[] v = {g.nextGaussian(), g.nextGaussian(), g.nextGaussian()};
        double n = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / n, v[1] / n, v[2] / n};
    }

    private int next() {
        i = i + 1 == N ? 0 : i + 1;
        return i;
    }

    @Benchmark
    public Object candidate() {
        int n = next();
        return current.propagate(states[n], mu[n], dt[n]);
    }

    @Benchmark
    public Object earlier() {
        int n = next();
        return before.propagate(old[n], mu[n], dt[n]);
    }
}
