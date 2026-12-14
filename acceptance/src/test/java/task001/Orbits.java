package task001;

import java.util.SplittableRandom;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Random well-conditioned two-body states for property-based tests (test-side only). */
final class Orbits {
    private Orbits() {}

    record Sample(StateVector state, double mu, double dt, double periods, double scaleR, double scaleV) {}

    static Sample random(SplittableRandom rnd) {
        while (true) {
            double mu = Math.pow(10, rnd.nextDouble(5, 20));
            double r = Math.pow(10, rnd.nextDouble(4, 12));
            double e = rnd.nextDouble(0, 3);
            if (Math.abs(e - 1) < 0.02) {
                continue;
            }
            double nu;
            if (e < 1) {
                nu = rnd.nextDouble(-Math.PI, Math.PI);
            } else {
                nu = rnd.nextDouble(-0.8, 0.8) * Math.acos(-1 / e);
            }
            double p = r * (1 + e * Math.cos(nu));
            double q = p / (1 + e);
            if (q < 1e-3 * r) {
                continue;
            }
            double k = Math.sqrt(mu / p);
            double[] rp = {r * Math.cos(nu), r * Math.sin(nu), 0};
            double[] vp = {-k * Math.sin(nu), k * (e + Math.cos(nu)), 0};
            double[][] rot = SpecReferenceTablesTest.rotation(rnd.nextDouble(0, 6.3), rnd.nextDouble(0, 3.1), rnd.nextDouble(0, 6.3));
            double[] rr = apply(rot, rp);
            double[] vv = apply(rot, vp);
            double dt;
            double periods;
            if (e < 1) {
                double a = p / (1 - e * e);
                double period = 2 * Math.PI * Math.sqrt(a * a * a / mu);
                dt = rnd.nextDouble(-3, 3) * period;
                periods = Math.abs(dt) / period;
            } else {
                dt = rnd.nextDouble(-10, 10) * Math.sqrt(r * r * r / mu);
                periods = -1;
            }
            dt = Math.rint(dt * 64) / 64; // multiples of 1/64 s: sums of two such durations are exact
            if (dt == 0 || Math.abs(dt) > 30 * 86400.0) { // stay inside the supported range (|dt| <= 30 days)
                continue;
            }
            double vmax = Math.sqrt(mu * (1 + e) / q);
            double rmax = e < 1 ? q * (1 + e) / (1 - e) : r * 50;
            return new Sample(new StateVector(v3(rr), v3(vv)), mu, dt, periods, Math.max(r, rmax), vmax);
        }
    }

    static double[] apply(double[][] m, double[] x) {
        double[] y = new double[3];
        for (int i = 0; i < 3; i++) {
            y[i] = m[i][0] * x[0] + m[i][1] * x[1] + m[i][2] * x[2];
        }
        return y;
    }

    static Vector3 v3(double[] a) {
        return new Vector3(a[0], a[1], a[2]);
    }
}
