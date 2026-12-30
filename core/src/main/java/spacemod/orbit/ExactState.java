package spacemod.orbit;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * A position and velocity held to a chosen number of digits, coasted and changed without rounding
 * to {@code double} on the way. Internal to {@code core}: it is public only so that
 * {@code spacemod.plan} can use it for the path that a plan intends (CORE-08 R3).
 *
 * <p>{@link PreciseState} is much faster and serves for one coast. A chain of coasts and changes of
 * velocity can multiply an error by thousands at every link (on very elongated paths), so no fixed
 * number of digits serves them all: the caller follows the chain at two precisions and adds digits
 * until they agree.
 *
 * <p>Immutable and thread-safe.
 */
public final class ExactState {
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal FOUR = BigDecimal.valueOf(4);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    /** Far more than the halvings that a bracket of this precision needs. */
    private static final int MOST_STEPS = 2_000;
    /** After this many, every other step halves the bracket: Newton's method may creep. */
    private static final int PATIENCE = 60;
    /**
     * The most quadruplings of an argument: enough for 10^30 radians of an ellipse. Beyond it, as
     * on a hyperbola at an absurd speed, the state could not be written down anyway.
     */
    private static final int MOST_QUADRUPLINGS = 100;
    /** Digits of the last few, which rounding leaves unsettled. */
    private static final int SPARE = 12;

    private final MathContext digits;
    private final BigDecimal[] r;
    private final BigDecimal[] v;

    private ExactState(MathContext digits, BigDecimal[] r, BigDecimal[] v) {
        this.digits = digits;
        this.r = r;
        this.v = v;
    }

    /** The state of doubles, taken as exact, to be followed to {@code digits} digits. */
    public static ExactState of(StateVector state, int digits) {
        return new ExactState(new MathContext(digits), exact(state.position()),
                exact(state.velocity()));
    }

    /** The nearest state of 31 digits; null if it is beyond the range of a {@code double}. */
    public PreciseState precise() {
        for (int i = 0; i < 3; i++) {
            if (!Double.isFinite(r[i].doubleValue()) || !Double.isFinite(v[i].doubleValue())) {
                return null;
            }
        }
        return PreciseState.of(split(r), split(v));
    }

