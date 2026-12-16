package spacemod.sky;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;

/**
 * What the sky shows: the bodies to draw, the viewer's astronomical position and the Sun's position
 * for lighting (null if there is no Sun), all in one frame. The constants and presets here are
 * REND-04's placeholder scene; {@link CraftSky} builds scenes with real positions.
 */
public record SkyScene(List<SkyBody> bodies, SkyVector viewer, SkyVector sun) {
    public static final String EARTH_ID = "spacemod:earth";
    public static final String SUN_ID = "spacemod:sun";
    public static final String MOON_ID = "spacemod:moon";

    private static final double OBLIQUITY = Math.toRadians(23.439291111);

    public static final SkyBody EARTH = new SkyBody(EARTH_ID, SkyVector.ZERO, 6_371_000.0,
            new BodyAxes(new Vector3(1, 0, 0),
                    new Vector3(0, Math.cos(OBLIQUITY), -Math.sin(OBLIQUITY)),
                    new Vector3(0, Math.sin(OBLIQUITY), Math.cos(OBLIQUITY))));
    public static final SkyBody SUN = new SkyBody(SUN_ID,
            new SkyVector(149_597_870_700.0, 0, 0), 695_700_000.0, null);
    public static final SkyBody MOON = new SkyBody(MOON_ID,
            new SkyVector(0, -384_400_000.0, 0), 1_737_400.0,
            new BodyAxes(new Vector3(0, 1, 0), new Vector3(-1, 0, 0), new Vector3(0, 0, 1)));
    public static final List<SkyBody> DEFAULT_BODIES = List.of(EARTH, SUN, MOON);

    public static final Map<String, SkyVector> PRESETS = Map.of(
            "leo", new SkyVector(0, 0, 6_771_000.0),
            "two-radii", new SkyVector(0, 0, 12_742_000.0),
            "moon", new SkyVector(0, -382_562_600.0, 0));
    public static final String DEFAULT_PRESET = "leo";

    /** Closest allowed approach to any surface, in metres. */
    public static final double MIN_ALTITUDE = 1_000.0;
    /** Farthest allowed distance from Earth's centre, in metres (10^10 km). */
    public static final double MAX_DISTANCE = 1e13;

    public SkyScene {
        bodies = List.copyOf(bodies);
    }

    /** A scene lit by the Sun among {@code bodies}. */
    public SkyScene(List<SkyBody> bodies, SkyVector viewer) {
        this(bodies, viewer, sunAmong(bodies));
    }

    private static SkyVector sunAmong(List<SkyBody> bodies) {
        for (SkyBody body : bodies) {
            if (SUN_ID.equals(body.id())) {
                return body.centre();
            }
        }
        return null;
    }

    public static SkyScene preset(String name) {
        return new SkyScene(DEFAULT_BODIES, PRESETS.get(name));
    }

    public static SkyScene defaultScene() {
        return preset(DEFAULT_PRESET);
    }

    /** Null if the viewer is acceptable, else the reason it is not (R7). */
    public static String rejection(List<SkyBody> bodies, SkyVector viewer) {
        if (!viewer.isFinite()) {
            return "the position is not finite";
        }
        for (SkyBody body : bodies) {
            double altitude = viewer.minus(body.centre()).length() - body.radius();
            // The tolerance (a micrometre) keeps a viewer placed exactly 1 km up from being
            // rejected by rounding in the square root.
            if (altitude < MIN_ALTITUDE - 1e-6) {
                return "the position is less than 1 km above the surface of " + body.id();
            }
        }
        if (viewer.minus(EARTH.centre()).length() > MAX_DISTANCE) {
            return "the position is more than 10^10 km from Earth's centre";
        }
        return null;
    }

    /** The same bodies seen from another viewer; throws IllegalArgumentException if rejected. */
    public SkyScene withViewer(SkyVector newViewer) {
        String reason = rejection(bodies, newViewer);
        if (reason != null) {
            throw new IllegalArgumentException(reason);
        }
        return new SkyScene(bodies, newViewer, sun);
    }

    /** How one body appears from the viewer. Directions are unit vectors in native axes. */
    public record BodyView(SkyBody body, SkyVector direction, double ratio, double angularRadius,
            double distance, double yawDegrees, double pitchDegrees, SkyVector sunDirection) {
        public double angularDiameterDegrees() {
            return Math.toDegrees(2 * angularRadius);
        }
    }

    public record SurfaceCoordinates(double latitudeDegrees, double longitudeDegrees) {}

    /** The point on a mapped body's surface directly below the scene viewer. */
    public SurfaceCoordinates under(SkyBody body) {
        SkyVector offset = viewer.minus(body.centre());
        Vector3 toViewer = new Vector3(offset.x(), offset.y(), offset.z());
        BodyAxes basis = body.orientation();
        double x = basis.primeMeridian().dot(toViewer);
        double y = basis.east().dot(toViewer);
        double z = basis.pole().dot(toViewer);
        return new SurfaceCoordinates(Math.toDegrees(Math.atan2(z, Math.hypot(x, y))),
                Math.toDegrees(Math.atan2(y, x)));
    }

    /** Every body as seen from the viewer, farthest first (the order to draw them in). */
    public List<BodyView> view() {
        List<BodyView> out = new ArrayList<>();
        for (SkyBody b : bodies) {
            // Subtract in double, then rotate; only unit vectors and R/d leave this method.
            SkyVector offset = b.centre().minus(viewer).toNative();
            double d = offset.length();
            SkyVector dir = offset.times(1.0 / d);
            double ratio = b.radius() / d;
            // atan2 form: well conditioned when the viewer is just above the surface.
            double angular = Math.atan2(b.radius(), Math.sqrt((d - b.radius()) * (d + b.radius())));
            SkyVector sunlight = sun == null ? SkyVector.ZERO : sun.minus(b.centre()).toNative();
            double sunDistance = sunlight.length();
            SkyVector toSun = sunDistance == 0 ? SkyVector.ZERO : sunlight.times(1.0 / sunDistance);
            out.add(new BodyView(b, dir, ratio, angular, d,
                    Math.toDegrees(Math.atan2(-dir.x(), dir.z())),
                    Math.toDegrees(-Math.asin(dir.y())), toSun));
        }
        out.sort(Comparator.comparingDouble(
                (BodyView v) -> v.distance() * v.distance() - v.body().radius() * v.body().radius())
                .reversed());
        return out;
    }
}
