package world01.math;

import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;

/**
 * A way up to a high orbit that takes two minutes, to look at; no engine could fly it. From the crossing on at an even
 * speed, then faster in proportion to the height, so that each layer of the view gets its time, and slower again
 * towards {@link #TOP}, where the craft is let go on a circular orbit.
 */
public final class Ascent {
    /** m above the ground's sphere: about that of navigation satellites. The Earth is 28 degrees wide from there. */
    public static final double TOP = 20_000_000;
    /** The share by which the height grows, 1/s. */
    private static final double RATE = 0.1;
    private static final double ARRIVED = 0.99;

    /** @param height m; @param climb m/s; @param arrived whether to go on by the orbit */
    public record At(double height, double climb, boolean arrived) {}

    /** {@code seconds} after passing {@code from} at {@code speed}. */
    public static At at(double from, double speed, double seconds) {
        double bend = Math.max(from, speed / RATE);
        double even = (bend - from) / speed;
        if (seconds < even) {
            return new At(from + speed * seconds, speed, false);
        }
        double height = TOP / (1 + (TOP / bend - 1) * Math.exp(-RATE * (seconds - even)));
        return new At(height, RATE * height * (1 - height / TOP), height >= ARRIVED * TOP);
    }

    /** The eastward speed over the turning ground, m/s, that is a circular orbit over the site at {@code height}. */
    public static double eastward(double height) {
        double r = Site.RADIUS + height;
        return Math.sqrt(Bodies.CATALOG.body(BodyCatalog.EARTH).mu() / r)
                - Site.RATE * r * Math.cos(Site.spot().latitude());
    }

    private Ascent() {}
}
