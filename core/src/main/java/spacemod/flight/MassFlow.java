package spacemod.flight;

/**
 * Propellant as a function of time within one burn interval. This is the only place where
 * propellant is computed, so {@link FlightPath#at} and {@link FlightPath#propellantExhaustedAt}
 * agree to the microsecond on when it reaches zero.
 */
final class MassFlow {
    /**
     * A propellant mass below {@code 2^-500} kg is computed scaled up by this power of two, so
     * that a mass flow which would underflow still empties a tank that small at the right time.
     * For any larger mass, a mass flow that underflows cannot empty it within a {@code long}.
     */
    private static final int TINY_SHIFT = 600;
    private static final double TINY = 0x1p-500;

    private final double initial;
    private final int shift;
    private final double scaledInitial;
    private final double scaledRate;
    /** Seconds from the interval's start to exhaustion; may be infinite. */
    final double secondsToEmpty;

    /** @param initial propellant at the interval's start, kg; must be {@code > 0} */
    MassFlow(Propulsion propulsion, Burn burn, double initial) {
        this.initial = initial;
        this.shift = initial < TINY ? TINY_SHIFT : 0;
        this.scaledInitial = Math.scalb(initial, shift);
        this.scaledRate = rate(burn.throttle(), propulsion.maxThrust(),
                propulsion.exhaustVelocity(), shift);
        this.secondsToEmpty = scaledInitial / scaledRate;
    }

    /** {@code throttle * thrust / exhaustVelocity * 2^shift}, without intermediate underflow. */
    private static double rate(double throttle, double thrust, double exhaustVelocity, int shift) {
        int et = exponent(throttle);
        int ef = exponent(thrust);
        int ev = exponent(exhaustVelocity);
        double mantissa = Math.scalb(throttle, -et) * Math.scalb(thrust, -ef)
                / Math.scalb(exhaustVelocity, -ev);
        return Math.scalb(mantissa, et + ef - ev + shift);
    }

    /** The binary exponent of a positive finite double, including subnormals. */
    private static int exponent(double x) {
        return x < Double.MIN_NORMAL ? Math.getExponent(x * 0x1p600) - 600 : Math.getExponent(x);
    }

    /**
     * Propellant in kg, {@code seconds >= 0} after the interval's start: exactly {@code +0.0}
     * once empty, and non-increasing in {@code seconds} because each operation is monotone.
     */
    double propellantAt(double seconds) {
        if (seconds == 0.0) {
            return initial;
        }
        double left = Math.fma(-scaledRate, seconds, scaledInitial);
        if (!(left > 0.0)) {
            return 0.0;
        }
        return Math.scalb(left, -shift);
    }
}
