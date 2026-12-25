package spacemod.orbit;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Analytical two-body propagator: universal-variable Kepler equation solved by a bracketed
 * Laguerre–Conway iteration, followed by the Lagrange f and g coefficients (ExecPlan 001, D1–D5,
 * D9).
 *
 * <p>The central body is a point mass at the origin of an inertial frame; the orbiting object has
 * negligible mass. One formulation covers circular, elliptic, parabolic and hyperbolic motion.
 * The cost of a call does not depend on the duration. All transcendental functions come from
 * {@link StrictMath}, so results are bit-identical for identical inputs on any conforming JVM.
 *
 * <p>Instances are immutable and thread-safe.
 */
public final class KeplerPropagator {

    /** The algorithm name reported in {@link Diagnostics#algorithm()}. */
    public static final String ALGORITHM = "universal-variable-kepler/laguerre-conway";

    private static final double TWO_PI = 2.0 * Math.PI;
    /** Laguerre–Conway order. */
    private static final double N = 5.0;
    /** Upper bound on bracket doublings: enough to go from Double.MIN_VALUE to MAX_VALUE. */
    private static final int MAX_DOUBLINGS = 2100;
    /** Gross-error guard on the Lagrange identity f·ġ − ḟ·g = 1; not an accuracy test. */
    private static final double LAGRANGE_GUARD = 1e-6;
    /** Use the increment form of the final state when |f − 1| or |ġ − 1| is below this (D23). */
    private static final double INCREMENT_FORM_LIMIT = 0.5;
    /**
     * Restart from periapsis when |r_f| is below this fraction of |r₀| (D24). The sums
     * f·r₀ + g·v₀ cancel by about |r₀|/|r_f|, which coarsens the computed position from one
     * microsecond to the next; CORE-11 R3 allows that only down to about a quarter. Ellipses of
     * eccentricity up to 0.59 about the catalog bodies must keep their bits (CORE-13 R3), and
     * that bound rests on this value: such an ellipse cannot end closer than 0.258 of its start.
     */
    private static final double RESTART_RATIO = 0.25;
    /**
     * The same for hyperbolas, whose sums cancel several times more at the same distance: one
     * falling toward the Moon read 2,232 of CORE-11 R3's 2048 at 0.284 of its start. At 0.35
     * searches read at most about 1,800. No bit that CORE-13 R3 keeps is a hyperbola's.
     */
    private static final double HYPERBOLA_RESTART_RATIO = 0.35;
    /**
     * Use the anomaly form of a hyperbola's Kepler equation when the universal form cancels more
     * than this many times as much (D21).
     */
    private static final double ANOMALY_FORM_GAIN = 4.0;
    /**
     * Restart from periapsis when the Lagrange sums r = f·r₀ + g·v₀ or v = ḟ·r₀ + ġ·v₀ cancel by
     * more than this factor and the span passes periapsis (D31).
     */
    private static final double RESTART_CANCELLATION = 64.0;
    /**
     * Roundings that the first leg may lose per unit of cancellation in Kepler's equation
     * (measured, with room). A span that may lose more than the accuracy target that way is
     * finished in double-double arithmetic ({@link PreciseLeg}).
     */
    private static final double LEG_LOSS = 32.0;
    /**
     * Room given to the time by which χ, being a double, misses the root; times the speed, that is
     * a position error, so 4 keeps it below a quarter of the target. On the ellipses whose bits
     * are kept (CORE-13 R3) the whole estimate stays below a third of the target (sampled).
     */
    private static final double LATE_LOSS = 4.0;
    /**
     * Likewise for an ellipse whose period's rounding, repeated over the revolutions that fit in
     * 30 days, may exceed this many roundings of one revolution. It depends on the orbit alone,
     * so neighbouring instants of one orbit are treated alike. From half a radius out about the
     * Sun, the Earth or the Moon the quantity is at most 8194 (the Earth, apoapsis at half a
     * radius), so this moves none of the ellipses whose bits are kept (CORE-13 R3).
     */
    private static final double PHASE_LOSS = 1e4;
    /** Accuracy targets without the allowances that need a reference (task spec). */
    private static final double POSITION_TARGET = 0.01;
    private static final double VELOCITY_TARGET = 1e-5;
    private static final double RELATIVE_TARGET = 1e-14;
    /**
     * Velocity error (m/s) from a few ulps of t_p above which the time from periapsis is
     * recomputed at high precision: a tenth of the smallest velocity target.
     */
    private static final double TIMING_SENSITIVITY = 1e-6;
    /**
     * Pull at the end (m/s²) below which the time from periapsis stays in double whatever
     * TIMING_SENSITIVITY says. The exact time comes from the unrounded orbit and differs from the
     * other legs' by up to a millimetre, so positions jump where it sets in. At half a mean
     * radius the Sun pulls 1,097 m/s², the Earth 39 and the Moon 6.5, so this keeps the jump
     * inside that distance, where CORE-11 R3 claims no smoothness (CORE-13; without it jumps
     * reached one radius of the Sun). Below this pull, 8 ulps of a 48-day t_p move the velocity
     * by at most 4.5e-6 m/s.
     */
    private static final double TIMING_ACCELERATION = 1200.0;
    /**
     * Margin of the anomaly-consistency checks over their first-order rounding bounds (D32),
     * at least 16 times the largest ratio measured on every fixture and the audit probes.
     */
    static final double ANOMALY_MARGIN = 1024.0;
    /** Unit roundoff 2⁻⁵³. */
    private static final double U = 0x1p-53;
    /** Margin of the runtime success checks over the approved limits (D32, decision P7). */
    static final double CHECK_FACTOR = 16.0;

    /** Supported operating range (task spec, P1 row I). */
    private static final double MU_MIN = 1e-2;
    private static final double MU_MAX = 2e20;
    private static final double R_MIN = 10.0;
    private static final double R_MAX = 1.5e13;
    private static final double ECC_MAX = 10.0;
    private static final double DT_MAX = 30.0 * 86400.0;
    /** Inside margin for computed range quantities, so uncertain edge cases report false. */
    private static final double RANGE_MARGIN = 1e-12;

    private final SolverSettings settings;
    /** Test hook: relative corruption applied to the final position before the checks. */
    private final double positionFault;
    /** Test hook: receives the success-check ratios of each call (each must be ≤ 1), or null. */
    private final Consumer<double[]> checkListener;

    public KeplerPropagator() {
        this(SolverSettings.DEFAULT);
    }

    public KeplerPropagator(SolverSettings settings) {
        this(settings, 0.0, null);
    }

