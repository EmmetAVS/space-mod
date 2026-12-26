package spacemod.orbit;

import java.util.SplittableRandom;

/** Random starting states for the probes. */
final class Orbits {
    static final double EARTH = 3.98600435507e14;
    static final double MOON = 4.902800118e12;
    static final double SUN = 1.3271244e20;
    static final double R_EARTH = 6_371_008.8;
    static final double R_MOON = 1_737_400;
    static final double R_SUN = 695_700_000;
    static final double AU = 149_597_870_700.0;
    static final long YEAR = 31_557_600_000_000L;

    static Vector3 unit(SplittableRandom g) {
        while (true) {
            Vector3 v = new Vector3(2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1);
            double n = v.norm();
            if (n > 0.1 && n < 1) {
                return v.scale(1 / n);
            }
        }
    }

    /** The state at true anomaly nu on a randomly turned conic. */
    static StateVector conic(SplittableRandom g, double mu, double rp, double e, double nu) {
        Vector3 x = unit(g);
        Vector3 o = unit(g);
        Vector3 y = o.minus(x.scale(x.dot(o)));
        y = y.scale(1 / y.norm());
        double p = rp * (1 + e);
        double r = p / (1 + e * Math.cos(nu));
        double w = Math.sqrt(mu / p);
        return new StateVector(x.scale(r * Math.cos(nu)).plus(y.scale(r * Math.sin(nu))),
                x.scale(-w * Math.sin(nu)).plus(y.scale(w * (e + Math.cos(nu)))));
    }

    static double logUniform(SplittableRandom g, double lo, double hi) {
        return lo * Math.pow(hi / lo, g.nextDouble());
    }

    private Orbits() {}
}