    /** This state with its velocity changed as {@link PreciseState#turned} does it, or null. */
    public ExactState turned(Vector3 change) {
        BigDecimal[] prograde = unit(v);
        BigDecimal[] normal = unit(cross(r, v));
        if (prograde == null || normal == null) {
            return null;
        }
        BigDecimal[] radial = cross(prograde, normal);
        BigDecimal[] c = exact(change);
        BigDecimal[] turned = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            turned[i] = v[i].add(prograde[i].multiply(c[0], digits), digits)
                    .add(normal[i].multiply(c[1], digits), digits)
                    .add(radial[i].multiply(c[2], digits), digits);
        }
        return new ExactState(digits, r, turned);
    }

    /**
     * The state {@code micros} microseconds later (earlier if negative) on the coast about a body
     * of gravitational parameter {@code mu} &gt; 0; null if it cannot be worked out.
     */
    public ExactState after(double mu, long micros) {
        if (micros == 0) {
            return this;
        }
        try {
            return coasted(new BigDecimal(mu), BigDecimal.valueOf(micros, 6));
        } catch (ArithmeticException e) {
            // A radial path through the centre, or numbers too large even for BigDecimal.
            return null;
        }
    }

    /**
     * Kepler's equation in universal variables, {@code r0·U1 + σ0·U2 + U3 = √μ·t}. The left side
     * increases with χ, so Newton's method is kept inside a bracket round its one root.
     */
    private ExactState coasted(BigDecimal mu, BigDecimal seconds) {
        BigDecimal rootMu = mu.sqrt(digits);
        BigDecimal r0 = dot(r, r).sqrt(digits);
        BigDecimal alpha = TWO.divide(r0, digits).subtract(dot(v, v).divide(mu, digits), digits);
        BigDecimal sigma = dot(r, v).divide(rootMu, digits);
        BigDecimal target = rootMu.multiply(seconds, digits);
        int sign = target.signum();

        double guess = PreciseState.firstGuess(Math.abs(target.doubleValue()), r0.doubleValue(),
                sign * sigma.doubleValue(), alpha.doubleValue());
        if (alpha.signum() > 0) {
            // On an ellipse χ√α is the eccentric anomaly gone through, within 2 of the mean one.
            guess = Math.abs(target.doubleValue()) * alpha.doubleValue();
        }
        if (!(guess > 0 && guess < Double.POSITIVE_INFINITY)) {
            guess = 1; // only for numbers beyond a double: the bracket finds the root from here
        }
        BigDecimal near = BigDecimal.ZERO;
        BigDecimal far = null;
        BigDecimal chi = new BigDecimal(sign * guess);
        for (int step = 0; step < MOST_STEPS; step++) {
            BigDecimal chi2 = chi.multiply(chi, digits);
            BigDecimal[] c = stumpff(alpha.multiply(chi2, digits));
            BigDecimal u1 = chi.multiply(c[1], digits);
            BigDecimal u2 = chi2.multiply(c[2], digits);
            BigDecimal u3 = chi2.multiply(chi, digits).multiply(c[3], digits);
            BigDecimal miss = r0.multiply(u1, digits).add(sigma.multiply(u2, digits), digits)
                    .add(u3, digits).subtract(target, digits);
            BigDecimal radius = r0.multiply(c[0], digits)
                    .add(sigma.multiply(u1, digits), digits).add(u2, digits);
            BigDecimal change = miss.divide(radius, digits);
            BigDecimal close = chi.abs().movePointLeft(digits.getPrecision() - SPARE);
            // Or the bracket is as narrow as that, where rounding keeps the step larger.
            if (change.abs().compareTo(close) <= 0
                    || far != null && far.subtract(near).compareTo(close) <= 0) {
                return at(mu, rootMu, r0, c[0], u1, u2, radius);
            }
            if (miss.signum() == sign) {
                far = chi.abs();
            } else {
                near = chi.abs();
            }
            BigDecimal next = chi.subtract(change, digits);
            boolean inside = next.signum() == sign && next.abs().compareTo(near) > 0
                    && (far == null || next.abs().compareTo(far) < 0);
            if (!inside || step >= PATIENCE && step % 2 == 0) {
                BigDecimal middle = far == null ? chi.abs().multiply(TWO, digits)
                        : near.add(far).multiply(HALF, digits);
                next = sign > 0 ? middle : middle.negate();
            }
            chi = next;
        }
        return null;
    }

    private ExactState at(BigDecimal mu, BigDecimal rootMu, BigDecimal r0, BigDecimal u0,
            BigDecimal u1, BigDecimal u2, BigDecimal radius) {
        BigDecimal f = BigDecimal.ONE.subtract(u2.divide(r0, digits), digits);
        BigDecimal sigma = dot(r, v).divide(rootMu, digits);
        BigDecimal g = r0.multiply(u1, digits).add(sigma.multiply(u2, digits), digits)
                .divide(rootMu, digits);
        BigDecimal fDot = rootMu.multiply(u1, digits).negate()
                .divide(radius.multiply(r0, digits), digits);
        BigDecimal gDot = BigDecimal.ONE.subtract(u2.divide(radius, digits), digits);
        BigDecimal[] position = new BigDecimal[3];
        BigDecimal[] velocity = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            position[i] = f.multiply(r[i], digits).add(g.multiply(v[i], digits), digits);
            velocity[i] = fDot.multiply(r[i], digits).add(gDot.multiply(v[i], digits), digits);
        }
        return new ExactState(digits, position, velocity);
    }

    /** c0 to c3 of z: series at z/4ⁿ, then n quadruplings of the argument. */
    private BigDecimal[] stumpff(BigDecimal z) {
        int n = 0;
        BigDecimal x = z;
        while (x.abs().compareTo(HALF) > 0) {
            x = x.divide(FOUR, digits);
            if (++n > MOST_QUADRUPLINGS) {
                throw new ArithmeticException("argument too large");
            }
        }
        BigDecimal minus = x.negate();
        BigDecimal least = BigDecimal.ONE.movePointLeft(digits.getPrecision() + 2);
        BigDecimal c2 = BigDecimal.ZERO;
        BigDecimal c3 = BigDecimal.ZERO;
        BigDecimal term = HALF; // (−x)ᵏ/(2k+2)!
        for (int k = 0; term.abs().compareTo(least) > 0; k++) {
            c2 = c2.add(term, digits);
            c3 = c3.add(term.divide(BigDecimal.valueOf(2L * k + 3), digits), digits);
            term = term.multiply(minus, digits)
                    .divide(BigDecimal.valueOf((2L * k + 3) * (2 * k + 4)), digits);
        }
        BigDecimal c0 = BigDecimal.ONE.subtract(x.multiply(c2), digits);
        BigDecimal c1 = BigDecimal.ONE.subtract(x.multiply(c3), digits);
        for (int i = 0; i < n; i++) {
            c3 = c2.add(c0.multiply(c3, digits), digits).divide(FOUR, digits);
            c2 = c1.multiply(c1, digits).divide(TWO, digits);
            c1 = c0.multiply(c1, digits);
            c0 = c0.multiply(c0, digits).multiply(TWO, digits)
                    .subtract(BigDecimal.ONE, digits);
        }
        return new BigDecimal[] {c0, c1, c2, c3};
    }

    private static BigDecimal[] exact(Vector3 a) {
        return new BigDecimal[] {new BigDecimal(a.x()), new BigDecimal(a.y()),
                new BigDecimal(a.z())};
    }

    /** Each component as a double and what that leaves out. */
    private static double[][] split(BigDecimal[] a) {
        double[][] parts = new double[3][2];
        for (int i = 0; i < 3; i++) {
            parts[i][0] = a[i].doubleValue();
            parts[i][1] = a[i].subtract(new BigDecimal(parts[i][0])).doubleValue();
        }
        return parts;
    }

    private BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0], digits).add(a[1].multiply(b[1], digits), digits)
                .add(a[2].multiply(b[2], digits), digits);
    }

    private BigDecimal[] cross(BigDecimal[] a, BigDecimal[] b) {
        return new BigDecimal[] {
            a[1].multiply(b[2], digits).subtract(a[2].multiply(b[1], digits), digits),
            a[2].multiply(b[0], digits).subtract(a[0].multiply(b[2], digits), digits),
            a[0].multiply(b[1], digits).subtract(a[1].multiply(b[0], digits), digits)};
    }

    /** The unit vector along {@code a}, or null if it is zero. */
    private BigDecimal[] unit(BigDecimal[] a) {
        BigDecimal length = dot(a, a).sqrt(digits);
        if (length.signum() == 0) {
            return null;
        }
        return new BigDecimal[] {a[0].divide(length, digits), a[1].divide(length, digits),
                a[2].divide(length, digits)};
    }
}
