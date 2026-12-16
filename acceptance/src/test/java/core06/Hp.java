package core06;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * High-precision solution of the contract's R2, written from the contract alone.
 *
 * <p>Taylor-series integration in {@link BigDecimal} at 40 significant digits and order 32. The
 * thrust direction is carried as the solution of u' = omega x u, so no trigonometry is used, and
 * the mass is the exact linear function of time. Inputs are the exact values of binary64 numbers.
 */
final class Hp {
    static final MathContext MC = new MathContext(40, RoundingMode.HALF_EVEN);
    private static final int ORDER = 32;
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000L);

    private Hp() {}

    static BigDecimal bd(double x) {
        return new BigDecimal(x);
    }

    static BigDecimal[] bd3(double[] x) {
        return new BigDecimal[] {bd(x[0]), bd(x[1]), bd(x[2])};
    }

    static BigDecimal seconds(long micros) {
        return BigDecimal.valueOf(micros).divide(MILLION);
    }

    static BigDecimal norm(BigDecimal[] x) {
        return dot(x, x).sqrt(MC);
    }

    static BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0], MC).add(a[1].multiply(b[1], MC), MC).add(a[2].multiply(b[2], MC), MC);
    }

    /** |a - b|, as a double. */
    static double distance(BigDecimal[] a, double[] b) {
        BigDecimal[] d = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            d[i] = a[i].subtract(bd(b[i]));
        }
        return norm(d).doubleValue();
    }

    /**
     * The exact solution of R2 over one interval. {@code burn} is null for a coast interval.
     * {@code extremes} are taken over the integrator's step points, which include both ends.
     */
    record Solution(BigDecimal[] r, BigDecimal[] v, BigDecimal propellant, BigDecimal exhaustedAfter,
                    Extremes extremes) {}

    static final class Extremes {
        double minTimeScale = Double.POSITIVE_INFINITY;
        double maxDistance = 0;
        double maxSpeed = 0;
        double maxAcceleration = 0;
    }

    static Solution solve(double mu, double dryMass, double maxThrust, double ve,
                          double[] r0, double[] v0, double p0,
                          C.BurnSpec burn, long durationMicros) {
        BigDecimal total = seconds(durationMicros);
        Extremes ex = new Extremes();
        BigDecimal[] r = bd3(r0);
        BigDecimal[] v = bd3(v0);
        BigDecimal bmu = bd(mu);
        if (burn == null || p0 == 0.0) {
            integrate(bmu, r, v, null, null, ZERO, ZERO, ZERO, total, ex);
            return new Solution(r, v, bd(p0), null, ex);
        }
        BigDecimal thrust = bd(burn.throttle()).multiply(bd(maxThrust), MC);
        BigDecimal mdot = thrust.divide(bd(ve), MC);
        BigDecimal tExhaust = bd(p0).divide(mdot, MC);
        BigDecimal powered = total.min(tExhaust);
        BigDecimal[] u = bd3(burn.direction());
        BigDecimal un = norm(u);
        for (int i = 0; i < 3; i++) {
            u[i] = u[i].divide(un, MC);
        }
        integrate(bmu, r, v, u, bd3(burn.omega()), thrust, mdot, bd(dryMass).add(bd(p0)), powered, ex);
        if (total.compareTo(tExhaust) >= 0) {
            integrate(bmu, r, v, null, null, ZERO, ZERO, ZERO, total.subtract(tExhaust, MC), ex);
            return new Solution(r, v, ZERO, tExhaust, ex);
        }
        return new Solution(r, v, bd(p0).subtract(mdot.multiply(total, MC), MC), null, ex);
    }

    /** Advances r and v in place by {@code duration} seconds. u is null when there is no thrust. */
    private static void integrate(BigDecimal mu, BigDecimal[] r, BigDecimal[] v, BigDecimal[] u,
                                  BigDecimal[] omega, BigDecimal thrust, BigDecimal mdot,
                                  BigDecimal mass0, BigDecimal duration, Extremes ex) {
        boolean gravity = mu.signum() > 0;
        boolean thrusting = u != null;
        double omegaNorm = thrusting ? norm(omega).doubleValue() : 0;
        BigDecimal t = ZERO;
        BigDecimal mass = thrusting ? mass0 : BigDecimal.ONE;
        BigDecimal[] dir = thrusting ? u.clone() : null;
        while (true) {
            double rn = norm(r).doubleValue();
            double vn = norm(v).doubleValue();
            double acc = thrusting ? thrust.doubleValue() / mass.doubleValue() : 0;
            ex.maxDistance = Math.max(ex.maxDistance, rn);
            ex.maxSpeed = Math.max(ex.maxSpeed, vn);
            ex.maxAcceleration = Math.max(ex.maxAcceleration, acc);
            if (gravity) {
                ex.minTimeScale = Math.min(ex.minTimeScale, Math.sqrt(rn * rn * rn / mu.doubleValue()));
            }
            BigDecimal remaining = duration.subtract(t, MC);
            if (remaining.signum() <= 0) {
                return;
            }
            double h = remaining.doubleValue();
            if (gravity) {
                if (rn == 0) {
                    throw new IllegalStateException("reference trajectory reached the centre");
                }
                h = Math.min(h, 0.08 * Math.sqrt(rn * rn * rn / mu.doubleValue()));
                if (vn > 0) {
                    h = Math.min(h, 0.08 * rn / vn);
                }
                if (acc > 0) {
                    h = Math.min(h, 0.08 * Math.sqrt(rn / acc));
                }
            }
            if (thrusting) {
                h = Math.min(h, 0.08 * mass.doubleValue() / mdot.doubleValue());
                if (omegaNorm > 0) {
                    h = Math.min(h, 0.5 / omegaNorm);
                }
            }
            BigDecimal step = h >= remaining.doubleValue() ? remaining : bd(h);
            step(mu, gravity, r, v, dir, omega, thrust, mdot, mass, step);
            if (thrusting) {
                mass = mass.subtract(mdot.multiply(step, MC), MC);
            }
            t = t.add(step, MC);
        }
    }

    private static void step(BigDecimal mu, boolean gravity, BigDecimal[] r, BigDecimal[] v,
                             BigDecimal[] u, BigDecimal[] omega, BigDecimal thrust, BigDecimal mdot,
                             BigDecimal mass, BigDecimal h) {
        int n = ORDER;
        BigDecimal[][] R = new BigDecimal[3][n + 1];
        BigDecimal[][] V = new BigDecimal[3][n + 1];
        BigDecimal[][] U = u == null ? null : new BigDecimal[3][n + 1];
        BigDecimal[] Q = u == null ? null : new BigDecimal[n + 1];
        BigDecimal[] S = gravity ? new BigDecimal[n + 1] : null;
        BigDecimal[] W = gravity ? new BigDecimal[n + 1] : null;
        for (int i = 0; i < 3; i++) {
            R[i][0] = r[i];
            V[i][0] = v[i];
            if (U != null) {
                U[i][0] = u[i];
            }
        }
        if (U != null) {
            boolean turning = omega[0].signum() != 0 || omega[1].signum() != 0 || omega[2].signum() != 0;
            BigDecimal ratio = mdot.divide(mass, MC);
            Q[0] = thrust.divide(mass, MC);
            for (int k = 1; k <= n; k++) {
                Q[k] = Q[k - 1].multiply(ratio, MC);
                BigDecimal kk = BigDecimal.valueOf(k);
                for (int i = 0; i < 3; i++) {
                    int a = (i + 1) % 3;
                    int b = (i + 2) % 3;
                    U[i][k] = !turning ? ZERO
                        : omega[a].multiply(U[b][k - 1], MC).subtract(omega[b].multiply(U[a][k - 1], MC), MC)
                            .divide(kk, MC);
                }
            }
        }
        for (int k = 0; k < n; k++) {
            if (gravity) {
                BigDecimal s = ZERO;
                for (int j = 0; j <= k; j++) {
                    for (int i = 0; i < 3; i++) {
                        s = s.add(R[i][j].multiply(R[i][k - j], MC), MC);
                    }
                }
                S[k] = s;
                if (k == 0) {
                    W[0] = BigDecimal.ONE.divide(s.multiply(s.sqrt(MC), MC), MC);
                } else {
                    BigDecimal sum = ZERO;
                    for (int j = 1; j <= k; j++) {
                        // coefficient of (s^-3/2)' recurrence: -3/2 j - (k - j) = -(2k + j)/2
                        BigDecimal c = BigDecimal.valueOf(-(2L * k + j)).divide(BigDecimal.valueOf(2));
                        sum = sum.add(c.multiply(S[j], MC).multiply(W[k - j], MC), MC);
                    }
                    W[k] = sum.divide(S[0].multiply(BigDecimal.valueOf(k)), MC);
                }
            }
            BigDecimal next = BigDecimal.valueOf(k + 1L);
            for (int i = 0; i < 3; i++) {
                BigDecimal f = ZERO;
                if (gravity) {
                    BigDecimal g = ZERO;
                    for (int j = 0; j <= k; j++) {
                        g = g.add(W[j].multiply(R[i][k - j], MC), MC);
                    }
                    f = mu.multiply(g, MC).negate();
                }
                if (U != null) {
                    for (int j = 0; j <= k; j++) {
                        f = f.add(Q[j].multiply(U[i][k - j], MC), MC);
                    }
                }
                R[i][k + 1] = V[i][k].divide(next, MC);
                V[i][k + 1] = f.divide(next, MC);
            }
        }
        for (int i = 0; i < 3; i++) {
            r[i] = horner(R[i], h);
            v[i] = horner(V[i], h);
            if (U != null) {
                u[i] = horner(U[i], h);
            }
        }
    }

    private static BigDecimal horner(BigDecimal[] c, BigDecimal h) {
        BigDecimal acc = c[c.length - 1];
        for (int k = c.length - 2; k >= 0; k--) {
            acc = acc.multiply(h, MC).add(c[k], MC);
        }
        return acc;
    }

    /** Natural logarithm of x > 0 at working precision, by argument reduction and the atanh series. */
    static BigDecimal ln(BigDecimal x) {
        MathContext mc = new MathContext(60, RoundingMode.HALF_EVEN);
        BigDecimal y = x;
        int roots = 0;
        while (y.subtract(BigDecimal.ONE).abs().compareTo(new BigDecimal("0.01")) > 0) {
            y = y.sqrt(mc);
            roots++;
        }
        BigDecimal z = y.subtract(BigDecimal.ONE).divide(y.add(BigDecimal.ONE), mc);
        BigDecimal z2 = z.multiply(z, mc);
        BigDecimal term = z;
        BigDecimal sum = z;
        for (int k = 3; k < 80; k += 2) {
            term = term.multiply(z2, mc);
            sum = sum.add(term.divide(BigDecimal.valueOf(k), mc), mc);
        }
        return sum.multiply(BigDecimal.valueOf(2L << roots), mc);
    }
}
