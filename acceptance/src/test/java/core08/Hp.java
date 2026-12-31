package core08;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import spacemod.flight.Burn;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-06 R2 (gravity, a turning thrust, a falling mass) solved by Taylor series of order 32 in 40-digit
 * decimal arithmetic. Taken from CORE-06's suite, without exhaustion.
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

    static BigDecimal[] bd3(Vector3 x) {
        return new BigDecimal[] {bd(x.x()), bd(x.y()), bd(x.z())};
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
    static double distance(BigDecimal[] a, Vector3 w) {
        BigDecimal[] b = bd3(w);
        BigDecimal[] d = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            d[i] = a[i].subtract(b[i]);
        }
        return norm(d).doubleValue();
    }

    record Solution(BigDecimal[] r, BigDecimal[] v, BigDecimal propellant) {}

    /** The state at {@code burn.end()} of a craft that has the given state at {@code burn.start()}. */
    static Solution burn(double mu, Propulsion engine, StateVector from, double propellant, Burn burn) {
        BigDecimal total = seconds(burn.end() - burn.start());
        BigDecimal[] r = bd3(from.position());
        BigDecimal[] v = bd3(from.velocity());
        BigDecimal thrust = bd(burn.throttle()).multiply(bd(engine.maxThrust()), MC);
        BigDecimal mdot = thrust.divide(bd(engine.exhaustVelocity()), MC);
        BigDecimal used = mdot.multiply(total, MC);
        if (used.compareTo(bd(propellant)) >= 0) {
            throw new IllegalArgumentException("the propellant runs out");
        }
        BigDecimal[] u = bd3(burn.direction());
        BigDecimal un = norm(u);
        for (int i = 0; i < 3; i++) {
            u[i] = u[i].divide(un, MC);
        }
        integrate(bd(mu), r, v, u, bd3(burn.angularVelocity()), thrust, mdot,
            bd(engine.dryMass()).add(bd(propellant)), total);
        return new Solution(r, v, bd(propellant).subtract(used, MC));
    }

    /** Advances r and v in place by {@code duration} seconds. u is null when there is no thrust. */
    private static void integrate(BigDecimal mu, BigDecimal[] r, BigDecimal[] v, BigDecimal[] u,
                                  BigDecimal[] omega, BigDecimal thrust, BigDecimal mdot,
                                  BigDecimal mass0, BigDecimal duration) {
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
}
