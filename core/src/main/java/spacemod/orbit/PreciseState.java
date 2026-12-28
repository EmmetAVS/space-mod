package spacemod.orbit;

import spacemod.orbit.PreciseLeg.DD;

/**
 * A position and velocity held to about 31 digits, coasted and changed without rounding to
 * {@code double} on the way. Internal to {@code core}: it is public only so that
 * {@code spacemod.plan} can use it for the path that a plan intends (CORE-08 R3). Everyone else
 * uses {@code spacemod.motion.Coast}.
 *
 * <p>A plan's intended path changes its velocity at several instants. Rounding the state at each
 * would leave an error in the velocity that grows with every coast after it. A {@code Coast} starts
 * from a state of doubles, so it cannot carry such a path.
 *
 * <p>This is no substitute for {@code Coast}: it has none of its refusals or guarantees, and it is
 * slower. Ask {@code Coast}, from {@link #rounded}, whether a state exists at all.
 *
 * <p>Immutable and thread-safe.
 */
public final class PreciseState {
    private static final DD ZERO = DD.of(0.0);
    private static final DD ONE = DD.of(1.0);
    private static final DD MILLION = DD.of(1e6);
    /** A step this small, relative to χ, leaves less than the arithmetic can hold. */
    private static final double CONVERGED = 1e-22;
    /** More than the halvings that take any bracket of doubles down to neighbours, twice over. */
    private static final int MOST_STEPS = 500;
    private static final int PATIENCE = 60;

    private final DD[] r;
    private final DD[] v;

    private PreciseState(DD[] r, DD[] v) {
        this.r = r;
        this.v = v;
    }

