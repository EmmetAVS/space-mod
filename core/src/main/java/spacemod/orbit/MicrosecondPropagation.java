package spacemod.orbit;

/**
 * {@link KeplerPropagator} over a duration that one {@code double} cannot hold (CORE-11 R2). The
 * duration is {@code seconds + remainder}: the propagator runs over {@code seconds}, and the state
 * is then carried over {@code remainder} to first order, {@code r + v·lo} and {@code v + a·lo}.
 * The remainder is at most about a unit in the last place of the duration, so the terms left out
 * are below a nanometre at any universe time.
 *
 * <p>This is in this package, not in {@code spacemod.motion}, because {@code spacemod.flight} and
 * {@code spacemod.bodies} may depend only on this package and the JDK. Callers outside them use
 * {@code spacemod.motion.ExactPropagation}.
 */
public final class MicrosecondPropagation {
    private static final KeplerPropagator KEPLER = new KeplerPropagator();
    /** Every integer of up to this magnitude is a {@code double}. */
    private static final long EXACT = 1L << 53;

    private MicrosecondPropagation() {}

    /** The state after the exact duration of {@code micros} microseconds. */
    public static PropagationResult propagate(StateVector state, double mu, long micros) {
        return propagate(state, mu, seconds(micros), remainder(micros));
    }

    /** As {@link #propagate(StateVector, double, long)}, for a duration already in two parts. */
    public static PropagationResult propagate(StateVector state, double mu, double seconds,
            double remainder) {
        PropagationResult result = KEPLER.propagate(state, mu, seconds);
        // Returned untouched when there is nothing to add, which keeps negative zeros.
        if (remainder == 0.0 || !(result instanceof PropagationResult.Success success)) {
            return result;
        }
        return new PropagationResult.Success(carried(success.state(), mu, remainder),
                success.elapsedTime(), success.diagnostics());
    }

    /** The duration of {@code micros} as a {@code double} of seconds, nearest or next to it. */
    public static double seconds(long micros) {
        if (micros >= -EXACT && micros <= EXACT) {
            return micros / 1e6;
        }
        // Converting micros first would round twice.
        return (double) (micros / 1_000_000) + (micros % 1_000_000) / 1e6;
    }

    /** What {@link #seconds} leaves out of the exact duration. */
    public static double remainder(long micros) {
        double seconds = seconds(micros);
        if (micros >= -EXACT && micros <= EXACT) {
            // The fused multiply-add gives the division's remainder exactly.
            return Math.fma(-seconds, 1e6, micros) / 1e6;
        }
        double whole = micros / 1_000_000;
        double fraction = (micros % 1_000_000) / 1e6;
        return fraction - (seconds - whole);
    }

    /**
     * {@code state} carried {@code dt} further to first order. A component that cannot be
     * represented, possible only far outside the supported range, is left as it was.
     */
    private static StateVector carried(StateVector state, double mu, double dt) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        double distance = r.norm();
        double k = -mu / (distance * distance * distance);
        return new StateVector(
                new Vector3(add(r.x(), v.x(), dt), add(r.y(), v.y(), dt), add(r.z(), v.z(), dt)),
                new Vector3(add(v.x(), k * r.x(), dt), add(v.y(), k * r.y(), dt),
                        add(v.z(), k * r.z(), dt)));
    }

    private static double add(double value, double rate, double dt) {
        double sum = Math.fma(rate, dt, value);
        return Double.isFinite(sum) ? sum : value;
    }
}
