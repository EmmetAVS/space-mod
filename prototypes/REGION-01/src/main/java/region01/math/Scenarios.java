package region01.math;

import java.util.List;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The starting states of spec R4's scenarios. All are about the Earth at 400 km altitude, A at
 * (R, 0, 0) moving towards +Y (inclined about the x axis in {@code tilted}).
 */
public final class Scenarios {
    public static final List<String> NAMES = List.of("pair", "drift", "cross", "tilted", "kick", "far");

    public static final double ALTITUDE = 400_000;
    /** B trails A by this far along the orbit in pair, cross, tilted, kick and far, m. */
    public static final double TRAIL = 50;
    /** In drift B's orbit is this much higher, m. */
    public static final double DRIFT_HIGHER = 60;
    /** In drift B starts this far ahead of A, m. */
    public static final double DRIFT_AHEAD = 120;
    /** The largest out-of-plane distance in cross, m. */
    public static final double CROSS_OUT = 100;
    public static final double TILTED_INCLINATION = 75;
    /** How far from the native origin the far scenario's anchor is, blocks. */
    public static final double FAR_ANCHOR = 29_000_000;

    public record Pair(AstroState a, AstroState b) {}

    public static Pair of(String scenario, BodyCatalog catalog, long t) {
        Body earth = catalog.body(BodyCatalog.EARTH);
        double radius = earth.radius() + ALTITUDE;
        StateVector a = Placement.circular(earth, ALTITUDE, 0);
        StateVector b = switch (scenario) {
            case "pair", "kick", "far" -> aboutZ(a, -TRAIL / radius);
            case "drift" -> aboutZ(Placement.circular(earth, ALTITUDE + DRIFT_HIGHER, 0),
                    DRIFT_AHEAD / (radius + DRIFT_HIGHER));
            case "cross" -> aboutX(aboutZ(a, -TRAIL / radius), Math.asin(CROSS_OUT / radius));
            case "tilted" -> aboutX(aboutZ(a, -TRAIL / radius), Math.toRadians(TILTED_INCLINATION));
            default -> throw new IllegalArgumentException("unknown scenario: " + scenario);
        };
        if (scenario.equals("tilted")) {
            a = aboutX(a, Math.toRadians(TILTED_INCLINATION));
        }
        return new Pair(new AstroState(earth.id(), t, a), new AstroState(earth.id(), t, b));
    }

    /** The state turned by {@code angle} radians about +Z. */
    public static StateVector aboutZ(StateVector state, double angle) {
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        return new StateVector(new Vector3(c * r.x() - s * r.y(), s * r.x() + c * r.y(), r.z()),
                new Vector3(c * v.x() - s * v.y(), s * v.x() + c * v.y(), v.z()));
    }

    /** The state turned by {@code angle} radians about +X. */
    public static StateVector aboutX(StateVector state, double angle) {
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        return new StateVector(new Vector3(r.x(), c * r.y() - s * r.z(), s * r.y() + c * r.z()),
                new Vector3(v.x(), c * v.y() - s * v.z(), s * v.y() + c * v.z()));
    }

    private Scenarios() {}
}
