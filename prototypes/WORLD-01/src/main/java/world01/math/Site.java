package world01.math;

import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;

/**
 * The fixed place on the Earth that stands for a surface dimension's x 0, z 0: 20.9° north (spec R3). A block
 * (x, z) is reached by going √(x² + z²) metres along the great circle that leaves the site in that direction.
 */
public final class Site {
    public static final double LATITUDE = Math.toRadians(20.9);
    /** The y that stands for the body's radius. */
    public static final double SEA_LEVEL = 63;
    public static final double RADIUS = Bodies.CATALOG.body(BodyCatalog.EARTH).radius();
    private static final double HOUR = 3600;
    /** The Earth's turning, rad/s, read from the catalog's own rotation over an hour. */
    static final double RATE = rate();

    /** Unit vectors in astronomical axes: Minecraft's y, x and z at one place and time. */
    public record Local(Vector3 up, Vector3 east, Vector3 south) {
        /** A vector given in Minecraft's axes there. */
        public Vector3 toAstro(Vector3 v) {
            return east.scale(v.x()).plus(up.scale(v.y())).plus(south.scale(v.z()));
        }

        public Vector3 fromAstro(Vector3 v) {
            return new Vector3(v.dot(east), v.dot(up), v.dot(south));
        }
    }

    private static double rate() {
        BodyAxes a = Bodies.CATALOG.axes(BodyCatalog.EARTH, 0);
        BodyAxes b = Bodies.CATALOG.axes(BodyCatalog.EARTH, (long) (HOUR * 1e6));
        return Math.atan2(a.primeMeridian().cross(b.primeMeridian()).dot(a.pole()),
                a.primeMeridian().dot(b.primeMeridian())) / HOUR;
    }

    private static Local origin(long t) {
        BodyAxes axes = Bodies.CATALOG.axes(BodyCatalog.EARTH, t);
        double cos = Math.cos(LATITUDE);
        double sin = Math.sin(LATITUDE);
        return new Local(axes.primeMeridian().scale(cos).plus(axes.pole().scale(sin)), axes.east(),
                axes.primeMeridian().scale(sin).minus(axes.pole().scale(cos)));
    }

    /** The directions at block (x, z): the site's own, carried along the great circle. */
    public static Local at(double x, double z, long t) {
        Local site = origin(t);
        double distance = Math.hypot(x, z);
        if (distance == 0) {
            return site;
        }
        double angle = distance / RADIUS;
        double half = Math.sin(angle / 2);
        double versine = 2 * half * half; // 1 − cos, without its cancellation
        double sin = Math.sin(angle);
        Vector3 along = site.east().scale(x / distance).plus(site.south().scale(z / distance));
        // What the turn from the site to here adds to the vector pointing along the circle.
        Vector3 turn = along.scale(-versine).minus(site.up().scale(sin));
        return new Local(site.up().scale(1 - versine).plus(along.scale(sin)),
                site.east().plus(turn.scale(x / distance)), site.south().plus(turn.scale(z / distance)));
    }

    /** The block (x, z), as x and z of the result, under an astronomical position; y is its height. */
    public static Vector3 below(Vector3 r, long t) {
        Local site = origin(t);
        double east = r.dot(site.east());
        double south = r.dot(site.south());
        double across = Math.hypot(east, south);
        double distance = RADIUS * Math.atan2(across, r.dot(site.up()));
        double scale = across == 0 ? 0 : distance / across;
        return new Vector3(east * scale, r.norm() - RADIUS, south * scale);
    }

    /** The velocity of the ground, or of the air standing over it, at an astronomical position. */
    public static Vector3 groundVelocity(Vector3 r, long t) {
        return Bodies.CATALOG.axes(BodyCatalog.EARTH, t).pole().cross(r).scale(RATE);
    }

    private Site() {}
}
