package spacemod.plan;

import java.math.BigDecimal;
import java.math.MathContext;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The intended path in 50 digits, for tests: two-body motion and changes of velocity in node axes,
 * with no rounding to {@code double} anywhere between the craft's state and the answer. Written
 * apart from the planner's own arithmetic, which it checks.
 */
final class HighPrecision {
    private static final MathContext DIGITS = new MathContext(50);
    private static final BigDecimal TWO_PI =
            new BigDecimal("6.28318530717958647692528676655900576839433879875021164194989");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal FOUR = BigDecimal.valueOf(4);

    private final BigDecimal[] r;
    private final BigDecimal[] v;

    private HighPrecision(BigDecimal[] r, BigDecimal[] v) {
        this.r = r;
        this.v = v;
    }

    static HighPrecision of(StateVector state) {
        return new HighPrecision(exact(state.position()), exact(state.velocity()));
    }

    private static BigDecimal[] exact(Vector3 a) {
        return new BigDecimal[] {new BigDecimal(a.x()), new BigDecimal(a.y()),
                new BigDecimal(a.z())};
    }

    StateVector rounded() {
        return new StateVector(
                new Vector3(r[0].doubleValue(), r[1].doubleValue(), r[2].doubleValue()),
                new Vector3(v[0].doubleValue(), v[1].doubleValue(), v[2].doubleValue()));
    }

    /** {@code position} less this position. */
    Vector3 positionOff(Vector3 position) {
        return off(exact(position), r);
    }

    Vector3 velocityOff(Vector3 velocity) {
        return off(exact(velocity), v);
    }

    private static Vector3 off(BigDecimal[] x, BigDecimal[] from) {
        return new Vector3(x[0].subtract(from[0]).doubleValue(),
                x[1].subtract(from[1]).doubleValue(), x[2].subtract(from[2]).doubleValue());
    }

