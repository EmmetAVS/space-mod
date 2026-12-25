package spacemod.orbit;

import java.util.Objects;
import spacemod.orbit.PreciseLeg.DD;

/**
 * The two-body motion through one state, worked out once so that the state at any other instant is
 * accurate however far away it is (CORE-14 R1 to R3). Internal to {@code core}: it is public only
 * so that {@code spacemod.motion}, {@code spacemod.flight}, {@code spacemod.trajectory} and
 * {@code spacemod.events} can share it. Everyone else uses {@code spacemod.motion.Coast}.
 *
 * <p>The orbit is described from its periapsis P: the unit vectors towards P and a quarter turn
 * ahead of it, the periapsis distance, the eccentricity and α = 1/a, all formed in double-double
 * arithmetic (about 31 digits) from the exact doubles of the state and then rounded. Two numbers
 * stay double-double: the time from periapsis to the state, and the period. A query adds the
 * elapsed time to the first in double-double and takes out the nearest whole number of periods, so
 * rounding grows with neither the elapsed time nor the number of revolutions. What is left, at
 * most half a period, is solved in double from periapsis, where every sum that gives the state
 * adds components at right angles and nothing cancels.
 *
 * <p>A coast so fast that the body cannot bend or slow it by a part in 10¹⁷ is a straight line, and
 * is calculated as one (see {@link #STRAIGHT}).
 *
 * <p>Lengths and times are first scaled by powers of two, which is exact, so that |r₀| and μ are
 * near 1. No magnitude of the inputs then overflows or underflows on its own.
 *
 * <p>Immutable and thread-safe. No method throws, except for null arguments.
 */
public final class PreparedCoast {
    /** Supported coast (CORE-14, Terms). */
    private static final double MU_MIN = 1e-2;
    private static final double MU_MAX = 2e20;
    private static final double R_MIN = 10.0;
    private static final double R_MAX = 1.5e13;
    private static final double ECC_MAX = 10.0;
    private static final double TIME_SCALE_MIN = 100.0;
    /** The near-radial limit as a fraction of |r₀|. */
    private static final double FRACTION = SolverSettings.DEFAULT.minimumDistanceFraction();
    /** Every supported coast needs a small fraction of this. */
    private static final int MAX_ITERATIONS = 200;
    /**
     * With k = |r₀|·|v₀|²/μ, gravity changes the velocity by about 1/k of itself, and the position by
     * about ln(k)/k of |r₀| or of the way covered. Close to the centre the speed grows by up to
     * 1/FRACTION times 1/k, and nothing is given closer in. From this scaled speed on, k is above
     * 10²⁴ and all of that is below 10⁻¹⁷, far less than a rounding. The square of the speed, which
     * may be too large for a double, is then never needed.
     */
    private static final double STRAIGHT = 0x1p41;
    private static final DD ZERO = DD.of(0.0);
    private static final DD ONE = DD.of(1.0);
    private static final DD MILLION = DD.of(1e6);

    /** A state, or the reason why there is none; exactly one of the two is null. */
    public record Outcome(StateVector state, FailureReason reason, String message) {
        static Outcome failed(FailureReason reason, String message) {
            return new Outcome(null, reason, message);
        }
    }

    private final StateVector anchor;
    /** Why no state but the anchor can be given, or null. */
    private final Outcome refusal;
    private final boolean supported;

    /** One scaled length is 2^lengthPower metres and one scaled time 2^timePower seconds. */
    private final int lengthPower;
    private final int timePower;
    /** The scaled anchor of a straight line; null for a conic. */
    private final StateVector line;

    // Everything below is in scaled units.
    private final double rp;
    private final double ra;
    private final double ecc;
    private final double alpha;
    private final double sqrtMu;
    private final double sqrtP;
    private final double momentum;
    private final Vector3 pHat;
    private final Vector3 qHat;
    /** From periapsis to the anchor. */
    private final DD start;
    /** Null unless the orbit is an ellipse. */
    private final DD period;
    private final double halfPeriod;
    /** The coast has states only between these elapsed times; null where it is not limited. */
    private final DD enters;
    private final DD left;

