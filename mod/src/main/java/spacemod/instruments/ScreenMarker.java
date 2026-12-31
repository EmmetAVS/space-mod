package spacemod.instruments;

/**
 * Where on the screen the marker for a direction goes (UI-05).
 *
 * @param x from the left, in GUI pixels
 * @param y from the top
 * @param onScreen whether the direction itself is there; otherwise this is a pointer at the edge
 * @param angle of the pointer from the screen's centre (radians, 0 right, a quarter turn down); 0 on screen
 */
public record ScreenMarker(double x, double y, boolean onScreen, double angle) {
    /** Within this of straight behind, the side to turn to is noise: point down. */
    private static final double STRAIGHT_BEHIND = 1e-3;

    /**
     * @param clipX the direction as a projection matrix gives it, with {@code clipY} and {@code clipW};
     *        {@code clipW} is not positive behind the camera
     * @param margin how far from the screen's edges the marker stays
     */
    public static ScreenMarker of(double clipX, double clipY, double clipW, double width, double height,
            double margin) {
        if (clipW > 0) {
            double x = (clipX / clipW + 1) / 2 * width;
            double y = (1 - clipY / clipW) / 2 * height;
            if (x >= margin && x <= width - margin && y >= margin && y <= height - margin) {
                return new ScreenMarker(x, y, true, 0);
            }
        }
        // Not divided by w: that would mirror what is behind.
        double right = clipX * width;
        double down = -clipY * height;
        if (clipW <= 0 && Math.hypot(clipX, clipY) <= STRAIGHT_BEHIND * Math.abs(clipW)) {
            right = 0;
            down = 1;
        }
        double scale = Math.min((width / 2 - margin) / Math.abs(right), (height / 2 - margin) / Math.abs(down));
        return new ScreenMarker(width / 2 + scale * right, height / 2 + scale * down, false,
                Math.atan2(down, right));
    }
}
