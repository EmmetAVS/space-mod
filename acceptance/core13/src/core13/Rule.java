package core13;

/** The near-radial rule in double-double arithmetic: about 1e-30 relative. */
final class Rule {
    private Rule() {}

    static DD limit(double[] s, double fraction) {
        return Ref.norm(Ref.dd(s, 0)).mul(fraction);
    }

    /** Seconds from the state to the next periapsis in the direction of {@code sign}; infinite if none. */
    static double toPeriapsis(double[] s, double mu, double sign) {
        Ref.Conic c = Ref.conic(s, mu);
        double sigma = c.sigma().hi() * sign;
        double period = c.period().hi();
        if (sigma >= 0 && !Double.isFinite(period)) {
            return Double.POSITIVE_INFINITY;
        }
        // Radial speed changes from inward to outward there.
        double lo = 0;
        double hi;
        if (sigma < 0) {
            hi = Math.min(Double.isFinite(period) ? period / 2 : Double.MAX_VALUE,
                1e-6 * Math.sqrt(Math.pow(c.r0().hi(), 3) / mu));
            while (Ref.propagate(s, mu, sign * hi).radial() * sign < 0) {
                lo = hi;
                hi *= 2;
                if (Double.isFinite(period) && hi >= period / 2) {
                    hi = period / 2;
                    break;
                }
            }
        } else {
            lo = period / 2;
            hi = period;
        }
        for (int i = 0; i < 80; i++) {
            double mid = 0.5 * (lo + hi);
            if (Ref.propagate(s, mu, sign * mid).radial() * sign < 0) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return hi;
    }

    /** The smallest distance over the closed span. */
    static DD minimum(double[] s, double mu, double dt) {
        Ref.Conic c = Ref.conic(s, mu);
        return Math.abs(dt) >= toPeriapsis(s, mu, Math.signum(dt)) ? c.q() : ends(s, mu, dt);
    }

    static DD ends(double[] s, double mu, double dt) {
        DD a = Ref.norm(Ref.dd(s, 0));
        DD b = Ref.propagate(s, mu, dt).radius();
        return a.sub(b).hi() < 0 ? a : b;
    }

    /** Bound on the error of {@link #margin}, checked by {@link SelfCheckTest}. */
    static double noise(double[] s, double mu, double dt, double fraction) {
        Ref.Conic c = Ref.conic(s, mu);
        double size = c.alpha().hi() * c.r0().hi();
        // A barely bound ellipse: the rounding of its period, times the distance covered.
        double period = size > 0 ? 1e-31 * Orbits.norm(s, 3) * Math.abs(dt) / c.r0().hi() / size : 0;
        return 1e-28 * Math.pow(fraction, -1.5) + period;
    }

    /** d_min / (f |r0|) - 1. */
    static double margin(double[] s, double mu, double dt, double fraction) {
        DD limit = limit(s, fraction);
        return minimum(s, mu, dt).sub(limit).div(limit).hi();
    }
}