    public PreparedCoast(StateVector state, double mu) {
        anchor = Objects.requireNonNull(state, "state");
        String invalid = KeplerPropagator.validate(state, mu, 0.0);
        if (invalid != null) {
            refusal = Outcome.failed(FailureReason.INVALID_INPUT, invalid);
        } else if (KeplerPropagator.isExactlyRadial(state.position(), state.velocity())) {
            refusal = Outcome.failed(FailureReason.UNSUPPORTED_RADIAL,
                    "initial state is purely radial (r x v = 0)");
        } else {
            refusal = null;
        }
        if (refusal != null) {
            supported = false;
            lengthPower = timePower = 0;
            rp = ra = ecc = alpha = sqrtMu = sqrtP = momentum = Double.NaN;
            pHat = qHat = Vector3.ZERO;
            line = null;
            start = period = enters = left = null;
            halfPeriod = Double.NaN;
            return;
        }

        // One unit of length is the power of two at or below |r₀|'s largest component, and one of
        // time makes μ lie in [1, 4).
        Vector3 r = state.position();
        lengthPower = exponent(Math.max(Math.abs(r.x()),
                Math.max(Math.abs(r.y()), Math.abs(r.z()))));
        int muPower = 3 * lengthPower - exponent(mu);
        int naturalTime = Math.floorDiv(muPower + 1, 2);
        r = scaled(r, -lengthPower);
        Vector3 v = state.velocity();
        double fastest = Math.max(Math.abs(v.x()), Math.max(Math.abs(v.y()), Math.abs(v.z())));
        double distance = KeplerPropagator.scaledNorm(state.position());
        boolean inRange = mu >= MU_MIN && mu <= MU_MAX && distance >= R_MIN && distance <= R_MAX
                && distance * Math.sqrt(distance / mu) >= TIME_SCALE_MIN;
        if (Math.scalb(fastest, naturalTime - lengthPower) >= STRAIGHT) {
            // The unit of time is now the one in which the speed is near 1.
            timePower = lengthPower - exponent(fastest);
            Vector3 u = scaled(v, timePower - lengthPower);
            line = new StateVector(r, u);
            DD r2 = dot(r, r);
            DD u2 = dot(u, u);
            // Nearest to the centre at -start, at the distance |r × u|/|u|.
            start = dot(r, u).over(u2);
            DD miss = norm(r, u).over(u2.sqrt());
            DD limit = r2.sqrt().times(DD.of(FRACTION));
            boolean near = miss.hi() < limit.hi();
            DD window = near ? root(limit.times(limit).minus(miss.times(miss))).over(u2.sqrt())
                    : null;
            enters = near && start.hi() < 0.0 ? ZERO.minus(window).minus(start) : null;
            left = near && start.hi() >= 0.0 ? window.minus(start) : null;
            rp = miss.hi();
            // e² = 1 + (h·|v|/μ)², less 2/k of the last term. The factors 2⁻⁴ and 2⁴ keep h finite.
            double h = norm(r, scaled(v, -4)).hi();
            ecc = Math.hypot(1.0, Math.scalb(h, lengthPower + 4) / mu
                    * KeplerPropagator.scaledNorm(v));
            supported = inRange && ecc <= ECC_MAX;
            period = null;
            halfPeriod = ra = Double.POSITIVE_INFINITY;
            alpha = sqrtMu = sqrtP = momentum = Double.NaN;
            pHat = qHat = Vector3.ZERO;
            return;
        }
        line = null;
        timePower = naturalTime;
        v = scaled(v, timePower - lengthPower);
        DD m = DD.of(Math.scalb(mu, 2 * timePower - 3 * lengthPower));

        DD root = m.sqrt();
        DD r0 = dot(r, r).sqrt();
        DD al = DD.of(2.0).over(r0).minus(dot(v, v).over(m));
        DD hx = cross(r.y(), v.z(), r.z(), v.y());
        DD hy = cross(r.z(), v.x(), r.x(), v.z());
        DD hz = cross(r.x(), v.y(), r.y(), v.x());
        DD h = root(hx.times(hx).plus(hy.times(hy)).plus(hz.times(hz)));
        DD rootP = h.over(root);
        DD p = rootP.times(rootP);
        DD sigma = dot(r, v).over(root);
        // e·cos ν and e·sin ν of the anchor, ν being its true anomaly.
        DD eCos = p.over(r0).minus(ONE);
        DD eSin = sigma.times(rootP).over(r0);
        DD e = root(eCos.times(eCos).plus(eSin.times(eSin)));
        // On a circle every direction serves; the anchor's is as good as any.
        DD cos = e.hi() > 0.0 ? eCos.over(e) : ONE;
        DD sin = e.hi() > 0.0 ? eSin.over(e) : ZERO;
        DD peri = p.over(e.plus(ONE));

        // Unit vectors along the anchor and a quarter turn ahead of it, turned back by ν.
        DD side = h.times(r0);
        DD[] ahead = {
            hy.times(DD.of(r.z())).minus(hz.times(DD.of(r.y()))),
            hz.times(DD.of(r.x())).minus(hx.times(DD.of(r.z()))),
            hx.times(DD.of(r.y())).minus(hy.times(DD.of(r.x())))};
        double[] along = {r.x(), r.y(), r.z()};
        double[] toPeri = new double[3];
        double[] toQuarter = new double[3];
        for (int i = 0; i < 3; i++) {
            DD a = DD.of(along[i]).over(r0);
            // So nearly radial that h underflows: the motion never leaves the line, and the
            // near-radial rule ends it before periapsis.
            DD b = side.hi() > 0.0 ? ahead[i].over(side) : ZERO;
            toPeri[i] = cos.times(a).minus(sin.times(b)).hi();
            toQuarter[i] = sin.times(a).plus(cos.times(b)).hi();
        }
        pHat = new Vector3(toPeri[0], toPeri[1], toPeri[2]);
        qHat = new Vector3(toQuarter[0], toQuarter[1], toQuarter[2]);

        start = sincePeriapsis(root, r0, al, rootP, p, sigma, e, cos, sin, peri);
        period = al.hi() > 0.0 ? DD.TWO_PI.over(root.times(al).times(al.sqrt())) : null;
        halfPeriod = period == null ? Double.POSITIVE_INFINITY : 0.5 * period.hi();
        rp = peri.hi();
        ecc = e.hi();
        alpha = al.hi();
        ra = alpha > 0.0 ? e.plus(ONE).over(al).hi() : Double.POSITIVE_INFINITY;
        sqrtMu = root.hi();
        sqrtP = rootP.hi();
        momentum = h.hi();

        DD in = null;
        DD out = null;
        DD gap = r0.times(DD.of(FRACTION)).minus(peri);
        if (gap.hi() > 0.0) {
            // r = r_p + e·U2 reaches the limit this long before and after periapsis.
            DD window = DD.of(timeToU2(gap.over(e).hi()));
            if (start.hi() < 0.0) {
                in = ZERO.minus(window).minus(start);
                out = period == null ? null : window.minus(period).minus(start);
            } else {
                in = period == null ? null : period.minus(window).minus(start);
                out = window.minus(start);
            }
        }
        enters = in;
        left = out;

        supported = inRange && ecc <= ECC_MAX;
    }

