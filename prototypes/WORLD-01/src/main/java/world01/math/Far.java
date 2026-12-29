package world01.math;

/**
 * Drawing something that is beyond what Minecraft draws: made smaller and brought nearer about the eye by the same
 * factor, it covers the same pixels.
 */
public final class Far {
    /** The part of the render distance within which things are drawn where they are: before the fog begins. */
    private static final double SHARE = 0.8;

    /** @param chunks the render distance */
    public static double reach(int chunks) {
        return SHARE * 16 * chunks;
    }

    /** The factor for something {@code distance} away; 1 within {@code reach}. */
    public static double scale(double distance, double reach) {
        return distance <= reach ? 1 : reach / distance;
    }

    private Far() {}
}