    public static PreciseState of(StateVector state) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        return new PreciseState(new DD[] {DD.of(r.x()), DD.of(r.y()), DD.of(r.z())},
                new DD[] {DD.of(v.x()), DD.of(v.y()), DD.of(v.z())});
    }

    /** The nearest state of doubles. */
    public StateVector rounded() {
        return new StateVector(new Vector3(r[0].hi(), r[1].hi(), r[2].hi()),
                new Vector3(v[0].hi(), v[1].hi(), v[2].hi()));
    }

    /** {@code position} less this position. */
    public Vector3 positionOff(Vector3 position) {
        return off(position, r);
    }

    /** {@code velocity} less this velocity. */
    public Vector3 velocityOff(Vector3 velocity) {
        return off(velocity, v);
    }

    private static Vector3 off(Vector3 x, DD[] from) {
        return new Vector3(DD.of(x.x()).minus(from[0]).hi(), DD.of(x.y()).minus(from[1]).hi(),
                DD.of(x.z()).minus(from[2]).hi());
    }

    /**
     * This state with its velocity changed by {@code change}, given in m/s along prograde
     * {@code v/|v|}, normal {@code (r × v)/|r × v|} and radial {@code prograde × normal}; null if
     * {@code v} or {@code r × v} is zero.
     */
    public PreciseState turned(Vector3 change) {
        DD[] prograde = unit(v);
        DD[] normal = unit(cross(r, v));
        if (prograde == null || normal == null) {
            return null;
        }
        DD[] radial = cross(prograde, normal);
        DD[] turned = new DD[3];
        for (int i = 0; i < 3; i++) {
            turned[i] = v[i].plus(prograde[i].times(DD.of(change.x())))
                    .plus(normal[i].times(DD.of(change.y())))
                    .plus(radial[i].times(DD.of(change.z())));
        }
        return new PreciseState(r, turned);
    }

    /**
     * The state {@code micros} microseconds later (earlier if negative) on the coast about a body
     * of gravitational parameter {@code mu} &gt; 0; null if it cannot be worked out.
     */
    public PreciseState after(double mu, long micros) {
        if (micros == 0) {
            return this;
        }
        DD m = DD.of(mu);
        DD rootMu = m.sqrt();
        DD r0 = dot(r, r).sqrt();
        DD alpha = DD.of(2.0).over(r0).minus(dot(v, v).over(m));
        DD sigma = dot(r, v).over(rootMu);
        long high = micros >> 32 << 32;
        DD seconds = DD.normal(high, micros - high).over(MILLION);
        if (alpha.hi() > 0.0) {
            DD period = DD.TWO_PI.over(rootMu.times(alpha).times(alpha.sqrt()));
            // The first quotient may be off by one where it is large; the second is not.
            for (int i = 0; i < 2; i++) {
                double whole = Math.rint(seconds.hi() / period.hi());
                seconds = seconds.minus(period.times(DD.of(whole)));
            }
        }
        DD target = rootMu.times(seconds);
        if (target.hi() == 0.0) {
            return this;
        }

        // r0·U1 + σ0·U2 + U3 = √μ·t. The left side increases with χ at the rate r > 0, so its one
        // root is kept in a bracket that Newton's method may not leave.
        double sign = Math.signum(target.hi());
        double near = 0.0;
        double far = Double.POSITIVE_INFINITY;
        DD chi = DD.of(sign * firstGuess(Math.abs(target.hi()), r0.hi(), sign * sigma.hi(),
                alpha.hi()));
        for (int step = 0; step < MOST_STEPS; step++) {
            DD chi2 = chi.times(chi);
            DD[] c = PreciseLeg.stumpff(alpha.times(chi2));
            DD u0 = c[0];
            DD u1 = chi.times(c[1]);
            DD u2 = chi2.times(c[2]);
            DD u3 = chi2.times(chi).times(c[3]);
            DD miss = r0.times(u1).plus(sigma.times(u2)).plus(u3).minus(target);
            DD radius = r0.times(u0).plus(sigma.times(u1)).plus(u2);
            double size = Math.abs(chi.hi());
            boolean finite = Double.isFinite(miss.hi()) && Double.isFinite(radius.hi());
            if (finite && Math.abs(miss.hi()) <= Math.abs(radius.hi()) * size * CONVERGED) {
                return at(m, rootMu, r0, sigma, u0, u1, u2, radius);
            }
            // Overflow happens only beyond the root.
            if (!finite || sign * miss.hi() > 0.0) {
                far = size;
            } else {
                near = size;
            }
            double next = finite ? chi.hi() - miss.hi() / radius.hi() : Double.NaN;
            boolean inside = sign * next > near && sign * next < far;
            // Newton's method may creep towards the root; after a while, halve every other time.
            boolean halve = step >= PATIENCE && step % 2 == 0;
            if (inside && next != chi.hi() && !halve) {
                chi = chi.minus(miss.over(radius));
            } else if (finite && next == chi.hi()) {
                // Newton's step is below a rounding of χ: apply it in full precision and finish.
                return finish(m, rootMu, r0, sigma, alpha, chi.minus(miss.over(radius)));
            } else {
                double middle = middle(near, far, size);
                if (middle == near || middle == far) {
                    // No double lies between: the root is found as closely as χ can be held.
                    return finite ? finish(m, rootMu, r0, sigma, alpha,
                            chi.minus(miss.over(radius))) : null;
                }
                chi = DD.of(sign * middle);
            }
        }
        return null;
    }

    /**
     * Where to begin the search for |χ|. {@code time} is √μ|t| and {@code outward} is σ0 with the
     * sign of {@code t}. On an open path far from the start, |χ| grows only as the logarithm of the
     * time, so a guess in proportion to the time would take about a step for every {@code r0}
     * travelled.
     */
    private static double firstGuess(double time, double r0, double outward, double alpha) {
        double first = time / r0;
        if (alpha > 0.0) {
            return Math.min(first, 1.0 / Math.sqrt(alpha));
        }
        // Near a parabola the cube term leads.
        first = Math.min(first, Math.cbrt(6.0 * time));
        if (alpha < 0.0) {
            // Where the exponentials lead: time = e^(kχ) (r0 k² + σ k + 1) / 2k³.
            double k = Math.sqrt(-alpha);
            double ratio = 2.0 * k * k * k * time / (r0 * k * k + outward * k + 1.0);
            if (ratio > Math.E && ratio < Double.POSITIVE_INFINITY) {
                first = Math.min(first, Math.log(ratio) / k);
            }
        }
        return first;
    }

    /** A point between the ends of the bracket, by orders of magnitude while they are far apart. */
    private static double middle(double near, double far, double size) {
        if (far == Double.POSITIVE_INFINITY) {
            return 2.0 * size;
        }
        return near > 0.0 && far > 4.0 * near ? Math.sqrt(near) * Math.sqrt(far)
                : 0.5 * (near + far);
    }

    /** The state at {@code chi}, which is as close to the root as it can be made. */
    private PreciseState finish(DD mu, DD rootMu, DD r0, DD sigma, DD alpha, DD chi) {
        DD chi2 = chi.times(chi);
        DD[] c = PreciseLeg.stumpff(alpha.times(chi2));
        DD u1 = chi.times(c[1]);
        DD u2 = chi2.times(c[2]);
        return at(mu, rootMu, r0, sigma, c[0], u1, u2,
                r0.times(c[0]).plus(sigma.times(u1)).plus(u2));
    }

    /** The state where the universal functions have these values. */
    private PreciseState at(DD mu, DD rootMu, DD r0, DD sigma, DD u0, DD u1, DD u2, DD radius) {
        DD f = ONE.minus(u2.over(r0));
        DD g = r0.times(u1).plus(sigma.times(u2)).over(rootMu);
        DD fDot = ZERO.minus(rootMu.times(u1).over(radius.times(r0)));
        DD gDot = ONE.minus(u2.over(radius));
        DD[] position = new DD[3];
        DD[] velocity = new DD[3];
        for (int i = 0; i < 3; i++) {
            position[i] = f.times(r[i]).plus(g.times(v[i]));
            velocity[i] = fDot.times(r[i]).plus(gDot.times(v[i]));
            if (!Double.isFinite(position[i].hi()) || !Double.isFinite(velocity[i].hi())) {
                return null;
            }
        }
        return new PreciseState(position, velocity);
    }

    private static DD dot(DD[] a, DD[] b) {
        return a[0].times(b[0]).plus(a[1].times(b[1])).plus(a[2].times(b[2]));
    }

    private static DD[] cross(DD[] a, DD[] b) {
        return new DD[] {a[1].times(b[2]).minus(a[2].times(b[1])),
                a[2].times(b[0]).minus(a[0].times(b[2])),
                a[0].times(b[1]).minus(a[1].times(b[0]))};
    }

    /** The unit vector along {@code a}, or null if it is zero or not finite. */
    private static DD[] unit(DD[] a) {
        double big = Math.max(Math.abs(a[0].hi()),
                Math.max(Math.abs(a[1].hi()), Math.abs(a[2].hi())));
        if (!(big > 0.0 && big < Double.POSITIVE_INFINITY)) {
            return null;
        }
        // Near 1 first, by a power of two, which is exact: no square overflows or underflows.
        double scale = Math.scalb(1.0, -Math.getExponent(big));
        DD[] s = {a[0].scaled(scale), a[1].scaled(scale), a[2].scaled(scale)};
        DD length = dot(s, s).sqrt();
        return new DD[] {s[0].over(length), s[1].over(length), s[2].over(length)};
    }
}
