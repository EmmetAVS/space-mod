package spacemod.time;

/** Conversions between universe time (integer microseconds) and seconds, as in CORE-02 §2. */
public final class UniverseTime {

    private UniverseTime() {}

    /**
     * The seconds from {@code from} to {@code to}: the integers are subtracted first.
     *
     * @throws ArithmeticException if {@code to - from} overflows a long
     */
    public static double secondsBetween(long from, long to) {
        return Math.subtractExact(to, from) / 1e6;
    }

    /**
     * The instant {@code seconds} after {@code instant}, rounded to a microsecond by
     * {@link Math#round(double)}.
     *
     * @throws IllegalArgumentException if {@code seconds} is not finite
     * @throws ArithmeticException if the offset or the sum does not fit in a long
     */
    public static long plusSeconds(long instant, double seconds) {
        if (!Double.isFinite(seconds)) {
            throw new IllegalArgumentException("seconds is not finite: " + seconds);
        }
        double micros = 1e6 * seconds;
        // Math.round saturates, so the range is checked first. This also catches infinity.
        if (!(micros >= -0x1p63 && micros < 0x1p63)) {
            throw new ArithmeticException("offset does not fit in a long: " + seconds + " s");
        }
        return Math.addExact(instant, Math.round(micros));
    }
}
