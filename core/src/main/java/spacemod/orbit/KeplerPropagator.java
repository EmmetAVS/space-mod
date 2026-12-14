package spacemod.orbit;

import java.math.BigDecimal;
import java.util.Objects;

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
    /** Restart from periapsis when |r_f| is below this fraction of |r₀| (D24). */
    private static final double RESTART_RATIO = 1e-3;
    /**
     * Restart from periapsis when the Lagrange sums r = f·r₀ + g·v₀ or v = ḟ·r₀ + ġ·v₀ cancel by
     * more than this factor and the span passes periapsis (D31). Package-private and mutable only
     * for tuning probes; never changed by the engine.
     */
    static double restartCancellation = 64.0;
    /**
     * Margin of the anomaly-consistency checks over their first-order rounding bounds (D32),
     * at least 16 times the largest ratio measured on every fixture and the audit probes.
     */
    static final double ANOMALY_MARGIN = 1024.0;
    /** Unit roundoff 2⁻⁵³. */
    private static final double U = 0x1p-53;
    /** Margin of the runtime success checks over the approved limits (D32, decision P7). */
    static final double CHECK_FACTOR = 16.0;
    /**
     * When set, each call records its success-check ratios (each must be ≤ 1) in
     * {@link #LAST_CHECKS}; for measurement probes and tests only.
     */
    static boolean recordChecks;
    /** PROTOTYPE switch (to be removed): 0 Cartesian, 1 polar with dot radial speed, 2 polar with anomaly radius. */
    static int polarMode;
    /** PROTOTYPE probe switch (to be removed). */
    static boolean probeSkipRadial;
    static final ThreadLocal<double[]> LAST_CHECKS = new ThreadLocal<>();
    /** Test hook: relative corruption applied to the final position before the checks. */
    static double faultInjection;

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

    public KeplerPropagator() {
        this(SolverSettings.DEFAULT);
    }

    public KeplerPropagator(SolverSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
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
        double hNorm = scaledNorm(h0);
        if (unrepresentable == null && !(hNorm > 0.0 && hNorm < Double.POSITIVE_INFINITY)) {
            unrepresentable = "|r0 x v0|";
        }
        double sqrtMu = Math.sqrt(mu);
        double sqrtP = hNorm / sqrtMu;
        double p = sqrtP * sqrtP;
        if (unrepresentable == null && !(p > 0.0 && p < Double.POSITIVE_INFINITY)) {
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
        if (NearRadialClassifier.classify(r0v, v0v, mu, fraction, duration)
                == NearRadialClassifier.Result.INSIDE) {
            return failure(FailureReason.UNSUPPORTED_MIN_DISTANCE,
                    "span passes closer to the centre than " + fraction
                            + " of the initial distance",
                    conic, init, 0, 0, 0L);
        }

        double sigma0 = r0v.dot(v0v) / sqrtMu;
        double period = alpha > 0.0 ? TWO_PI / (sqrtMu * alpha * Math.sqrt(alpha)) : Double.NaN;

        // D4: for ellipses, remove whole periods so χ and z stay small.
        double dt = duration;
        long revolutions = 0L;
        if (alpha > 0.0 && Math.abs(dt) > 0.5 * period) {
            double k = Math.rint(dt / period);
            if (!Double.isFinite(k)) {
                return failure(FailureReason.NUMERICAL_FAILURE, "period reduction overflowed",
                        conic, init, 0, 0, 0L);
            }
            dt = Math.fma(-k, period, dt);
            revolutions = (long) k;
        }

        Leg leg = solveLeg(r0v, v0v, r0, sigma0, alpha, ecc, sqrtMu, dt);
        Leg last = leg;
        if (leg.failure != null) {
            return failure(leg.failure, leg.message, conic, init, leg.iterations, leg.bisections,
                    revolutions);
        }
        int iterations = leg.iterations;
        int bisections = leg.bisections;
        double lagrange = leg.lagrange;
        double keplerResidual = leg.keplerResidual;
        Vector3 rf = leg.position;
        Vector3 vf = leg.velocity;
        double rfNorm = rf.norm();
        double tp = Double.NaN;

        // D24 and D31: r = f·r₀ + g·v₀ and v = ḟ·r₀ + ġ·v₀ cancel when the span swings through a
        // periapsis much closer than its endpoints (by |r₀|/|r_f| when the end is near the
        // centre, D24; by the Lagrange sums' own cancellation factor after a deep flyby, D31).
        // That leaves an error of about u·|r₀| that is not along the orbit. Restart from the
        // periapsis state nearest the end, which is known in closed form without cancellation;
        // from there both sums add orthogonal components. The remaining error is the timing of
        // the periapsis passage, which moves the state along the orbit.
        boolean deepEnd = rfNorm < RESTART_RATIO * r0;
        boolean cancels = Math.max(leg.positionCancellation, leg.velocityCancellation)
                > restartCancellation;
        if (deepEnd || cancels) {
            tp = timeToPeriapsis(r0, sigma0, alpha, p, ecc, sqrtMu);
            double spanLo = Math.min(0.0, duration);
            double spanHi = Math.max(0.0, duration);
            boolean passage = Double.isFinite(tp) && (deepEnd
                    || (alpha > 0.0 ? Math.abs(duration) >= period
                            || tp + Math.ceil((spanLo - tp) / period) * period <= spanHi
                    : tp >= spanLo && tp <= spanHi));
            if (passage) {
                Leg second = fromPeriapsis(r0v, h0, r0, hNorm, p, ecc, sigma0, alpha, sqrtMu,
                        period, dt - tp);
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

        if (faultInjection != 0.0) {
            rf = rf.scale(1.0 + faultInjection);
            rfNorm = rf.norm();
        }
        StateVector fin = new StateVector(rf, vf);
        Invariants finalInv = Invariants.of(fin, mu);
        double energyDrift = Math.abs(finalInv.specificEnergy() - init.specificEnergy())
                * Math.min(r0, rfNorm) / mu;
        double hDrift = safeNorm(finalInv.angularMomentum().minus(h0)) / hNorm;

        // D32 (decision P7): success postconditions, checked on the returned state. Thresholds
        // use the returned state because no reference exists at run time. They supplement, and
        // do not replace, validation against independent reference trajectories.
        String failed = checkSuccess(fin, mu, r0, hNorm, energyDrift, hDrift, last, sqrtMu);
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
     * The D32 success checks. Each ratio must be at most 1; returns the name of the first that
     * is not, or null. The energy and angular-momentum ratios are the drifts over
     * {@link #CHECK_FACTOR} times the approved limits (with |r_f|, |v_f| in the rounding terms).
     * The anomaly-consistency ratios compare the returned state with the leg's solved anomaly:
     * its radius r(χ), its radial velocity σ(χ) = r·ṙ/√μ, and the Kepler residual, each over a
     * first-order rounding bound: the cancellation of the sums that formed it, plus the slope
     * (dr/dχ = σ, dσ/dχ) times the uncertainty of χ, with a measured margin (Milestone 10).
     */
    private String checkSuccess(StateVector fin, double mu, double r0, double hNorm,
            double energyDrift, double hDrift, Leg leg, double sqrtMu) {
        Vector3 rf = fin.position();
        Vector3 vf = fin.velocity();
        double rfNorm = rf.norm();
        double vfNorm = vf.norm();
        if (!rf.isFinite() || !vf.isFinite() || !Double.isFinite(energyDrift)
                || !Double.isFinite(hDrift)) {
            return "finite state";
        }
        double rMin = Math.min(r0, rfNorm);
        double energy = energyDrift
                / (CHECK_FACTOR * (1e-10 + 1e-14 * (vfNorm * vfNorm * rMin / mu + 1.0)));
        double momentum = hDrift / (CHECK_FACTOR * (1e-10 + 1e-14 * rfNorm * vfNorm / hNorm));
        double cancel = 1.0 + leg.positionCancellation + leg.velocityCancellation;
        // χ is known to within its rounding and the Kepler residual (Δt error × √μ/r).
        double chiError = U * Math.abs(leg.chi)
                + Math.abs(leg.keplerResidual) * sqrtMu / leg.radius;
        double radius = Math.abs(rfNorm - leg.radius) / (ANOMALY_MARGIN
                * (U * (leg.radius * cancel + rfNorm) + Math.abs(leg.sigma) * chiError));
        double sigmaState = rf.dot(vf) / sqrtMu;
        double radial = Math.abs(sigmaState - leg.sigma) / (ANOMALY_MARGIN
                * (U * (leg.sigmaScale + cancel * rfNorm * vfNorm / sqrtMu)
                        + leg.sigmaSlope * chiError));
        // An exactly zero residual passes even when its bound is zero (χ = 0 after a whole
        // number of periods is removed, D4), which would otherwise give 0/0.
        double kepler = leg.keplerResidual == 0.0 ? 0.0
                : Math.abs(leg.keplerResidual) / (ANOMALY_MARGIN * U * leg.keplerScale
                + 4.0 * settings.relativeTolerance() * Math.abs(leg.chi)
                * Math.max(leg.radius, leg.startRadius) / sqrtMu);
        if (recordChecks) {
            LAST_CHECKS.set(new double[] {energy, momentum, radius, radial, kepler});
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
        if (!(radial <= 1.0) && !probeSkipRadial) {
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
            double ecc, double sqrtMu, double dt) {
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
            while (!converged) {
                if (out.iterations >= settings.maxIterations()) {
                    return out.fail(FailureReason.SOLVER_NOT_CONVERGED,
                            "Kepler solver did not converge in " + settings.maxIterations()
                                    + " iterations");
                }
                out.iterations++;
                kep.evaluate(chi);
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
            // If the anomaly form is much better conditioned at the solution, refine χ with
            // Newton steps in that form, so F, g and r stay mutually consistent.
            if (alpha < 0.0 && !Double.isNaN(kep.f)
                    && kep.universalCancellation() > 4.0 * kep.anomalyCancellation(ecc, chi)) {
                kep.useAnomalyForm(ecc);
                kep.evaluate(chi);
                for (int k = 0; k < 4; k++) {
                    out.iterations++;
                    double delta = kep.f / kep.fp;
                    if (!(Math.abs(delta) > 2.0 * Math.ulp(chi))) {
                        kep.nudge(-delta);
                        break;
                    }
                    chi -= delta;
                    kep.evaluate(chi);
                }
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
        if (Math.abs(fm1) < INCREMENT_FORM_LIMIT) {
            out.position = new Vector3(r0v.x() + Math.fma(fm1, r0v.x(), g * v0v.x()),
                    r0v.y() + Math.fma(fm1, r0v.y(), g * v0v.y()),
                    r0v.z() + Math.fma(fm1, r0v.z(), g * v0v.z()));
        } else {
            double f = 1.0 + fm1;
            out.position = new Vector3(Math.fma(f, r0v.x(), g * v0v.x()),
                    Math.fma(f, r0v.y(), g * v0v.y()), Math.fma(f, r0v.z(), g * v0v.z()));
        }
        if (Math.abs(gm1) < INCREMENT_FORM_LIMIT) {
            out.velocity = new Vector3(v0v.x() + Math.fma(fdot, r0v.x(), gm1 * v0v.x()),
                    v0v.y() + Math.fma(fdot, r0v.y(), gm1 * v0v.y()),
                    v0v.z() + Math.fma(fdot, r0v.z(), gm1 * v0v.z()));
        } else {
            double gdot = 1.0 + gm1;
            out.velocity = new Vector3(Math.fma(fdot, r0v.x(), gdot * v0v.x()),
                    Math.fma(fdot, r0v.y(), gdot * v0v.y()),
                    Math.fma(fdot, r0v.z(), gdot * v0v.z()));
        }
        if (polarMode != 0) {
            Vector3 hv = r0v.cross(v0v);
            double hN = hv.norm();
            Vector3 rHat = r0v.scale(1.0 / r0);
            Vector3 hHat = hv.scale(1.0 / hN);
            Vector3 sHat = hHat.cross(rHat);
            double vr0 = rHat.dot(v0v);
            double vs0 = hN / r0;
            double pr = Math.abs(fm1) < INCREMENT_FORM_LIMIT ? r0 + Math.fma(fm1, r0, g * vr0)
                    : Math.fma(1.0 + fm1, r0, g * vr0);
            double ps = g * vs0;
            double qr = Math.abs(gm1) < INCREMENT_FORM_LIMIT ? vr0 + Math.fma(fdot, r0, gm1 * vr0)
                    : Math.fma(fdot, r0, (1.0 + gm1) * vr0);
            double qs = (1.0 + gm1) * vs0;
            double rl = Math.hypot(pr, ps);
            double c = pr / rl;
            double sn = ps / rl;
            double rm;
            double rdot;
            if (polarMode == 1) {
                rm = rl;
                rdot = Math.fma(c, qr, sn * qs);
            } else {
                rm = r;
                rdot = (sigma0 * kep.u0 + (1.0 - alpha * r0) * kep.u1) * sqrtMu / r;
            }
            double vt = hN / rm;
            Vector3 rfHat = new Vector3(Math.fma(c, rHat.x(), sn * sHat.x()),
                    Math.fma(c, rHat.y(), sn * sHat.y()), Math.fma(c, rHat.z(), sn * sHat.z()));
            Vector3 sfHat = new Vector3(Math.fma(-sn, rHat.x(), c * sHat.x()),
                    Math.fma(-sn, rHat.y(), c * sHat.y()), Math.fma(-sn, rHat.z(), c * sHat.z()));
            out.position = rfHat.scale(rm);
            out.velocity = new Vector3(Math.fma(rdot, rfHat.x(), vt * sfHat.x()),
                    Math.fma(rdot, rfHat.y(), vt * sfHat.y()), Math.fma(rdot, rfHat.z(), vt * sfHat.z()));
        }
        double v0n = v0v.norm();
        out.positionCancellation = (Math.abs(1.0 + fm1) * r0 + Math.abs(g) * v0n)
                / out.position.norm();
        out.velocityCancellation = (Math.abs(fdot) * r0 + Math.abs(1.0 + gm1) * v0n)
                / out.velocity.norm();
        double fg = (1.0 + fm1) * (1.0 + gm1);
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
        return solveLeg(rpVec, vpVec, rp, 0.0, alpha, ecc, sqrtMu, t);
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