    /** The velocity changed by {@code (prograde, normal, radial)} m/s. */
    HighPrecision turned(Vector3 change) {
        BigDecimal[] prograde = unit(v);
        BigDecimal[] normal = unit(cross(r, v));
        BigDecimal[] radial = cross(prograde, normal);
        BigDecimal[] c = exact(change);
        BigDecimal[] turned = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            turned[i] = v[i].add(prograde[i].multiply(c[0]))
                    .add(normal[i].multiply(c[1]))
                    .add(radial[i].multiply(c[2]), DIGITS);
        }
        return new HighPrecision(r, turned);
    }

    /** The state {@code micros} later on the coast about {@code mu}. */
    HighPrecision after(double mu, long micros) {
        if (micros == 0) {
            return this;
        }
        BigDecimal m = new BigDecimal(mu);
        BigDecimal rootMu = m.sqrt(DIGITS);
        BigDecimal r0 = dot(r, r).sqrt(DIGITS);
        BigDecimal alpha = TWO.divide(r0, DIGITS).subtract(dot(v, v).divide(m, DIGITS), DIGITS);
        BigDecimal sigma = dot(r, v).divide(rootMu, DIGITS);
        BigDecimal seconds = BigDecimal.valueOf(micros, 6);
        if (alpha.signum() > 0) {
            BigDecimal period = TWO_PI.divide(
                    rootMu.multiply(alpha).multiply(alpha.sqrt(DIGITS), DIGITS), DIGITS);
            BigDecimal whole = seconds.divide(period, DIGITS)
                    .setScale(0, java.math.RoundingMode.HALF_EVEN);
            seconds = seconds.subtract(whole.multiply(period), DIGITS);
        }
        BigDecimal target = rootMu.multiply(seconds, DIGITS);
        int sign = target.signum();
        if (sign == 0) {
            return this;
        }
        // Newton's method kept inside a bracket: the left side only increases.
        double size = Math.abs(target.doubleValue()) / r0.doubleValue();
        if (alpha.signum() > 0) {
            size = Math.min(size, 1 / Math.sqrt(alpha.doubleValue()));
        } else if (alpha.signum() < 0) {
            // cosh of a large argument is too long a number to work with; on a fast hyperbola
            // the time over r0 is far past the root, which the doubling below reaches.
            size = Math.min(size, 30 / Math.sqrt(-alpha.doubleValue()));
        }
        BigDecimal near = BigDecimal.ZERO;
        BigDecimal far = null;
        BigDecimal chi = new BigDecimal(sign * size);
        for (int step = 0; step < 2_000; step++) {
            BigDecimal chi2 = chi.multiply(chi, DIGITS);
            BigDecimal[] c = stumpff(alpha.multiply(chi2, DIGITS));
            BigDecimal u0 = c[0];
            BigDecimal u1 = chi.multiply(c[1], DIGITS);
            BigDecimal u2 = chi2.multiply(c[2], DIGITS);
            BigDecimal u3 = chi2.multiply(chi).multiply(c[3], DIGITS);
            BigDecimal miss = r0.multiply(u1).add(sigma.multiply(u2)).add(u3)
                    .subtract(target, DIGITS);
            BigDecimal radius = r0.multiply(u0).add(sigma.multiply(u1)).add(u2, DIGITS);
            BigDecimal change = miss.divide(radius, DIGITS);
            if (change.abs().compareTo(chi.abs().movePointLeft(36)) <= 0) {
                BigDecimal f = BigDecimal.ONE.subtract(u2.divide(r0, DIGITS));
                BigDecimal g = r0.multiply(u1).add(sigma.multiply(u2))
                        .divide(rootMu, DIGITS);
                BigDecimal fDot = rootMu.multiply(u1).negate()
                        .divide(radius.multiply(r0), DIGITS);
                BigDecimal gDot = BigDecimal.ONE.subtract(u2.divide(radius, DIGITS));
                BigDecimal[] position = new BigDecimal[3];
                BigDecimal[] velocity = new BigDecimal[3];
                for (int i = 0; i < 3; i++) {
                    position[i] = f.multiply(r[i]).add(g.multiply(v[i]), DIGITS);
                    velocity[i] = fDot.multiply(r[i]).add(gDot.multiply(v[i]), DIGITS);
                }
                return new HighPrecision(position, velocity);
            }
            if (miss.signum() == sign) {
                far = chi.abs();
            } else {
                near = chi.abs();
            }
            BigDecimal next = chi.subtract(change, DIGITS);
            boolean inside = next.signum() == sign && next.abs().compareTo(near) > 0
                    && (far == null || next.abs().compareTo(far) < 0);
            if (!inside) {
                BigDecimal middle = far == null ? chi.abs().multiply(TWO)
                        : near.add(far).divide(TWO, DIGITS);
                next = sign > 0 ? middle : middle.negate();
            }
            chi = next;
        }
        throw new AssertionError("no solution of Kepler's equation");
    }

    /** c0 to c3 of z: series at z/4ⁿ, then n quadruplings of the argument. */
    private static BigDecimal[] stumpff(BigDecimal z) {
        int n = 0;
        BigDecimal x = z;
        while (x.abs().compareTo(new BigDecimal("0.5")) > 0) {
            x = x.divide(FOUR, DIGITS);
            n++;
        }
        BigDecimal minus = x.negate();
        BigDecimal c2 = BigDecimal.ZERO;
        BigDecimal c3 = BigDecimal.ZERO;
        BigDecimal factorial = new BigDecimal("0.5"); // 1/(2k+2)!
        BigDecimal power = BigDecimal.ONE;
        for (int k = 0; k < 22; k++) {
            if (k > 0) {
                factorial = factorial.divide(BigDecimal.valueOf((2L * k + 1) * (2 * k + 2)),
                        DIGITS);
            }
            c2 = c2.add(power.multiply(factorial), DIGITS);
            c3 = c3.add(power.multiply(factorial.divide(BigDecimal.valueOf(2L * k + 3), DIGITS)),
                    DIGITS);
            power = power.multiply(minus, DIGITS);
        }
        BigDecimal c0 = BigDecimal.ONE.subtract(x.multiply(c2), DIGITS);
        BigDecimal c1 = BigDecimal.ONE.subtract(x.multiply(c3), DIGITS);
        for (int i = 0; i < n; i++) {
            c3 = c2.add(c0.multiply(c3)).divide(FOUR, DIGITS);
            c2 = c1.multiply(c1).divide(TWO, DIGITS);
            c1 = c0.multiply(c1, DIGITS);
            c0 = c0.multiply(c0).multiply(TWO).subtract(BigDecimal.ONE, DIGITS);
        }
        return new BigDecimal[] {c0, c1, c2, c3};
    }

    private static BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0]).add(a[1].multiply(b[1])).add(a[2].multiply(b[2]), DIGITS);
    }

    private static BigDecimal[] cross(BigDecimal[] a, BigDecimal[] b) {
        return new BigDecimal[] {
            a[1].multiply(b[2]).subtract(a[2].multiply(b[1]), DIGITS),
            a[2].multiply(b[0]).subtract(a[0].multiply(b[2]), DIGITS),
            a[0].multiply(b[1]).subtract(a[1].multiply(b[0]), DIGITS)};
    }

    private static BigDecimal[] unit(BigDecimal[] a) {
        BigDecimal length = dot(a, a).sqrt(DIGITS);
        return new BigDecimal[] {a[0].divide(length, DIGITS), a[1].divide(length, DIGITS),
                a[2].divide(length, DIGITS)};
    }
}
