package spacemod.trajectory;

/**
 * The {@code error} a provider reports in a {@link Bound}: how far its computed positions may
 * depart from a smooth path (CORE-07 R2, R3.4).
 *
 * <p>It is CORE-11's constant, K = 2048, times ε = 2⁻⁵³ times the farthest distance of the bound:
 * the most by which CORE-11 R3 lets a second difference or a departure from the path leave that
 * path, and half the ceiling of R3.4. It holds in the smooth range only (at least half the central
 * body's radius from its centre, with CORE-01's accuracy guarantee) and comes from samples, not
 * from a proof. There is one constant for every provider and every orbit.
 */
final class Jitter {
    private Jitter() {}

    /** The error of a bound whose {@code maxDistance} is the argument, m. */
    static double error(double maxDistance) {
        return 0x1p-42 * maxDistance;
    }
}
