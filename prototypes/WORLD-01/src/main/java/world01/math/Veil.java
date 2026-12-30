package world01.math;

/**
 * The surface's sky over the space dimension's, without Minecraft: how much of it is left at a height, and how its
 * colour goes from the zenith to the horizon. With it the picture changes with height and not with the dimension.
 */
public final class Veil {
    /** Up to here, m above the ground's sphere, only the surface's sky is seen: both crossings lie below. */
    public static final double FROM = 3_000;
    /** From here on only space is seen. Above the drawn clouds (8 km), which from below are one flat grey. */
    public static final double TO = 12_000;
    /** Minecraft's sky is a flat disc this far above the eye; its rim is hidden by fog. */
    private static final double DISC = 16;

    public static double opacity(double height) {
        double x = Math.clamp((height - FROM) / (TO - FROM), 0, 1);
        return 1 - x * x * (3 - 2 * x);
    }

    /** The elevation, rad, at which Minecraft measures the disc as {@code distance} away, from {@link #DISC} on. */
    public static double elevation(double distance) {
        return Math.atan2(DISC, distance - DISC);
    }

    /** How much of the disc's colour the fog has replaced at {@code distance}. @param end the render distance, m */
    public static double fog(double distance, double end) {
        double x = Math.clamp(distance / end, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** The distance of ring {@code i} of {@code rings}: from the zenith, 0, to the last, where all is fog. */
    public static double ring(int i, int rings, double end) {
        return DISC + (end - DISC) * i / rings;
    }

    private Veil() {}
}
