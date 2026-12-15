package spacemod.orbit;

/**
 * The one implementation of the task spec's accuracy targets (ExecPlan 001, D6, D7, D15, D16,
 * D33; decisions P2 and F1). Every test that checks accuracy uses it. Every allowance is computed
 * from the inputs and the reference state, never from the candidate's output (P2).
 *
 * <p>Position error ≤ P_lim + 1e-14·R + 8·κ_r and velocity error ≤ V_lim + 1e-14·V + 8·κ_v, with
 * R = max(|r₀|, |r_ref|) and V = max(|v₀|, |v_ref|). For ellipses P_lim = 0.01 m·clamp(N, 1, 100)
 * and V_lim = 1e-5 m/s·clamp(N, 1, 100), N = |Δt|/period; otherwise 0.01 m and 1e-5 m/s. κ is
 * the case's conditioning: the largest change in the exact answer when any single input moves by
 * one ulp (D16; zero where no reference generator value is available).
 *
 * <p>Energy drift |E_f − E₀| / (μ / min(|r₀|, |r_f|)) ≤ 1e-10 + 1e-14·(|v_ref|²·min(|r₀|,
 * |r_ref|)/μ + 1) (D6 with the output-rounding term F1). Relative angular-momentum drift
 * |h_f − h₀| / |h₀| ≤ 1e-10 + 1e-14·|r_ref|·|v_ref| / |h₀| (D15).
 */
record AccuracyLimits(double position, double velocity, double energyDrift,
        double angularMomentumDrift) {

    static final double ENERGY_DRIFT = 1e-10;
    static final double ANGULAR_MOMENTUM_DRIFT = 1e-10;
    static final double RELATIVE = 1e-14;
    static final double KAPPA_FACTOR = 8.0;

    /** Limits without a conditioning allowance (κ = 0). */
    static AccuracyLimits of(StateVector initial, StateVector expected, double mu,
            double duration, double period) {
        return of(initial, expected, mu, duration, period, 0.0, 0.0);
    }

    /** @param period the elliptic period, or NaN for parabolic and hyperbolic paths */
    static AccuracyLimits of(StateVector initial, StateVector expected, double mu,
            double duration, double period, double kappaPos, double kappaVel) {
        double factor = 1.0;
        if (period > 0.0) {
            factor = Math.max(1.0, Math.min(100.0, Math.abs(duration) / period));
        }
        double refR = expected.position().norm();
        double refV = expected.velocity().norm();
        double bigR = Math.max(initial.position().norm(), refR);
        double bigV = Math.max(initial.velocity().norm(), refV);
        double h0 = initial.position().cross(initial.velocity()).norm();
        double rMin = Math.min(initial.position().norm(), refR);
        return new AccuracyLimits(0.01 * factor + RELATIVE * bigR + KAPPA_FACTOR * kappaPos,
                1e-5 * factor + RELATIVE * bigV + KAPPA_FACTOR * kappaVel,
                ENERGY_DRIFT + RELATIVE * (refV * refV * rMin / mu + 1.0),
                ANGULAR_MOMENTUM_DRIFT + RELATIVE * refR * refV / h0);
    }

    /** D6 energy drift, computed here independently of the engine's diagnostics. */
    static double energyDrift(StateVector initial, StateVector fin, double mu) {
        double e0 = Invariants.of(initial, mu).specificEnergy();
        double e1 = Invariants.of(fin, mu).specificEnergy();
        double rMin = Math.min(initial.position().norm(), fin.position().norm());
        return Math.abs(e1 - e0) * rMin / mu;
    }

    static double angularMomentumDrift(StateVector initial, StateVector fin) {
        Vector3 h0 = initial.position().cross(initial.velocity());
        Vector3 h1 = fin.position().cross(fin.velocity());
        return h1.minus(h0).norm() / h0.norm();
    }

    /** Errors of an actual state against an expected one. */
    record Errors(double position, double velocity, double energyDrift,
            double angularMomentumDrift) {
    }

    static Errors errors(StateVector initial, StateVector actual, StateVector expected, double mu) {
        return new Errors(actual.position().minus(expected.position()).norm(),
                actual.velocity().minus(expected.velocity()).norm(),
                energyDrift(initial, actual, mu), angularMomentumDrift(initial, actual));
    }

    /** Null if every limit holds, otherwise a description of the first violation. */
    String violation(Errors e) {
        if (!(e.position() <= position)) {
            return "position error " + e.position() + " m > " + position;
        }
        if (!(e.velocity() <= velocity)) {
            return "velocity error " + e.velocity() + " m/s > " + velocity;
        }
        if (!(e.energyDrift() <= energyDrift)) {
            return "energy drift " + e.energyDrift() + " > " + energyDrift;
        }
        if (!(e.angularMomentumDrift() <= angularMomentumDrift)) {
            return "angular momentum drift " + e.angularMomentumDrift() + " > "
                    + angularMomentumDrift;
        }
        return null;
    }
}
