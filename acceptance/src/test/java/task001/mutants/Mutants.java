package task001.mutants;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.SplittableRandom;
import spacemod.orbit.Conic;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.FailureReason;
import spacemod.orbit.Invariants;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import task001.Engine;
import task001.Engines;
import task001.Vec;

/**
 * Deliberately incorrect engines, used only to evaluate the acceptance suite's power
 * (acceptance/evaluate-mutants.sh). Each models a plausible implementation defect and keeps
 * its diagnostics consistent with what it returns, so that it is caught by the property it
 * breaks rather than by an inconsistency. They are never used by a normal test run. Select
 * one with {@code ./gradlew :acceptance:test -Pacceptance.engine=task001.mutants.Mutants\$Name}.
 */
public final class Mutants {
    private Mutants() {}

    /** Base: wraps the real engine and transforms each call. */
    public abstract static class Wrapper implements Engine.Factory {
        abstract PropagationResult call(Engine real, StateVector s, double mu, double dt);

        @Override
        public Engine defaults() {
            Engine real = new Engines.Real().defaults();
            return (s, mu, dt) -> call(real, s, mu, dt);
        }

        @Override
        public Engine with(SolverSettings settings) {
            Engine real = new Engines.Real().with(settings);
            return (s, mu, dt) -> call(real, s, mu, dt);
        }
    }

    // ------------------------------------------------------------------ record helpers