    /** Whether the coast is a supported one: every state of it is then guaranteed accurate. */
    public boolean supported() {
        return supported;
    }

    /** The state at instant {@code t}, given that the anchor is at instant {@code anchorTime}. */
    public Outcome at(long anchorTime, long t) {
        if (t == anchorTime) {
            return new Outcome(anchor, null, null);
        }
        return refusal != null ? refusal : after(elapsed(anchorTime, t));
    }

    /**
     * The state {@code seconds + remainder} after the anchor, for a coast that starts between two
     * microseconds. {@code remainder} is at most about a unit in the last place of {@code seconds}.
     */
    public Outcome after(double seconds, double remainder) {
        if (seconds == 0.0 && remainder == 0.0) {
            return new Outcome(anchor, null, null);
        }
        return refusal != null ? refusal : after(unscaledTime(DD.normal(seconds, remainder)));
    }

    /** Whether the exact motion passes periapsis within {@code seconds} after the anchor. */
    public boolean passesPeriapsisWithin(double seconds) {
        return refusal == null
                && hasPassage(start, unscaledTime(DD.of(seconds)).plus(start));
    }

    /** NaN if the coast gives no states. */
    public double periapsis() {
        return Math.scalb(rp, lengthPower);
    }

    /** Infinite unless the orbit is an ellipse. */
    public double apoapsis() {
        return Math.scalb(ra, lengthPower);
    }

