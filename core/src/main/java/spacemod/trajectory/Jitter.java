package spacemod.trajectory;

/**
 * The {@code error} a provider reports in a {@link Bound}: how far its computed positions may
 * depart from a smooth path (CORE-07 R2, R3.4).
 *
 * <p>R3.4 asks for at least the largest second difference of the computed positions, or
 * {@link #ceiling} if that is less, and at most the ceiling. So the ceiling is always a correct
 * answer. It is also about 60 times what a quiet orbit needs, and a slow crossing costs
 * evaluations in proportion to the error, so a smaller value is used where one has been measured
 * to hold: elliptic orbits of eccentricity up to {@value #QUIET_ECCENTRICITY}.
 *
 * <p>There, two things move a computed position off the smooth path. The elapsed time is a double
 * number of seconds, so an instant {@code τ} after the start is off by up to half an ulp of
 * {@code τ}, which moves the craft by {@code |v|} times that; a second difference holds at most
 * twice that move, plus the curvature of the path ({@code A × 10⁻¹²} m). The rest is the rounding
 * of the propagation: over random orbits about Earth, Moon and Sun it was at most 69 ε times the
 * distance (ε = 2⁻⁵³), and {@value #ROUNDING_ULPS} ε is allowed for it. For near-parabolic and
 * hyperbolic orbits it reached 182 ε and no limit is known, so they get the ceiling.
 */
final class Jitter {
    private static final double EPSILON = 0x1p-53;
    private static final double QUIET_ECCENTRICITY = 0.9;
    private static final double ROUNDING_ULPS = 256;

    private Jitter() {}

    /** The R3.4 ceiling, {@code 2¹² ε} times the {@code maxDistance} of the bound, m. */
    static double ceiling(double maxDistance) {
        return 0x1p-41 * maxDistance;
    }

    /**
     * The error for an unpowered conic.
     *
     * @param eccentricity of the orbit; anything but an ellipse may be given as infinity
     * @param maxSpeed an upper bound on the speed over the interval, m/s
     * @param seconds the elapsed time passed to the propagation at the end of the interval, s
     * @param maxAcceleration an upper bound on the acceleration over the interval, m/s²
     * @param maxDistance the {@code maxDistance} of the bound, m
     */
    static double error(double eccentricity, double maxSpeed, double seconds,
            double maxAcceleration, double maxDistance) {
        if (!(eccentricity <= QUIET_ECCENTRICITY)) {
            return ceiling(maxDistance);
        }
        double timing = 2.0 * maxSpeed * Math.ulp(Math.max(seconds, 1.0));
        double curvature = 1.1e-12 * maxAcceleration;
        double needed = timing + curvature + ROUNDING_ULPS * EPSILON * maxDistance;
        return Math.min(ceiling(maxDistance), needed);
    }
}