    /** For tests of the success checks. */
    KeplerPropagator(SolverSettings settings, double positionFault,
            Consumer<double[]> checkListener) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.positionFault = positionFault;
        this.checkListener = checkListener;
    }

    public SolverSettings settings() {
        return settings;
    }

    /**
     * Propagates {@code initial} by {@code duration} seconds (positive, zero or negative) about a
     * central body with gravitational parameter {@code mu} (m³/s²).
     *
     * @return a {@link PropagationResult.Success} with the final state, or a
     *     {@link PropagationResult.Failure} explaining why no state can be given
     */
    public PropagationResult propagate(StateVector initial, double mu, double duration) {
        Objects.requireNonNull(initial, "initial");
        String invalid = validate(initial, mu, duration);
        if (invalid != null) {
            return failure(FailureReason.INVALID_INPUT, invalid, null, null, 0, 0, 0L);
        }
        Vector3 r0v = initial.position();
        Vector3 v0v = initial.velocity();
        // D28: scaled norms, so no intermediate overflows or underflows inside the range. Outside
        // it, quantities that are still not representable are reported as numerical failures,
        // never as invalid input.
        double r0 = scaledNorm(r0v);
        double vNorm = scaledNorm(v0v);
        // Same value as before D28 inside the scaling window, so results there are unchanged.
        double v2 = vNorm >= 0x1p-480 && vNorm <= 0x1p480 ? v0v.dot(v0v) : vNorm * vNorm;
        Vector3 h0 = r0v.cross(v0v);
        Invariants init = new Invariants(0.5 * v2 - mu / r0, h0);
        double alpha = 2.0 / r0 - v2 / mu;
        Conic conic = conicOf(alpha, r0v, v0v, mu);

        if (isExactlyRadial(r0v, v0v)) {
            return failure(FailureReason.UNSUPPORTED_RADIAL,
                    "initial state is purely radial (r x v = 0)", conic, init, 0, 0, 0L);
        }
        String unrepresentable = !(r0 > 0.0 && r0 < Double.POSITIVE_INFINITY) ? "|r0|"
                : !Double.isFinite(v2) ? "|v0|^2"
                : !Double.isFinite(alpha) ? "alpha = 2/|r0| - |v0|^2/mu" : null;
        // The state is not exactly radial here, but |h| and p = |h|²/μ may be subnormal or
        // underflow to zero for one that is parallel to within rounding. Both are still valid:
        // the near-radial rule and the universal formulation need no h > 0.
        double hNorm = scaledNorm(h0);
        if (unrepresentable == null && !(hNorm < Double.POSITIVE_INFINITY)) {
            unrepresentable = "|r0 x v0|";
        }
        double sqrtMu = Math.sqrt(mu);
        double sqrtP = hNorm / sqrtMu;
        double p = sqrtP * sqrtP;
        if (unrepresentable == null && !(p < Double.POSITIVE_INFINITY)) {
            unrepresentable = "semi-latus rectum p = |h|^2/mu";
        }
        double ecc = Math.sqrt(Math.max(0.0, 1.0 - alpha * p));
        if (unrepresentable == null && !Double.isFinite(ecc)) {
            unrepresentable = "eccentricity";
        }
        if (unrepresentable == null && !Double.isFinite(init.specificEnergy())) {
            unrepresentable = "specific energy";
        }
        boolean guaranteed = unrepresentable == null && inRange(mu, r0, ecc, duration)
                && settings.fullGuarantees();
        if (duration == 0.0) {
            Diagnostics d = new Diagnostics(ALGORITHM, settings, 0, 0, 0L, conic, 0.0, 0.0, init,
                    init, 0.0, 0.0, r0, guaranteed);
            return new PropagationResult.Success(initial, duration, d);
        }
        if (unrepresentable != null) {
            return failure(FailureReason.NUMERICAL_FAILURE,
                    unrepresentable + " is not representable in double precision", conic, init,
                    0, 0, 0L);
        }
        // D30: the near-radial rule is decided exactly from the inputs, before any solve, and
        // takes precedence over numerical failure reasons (decisions P3, P8).
        double fraction = settings.minimumDistanceFraction();
        NearRadialClassifier.Result radial =
                NearRadialClassifier.classify(r0v, v0v, mu, fraction, duration);
        if (radial == NearRadialClassifier.Result.UNREPRESENTABLE) {
            return failure(FailureReason.NUMERICAL_FAILURE,
                    "near-radial classification is not representable in double precision",
                    conic, init, 0, 0, 0L);
        }
        if (radial == NearRadialClassifier.Result.INSIDE) {
            return failure(FailureReason.UNSUPPORTED_MIN_DISTANCE,
                    "span passes closer to the centre than " + fraction
                            + " of the initial distance",
                    conic, init, 0, 0, 0L);
        }

        double sigma0 = r0v.dot(v0v) / sqrtMu;
        double period = alpha > 0.0 ? TWO_PI / (sqrtMu * alpha * Math.sqrt(alpha)) : Double.NaN;

        // D4: for ellipses, remove whole periods so χ and z stay small.
        double dt = duration;
        double[] preciseDt = {duration, 0.0};
        boolean precise = guaranteed && alpha > 0.0
                && DT_MAX / period * (1.0 + 2.0 / (alpha * r0)) > PHASE_LOSS;
        long revolutions = 0L;
        if (alpha > 0.0 && Math.abs(dt) > 0.5 * period) {
            double k = Math.rint(dt / period);
            if (!Double.isFinite(k)) {
                return failure(FailureReason.NUMERICAL_FAILURE, "period reduction overflowed",
                        conic, init, 0, 0, 0L);
            }
            if (precise) {
                preciseDt = PreciseLeg.withoutPeriods(r0v, v0v, mu, duration, k);
            }
            dt = Math.fma(-k, period, dt);
            revolutions = (long) Math.abs(k);
        }

        Leg leg = solveLeg(r0v, v0v, r0, sigma0, alpha, ecc, sqrtMu, dt, false,
                settings.maxIterations());
        if (leg.failure != null) {
            return failure(leg.failure, leg.message, conic, init, leg.iterations, leg.bisections,
                    revolutions);
        }
        int iterations = leg.iterations;
        int bisections = leg.bisections;
        // The precise finish starts its own Newton steps from the anomaly of the precise
        // duration; from the plain one, many revolutions away from it, they diverge. The solve
        // above alone decides success or failure, so that a span takes no more iterations than
        // before CORE-13. This one belongs to the finish: like the finish's steps it is not held
        // to a lowered limit, so a success is the same at any limit.
        if (precise && preciseDt[0] != dt) {
            Leg closer = solveLeg(r0v, v0v, r0, sigma0, alpha, ecc, sqrtMu, preciseDt[0], false,
                    Math.max(settings.maxIterations(), SolverSettings.DEFAULT.maxIterations()));
            if (closer.failure == null) {
                leg = closer;
            }
        }
        Leg last = leg;
        double lagrange = leg.lagrange;
        double keplerResidual = leg.keplerResidual;
        Vector3 rf = leg.position;
        Vector3 vf = leg.velocity;
        double rfNorm = rf.norm();
        double tp = Double.NaN;

        // D24 and D31: r = f·r₀ + g·v₀ and v = ḟ·r₀ + ġ·v₀ cancel when the span swings through a
        // periapsis much closer than its endpoints (by |r₀|/|r_f| when the end is near the
        // centre or merely far closer than the start, D24; by the Lagrange sums' own cancellation
        // factor after a deep flyby, D31).
        // That leaves an error of about u·|r₀| that is not along the orbit. Restart from the
        // periapsis state nearest the end, which is known in closed form without cancellation;
        // from there both sums add orthogonal components. The remaining error is the timing of
        // the periapsis passage, which moves the state along the orbit.
        boolean deepEnd = rfNorm < (alpha < 0.0 ? HYPERBOLA_RESTART_RATIO : RESTART_RATIO) * r0;
        boolean cancels = Math.max(leg.positionCancellation, leg.velocityCancellation)
                > RESTART_CANCELLATION;
        if (!precise && (deepEnd || cancels)) {
            tp = timeToPeriapsis(r0, sigma0, alpha, p, ecc, sqrtMu);
            double spanLo = Math.min(0.0, duration);
            double spanHi = Math.max(0.0, duration);
            boolean passage = Double.isFinite(tp) && (deepEnd
                    || (alpha > 0.0 ? Math.abs(duration) >= period
                            || tp + Math.ceil((spanLo - tp) / period) * period <= spanHi
                    : tp >= spanLo && tp <= spanHi));
            if (passage) {
                // Time the end from the passage nearest to it. t_p is the one nearest the start,
                // which for a start near apoapsis can be a whole period before the end; the
                // rounding of that long time alternates from one microsecond to the next.
                double nearest = tp;
                if (alpha > 0.0 && Math.abs(dt - tp) > 0.5 * period) {
                    nearest += Math.copySign(period, dt - tp);
                }
                double tau = dt - nearest;
                // Close to a deep periapsis the velocity changes so fast that the rounding of
                // t_p alone exceeds the target; then time the end from periapsis at high
                // precision.
                double pull = mu / (rfNorm * rfNorm);
                if (pull > TIMING_ACCELERATION && pull * 8.0 * Math.ulp(tp) > TIMING_SENSITIVITY) {
                    double exact = NearRadialClassifier.timeAfterPeriapsis(r0v, v0v, mu, duration);
                    if (Double.isFinite(exact)) {
                        tau = exact;
                    }
                }
                Leg second = fromPeriapsis(r0v, h0, r0, hNorm, p, ecc, sigma0, alpha, sqrtMu,
                        period, tau);
                if (second != null && second.failure == null) {
                    last = second;
                    iterations += second.iterations;
                    bisections += second.bisections;
                    lagrange = second.lagrange;
                    keplerResidual = second.keplerResidual;
                    rf = second.position;
                    vf = second.velocity;
                    rfNorm = rf.norm();
                }
            }
        }

        if (!precise && guaranteed && last == leg
                && losesTarget(leg, Math.abs(dt), r0, vNorm)) {
            precise = true;
            if (revolutions != 0L) {
                preciseDt = PreciseLeg.withoutPeriods(r0v, v0v, mu, duration,
                        Math.rint(duration / period));
            }
        }
        if (precise) {
            PreciseLeg end = PreciseLeg.solve(r0v, v0v, mu, preciseDt, leg.chi);
            if (end.position.isFinite() && end.velocity.isFinite()) {
                rf = end.position;
                vf = end.velocity;
                rfNorm = rf.norm();
                leg.chi = end.chi;
                leg.radius = end.radius;
                leg.sigma = end.sigma;
            }
        }

        // D9 diagnostic: estimated minimum distance over the closed span. The rule itself was
        // decided exactly above (D30); the estimate is clamped so it never contradicts it (D32).
        double minDistance = Math.min(r0, rfNorm);
        double rp = p / (1.0 + ecc);
        if (rp < minDistance) {
            if (Double.isNaN(tp)) {
                tp = timeToPeriapsis(r0, sigma0, alpha, p, ecc, sqrtMu);
            }
        }
        if (rp < minDistance && !Double.isNaN(tp)) {
            double spanLo = Math.min(0.0, duration);
            double spanHi = Math.max(0.0, duration);
            boolean passage;
            if (alpha > 0.0) {
                double t = tp + Math.ceil((spanLo - tp) / period) * period;
                passage = t <= spanHi;
            } else {
                passage = tp >= spanLo && tp <= spanHi;
            }
            if (passage) {
                minDistance = rp;
            }
        }
        minDistance = Math.max(minDistance, fraction * r0);

        if (positionFault != 0.0) {
            rf = rf.scale(1.0 + positionFault);
            rfNorm = rf.norm();
        }
        StateVector fin = new StateVector(rf, vf);
        Invariants finalInv = Invariants.of(fin, mu);
        double energyDrift = Math.abs(finalInv.specificEnergy() - init.specificEnergy())
                * Math.min(r0, rfNorm) / mu;
        double hChange = safeNorm(finalInv.angularMomentum().minus(h0));
        double hDrift = hChange == 0.0 ? 0.0 : hChange / hNorm;

        // D32 (decision P7): success postconditions, checked on the returned state. Thresholds
        // use the returned state because no reference exists at run time. They supplement, and
        // do not replace, validation against independent reference trajectories.
        String failed = checkSuccess(fin, mu, r0, hNorm, energyDrift, hChange, last, sqrtMu);
        if (failed != null) {
            return failure(FailureReason.NUMERICAL_FAILURE,
                    "result failed the " + failed + " check", conic, init, iterations,
                    bisections, revolutions);
        }
        Diagnostics d = new Diagnostics(ALGORITHM, settings, iterations, bisections, revolutions,
                conic, keplerResidual, lagrange, init, finalInv, energyDrift, hDrift,
                minDistance, guaranteed);
        return new PropagationResult.Success(fin, duration, d);
    }

    /**
     * CORE-13: whether rounding in the first leg may exceed the accuracy target, because Kepler's
     * equation cancels or because χ, being a double, misses the root by a time that matters at
     * the final speed. The target grows with distance and speed more slowly than the loss, so
     * this happens only far out or very fast. The Lagrange sums need no term of their own: the
     * restart keeps their cancellation below 64, and 64 roundings are 0.7 of the relative target.
     * On hyperbolas they were measured to cancel at most 3 times as much as the equation.
     *
     * <p>The two losses are compared with the target one by one, not summed. The cancellation
     * changes smoothly from one microsecond to the next, but the residual is rounding noise: added
     * to a cancellation just under the target it switched the finish on and off between
     * neighbouring instants, which broke up positions CORE-11 R3 wants smooth.
     */
    private static boolean losesTarget(Leg leg, double dt, double r0, double v0) {
        double rf = leg.position.norm();
        double vf = leg.velocity.norm();
        double cancellation = dt == 0.0 ? 1.0 : leg.keplerScale / dt - 1.0;
        double loss = LEG_LOSS * U * cancellation;
        double positionTarget = POSITION_TARGET + RELATIVE_TARGET * Math.max(r0, rf);
        return loss * rf > positionTarget
                || LATE_LOSS * Math.abs(leg.keplerResidual) * vf > positionTarget
                || loss * vf > VELOCITY_TARGET + RELATIVE_TARGET * Math.max(v0, vf);
    }

    /**
     * The D32 success checks. Each ratio must be at most 1; returns the name of the first that
     * is not, or null. The energy and angular-momentum ratios are the drifts over
     * {@link #CHECK_FACTOR} times the approved limits (with |r_f|, |v_f| in the rounding terms).
     * The anomaly-consistency ratios compare the returned state with the leg's solved anomaly:
     * its radius r(χ), its radial velocity σ(χ) = r·ṙ/√μ, and the Kepler residual, each over a
     * first-order rounding bound: the cancellation of the sums that formed it, plus the slope
     * (dr/dχ = σ, dσ/dχ) times the uncertainty of χ, with a measured margin (Milestone 10).
     */
    private String checkSuccess(StateVector fin, double mu, double r0, double hNorm,
            double energyDrift, double hChange, Leg leg, double sqrtMu) {
        Vector3 rf = fin.position();
        Vector3 vf = fin.velocity();
        double rfNorm = rf.norm();
        double vfNorm = vf.norm();
        if (!rf.isFinite() || !vf.isFinite() || !Double.isFinite(energyDrift)
                || !Double.isFinite(hChange)) {
            return "finite state";
        }
        double rMin = Math.min(r0, rfNorm);
        double energy = energyDrift
                / (CHECK_FACTOR * (1e-10 + 1e-14 * (vfNorm * vfNorm * rMin / mu + 1.0)));
        // |Δh| against |h₀| times the threshold, so a subnormal |h₀| cannot overflow it.
        double momentum = hChange == 0.0 ? 0.0
                : hChange / (CHECK_FACTOR * (1e-10 * hNorm + 1e-14 * rfNorm * vfNorm));
        double cancel = 1.0 + leg.positionCancellation + leg.velocityCancellation;
        // χ is known to within its rounding and the Kepler residual (Δt error × √μ/r).
        double chiError = U * Math.abs(leg.chi)
                + Math.abs(leg.keplerResidual) * sqrtMu / leg.radius;
        double radius = Math.abs(rfNorm - leg.radius) / (ANOMALY_MARGIN
                * (U * (leg.radius * cancel + rfNorm + leg.radiusAlpha)
                        + Math.abs(leg.sigma) * chiError));
        double sigmaState = rf.dot(vf) / sqrtMu;
        double radial = Math.abs(sigmaState - leg.sigma) / (ANOMALY_MARGIN
                * (U * (leg.sigmaScale + cancel * rfNorm * vfNorm / sqrtMu + leg.sigmaAlpha)
                        + leg.sigmaSlope * chiError));
        // An exactly zero residual passes even when its bound is zero (χ = 0 after a whole
        // number of periods is removed, D4), which would otherwise give 0/0.
        // The last term is the residual left by χ's own spacing and by one rounding of each
        // side. It matters only for near-zero durations, where χ is subnormal and has no
        // relative precision.
        double rMax = Math.max(leg.radius, leg.startRadius);
        double kepler = leg.keplerResidual == 0.0 ? 0.0
                : Math.abs(leg.keplerResidual) / (ANOMALY_MARGIN * U * leg.keplerScale
                + 4.0 * settings.relativeTolerance() * Math.abs(leg.chi) * rMax / sqrtMu
                + 4.0 * (rMax * Math.ulp(leg.chi) + Double.MIN_VALUE) / sqrtMu);
        if (checkListener != null) {
            checkListener.accept(new double[] {energy, momentum, radius, radial, kepler});
        }
        if (!(energy <= 1.0)) {
            return "energy conservation";
        }
        if (!(momentum <= 1.0)) {
            return "angular momentum conservation";
        }
        if (!(radius <= 1.0)) {
            return "radius consistency";
        }
        if (!(radial <= 1.0)) {
            return "radial velocity consistency";
        }
        if (!(kepler <= 1.0)) {
            return "Kepler residual";
        }
        return null;
    }

    /**
     * One analytical leg: solves the universal Kepler equation for the (already reduced)
     * duration dt from the state (r0v, v0v) and maps it with the Lagrange coefficients.
     */
    private Leg solveLeg(Vector3 r0v, Vector3 v0v, double r0, double sigma0, double alpha,
            double ecc, double sqrtMu, double dt, boolean restarted, int maxIterations) {
        Kepler kep = new Kepler(r0, sigma0, alpha, sqrtMu * dt);
        Leg out = new Leg();
        if (dt != 0.0) {
            // Initial guess (D3 / step 5), improved for hyperbolas where the linear guess can
            // overshoot by orders of magnitude.
            double chi0 = alpha > 0.0 ? sqrtMu * dt * alpha : sqrtMu * dt / r0;
            if (alpha < 0.0) {
                double guess = hyperbolicGuess(alpha, ecc, sigma0, sqrtMu, dt);
                if (Double.isFinite(guess) && guess * dt > 0.0
                        && Math.abs(guess) < Math.abs(chi0)) {
                    chi0 = guess;
                }
            }
            if (chi0 == 0.0 || !Double.isFinite(chi0)) {
                chi0 = Math.copySign(Double.MIN_VALUE, dt);
            }

            // Bracket the root. F is strictly increasing in χ (dF/dχ = r > 0) and F(0) has the
            // sign opposite to dt, so [0, χ0] (or [χ0, 0]) is widened until F changes sign.
            double lo;
            double hi;
            double chi = chi0;
            if (dt > 0.0) {
                lo = 0.0;
                int n = 0;
                while (kep.sign(chi) < 0) {
                    lo = chi;
                    chi *= 2.0;
                    if (++n > MAX_DOUBLINGS || !Double.isFinite(chi)) {
                        return out.fail(FailureReason.NUMERICAL_FAILURE,
                                "could not bracket the universal anomaly");
                    }
                }
                hi = chi;
            } else {
                hi = 0.0;
                int n = 0;
                while (kep.sign(chi) > 0) {
                    hi = chi;
                    chi *= 2.0;
                    if (++n > MAX_DOUBLINGS || !Double.isFinite(chi)) {
                        return out.fail(FailureReason.NUMERICAL_FAILURE,
                                "could not bracket the universal anomaly");
                    }
                }
                lo = chi;
            }

            // Safeguarded Laguerre–Conway iteration (D3).
            double tol = settings.relativeTolerance();
            double prevStep = Double.POSITIVE_INFINITY;
            double prevPrevStep = Double.POSITIVE_INFINITY;
            boolean converged = false;
            // The bracketing loop ends with an evaluation at χ, the first iterate.
            boolean evaluated = true;
            while (!converged) {
                if (out.iterations >= maxIterations) {
                    return out.fail(FailureReason.SOLVER_NOT_CONVERGED,
                            "Kepler solver did not converge in " + maxIterations
                                    + " iterations");
                }
                out.iterations++;
                if (!evaluated) {
                    kep.evaluate(chi);
                }
                evaluated = false;
                double f = kep.f;
                if (Double.isNaN(f)) {
                    // Only reachable beyond the root, where cosh overflows.
                    if (chi > 0.0) {
                        hi = chi;
                    } else {
                        lo = chi;
                    }
                } else if (f == 0.0) {
                    break;
                } else if (f < 0.0) {
                    lo = chi;
                } else {
                    hi = chi;
                }
                if (!Double.isNaN(f) && Math.nextUp(lo) >= hi) {
                    // χ can still miss the root by an ulp, which on a hyperbola moves the time
                    // by |H| roundings, H being the anomaly. The first leg's miss is caught by
                    // losesTarget; a restarted leg has no such check, so correct it here (D20).
                    if (restarted && alpha < 0.0) {
                        double miss = f / kep.fp;
                        if (Math.abs(miss) <= 4.0 * Math.ulp(chi)) {
                            kep.nudge(-miss);
                            chi -= miss;
                        }
                    }
                    break;
                }
                double delta = Double.NaN;
                if (!Double.isNaN(f)) {
                    double fp = kep.fp;
                    double root = Math.sqrt(Math.abs(
                            (N - 1) * (N - 1) * fp * fp - N * (N - 1) * f * kep.fpp));
                    delta = N * f / (fp + root);
                    if (Math.abs(delta) <= tol * Math.abs(chi)) {
                        // A correction of a few ulps is applied to the universal functions to
                        // first order, which keeps precision below one ulp of χ (D20). A larger
                        // one (only with a loose tolerance) is a fresh evaluation.
                        if (Math.abs(delta) <= 4.0 * Math.ulp(chi)) {
                            kep.nudge(-delta);
                            chi -= delta;
                        } else {
                            chi -= delta;
                            kep.evaluate(chi);
                        }
                        converged = true;
                        continue;
                    }
                }
                double next = chi - delta;
                if (!(next > lo && next < hi) || !(Math.abs(delta) <= 0.5 * prevPrevStep)) {
                    next = lo + 0.5 * (hi - lo);
                    out.bisections++;
                }
                prevPrevStep = prevStep;
                prevStep = Math.abs(next - chi);
                chi = next;
            }
            // D21: far-out hyperbolic spans through periapsis cancel in the universal G1 and r.
            // If the anomaly form is much better conditioned at the solution, correct χ once
            // in that form, so F, g and r stay mutually consistent. No condition number is below
            // 1, so the first test only saves computing the second one.
            double universal = alpha < 0.0 ? kep.universalCancellation() : 0.0;
            if (universal > ANOMALY_FORM_GAIN && !Double.isNaN(kep.f)
                    && universal > ANOMALY_FORM_GAIN * kep.anomalyCancellation(ecc, chi)) {
                kep.useAnomalyForm(ecc);
                kep.evaluate(chi);
                double delta = kep.f / kep.fp;
                out.iterations++;
                kep.nudge(-delta);
                chi -= delta;
            }
            if (Double.isNaN(kep.f)) {
                return out.fail(FailureReason.NUMERICAL_FAILURE,
                        "universal functions overflowed");
            }
        } else {
            kep.evaluate(0.0);
        }

        // Lagrange coefficients without cancellation (D2). When f or ġ is close to 1 (short
        // spans), the state is formed as the initial state plus an increment with f − 1 = −U2/r₀
        // and ġ − 1 = −U2/r, so f and ġ are never rounded to doubles next to 1: that rounding
        // repeats identically on every call and biases chained small steps (D23). Otherwise the
        // classic r = f·r₀ + g·v₀ and v = ḟ·r₀ + ġ·v₀ avoid cancelling against r₀ or v₀.
        double u1 = kep.u1;
        double u2 = kep.u2;
        double r = kep.fp;
        double fm1 = -u2 / r0;
        double g = kep.g1 / sqrtMu;
        double fdot = -sqrtMu * u1 / (r * r0);
        double gm1 = -u2 / r;
        // ġ = 1 − U2/r cancels when r ≈ U2 (a long span outwards from a small |r₀|); its error u
        // then multiplies v₀ in v = ḟ·r₀ + ġ·v₀. Since r − U2 = r₀U0 + σ₀U1, form ġ from those
        // terms directly whenever they are smaller than U2 (D34).
        double gdotValue = 1.0 + gm1;
        if (Math.abs(r0 * kep.u0) + Math.abs(sigma0 * kep.u1) < Math.abs(u2)) {
            gdotValue = Math.fma(r0, kep.u0, sigma0 * kep.u1) / r;
        }
        // D34: the final state in polar form within the initial orbital plane. The Lagrange sums
        // give the components along r̂₀ and ŝ₀ = ĥ × r̂₀; when they cancel, their rounding is not
        // along the orbit and changes the angular momentum by u times the cancellation (the
        // product of large f, g, ḟ, ġ in fġ − ḟg = 1). Radius, direction and radial speed come
        // from those components, and the transverse speed is |h|/r, so the angular momentum is
        // conserved to rounding by construction; position and velocity move only along the orbit.
        Vector3 hv = r0v.cross(v0v);
        double hN = scaledNorm(hv);
        Vector3 rHat = r0v.scale(1.0 / r0);
        Vector3 hHat = hN >= 0x1p-480 ? hv.scale(1.0 / hN) : tinyMomentumNormal(r0v, v0v);
        Vector3 sHat = hHat.cross(rHat);
        double vr0 = rHat.dot(v0v);
        double vs0 = hN / r0;
        double pr = Math.abs(fm1) < INCREMENT_FORM_LIMIT ? r0 + Math.fma(fm1, r0, g * vr0)
                : Math.fma(1.0 + fm1, r0, g * vr0);
        double ps = g * vs0;
        double qr = Math.abs(gm1) < INCREMENT_FORM_LIMIT ? vr0 + Math.fma(fdot, r0, gm1 * vr0)
                : Math.fma(fdot, r0, gdotValue * vr0);
        double qs = gdotValue * vs0;
        double rm = Math.hypot(pr, ps);
        double c = pr / rm;
        double sn = ps / rm;
        double rdot = Math.fma(c, qr, sn * qs);
        double vt = hN / rm;
        Vector3 rfHat = new Vector3(Math.fma(c, rHat.x(), sn * sHat.x()),
                Math.fma(c, rHat.y(), sn * sHat.y()), Math.fma(c, rHat.z(), sn * sHat.z()));
        Vector3 sfHat = new Vector3(Math.fma(-sn, rHat.x(), c * sHat.x()),
                Math.fma(-sn, rHat.y(), c * sHat.y()), Math.fma(-sn, rHat.z(), c * sHat.z()));
        out.position = rfHat.scale(rm);
        out.velocity = new Vector3(Math.fma(rdot, rfHat.x(), vt * sfHat.x()),
                Math.fma(rdot, rfHat.y(), vt * sfHat.y()),
                Math.fma(rdot, rfHat.z(), vt * sfHat.z()));
        double v0n = v0v.norm();
        out.positionCancellation = (Math.abs(1.0 + fm1) * r0 + Math.abs(g) * v0n)
                / out.position.norm();
        out.velocityCancellation = (Math.abs(fdot) * r0 + Math.abs(gdotValue) * v0n)
                / out.velocity.norm();
        double fg = (1.0 + fm1) * gdotValue;
        double gf = fdot * g;
        out.lagrange = Math.abs(fg - gf - 1.0);
        out.keplerResidual = kep.f / sqrtMu;
        out.chi = kep.chi;
        out.radius = r;
        out.startRadius = r0;
        double sTerm = sigma0 * kep.u0;
        double aTerm = (1.0 - alpha * r0) * kep.u1;
        out.sigma = sTerm + aTerm;
        // U0 = 1 − αU2 carries an absolute error of about u·|αU2|.
        out.sigmaScale = Math.abs(sTerm) + Math.abs(aTerm)
                + Math.abs(sigma0 * alpha * kep.u2);
        // α = 2/|r₀| − |v₀|²/μ is rounded on its own, so |v₀|² and μ(2/|r₀| − α) differ by about
        // u·|v₀|². The state uses v₀ directly and the anomaly uses α; the difference enters
        // r·ṙ through g·ġ·|v₀|² and r² through g²·|v₀|².
        double v0sq = v0v.dot(v0v);
        out.sigmaAlpha = Math.abs(g * (1.0 + gm1)) * v0sq / sqrtMu;
        out.radiusAlpha = g * g * v0sq / (2.0 * r);
        out.sigmaSlope = Math.abs(Math.fma(1.0 - alpha * r0, kep.u0, -alpha * sigma0 * kep.u1));
        out.keplerScale = (Math.abs(r0 * kep.u1) + Math.abs(sigma0 * kep.u2) + Math.abs(kep.u3)
                + Math.abs(sqrtMu * dt)) / sqrtMu;
        if (!out.position.isFinite() || !out.velocity.isFinite()
                || !(out.lagrange <= LAGRANGE_GUARD * Math.max(Math.abs(fg), Math.abs(gf)))) {
            return out.fail(FailureReason.NUMERICAL_FAILURE,
                    "final state failed the Lagrange identity check");
        }
        return out;
    }

    /** Result of {@link #solveLeg}: a state, or a failure reason. */
    private static final class Leg {
        Vector3 position;
        Vector3 velocity;
        int iterations;
        int bisections;
        double lagrange;
        double keplerResidual;
        /** Solved universal anomaly χ of this leg. */
        double chi;
        /** r(χ) = r₀U0 + σ₀U1 + U2 from the anomaly. */
        double radius;
        /** |r₀| of this leg's start. */
        double startRadius;
        /** σ(χ) = σ₀U0 + (1 − αr₀)U1 from the anomaly, and the magnitude of its terms. */
        double sigma;
        double sigmaScale;
        /** |g·ġ|·|v₀|²/√μ and g²·|v₀|²/(2r): how an inconsistent α moves σ and r. */
        double sigmaAlpha;
        double radiusAlpha;
        /** |dσ/dχ| = |(1 − αr₀)U0 − ασ₀U1|. */
        double sigmaSlope;
        /** |r₀U1| + |σ₀U2| + |U3| + √μ|Δt|: the magnitude of the Kepler equation's terms (√μ·s). */
        double keplerScale;
        /** (|f|·|r₀| + |g|·|v₀|)/|r|: how much the position's Lagrange sum cancels (D31). */
        double positionCancellation;
        /** (|ḟ|·|r₀| + |ġ|·|v₀|)/|v|: likewise for the velocity. */
        double velocityCancellation;
        FailureReason failure;
        String message;

        Leg fail(FailureReason reason, String why) {
            failure = reason;
            message = why;
            return this;
        }
    }

    /** Returns a message naming the offending input, or null if the input is valid. */
    private static String validate(StateVector s, double mu, double duration) {
        if (!Double.isFinite(mu)) {
            return "mu must be finite";
        }
        if (!(mu > 0.0)) {
            return "mu must be > 0";
        }
        String bad = nonFinite("position", s.position());
        if (bad != null) {
            return bad;
        }
        bad = nonFinite("velocity", s.velocity());
        if (bad != null) {
            return bad;
        }
        if (!Double.isFinite(duration)) {
            return "duration must be finite";
        }
        Vector3 r = s.position();
        if (r.x() == 0.0 && r.y() == 0.0 && r.z() == 0.0) {
            return "position must be non-zero";
        }
        return null;
    }

    /** True when the inputs lie inside the supported operating range, decided conservatively. */
    private static boolean inRange(double mu, double r0, double ecc, double duration) {
        return mu >= MU_MIN && mu <= MU_MAX && Math.abs(duration) <= DT_MAX
                && r0 >= R_MIN * (1.0 + RANGE_MARGIN) && r0 <= R_MAX * (1.0 - RANGE_MARGIN)
                && ecc <= ECC_MAX * (1.0 - RANGE_MARGIN);
    }

    /**
     * D29: true when r × v is exactly the zero vector for the represented doubles. A component
     * a·b − c·d is trivially zero when both products have a zero factor. Otherwise Kahan's
     * difference of products is non-zero whenever the exact value is (its two roundings are of
     * opposite values when the exact value is zero); a computed zero, or an overflow, is
     * confirmed with exact products, because underflow can round a non-zero value to zero.
     */
    static boolean isExactlyRadial(Vector3 r, Vector3 v) {
        return exactlyZero(r.y(), v.z(), r.z(), v.y()) && exactlyZero(r.z(), v.x(), r.x(), v.z())
                && exactlyZero(r.x(), v.y(), r.y(), v.x());
    }

    private static boolean exactlyZero(double a, double b, double c, double d) {
        boolean first = a == 0.0 || b == 0.0;
        boolean second = c == 0.0 || d == 0.0;
        if (first && second) {
            return true;
        }
        if (first != second) {
            return false;
        }
        double k = Vector3.differenceOfProducts(a, b, c, d);
        if (Double.isFinite(k) && k != 0.0) {
            return false;
        }
        return new BigDecimal(a).multiply(new BigDecimal(b))
                .compareTo(new BigDecimal(c).multiply(new BigDecimal(d))) == 0;
    }

    /**
     * The conic type from the sign of α. When α itself is not representable, the sign of
     * 2μ − |r₀|·|v₀|² is decided exactly from 4μ² versus |r₀|²·|v₀|⁴.
     */
    private static Conic conicOf(double alpha, Vector3 r, Vector3 v, double mu) {
        if (!Double.isNaN(alpha)) {
            return Conic.ofAlpha(alpha);
        }
        BigDecimal r2 = exactDot(r, r);
        BigDecimal v2 = exactDot(v, v);
        BigDecimal m = new BigDecimal(mu);
        int c = m.multiply(m).multiply(BigDecimal.valueOf(4)).compareTo(r2.multiply(v2).multiply(v2));
        return Conic.ofAlpha(c);
    }

    static BigDecimal exactDot(Vector3 a, Vector3 b) {
        return new BigDecimal(a.x()).multiply(new BigDecimal(b.x()))
                .add(new BigDecimal(a.y()).multiply(new BigDecimal(b.y())))
                .add(new BigDecimal(a.z()).multiply(new BigDecimal(b.z())));
    }

    private static String nonFinite(String name, Vector3 v) {
        if (!Double.isFinite(v.x())) {
            return name + ".x must be finite";
        }
        if (!Double.isFinite(v.y())) {
            return name + ".y must be finite";
        }
        if (!Double.isFinite(v.z())) {
            return name + ".z must be finite";
        }
        return null;
    }

    private PropagationResult failure(FailureReason reason, String message, Conic conic,
            Invariants init, int iterations, int bisections, long revolutions) {
        Diagnostics d = new Diagnostics(ALGORITHM, settings, iterations, bisections, revolutions,
                conic, Double.NaN, Double.NaN, init, null, Double.NaN, Double.NaN, Double.NaN,
                false);
        return new PropagationResult.Failure(reason, message, d);
    }

    /**
     * Unit normal of the orbital plane when |r₀ × v₀| is too small to normalise. Scaling each
     * vector by a power of two is exact and leaves the direction of the cross product unchanged.
     * If even the scaled product vanishes, the motion is radial far below rounding and any unit
     * vector perpendicular to r₀ serves.
     */
    private static Vector3 tinyMomentumNormal(Vector3 r, Vector3 v) {
        Vector3 rs = unitScale(r);
        Vector3 n = unitScale(rs.cross(unitScale(v)));
        double norm = n.norm();
        if (!(norm > 0.0)) {
            n = rs.cross(Math.abs(rs.x()) <= Math.abs(rs.y()) ? new Vector3(1.0, 0.0, 0.0)
                    : new Vector3(0.0, 1.0, 0.0));
            norm = n.norm();
        }
        return n.scale(1.0 / norm);
    }

    /** {@code v} scaled by a power of two so its largest component is in [1, 2); zero stays. */
    private static Vector3 unitScale(Vector3 v) {
        double m = Math.max(Math.abs(v.x()), Math.max(Math.abs(v.y()), Math.abs(v.z())));
        if (m == 0.0) {
            return v;
        }
        // getExponent reports -1023 for every subnormal, so bring those into range first.
        if (m < Double.MIN_NORMAL) {
            return unitScale(v.scale(0x1p600));
        }
        int e = -Math.getExponent(m);
        return new Vector3(Math.scalb(v.x(), e), Math.scalb(v.y(), e), Math.scalb(v.z(), e));
    }

    /** Euclidean norm that does not overflow when the squared norm would. */
    private static double safeNorm(Vector3 v) {
        return scaledNorm(v);
    }

    /**
     * Euclidean norm without overflow or underflow of the squares (D28). Inside
     * [2⁻⁴⁸⁰, 2⁴⁸⁰] it is exactly {@link Vector3#norm()}; outside, the vector is scaled by a
     * power of two first, which is exact.
     */
    static double scaledNorm(Vector3 v) {
        double m = Math.max(Math.abs(v.x()), Math.max(Math.abs(v.y()), Math.abs(v.z())));
        if (m >= 0x1p-480 && m <= 0x1p480) {
            return v.norm();
        }
        if (m == 0.0 || !Double.isFinite(m)) {
            return m;
        }
        int e = Math.getExponent(m);
        Vector3 w = new Vector3(Math.scalb(v.x(), -e), Math.scalb(v.y(), -e),
                Math.scalb(v.z(), -e));
        return Math.scalb(w.norm(), e);
    }

    /**
     * A starting χ for hyperbolas from the hyperbolic Kepler equation e·sinh H − H = M, using the
     * standard starter H ≈ sign(M)·ln(2|M|/e + 1.8). The caller only uses it when it is finite,
     * points the right way and is smaller than the linear guess.
     */
    private static double hyperbolicGuess(double alpha, double ecc, double sigma0, double sqrtMu,
            double dt) {
        double sa = Math.sqrt(-alpha);
        double h0 = asinh(sigma0 * sa / ecc);
        double n = sqrtMu * -alpha * sa;
        double m = sigma0 * sa - h0 + n * dt;
        double h = Math.copySign(StrictMath.log(2.0 * Math.abs(m) / ecc + 1.8), m);
        return (h - h0) / sa;
    }

    /**
     * Signed time from the initial state to the nearest periapsis passage (D9, D31), or NaN if
     * it cannot be represented. χ_p comes from the closed forms; the time is measured from the
     * periapsis side, t_p = (r_p·U1(χ_p) + U3(χ_p))/√μ, whose two terms share the sign of χ_p,
     * so it does not cancel (the start-based Kepler sum does for deep near-radial passages).
     */
    private static double timeToPeriapsis(double r0, double sigma0, double alpha, double p,
            double ecc, double sqrtMu) {
        double chiP;
        if (alpha > 0.0) {
            double sa = Math.sqrt(alpha);
            chiP = -StrictMath.atan2(sigma0 * sa, 1.0 - alpha * r0) / sa;
        } else if (alpha < 0.0) {
            double sa = Math.sqrt(-alpha);
            chiP = -asinh(sigma0 * sa / ecc) / sa;
        } else {
            chiP = -sigma0;
        }
        double rp = p / (1.0 + ecc);
        Kepler k = new Kepler(rp, 0.0, alpha, 0.0);
        k.evaluate(chiP);
        double t = Math.fma(rp, k.u1, k.u3) / sqrtMu;
        return Double.isFinite(t) ? t : Double.NaN;
    }

    /**
     * D24/D31: the leg from the periapsis passage nearest the end of the span, tau after it
     * (reduced modulo the period for ellipses). The periapsis direction comes from the true
     * anomaly at the start, e·cos ν = p/|r₀| − 1 and e·sin ν = σ₀√p/|r₀|, as
     * P̂ = cos ν·r̂ − sin ν·ŝ with ŝ = ĥ × r̂; unlike the eccentricity-vector formula this does not
     * subtract |v|² and v_r², which nearly cancel for near-radial states. Returns null if the
     * periapsis frame is degenerate.
     */
    private Leg fromPeriapsis(Vector3 r0v, Vector3 h0, double r0, double hNorm, double p,
            double ecc, double sigma0, double alpha, double sqrtMu, double period, double tau) {
        double eCos = p / r0 - 1.0;
        double eSin = sigma0 * Math.sqrt(p) / r0;
        double eNorm = Math.hypot(eCos, eSin);
        if (!(eNorm > 0.0) || !Double.isFinite(eNorm) || !Double.isFinite(tau)) {
            return null;
        }
        Vector3 rHat = r0v.scale(1.0 / r0);
        Vector3 hHat = h0.scale(1.0 / hNorm);
        Vector3 sHat = hHat.cross(rHat);
        double c = eCos / eNorm;
        double sn = eSin / eNorm;
        Vector3 pHat = new Vector3(Math.fma(c, rHat.x(), -sn * sHat.x()),
                Math.fma(c, rHat.y(), -sn * sHat.y()), Math.fma(c, rHat.z(), -sn * sHat.z()));
        Vector3 qHat = hHat.cross(pHat);
        double rp = p / (1.0 + ecc);
        Vector3 rpVec = pHat.scale(rp);
        Vector3 vpVec = qHat.scale(hNorm / rp);
        double t = tau;
        if (alpha > 0.0) {
            t = Math.fma(-Math.rint(t / period), period, t);
        }
        return solveLeg(rpVec, vpVec, rp, 0.0, alpha, ecc, sqrtMu, t, true,
                settings.maxIterations());
    }

    /** asinh without cancellation for small |x| and without overflow for large |x|. */
    static double asinh(double x) {
        double a = Math.abs(x);
        double y;
        if (a > 0x1p28) {
            y = StrictMath.log(a) + 0.6931471805599453;
        } else {
            double a2 = a * a;
            y = StrictMath.log1p(a + a2 / (1.0 + Math.sqrt(1.0 + a2)));
        }
        return Math.copySign(y, x);
    }

    /**
     * The universal Kepler function F(χ) = r₀U1 + σ₀U2 + U3 − √μ·Δt and its first two
     * derivatives at one χ. Mutable, per call.
     *
     * <p>In the default universal form, G1 = r₀U1 + σ₀U2 and r = r₀U0 + σ₀U1 + U2. When a hyperbolic
     * span starts far out on one leg and swings through periapsis onto the other, those sums
     * cancel by orders of magnitude. The anomaly form (D21) evaluates the same two quantities from
     * the absolute hyperbolic anomalies H₀ and H₁ = H₀ + ΔH:
     * G1 = (e·sinh H₁ − σ₀√−α − √−α·U1)/(√−α)³ and r = (e·cosh H₁ − 1)/(−α).
     */
    private static final class Kepler {
        private final double r0;
        private final double sigma0;
        private final double alpha;
        private final double target;
        private final double oneMinusAlphaR0;
        private final StumpffFunctions c = new StumpffFunctions();
        /** Anomaly-form constants; only set by {@link #useAnomalyForm}. */
        private boolean anomaly;
        private double ecc;
        private double sa;
        private double sigmaSa;
        private double h0;
        /** The χ of the latest evaluation (or nudge). */
        double chi;
        double u0;
        double u1;
        double u2;
        double u3;
        /** G1 = r₀U1 + σ₀U2 = √μ·g. */
        double g1;
        /** F(χ). */
        double f;
        /** F'(χ) = r. */
        double fp;
        /** F''(χ) = σ₀U0 + (1 − α r₀)U1. */
        double fpp;

        Kepler(double r0, double sigma0, double alpha, double target) {
            this.r0 = r0;
            this.sigma0 = sigma0;
            this.alpha = alpha;
            this.target = target;
            this.oneMinusAlphaR0 = 1.0 - alpha * r0;
        }

        /** Switches a hyperbolic evaluation (α &lt; 0) to the anomaly form. */
        void useAnomalyForm(double eccentricity) {
            anomaly = true;
            ecc = eccentricity;
            sa = Math.sqrt(-alpha);
            sigmaSa = sigma0 * sa;
            h0 = asinh(sigmaSa / ecc);
        }

        void evaluate(double chi) {
            this.chi = chi;
            double chi2 = chi * chi;
            double chi2Err = Math.fma(chi, chi, -chi2);
            double z = alpha * chi2;
            double zErr = Math.fma(alpha, chi2, -z) + alpha * chi2Err;
            c.evaluate(z, zErr);
            u0 = c.c0;
            u1 = chi * c.c1;
            u2 = chi2 * c.c2;
            u3 = chi2 * chi * c.c3;
            if (anomaly) {
                // ΔH = sign(χ)·√(−(z + zErr)), carried as dh + dhErr, then H₁ = H₀ + ΔH as a
                // two-term sum so sinh and cosh see its rounding only to first order.
                double s = Math.sqrt(-z);
                double ds = (Math.fma(-s, s, -z) - zErr) / (2.0 * s);
                double dh = Math.copySign(s, chi);
                double dhErr = Math.copySign(ds, chi);
                double h1 = h0 + dh;
                double bv = h1 - h0;
                double h1Err = (h0 - (h1 - bv)) + (dh - bv) + dhErr;
                double sh = StrictMath.sinh(h1);
                double ch = StrictMath.cosh(h1);
                double sinhH1 = Math.fma(ch, h1Err, sh);
                double coshH1 = Math.fma(sh, h1Err, ch);
                double sa3 = sa * sa * sa;
                g1 = (Math.fma(ecc, sinhH1, -sigmaSa) - sa * u1) / sa3;
                fp = Math.fma(ecc, coshH1, -1.0) / -alpha;
            } else {
                g1 = Math.fma(r0, u1, sigma0 * u2);
                fp = Math.fma(r0, u0, Math.fma(sigma0, u1, u2));
            }
            derive();
        }

        /**
         * Moves χ by a tiny d (|d| at most a few ulps of χ) using first-order updates of the
         * universal functions; the neglected terms are O(d²).
         */
        void nudge(double d) {
            chi += d;
            double n0 = u0 - alpha * u1 * d;
            double n1 = u1 + u0 * d;
            double n2 = u2 + u1 * d;
            double n3 = u3 + u2 * d;
            g1 += (fp - u2) * d;
            fp += fpp * d;
            u0 = n0;
            u1 = n1;
            u2 = n2;
            u3 = n3;
            if (!anomaly) {
                g1 = Math.fma(r0, u1, sigma0 * u2);
                fp = Math.fma(r0, u0, Math.fma(sigma0, u1, u2));
            }
            derive();
        }

        private void derive() {
            f = (g1 + u3) - target;
            fpp = Math.fma(sigma0, u0, oneMinusAlphaR0 * u1);
        }

        /** Condition number (|a|+|b|)/|a+b| of the universal G1 at the current χ. */
        double universalCancellation() {
            return (Math.abs(r0 * u1) + Math.abs(sigma0 * u2)) / Math.abs(g1);
        }

        /** Condition number of the anomaly-form G1 numerator at the current χ (α &lt; 0). */
        double anomalyCancellation(double eccentricity, double chi) {
            double a = Math.sqrt(-alpha);
            double hStart = asinh(sigma0 * a / eccentricity);
            double h1 = hStart + Math.copySign(Math.sqrt(-alpha * chi * chi), chi);
            double t1 = eccentricity * StrictMath.sinh(h1);
            double t2 = sigma0 * a;
            double t3 = a * u1;
            return (Math.abs(t1) + Math.abs(t2) + Math.abs(t3)) / Math.abs(t1 - t2 - t3);
        }

        /** Sign of F(χ), treating overflow (NaN) as lying beyond the root on χ's side. */
        int sign(double chi) {
            evaluate(chi);
            if (Double.isNaN(f)) {
                return chi > 0.0 ? 1 : -1;
            }
            return f < 0.0 ? -1 : f > 0.0 ? 1 : 0;
        }
    }
}