    /** A copy of a record with the named components replaced (Diagnostics has no other copy API in the contract). */
    @SuppressWarnings("unchecked")
    static <R extends Record> R copy(R rec, Map<String, Object> changes) {
        RecordComponent[] cs = rec.getClass().getRecordComponents();
        Object[] args = new Object[cs.length];
        Class<?>[] types = new Class<?>[cs.length];
        try {
            for (int i = 0; i < cs.length; i++) {
                types[i] = cs[i].getType();
                args[i] = changes.containsKey(cs[i].getName()) ? changes.get(cs[i].getName()) : cs[i].getAccessor().invoke(rec);
            }
            Constructor<?> k = rec.getClass().getDeclaredConstructor(types);
            return (R) k.newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static Invariants invariants(StateVector s, double mu) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        return new Invariants(Vec.dot(v, v) / 2 - mu / Vec.norm(r), Vec.cross(r, v));
    }

    /** Replace the state of a success, keeping its diagnostics consistent with the new state. */
    static PropagationResult withState(PropagationResult r, StateVector in, StateVector ns, double elapsed, double mu) {
        if (!(r instanceof PropagationResult.Success s)) {
            return r;
        }
        return new PropagationResult.Success(ns, elapsed, consistent(s.diagnostics(), in, ns, mu));
    }

    static Diagnostics consistent(Diagnostics d, StateVector in, StateVector ns, double mu) {
        Invariants i0 = invariants(in, mu);
        Invariants i1 = invariants(ns, mu);
        double minR = Math.min(Vec.norm(in.position()), Vec.norm(ns.position()));
        return copy(d, Map.of("initial", i0, "finalInvariants", i1,
                "energyDrift", Math.abs(i1.specificEnergy() - i0.specificEnergy()) / (mu / minR),
                "angularMomentumDrift", Vec.norm(Vec.minus(i1.angularMomentum(), i0.angularMomentum())) / Vec.norm(i0.angularMomentum())));
    }

    static final StateVector PROBE = new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 7546, 0));

    /** Failure diagnostics as the contract prescribes them, made from a real call's diagnostics. */
    static Diagnostics failureDiag(Engine real, FailureReason reason) {
        Diagnostics d = real.propagate(PROBE, 3.986004418e14, 0).diagnostics();
        java.util.HashMap<String, Object> m = new java.util.HashMap<>();
        m.put("finalInvariants", null);
        m.put("energyDrift", Double.NaN);
        m.put("angularMomentumDrift", Double.NaN);
        m.put("minimumDistanceInSpan", Double.NaN);
        if (hasComponent(d, "accuracyGuaranteed")) {
            m.put("accuracyGuaranteed", false);
        }
        if (reason == FailureReason.INVALID_INPUT) {
            m.put("conic", null);
            m.put("initial", null);
        }
        return copy(d, m);
    }

    static PropagationResult.Failure failure(Engine real, FailureReason reason, String message) {
        return new PropagationResult.Failure(reason, message, failureDiag(real, reason));
    }

    static boolean hasComponent(Record r, String name) {
        for (RecordComponent c : r.getClass().getRecordComponents()) {
            if (c.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    static StateVector state(PropagationResult r) {
        return ((PropagationResult.Success) r).state();
    }

    static Vector3 noZ(Vector3 v) {
        return new Vector3(v.x(), v.y(), 0);
    }

    // ------------------------------------------------------------------ accuracy defects

    /** Ignores the third dimension (a planar-only implementation). */
    public static final class PlanarOnly extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(new StateVector(noZ(s.position()), noZ(s.velocity())), mu, dt);
            return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
        }
    }

    /** Treats negative durations as positive. */
    public static final class AbsDuration extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, Math.abs(dt));
            return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
        }
    }

    /** Kepler solver stopped at a loose tolerance (1e-7) while claiming the requested settings. */
    public static final class LooseTolerance implements Engine.Factory {
        @Override
        public Engine defaults() {
            return with(SolverSettings.DEFAULT);
        }

        @Override
        public Engine with(SolverSettings set) {
            Engine honest = new Engines.Real().with(set);
            Engine loose = new Engines.Real().with(new SolverSettings(set.maxIterations(), Math.max(1e-7, set.relativeTolerance()),
                    set.minimumDistanceFraction()));
            return (s, mu, dt) -> {
                var h = honest.propagate(s, mu, dt);
                var l = loose.propagate(s, mu, dt);
                return h instanceof PropagationResult.Success && l instanceof PropagationResult.Success ? withState(h, s, state(l), dt, mu) : h;
            };
        }
    }

    /** Gravitational parameter perturbed by 1e-9 relative (e.g. a constant mistyped). */
    public static final class WrongMu extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu * (1 + 1e-9), dt);
            return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
        }
    }

    /** Along-track phase error: time scaled by 1 + 1e-9 (conserves energy and h exactly). */
    public static final class TimeScale extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt * (1 + 1e-9));
            return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
        }
    }

    /** Calibration: phase error 1e-13 relative, inside every limit except on ill-conditioned cases. */
    public static final class TinyPhaseError extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt * (1 + 1e-13));
            return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
        }
    }

    /** Output speed scaled by 1 + 1e-9: inside the 1-period velocity limit, breaks energy conservation. */
    public static final class VelocityScale extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (!(r instanceof PropagationResult.Success) || dt == 0) {
                return r;
            }
            StateVector o = state(r);
            return withState(r, s, new StateVector(o.position(), Vec.scale(o.velocity(), 1 + 1e-9)), dt, mu);
        }
    }

    /** Constant 2 cm position bias. */
    public static final class PositionBias extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (!(r instanceof PropagationResult.Success) || dt == 0) {
                return r;
            }
            StateVector o = state(r);
            return withState(r, s, new StateVector(Vec.plus(o.position(), new Vector3(0.02, 0, 0)), o.velocity()), dt, mu);
        }
    }

    // ------------------------------------------------------------------ failure-behaviour defects

    /** mu <= 0 or NaN silently accepted: returns the input state. */
    public static final class AcceptsInvalidMu extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            if (!(mu > 0)) {
                var ok = e.propagate(PROBE, 3.986004418e14, 0);
                return new PropagationResult.Success(s, dt, ok.diagnostics());
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** Finite inputs of huge or tiny magnitude rejected as INVALID_INPUT (contradicts P5). */
    public static final class InvalidForExtremeMagnitude extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            double m = Math.max(Math.max(Vec.norm(s.position()), Vec.norm(s.velocity())), Math.max(mu, Math.abs(dt)));
            if (Double.isFinite(m) && (m > 1e100 || (mu > 0 && mu < 1e-100))) {
                return failure(e, FailureReason.INVALID_INPUT, "position magnitude out of range");
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** Purely radial states silently "propagated" (state returned unchanged). */
    public static final class RadialAccepted extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_RADIAL) {
                var ok = e.propagate(PROBE, 3.986004418e14, 0);
                return new PropagationResult.Success(s, dt, ok.diagnostics());
            }
            return r;
        }
    }

    /** Radial decided on the rounded double cross product (contradicts P4). */
    public static final class RadialByRounding extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            if (Double.isFinite(mu) && mu > 0 && Vec.isFinite(s.position()) && Vec.isFinite(s.velocity()) && Double.isFinite(dt)
                    && Vec.norm(s.position()) > 0 && Vec.norm(Vec.cross(s.position(), s.velocity())) == 0) {
                return failure(e, FailureReason.UNSUPPORTED_RADIAL, "radial");
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** Zero duration checked before the radial test (contradicts P8). */
    public static final class ZeroBeforeRadial extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (dt == 0 && r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_RADIAL) {
                var ok = e.propagate(PROBE, 3.986004418e14, 0);
                return new PropagationResult.Success(s, dt, ok.diagnostics());
            }
            return r;
        }
    }

    /** No minimum-distance check: spans through the centre are integrated numerically. */
    public static final class NoMinDistanceCheck extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                return Rk4.run(e, s, mu, dt, 0.0);
            }
            return r;
        }
    }

    /** Near-radial spans fail with a numerical reason instead of UNSUPPORTED_MIN_DISTANCE. */
    public static final class MinDistanceAsNumerical extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                return failure(e, FailureReason.NUMERICAL_FAILURE, "solver did not converge near the centre");
            }
            return r;
        }
    }

    /** Rejects whenever the periapsis is below the limit, even if the span never reaches it. */
    public static final class MinDistanceWholeOrbit extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            double[] k = elements(s, mu);
            double r0 = Vec.norm(s.position());
            if (k != null && k[1] < 1e-6 * r0 && dt != 0) {
                return failure(e, FailureReason.UNSUPPORTED_MIN_DISTANCE, "periapsis below limit");
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** Minimum distance decided with a 1e-9 relative tolerance band instead of exactly (contradicts P3). */
    public static final class MinDistanceBand extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Success ok && ok.diagnostics().minimumDistanceInSpan()
                    < 1e-6 * Vec.norm(s.position()) * (1 + 1e-9)) {
                return failure(e, FailureReason.UNSUPPORTED_MIN_DISTANCE, "within the tolerance band");
            }
            return r;
        }
    }

    /** The configured minimumDistanceFraction is ignored (1e-6 always used). */
    public static final class FractionIgnored implements Engine.Factory {
        @Override
        public Engine defaults() {
            return new Engines.Real().defaults();
        }

        @Override
        public Engine with(SolverSettings set) {
            Engine real = new Engines.Real().with(new SolverSettings(set.maxIterations(), set.relativeTolerance(), 1e-6));
            return (s, mu, dt) -> {
                var r = real.propagate(s, mu, dt);
                Diagnostics d = copy(r.diagnostics(), Map.of("settings", set));
                return r instanceof PropagationResult.Success ok ? new PropagationResult.Success(ok.state(), ok.elapsedTime(), d)
                        : new PropagationResult.Failure(((PropagationResult.Failure) r).reason(), ((PropagationResult.Failure) r).message(), d);
            };
        }
    }

    /** Gives up near e = 1 (|e - 1| < 1e-4). */
    public static final class NearParabolicFails extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            double[] k = elements(s, mu);
            if (k != null && Math.abs(k[0] - 1) < 1e-4 && dt != 0) {
                return failure(e, FailureReason.NUMERICAL_FAILURE, "near-parabolic unsupported");
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** Low iteration limits fail with NUMERICAL_FAILURE instead of SOLVER_NOT_CONVERGED. */
    public static final class WrongNonConvergenceReason extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.SOLVER_NOT_CONVERGED) {
                return failure(e, FailureReason.NUMERICAL_FAILURE, f.message());
            }
            return r;
        }
    }

    /** Throws instead of returning the agreed Failure for invalid input. */
    public static final class ThrowsOnInvalid extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.INVALID_INPUT) {
                throw new IllegalArgumentException(f.message());
            }
            return r;
        }
    }

    // ------------------------------------------------------------------ determinism, zero duration, elapsed time

    /** Occasionally differs in the last bit (e.g. unsynchronised shared state). */
    public static final class Nondeterministic extends Wrapper {
        private static final SplittableRandom RND = new SplittableRandom(System.nanoTime());

        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            boolean flip;
            synchronized (RND) {
                flip = RND.nextInt(4) == 0;
            }
            if (!(r instanceof PropagationResult.Success) || !flip || dt == 0) {
                return r;
            }
            StateVector o = state(r);
            Vector3 p = o.position();
            return withState(r, s, new StateVector(new Vector3(Math.nextUp(p.x()), p.y(), p.z()), o.velocity()), dt, mu);
        }
    }

    /** Zero duration still runs the solver with a tiny time step. */
    public static final class ZeroDurationNudged extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            if (dt == 0) {
                var r = e.propagate(s, mu, 1e-9);
                return r instanceof PropagationResult.Success ? withState(r, s, state(r), dt, mu) : r;
            }
            return e.propagate(s, mu, dt);
        }
    }

    /** A requested -0.0 is reported as +0.0 elapsed time. */
    public static final class NegativeZeroLost extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            return r instanceof PropagationResult.Success ok ? new PropagationResult.Success(ok.state(), ok.elapsedTime() + 0.0, ok.diagnostics())
                    : r;
        }
    }

    /** Elapsed time reported as |dt|. */
    public static final class ElapsedAbs extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            return r instanceof PropagationResult.Success ok
                    ? new PropagationResult.Success(ok.state(), Math.abs(ok.elapsedTime()), ok.diagnostics()) : r;
        }
    }

    // ------------------------------------------------------------------ diagnostics defects

    /** Diagnostics report the initial invariants as the final ones and zero drift. */
    public static final class LyingDiagnostics extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            if (!(r instanceof PropagationResult.Success ok)) {
                return r;
            }
            Diagnostics d = ok.diagnostics();
            return new PropagationResult.Success(ok.state(), ok.elapsedTime(),
                    copy(d, Map.of("finalInvariants", d.initial(), "energyDrift", 0.0, "angularMomentumDrift", 0.0)));
        }
    }

    /** accuracyGuaranteed always true on success (even outside the range or in diagnostic mode). */
    public static final class AlwaysGuaranteed extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            return r instanceof PropagationResult.Success ok
                    ? new PropagationResult.Success(ok.state(), ok.elapsedTime(), copy(ok.diagnostics(), Map.of("accuracyGuaranteed", true)))
                    : r;
        }
    }

    /** Diagnostics always name the default settings. */
    public static final class SettingsLie extends Wrapper {
        PropagationResult call(Engine e, StateVector s, double mu, double dt) {
            var r = e.propagate(s, mu, dt);
            Diagnostics d = copy(r.diagnostics(), Map.of("settings", SolverSettings.DEFAULT));
            return r instanceof PropagationResult.Success ok ? new PropagationResult.Success(ok.state(), ok.elapsedTime(), d)
                    : new PropagationResult.Failure(((PropagationResult.Failure) r).reason(), ((PropagationResult.Failure) r).message(), d);
        }
    }

    /** {e, periapsis distance} from a state, or null if degenerate. */
    static double[] elements(StateVector s, double mu) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        double rn = Vec.norm(r);
        Vector3 h = Vec.cross(r, v);
        double h2 = Vec.dot(h, h);
        double en = Vec.dot(v, v) / 2 - mu / rn;
        double e = Math.sqrt(Math.max(0, 1 + 2 * en * h2 / (mu * mu)));
        if (!(rn > 0) || !(mu > 0) || !Double.isFinite(e)) {
            return null;
        }
        return new double[] {e, h2 / (mu * (1 + e))};
    }

    /**
     * An independent, honest but numerical implementation: classical RK4 with step
     * 0.01 x sqrt(r^3/mu) (about 630 steps per circular orbit), the same input checks and
     * near-radial rule (on the sampled path), at most 1e5 steps.
     */
    public static final class Rk4 implements Engine.Factory {
        @Override
        public Engine defaults() {
            return with(SolverSettings.DEFAULT);
        }

        @Override
        public Engine with(SolverSettings settings) {
            Engine real = new Engines.Real().with(settings);
            return (s, mu, dt) -> run(real, s, mu, dt, settings.minimumDistanceFraction());
        }

        static PropagationResult run(Engine real, StateVector s, double mu, double dt, double fraction) {
            Vector3 r = s.position();
            Vector3 v = s.velocity();
            if (!Vec.isFinite(r) || !Vec.isFinite(v) || !Double.isFinite(mu) || !Double.isFinite(dt) || !(mu > 0) || Vec.norm(r) == 0) {
                return failure(real, FailureReason.INVALID_INPUT, "invalid input (position, velocity, mu or duration)");
            }
            if (Vec.norm(Vec.cross(r, v)) == 0) {
                return failure(real, FailureReason.UNSUPPORTED_RADIAL, "radial");
            }
            double r0 = Vec.norm(r);
            double minR = r0;
            double t = 0;
            double sign = Math.signum(dt);
            long steps = 0;
            while (Math.abs(dt - t) > 0) {
                double rn = Vec.norm(r);
                double h = Math.min(0.01 * Math.sqrt(rn * rn * rn / mu), Math.abs(dt - t)) * sign;
                Vector3 k1v = acc(r, mu);
                Vector3 k1r = v;
                Vector3 k2v = acc(Vec.plus(r, Vec.scale(k1r, h / 2)), mu);
                Vector3 k2r = Vec.plus(v, Vec.scale(k1v, h / 2));
                Vector3 k3v = acc(Vec.plus(r, Vec.scale(k2r, h / 2)), mu);
                Vector3 k3r = Vec.plus(v, Vec.scale(k2v, h / 2));
                Vector3 k4v = acc(Vec.plus(r, Vec.scale(k3r, h)), mu);
                Vector3 k4r = Vec.plus(v, Vec.scale(k3v, h));
                r = Vec.plus(r, Vec.scale(Vec.plus(Vec.plus(k1r, Vec.scale(k2r, 2)), Vec.plus(Vec.scale(k3r, 2), k4r)), h / 6));
                v = Vec.plus(v, Vec.scale(Vec.plus(Vec.plus(k1v, Vec.scale(k2v, 2)), Vec.plus(Vec.scale(k3v, 2), k4v)), h / 6));
                t = (Math.abs(dt - t) <= Math.abs(h)) ? dt : t + h;
                minR = Math.min(minR, Vec.norm(r));
                if (minR < fraction * r0) {
                    return failure(real, FailureReason.UNSUPPORTED_MIN_DISTANCE, "min distance");
                }
                if (++steps > 100_000 || !Vec.isFinite(r) || !Vec.isFinite(v)) {
                    return failure(real, FailureReason.NUMERICAL_FAILURE, "too many steps");
                }
            }
            StateVector out = new StateVector(r, v);
            double en = Vec.dot(v, v) / 2 - mu / Vec.norm(r);
            Conic c = en < 0 ? Conic.ELLIPTIC : en > 0 ? Conic.HYPERBOLIC : Conic.PARABOLIC;
            Diagnostics template = real.propagate(PROBE, 3.986004418e14, 0).diagnostics();
            Diagnostics d = copy(consistent(template, s, out, mu), Map.of("algorithm", "RK4 (mutant)",
                    "iterations", (int) Math.min(Integer.MAX_VALUE, steps), "conic", c, "minimumDistanceInSpan", minR));
            return new PropagationResult.Success(out, dt, d);
        }

        static Vector3 acc(Vector3 r, double mu) {
            double n = Vec.norm(r);
            return Vec.scale(r, -mu / (n * n * n));
        }
    }
}
