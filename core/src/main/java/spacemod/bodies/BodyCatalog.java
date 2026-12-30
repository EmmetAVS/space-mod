package spacemod.bodies;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import spacemod.frames.BodyAxes;
import spacemod.frames.BodyFixedFrame;
import spacemod.orbit.MicrosecondPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The Sun, Earth and Moon, with on-rails Keplerian motion (roadmap node BODY-01).
 *
 * <p>States are in the body-centred inertial frames of CORE-02 §3 and are a pure function of
 * universe time {@code t} (microseconds): each is computed from the body's anchor at
 * {@link #EPOCH_UT} in one span, keeping every microsecond of it (CORE-11 R5.3). Nothing perturbs
 * anything else.
 *
 * <p>Accuracy: CORE-01 guarantees its tolerances only for {@code |t − EPOCH_UT|} up to 30 days.
 * Further out this catalog claims no general tolerance, though the states stay smooth from one
 * microsecond to the next at every representable time (CORE-11 R3); the development tests check
 * that each orbit still closes on its anchor to within 1e-6 of {@code a} after up to 1000
 * periods. None of this is agreement with the real bodies' positions.
 *
 * <p>Instances are immutable and thread-safe.
 */
public final class BodyCatalog {

    public static final String SUN = "spacemod:sun";
    public static final String EARTH = "spacemod:earth";
    public static final String MOON = "spacemod:moon";

    /**
     * Universe time (µs) at which the orbital elements apply. Provisional: its relation to J2000
     * belongs to PLAT-03 and DATA-01.
     */
    public static final long EPOCH_UT = 0L;

    private static final String JPL_GM =
            "JPL Astrodynamic Parameters, table Planetary Masses (DE440, Park et al. 2021), ";
    private static final double EARTH_MU = 3.98600435507e14;
    private static final double MOON_MU = 4.902800118e12;
    private static final OrbitalElements MOON_ORBIT =
            new OrbitalElements(384_400_000.0, 0.0549, Math.toRadians(5.145),
                    Math.toRadians(125.08), Math.toRadians(318.15), Math.toRadians(135.27),
                    "BODY-01 spec R4, mixed: a, Omega, omega, M as JPL SSD satellite mean"
                            + " elements (DE405/LE405, ecliptic, 2000-01-01.5 TDB);"
                            + " e, i as NASA NSSDC Moon Fact Sheet");

    private static final List<Body> BODIES = List.of(
            new Body(SUN, null,
                    1.3271244e20,
                    "IAU 2015 Resolution B3, Solar Conversion Constants: nominal solar mass parameter",
                    695_700_000.0,
                    "IAU 2015 Resolution B3, Solar Conversion Constants: nominal solar radius",
                    null, null, null),
            new Body(EARTH, SUN,
                    EARTH_MU, JPL_GM + "Earth, 398600.435507 km^3/s^2",
                    6_371_008.8, "IUGG mean radius R1 (Moritz, GRS 1980), 6371.0088 km",
                    100_000.0, "Karman line, 100 km: conventional definition (FAI)",
                    earthOrbit()),
            new Body(MOON, EARTH,
                    MOON_MU, JPL_GM + "Moon, 4902.800118 km^3/s^2",
                    1_737_400.0, "IAU mean radius (Archinal et al. 2018, WGCCRE 2015), 1737.4 km",
                    null, null, MOON_ORBIT));

    private static final Map<String, BodyFixedFrame> ROTATIONS = rotations();

    private static Map<String, BodyFixedFrame> rotations() {
        Vector3 eclipticNorth = new Vector3(0, 0, 1);
        Vector3 reference = new Vector3(1, 0, 0);

        // REND-04 mean obliquity and starting meridian; IAU 2000 ERA slope (ERFA eraEra00).
        double tilt = Math.toRadians(23.439291111);
        Vector3 earthPole = new Vector3(0, StrictMath.sin(tilt), StrictMath.cos(tilt));
        double earthRate = 2 * Math.PI * 1.00273781191135448 / 86_400;

        // Model pole: ecliptic north. Use the direction opposite the BODY-01 mean longitude at
        // t = 0, and mean motion from the same semimajor axis and orbit parameter as propagation.
        double lunarMeridian = MOON_ORBIT.ascendingNode() + MOON_ORBIT.argumentOfPeriapsis()
                + MOON_ORBIT.meanAnomaly() + Math.PI;
        Vector3 moonReference =
                new Vector3(StrictMath.cos(lunarMeridian), StrictMath.sin(lunarMeridian), 0);
        double a = MOON_ORBIT.semiMajorAxis();
        double moonRate = Math.sqrt(orbitMu(EARTH_MU, MOON_MU) / (a * a * a));

        // Model pole: ecliptic north. SunPy solar constants: rounded Carrington sidereal period.
        double sunRate = 2 * Math.PI / (25.38 * 86_400);
        return Map.of(
                EARTH, new BodyFixedFrame(EARTH, earthPole, reference, earthRate, 0),
                MOON, new BodyFixedFrame(MOON, eclipticNorth, moonReference, moonRate, 0),
                SUN, new BodyFixedFrame(SUN, eclipticNorth, reference, sunRate, 0));
    }

    private static OrbitalElements earthOrbit() {
        double longitudeOfPerihelion = 102.9372;
        double meanLongitude = 100.46435;
        // Omega = 0, so omega is the longitude of perihelion and M = L - omega.
        return new OrbitalElements(149_597_870_700.0, 0.0167086, 0.0, 0.0,
                Math.toRadians(longitudeOfPerihelion),
                Math.toRadians(meanLongitude - longitudeOfPerihelion),
                "BODY-01 spec R4: a is 1 au (IAU 2012 Resolution B2), L as NASA NSSDC Earth Fact"
                        + " Sheet (J2000); e and longitude of perihelion not confirmed against any"
                        + " source");
    }

    private final Map<String, Body> byId = new HashMap<>();
    private final Map<String, StateVector> anchors = new HashMap<>();

    public BodyCatalog() {
        for (Body body : BODIES) {
            byId.put(body.id(), body);
        }
        for (Body body : BODIES) {
            if (body.orbit() != null) {
                anchors.put(body.id(), body.orbit().toState(orbitMu(body.id())));
            }
        }
    }

    /** All bodies, each after its parent. */
    public List<Body> bodies() {
        return BODIES;
    }

    /**
     * @throws IllegalArgumentException if there is no body with this id
     */
    public Body body(String id) {
        Body body = byId.get(Objects.requireNonNull(id, "id"));
        if (body == null) {
            throw new IllegalArgumentException("unknown body: " + id);
        }
        return body;
    }

    /**
     * The gravity parameter of the orbit of {@code id} about its parent, m^3/s^2: the sum of the
     * parent's and the body's own, since each attracts the other (BODY-03 R1).
     *
     * @throws IllegalArgumentException for the root, which has no orbit, or an unknown id
     */
    public double orbitMu(String id) {
        Body body = body(id);
        if (body.parentId() == null) {
            throw new IllegalArgumentException(id + " has no parent and so no orbit");
        }
        return orbitMu(body(body.parentId()).mu(), body.mu());
    }

    private static double orbitMu(double parentMu, double bodyMu) {
        return parentMu + bodyMu;
    }

    /** The body's orientation in astronomical axes at universe time {@code t} in microseconds. */
    public BodyAxes axes(String id, long t) {
        return ROTATIONS.get(body(id).id()).axes(t);
    }

    /**
     * The state of {@code id} at universe time {@code t}, in its parent's frame. The root's state
     * is zero, in its own frame.
     */
    public StateVector state(String id, long t) {
        Body body = body(id);
        if (body.parentId() == null) {
            return new StateVector(Vector3.ZERO, Vector3.ZERO);
        }
        PropagationResult result = MicrosecondPropagation.propagate(anchors.get(id),
                orbitMu(id), Math.subtractExact(t, EPOCH_UT));
        if (result instanceof PropagationResult.Failure failure) {
            throw new IllegalStateException("cannot propagate " + id + " to t = " + t + ": "
                    + failure.reason() + ", " + failure.message());
        }
        return ((PropagationResult.Success) result).state();
    }

    /**
     * The state of {@code id} at {@code t}, in the frame of {@code ancestorId}, which is the body
     * itself or one of its ancestors.
     */
    public StateVector stateRelativeTo(String id, String ancestorId, long t) {
        return toAncestorFrame(new StateVector(Vector3.ZERO, Vector3.ZERO), id, ancestorId, t);
    }

    /** Converts {@code state} at {@code t} from the frame of {@code id} to that of an ancestor. */
    public StateVector toAncestorFrame(StateVector state, String id, String ancestorId, long t) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        for (Body body : pathTo(id, ancestorId)) {
            StateVector b = state(body.id(), t);
            r = r.plus(b.position());
            v = v.plus(b.velocity());
        }
        return new StateVector(r, v);
    }

    /** Converts {@code state} at {@code t} from the frame of an ancestor to that of {@code id}. */
    public StateVector fromAncestorFrame(StateVector state, String ancestorId, String id, long t) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        List<Body> path = pathTo(id, ancestorId);
        for (int k = path.size() - 1; k >= 0; k--) {
            StateVector b = state(path.get(k).id(), t);
            r = r.minus(b.position());
            v = v.minus(b.velocity());
        }
        return new StateVector(r, v);
    }

    /** The bodies from {@code id} up to, but not including, {@code ancestorId}. */
    private List<Body> pathTo(String id, String ancestorId) {
        body(ancestorId);
        List<Body> path = new java.util.ArrayList<>();
        Body body = body(id);
        while (!body.id().equals(ancestorId)) {
            if (body.parentId() == null) {
                throw new IllegalArgumentException(ancestorId + " is not an ancestor of " + id);
            }
            path.add(body);
            body = body(body.parentId());
        }
        return path;
    }
}