    public double eccentricity() {
        return ecc;
    }

    public boolean elliptic() {
        return period != null;
    }

    /** Whether there is a state at periapsis: it is not within the near-radial limit. */
    public boolean reachesPeriapsis() {
        return refusal == null && enters == null && left == null;
    }

    /** Whether the exact motion passes periapsis in {@code [from, to]}. */
    public boolean passesPeriapsis(long anchorTime, long from, long to) {
        return refusal == null && hasPassage(elapsed(anchorTime, from).plus(start),
                elapsed(anchorTime, to).plus(start));
    }

    /**
     * The index of an apsis no later than {@code t}, and at most two before it. Even indices are
     * periapsis passages and odd ones apoapsis passages. For ellipses only.
     */
    public long apsisBefore(long anchorTime, long t) {
        double halves = elapsed(anchorTime, t).plus(start).over(period).hi() * 2.0;
        return (long) Math.floor(halves) - 1;
    }

    /**
     * The instant nearest to apsis {@code index}, or {@code Long.MAX_VALUE} if it does not fit a
     * {@code long}. Unless the orbit is an ellipse, 0 is the only index.
     */
    public long apsis(long anchorTime, long index) {
        DD since = index == 0 ? ZERO : period.times(exact(index)).scaled(0.5);
        DD micros = scaled(since.minus(start), timePower).times(MILLION).plus(exact(anchorTime));
        double whole = Math.rint(micros.hi());
        if (!(Math.abs(whole) < 0x1p63)) {
            return whole < 0.0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return (long) whole + Math.round((micros.hi() - whole) + micros.lo());
    }

    // ---------------------------------------------------------------- time

    /** Every long as the sum of its halves, each of which is a double. */
    private static DD exact(long n) {
        long high = n >> 32 << 32;
        return DD.normal(high, n - high);
    }

    /** The scaled time from one instant to another, exact but for the division by 10⁶. */
    private DD elapsed(long from, long to) {
        // The halves' differences are exact doubles even where to - from overflows, and the first
        // is 0 or at least as large as the second.
        long highFrom = from >> 32 << 32;
        long highTo = to >> 32 << 32;
        DD micros = DD.normal((double) highTo - (double) highFrom,
                (double) (to - highTo) - (double) (from - highFrom));
        return unscaledTime(micros.over(MILLION));
    }

    private DD unscaledTime(DD seconds) {
        return scaled(seconds, -timePower);
    }

    /** Whether a multiple of the period (0 unless an ellipse) lies in {@code [from, to]}. */
    private boolean hasPassage(DD from, DD to) {
        if (period == null) {
            return from.hi() <= 0.0 && to.hi() >= 0.0;
        }
        DD k = DD.of(Math.ceil(from.over(period).hi()));
        // The quotient's rounding can put k one too high or too low.
        return isIn(k.minus(ONE), from, to) || isIn(k, from, to) || isIn(k.plus(ONE), from, to);
    }

    private boolean isIn(DD k, DD from, DD to) {
        DD at = period.times(k);
        return at.minus(from).hi() >= 0.0 && to.minus(at).hi() >= 0.0;
    }

    // ---------------------------------------------------------------- preparation

    /** The time from periapsis to the anchor, negative before it. */
    private static DD sincePeriapsis(DD root, DD r0, DD al, DD rootP, DD p, DD sigma, DD e,
            DD cos, DD sin, DD peri) {
        // U1 and U0 at the anchor, measured from periapsis. The first forms do not divide by e,
        // which may be 0; the second do not divide by p, which may be 0 when e is near 1.
        boolean round = e.hi() < 0.5;
        DD u1 = round ? r0.times(sin).over(rootP) : sigma.over(e);
        DD u0 = round ? e.plus(cos).times(r0).over(p)
                : ONE.minus(al.times(r0.minus(peri)).over(e));
        double guess;
        if (al.hi() > 0.0) {
            double sa = Math.sqrt(al.hi());
            guess = StrictMath.atan2(u1.hi() * sa, u0.hi()) / sa;
        } else if (al.hi() < 0.0) {
            double sa = Math.sqrt(-al.hi());
            guess = KeplerPropagator.asinh(u1.hi() * sa) / sa;
        } else {
            guess = u1.hi();
        }
        DD chi = DD.of(guess);
        // The guess is good to a few roundings, so two steps would do.
        for (int i = 0; i < 3; i++) {
            DD[] u = universal(al, chi);
            // On an ellipse U0 may be 0, and a step removes U1 of the difference, which leaves its
            // cube. On an open orbit the two products grow with the square of |r₀||v₀|²/μ and would
            // cancel to nothing, but U1 always increases there, at the rate U0, which is at least 1.
            chi = chi.plus(al.hi() > 0.0 ? u1.times(u[0]).minus(u0.times(u[1]))
                    : u1.minus(u[1]).over(u[0]));
        }
        DD[] u = universal(al, chi);
        return peri.times(u[1]).plus(u[3]).over(root);
    }

    /** U0 to U3. */
    private static DD[] universal(DD al, DD chi) {
        DD x2 = chi.times(chi);
        DD[] c = PreciseLeg.stumpff(al.times(x2));
        return new DD[] {c[0], chi.times(c[1]), x2.times(c[2]), x2.times(chi).times(c[3])};
    }

    /** The time from periapsis until U2 has the given value. */
    private double timeToU2(double u2) {
        double chi;
        if (alpha > 0.0) {
            double sa = Math.sqrt(alpha);
            chi = 2.0 * StrictMath.asin(Math.min(1.0, Math.sqrt(alpha * u2 / 2.0))) / sa;
        } else if (alpha < 0.0) {
            double sa = Math.sqrt(-alpha);
            chi = 2.0 * KeplerPropagator.asinh(Math.sqrt(-alpha * u2 / 2.0)) / sa;
        } else {
            chi = Math.sqrt(2.0 * u2);
        }
        StumpffFunctions c = new StumpffFunctions();
        c.evaluate(alpha * chi * chi);
        return (rp * chi * c.c1 + chi * chi * chi * c.c3) / sqrtMu;
    }

    /** The exponent of a finite positive double, subnormals included. */
    private static int exponent(double x) {
        return x < Double.MIN_NORMAL ? Math.getExponent(x * 0x1p100) - 100 : Math.getExponent(x);
    }

    private static DD scaled(DD x, int power) {
        return new DD(Math.scalb(x.hi(), power), Math.scalb(x.lo(), power));
    }

    private static Vector3 scaled(Vector3 x, int power) {
        return new Vector3(Math.scalb(x.x(), power), Math.scalb(x.y(), power),
                Math.scalb(x.z(), power));
    }

    private static DD root(DD x) {
        return x.hi() > 0.0 ? x.sqrt() : ZERO;
    }

    private static DD cross(double a, double b, double c, double d) {
        return DD.product(a, b).minus(DD.product(c, d));
    }

    /** |a × b|, accurate however nearly parallel the two are. */
    private static DD norm(Vector3 a, Vector3 b) {
        DD x = cross(a.y(), b.z(), a.z(), b.y());
        DD y = cross(a.z(), b.x(), a.x(), b.z());
        DD z = cross(a.x(), b.y(), a.y(), b.x());
        double m = Math.max(Math.abs(x.hi()), Math.max(Math.abs(y.hi()), Math.abs(z.hi())));
        if (!(m > 0.0)) {
            return ZERO;
        }
        // The squares of tiny components would underflow, and those of huge ones overflow.
        int power = exponent(m);
        DD sum = ZERO;
        for (DD c : new DD[] {x, y, z}) {
            DD d = scaled(c, -power);
            sum = sum.plus(d.times(d));
        }
        return scaled(sum.sqrt(), power);
    }

    private static DD dot(Vector3 a, Vector3 b) {
        return DD.product(a.x(), b.x()).plus(DD.product(a.y(), b.y()))
                .plus(DD.product(a.z(), b.z()));
    }

    // ---------------------------------------------------------------- queries

    /** The state a scaled time after the anchor. */
    private Outcome after(DD elapsed) {
        if (enters != null && elapsed.minus(enters).hi() > 0.0
                || left != null && elapsed.minus(left).hi() < 0.0) {
            return Outcome.failed(FailureReason.UNSUPPORTED_MIN_DISTANCE,
                    "the coast passes closer to the centre than " + FRACTION
                            + " of the anchor's distance");
        }
        if (line != null) {
            return alongLine(elapsed);
        }
        DD tau = elapsed.plus(start);
        // The first quotient may be off by one where it is large; the second is not.
        for (int i = 0; i < 2 && Math.abs(tau.hi()) > halfPeriod; i++) {
            tau = tau.minus(period.times(DD.of(Math.rint(tau.hi() / period.hi()))));
        }
        if (Math.abs(tau.hi()) > 1.00000001 * halfPeriod) {
            // More than about 10³⁰ revolutions, far outside the supported range.
            return Outcome.failed(FailureReason.NUMERICAL_FAILURE,
                    "too many revolutions to tell where in the orbit the time falls");
        }
        return fromPeriapsis(tau.hi());
    }

    private Outcome alongLine(DD elapsed) {
        Vector3 r = line.position();
        Vector3 v = line.velocity();
        Vector3 moved = scaled(new Vector3(moved(r.x(), v.x(), elapsed),
                moved(r.y(), v.y(), elapsed), moved(r.z(), v.z(), elapsed)), lengthPower);
        return moved.isFinite() ? new Outcome(new StateVector(moved, anchor.velocity()), null, null)
                : unrepresentable();
    }

    private static double moved(double from, double rate, DD elapsed) {
        return elapsed.times(DD.of(rate)).plus(DD.of(from)).hi();
    }

    private static Outcome unrepresentable() {
        return Outcome.failed(FailureReason.NUMERICAL_FAILURE,
                "the state is not representable in double precision");
    }

    /** The state {@code tau} after periapsis, at most half a period either way. */
    private Outcome fromPeriapsis(double tau) {
        double target = sqrtMu * Math.abs(tau);
        // Kepler's equation r_p·U1 + U3 = √μ·|τ|, whose left side increases with χ at the rate r.
        double u0 = 1.0;
        double u1 = 0.0;
        double u2 = 0.0;
        double r = rp;
        if (target > 0.0) {
            StumpffFunctions c = new StumpffFunctions();
            // r is never less than r_p, so χ is at most this; for a short time it is about this.
            double most = target / rp;
            double lo = 0.0;
            double hi = 1.0000001 * (alpha > 0.0
                    ? Math.min(most, Math.PI / Math.sqrt(alpha)) : most);
            double chi = guess(target);
            if (!(chi > 0.0 && chi < hi)) {
                chi = hi < Double.POSITIVE_INFINITY ? hi : 1.0;
            }
            for (int i = 1; ; i++) {
                double x2 = chi * chi;
                double x2Low = Math.fma(chi, chi, -x2);
                double z = alpha * x2;
                c.evaluate(z, Math.fma(alpha, x2, -z) + alpha * x2Low);
                u0 = c.c0;
                u1 = chi * c.c1;
                u2 = x2 * c.c2;
                r = Math.fma(ecc, u2, rp);
                double f = Math.fma(rp, u1, x2 * chi * c.c3) - target;
                double step = Double.NaN;
                if (Double.isNaN(f)) {
                    // cosh overflowed, which happens only beyond the root.
                    hi = chi;
                } else {
                    if (f > 0.0) {
                        hi = Math.min(hi, chi);
                    } else {
                        lo = Math.max(lo, chi);
                    }
                    // Laguerre's step of order 5, as in KeplerPropagator.
                    double slope = ecc * u1;
                    step = 5.0 * f / (r + Math.sqrt(Math.abs(16.0 * r * r - 20.0 * f * slope)));
                }
                if (Math.abs(step) <= 1e-9 * chi) {
                    // The rest to second order, which leaves far less than a rounding. χ itself
                    // cannot hold it.
                    double d = -f / r;
                    d -= 0.5 * ecc * u1 / r * d * d;
                    double n1 = u1 + d * u0 - 0.5 * d * d * alpha * u1;
                    double n2 = u2 + d * u1 + 0.5 * d * d * u0;
                    u0 = u0 - d * alpha * u1 - 0.5 * d * d * alpha * u0;
                    u1 = n1;
                    u2 = n2;
                    r = Math.fma(ecc, u2, rp);
                    break;
                }
                if (i == MAX_ITERATIONS) {
                    return Outcome.failed(FailureReason.SOLVER_NOT_CONVERGED,
                            "Kepler solver did not converge in " + i + " iterations");
                }
                double next = chi - step;
                if (!(next > lo && next < hi)) {
                    next = Double.isInfinite(hi) ? 2.0 * chi : 0.5 * (lo + hi);
                }
                chi = next;
            }
        }
        double s = tau < 0.0 ? -1.0 : 1.0;
        StateVector state = new StateVector(
                inPlane(rp - u2, s * sqrtP * u1, lengthPower),
                inPlane(-s * sqrtMu * u1 / r, momentum * u0 / r,
                        lengthPower - timePower));
        if (!state.position().isFinite() || !state.velocity().isFinite()) {
            return unrepresentable();
        }
        return new Outcome(state, null, null);
    }

    private double guess(double target) {
        // The parabola with this periapsis: r_p·χ + χ³/6 = target.
        double w = StrictMath.cbrt(3.0 * target
                + Math.sqrt(9.0 * target * target + 8.0 * rp * rp * rp));
        double parabola = w - 2.0 * rp / w;
        if (alpha > 0.0) {
            double sa = Math.sqrt(alpha);
            double mean = target * alpha * sa;
            return Math.min(ecc > 0.8 && mean < 1.0 ? 1.02 * parabola : (mean + 0.85 * ecc) / sa,
                    Math.PI / sa);
        }
        if (alpha < 0.0) {
            double sa = Math.sqrt(-alpha);
            double mean = target * -alpha * sa;
            return Math.min(parabola, StrictMath.log(2.0 * mean / ecc + 1.8) / sa);
        }
        return parabola;
    }

    /** {@code 2^power · (a·P̂ + b·Q̂)}. */
    private Vector3 inPlane(double a, double b, int power) {
        return scaled(new Vector3(Math.fma(a, pHat.x(), b * qHat.x()),
                Math.fma(a, pHat.y(), b * qHat.y()),
                Math.fma(a, pHat.z(), b * qHat.z())), power);
    }
}
