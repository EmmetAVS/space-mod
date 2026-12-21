package spacemod.trajectory;

/**
 * The {@code error} a provider reports in a {@link Bound}: how far its computed positions may
 * depart from a smooth path (CORE-07 R2, R3.4).
 *
 * <p>Two things move a computed position away from the smooth path of a two-body orbit. One is the
 * rounding of the propagation itself, a few units of ε = 2⁻⁵³ times the distance (measured at most
 * 25 at Earth, lunar and heliocentric distances). The other is that the elapsed time is passed as a
 * double of seconds: an instant {@code τ} seconds after the propagation's start is off by up to
 * half an ulp of {@code τ}, which moves the craft along its path by {@code |v|} times that. Late in
 * a 30-day hop (τ up to 2.6 × 10⁶ s) a craft at 7.7 km/s is moved by up to 1.8 µm, which is more
 * than 10³ ε times its distance.
 *
 * <p>The second difference of computed positions, which R3.4 requires the error to cover, is at
 * most twice that move, plus the curvature of the path itself ({@code A × 10⁻¹²} m) and the
 * rounding. R3.4 also caps the error at {@code 2¹² ε} times the greatest distance. Where the two
 * conflict (a craft below about 8,000 km late in a hop) the cap wins: it still covers the departure
 * from a smooth path that B2 needs, which is half of the second difference.
 */
final class Jitter {
    static final double EPSILON = 0x1p-53;
    /** The R3.4 ceiling in units of ε times the greatest distance. */
    static final double CEILING_ULPS = 4096.0;
    private static final double ROUNDING_ULPS = 64.0;

    private Jitter() {}

    /**
     * @param maxSpeed an upper bound on the speed over the interval, m/s
     * @param seconds the elapsed time passed to the propagation at the end of the interval, s
     * @param maxAcceleration an upper bound on the acceleration over the interval, m/s²
     * @param maxDistance an upper bound on the distance from the central body, m
     */
    static double error(double maxSpeed, double seconds, double maxAcceleration,
            double maxDistance) {
        double timing = 2.0 * maxSpeed * Math.ulp(Math.max(seconds, 1.0));
        double curvature = 1.1e-12 * maxAcceleration;
        double needed = timing + curvature + ROUNDING_ULPS * EPSILON * maxDistance;
        return Math.min(CEILING_ULPS * EPSILON * maxDistance, needed);
    }
}
