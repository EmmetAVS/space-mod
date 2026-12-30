package spacemod.plan;

import java.math.BigDecimal;
import java.math.MathContext;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The intended path in 50 digits or more, for tests: two-body motion and changes of velocity in node axes,
 * with no rounding to {@code double} anywhere between the craft's state and the answer. Written
 * apart from the planner's own arithmetic, which it checks.
 */
final class HighPrecision {
    private static final int LEAST_DIGITS = 50;
    private static final int MOST_DIGITS = 260;
    /** 16 (4 arctan(1/5) − arctan(1/239)) / 2, by Machin's formula. */
    private static final BigDecimal TWO_PI = arcTangentOfInverse(5).multiply(BigDecimal.valueOf(4))
            .subtract(arcTangentOfInverse(239)).multiply(BigDecimal.valueOf(8));
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal FOUR = BigDecimal.valueOf(4);

    private final BigDecimal[] r;
    private final BigDecimal[] v;
    private final MathContext digits;

    private HighPrecision(BigDecimal[] r, BigDecimal[] v, MathContext digits) {
        this.r = r;
        this.v = v;
        this.digits = digits;
    }

    static HighPrecision of(StateVector state) {
        return new HighPrecision(exact(state.position()), exact(state.velocity()),
                new MathContext(LEAST_DIGITS));
    }

    /**
     * With digits enough for a plan of {@code nodes} nodes in R4's ranges: a coast of arrival
     * sensitivity 100 m multiplies a relative error by up to 100 m · 2⁵³ / 6.4e6 m, 11 digits.
     */
    static HighPrecision of(StateVector state, int nodes) {
        int digits = LEAST_DIGITS + 12 * nodes;
        if (digits > MOST_DIGITS) {
            throw new IllegalArgumentException("too many nodes: " + nodes);
        }
        return new HighPrecision(exact(state.position()), exact(state.velocity()),
                new MathContext(digits));
    }

