package spacemod.trajectory;

/**
 * Conservative numbers over a closed interval inside one segment (CORE-07 R2).
 *
 * <p>With {@code p(t)}, {@code v(t)} the position and velocity of the successful states of the
 * interval, and {@code A = otherAcceleration + (mu > 0 ? mu / minDistance² : 0)}:
 * <ul>
 * <li>B1: {@code minDistance <= |p(t)| <= maxDistance};
 * <li>B2: {@code |p(t) - p(s) - v(s)(t - s)/1e6| <= A ((t - s)/1e6)² / 2 + error} for every such
 *     {@code s} and {@code t};
 * <li>B3: the motion obeys {@code p'' = -mu p/|p|³ + a(t)} with {@code |a(t)| <= otherAcceleration},
 *     up to a computation error of {@code error} in position.
 * </ul>
 *
 * @param minDistance least distance from the central body's centre, m
 * @param maxDistance greatest distance from the central body's centre, m
 * @param otherAcceleration bound on the acceleration other than the central body's point-mass
 *     gravity, m/s²
 * @param error how far computed positions may depart from a smooth path obeying B2 and B3 (rounding
 *     and, for a numerical model, step error), m
 */
public record Bound(double minDistance, double maxDistance, double otherAcceleration,
        double error) {
    public Bound {
        requireFiniteNonNegative(minDistance, "minDistance");
        requireFiniteNonNegative(maxDistance, "maxDistance");
        requireFiniteNonNegative(otherAcceleration, "otherAcceleration");
        requireFiniteNonNegative(error, "error");
        if (minDistance > maxDistance) {
            throw new IllegalArgumentException(
                    "minDistance " + minDistance + " exceeds maxDistance " + maxDistance);
        }
    }

    private static void requireFiniteNonNegative(double value, String name) {
        if (!(value >= 0.0 && value < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(name + " must be finite and >= 0: " + value);
        }
    }
}
