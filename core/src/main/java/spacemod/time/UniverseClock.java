package spacemod.time;

/**
 * Universe time: a signed 64-bit count of microseconds since the world save was created (CORE-02
 * section 2). This type decides how the value may change; its owner decides when. Not thread-safe.
 */
public final class UniverseClock {
    /** The length of one executed game tick at normal rate, in microseconds. */
    public static final long NORMAL_TICK_MICROS = 50_000L;

    private long micros;

    /** A clock at zero. */
    public UniverseClock() {}

    /**
     * A clock restored from a saved value.
     *
     * @throws IllegalArgumentException if {@code micros} is negative, which no clock can reach
     */
    public static UniverseClock ofMicros(long micros) {
        if (micros < 0) {
            throw new IllegalArgumentException("Universe time cannot be negative: " + micros);
        }
        UniverseClock clock = new UniverseClock();
        clock.micros = micros;
        return clock;
    }

    public long micros() {
        return micros;
    }

    /**
     * Moves the clock forward. If this throws, the value is unchanged.
     *
     * @throws IllegalArgumentException if {@code stepMicros} is not positive
     * @throws ArithmeticException if the result does not fit in a {@code long}
     */
    public void advance(long stepMicros) {
        if (stepMicros <= 0) {
            throw new IllegalArgumentException("Clock step must be positive: " + stepMicros);
        }
        micros = Math.addExact(micros, stepMicros);
    }
}