    private static BigDecimal arcTangentOfInverse(int n) {
        MathContext digits = new MathContext(MOST_DIGITS + 20);
        BigDecimal power = BigDecimal.ONE.divide(BigDecimal.valueOf(n), digits);
        BigDecimal sum = BigDecimal.ZERO;
        for (int k = 0; k < 2 * MOST_DIGITS; k++) {
            BigDecimal term = power.divide(BigDecimal.valueOf(2L * k + 1), digits);
            sum = k % 2 == 0 ? sum.add(term, digits) : sum.subtract(term, digits);
            power = power.divide(BigDecimal.valueOf((long) n * n), digits);
        }
        return sum;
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
                    .add(radial[i].multiply(c[2]), digits);
        }
        return new HighPrecision(r, turned, digits);
    }

    /**
     * How far one step of a {@code double} in the velocity here moves the position {@code micros}
     * later, m: the velocity is multiplied by 1 + 2⁻⁵³ (R4, "arrival sensitivity").
     */
    double sensitivity(double mu, long micros) {
        BigDecimal factor = BigDecimal.ONE.add(BigDecimal.ONE.divide(TWO.pow(53)));
        BigDecimal[] faster = {v[0].multiply(factor), v[1].multiply(factor),
                v[2].multiply(factor)};
        BigDecimal[] moved = new HighPrecision(r, faster, digits).after(mu, micros).r;
        BigDecimal[] there = after(mu, micros).r;
        return new Vector3(moved[0].subtract(there[0]).doubleValue(),
                moved[1].subtract(there[1]).doubleValue(),
                moved[2].subtract(there[2]).doubleValue()).norm();
    }

    /** The state {@code micros} later on the coast about {@code mu}. */
    HighPrecision after(double mu, long micros) {
        if (micros == 0) {
            return this;
        }
        BigDecimal m = new BigDecimal(mu);
        BigDecimal rootMu = m.sqrt(digits);
        BigDecimal r0 = dot(r, r).sqrt(digits);
        BigDecimal alpha = TWO.divide(r0, digits).subtract(dot(v, v).divide(m, digits), digits);
        BigDecimal sigma = dot(r, v).divide(rootMu, digits);
        BigDecimal seconds = BigDecimal.valueOf(micros, 6);
        if (alpha.signum() > 0) {
            BigDecimal period = TWO_PI.divide(
                    rootMu.multiply(alpha).multiply(alpha.sqrt(digits), digits), digits);
            BigDecimal whole = seconds.divide(period, digits)
                    .setScale(0, java.math.RoundingMode.HALF_EVEN);
            seconds = seconds.subtract(whole.multiply(period), digits);
        }
        BigDecimal target = rootMu.multiply(seconds, digits);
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
            BigDecimal chi2 = chi.multiply(chi, digits);
            BigDecimal[] c = stumpff(alpha.multiply(chi2, digits));
            BigDecimal u0 = c[0];
            BigDecimal u1 = chi.multiply(c[1], digits);
            BigDecimal u2 = chi2.multiply(c[2], digits);
            BigDecimal u3 = chi2.multiply(chi).multiply(c[3], digits);
            BigDecimal miss = r0.multiply(u1).add(sigma.multiply(u2)).add(u3)
                    .subtract(target, digits);
            BigDecimal radius = r0.multiply(u0).add(sigma.multiply(u1)).add(u2, digits);
            BigDecimal change = miss.divide(radius, digits);
            if (change.abs().compareTo(chi.abs().movePointLeft(digits.getPrecision() - 14)) <= 0) {
                BigDecimal f = BigDecimal.ONE.subtract(u2.divide(r0, digits));
                BigDecimal g = r0.multiply(u1).add(sigma.multiply(u2))
                        .divide(rootMu, digits);
                BigDecimal fDot = rootMu.multiply(u1).negate()
                        .divide(radius.multiply(r0), digits);
                BigDecimal gDot = BigDecimal.ONE.subtract(u2.divide(radius, digits));
                BigDecimal[] position = new BigDecimal[3];
                BigDecimal[] velocity = new BigDecimal[3];
                for (int i = 0; i < 3; i++) {
                    position[i] = f.multiply(r[i]).add(g.multiply(v[i]), digits);
                    velocity[i] = fDot.multiply(r[i]).add(gDot.multiply(v[i]), digits);
                }
                return new HighPrecision(position, velocity, digits);
            }
            if (miss.signum() == sign) {
                far = chi.abs();
            } else {
                near = chi.abs();
            }
            BigDecimal next = chi.subtract(change, digits);
            boolean inside = next.signum() == sign && next.abs().compareTo(near) > 0
                    && (far == null || next.abs().compareTo(far) < 0);
            if (!inside) {
                BigDecimal middle = far == null ? chi.abs().multiply(TWO)
                        : near.add(far).divide(TWO, digits);
                next = sign > 0 ? middle : middle.negate();
            }
            chi = next;
        }
        throw new AssertionError("no solution of Kepler's equation");
    }

    /** c0 to c3 of z: series at z/4ⁿ, then n quadruplings of the argument. */
    private BigDecimal[] stumpff(BigDecimal z) {
        int n = 0;
        BigDecimal x = z;
        while (x.abs().compareTo(new BigDecimal("0.5")) > 0) {
            x = x.divide(FOUR, digits);
            n++;
        }
        BigDecimal minus = x.negate();
        BigDecimal c2 = BigDecimal.ZERO;
        BigDecimal c3 = BigDecimal.ZERO;
        BigDecimal factorial = new BigDecimal("0.5"); // 1/(2k+2)!
        BigDecimal power = BigDecimal.ONE;
        // Each term is smaller by at least 0.5 / (4 · 5) = 1/40.
        for (int k = 0; k < digits.getPrecision() * 5 / 8; k++) {
            if (k > 0) {
                factorial = factorial.divide(BigDecimal.valueOf((2L * k + 1) * (2 * k + 2)),
                        digits);
            }
            c2 = c2.add(power.multiply(factorial), digits);
            c3 = c3.add(power.multiply(factorial.divide(BigDecimal.valueOf(2L * k + 3), digits)),
                    digits);
            power = power.multiply(minus, digits);
        }
        BigDecimal c0 = BigDecimal.ONE.subtract(x.multiply(c2), digits);
        BigDecimal c1 = BigDecimal.ONE.subtract(x.multiply(c3), digits);
        for (int i = 0; i < n; i++) {
            c3 = c2.add(c0.multiply(c3)).divide(FOUR, digits);
            c2 = c1.multiply(c1).divide(TWO, digits);
            c1 = c0.multiply(c1, digits);
            c0 = c0.multiply(c0).multiply(TWO).subtract(BigDecimal.ONE, digits);
        }
        return new BigDecimal[] {c0, c1, c2, c3};
    }

    private BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0]).add(a[1].multiply(b[1])).add(a[2].multiply(b[2]), digits);
    }

    private BigDecimal[] cross(BigDecimal[] a, BigDecimal[] b) {
        return new BigDecimal[] {
            a[1].multiply(b[2]).subtract(a[2].multiply(b[1]), digits),
            a[2].multiply(b[0]).subtract(a[0].multiply(b[2]), digits),
            a[0].multiply(b[1]).subtract(a[1].multiply(b[0]), digits)};
    }

    private BigDecimal[] unit(BigDecimal[] a) {
        BigDecimal length = dot(a, a).sqrt(digits);
        return new BigDecimal[] {a[0].divide(length, digits), a[1].divide(length, digits),
                a[2].divide(length, digits)};
    }
}
