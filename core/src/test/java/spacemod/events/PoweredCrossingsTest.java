package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.PoweredTrajectory;

/** Radius crossings of powered flight: during and after burns, across exhaustion, open-ended. */
class PoweredCrossingsTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);
    private static final long S = Orbits.S;
    private static final Subject EARTH = Subject.body(CATALOG, BodyCatalog.EARTH);
    private static final Vector3 PROGRADE = new Vector3(0, 1, 0);

    private static PoweredTrajectory craft(double propellant, Burn... burns) {
        double r = Orbits.R_EARTH + 300e3;
        StateVector s = new StateVector(new Vector3(r, 0, 0),
                new Vector3(0, Math.sqrt(Orbits.MU / r), 0));
        return new PoweredTrajectory(CATALOG, BodyCatalog.EARTH,
                new Propulsion(5000, 200_000, 3400), new FlightState(0, s, propellant),
                List.of(burns), false);
    }

    private static void check(PoweredTrajectory path, double altitude, long span,
            int minimumCrossings) {
        Subject subject = Subject.object(UUID.randomUUID(), path);
        double threshold = Orbits.R_EARTH + altitude;
        EventSearch.Crossings r = SEARCH.crossings(subject, EARTH, threshold, 0, span);
        assertEquals(EventSearch.End.COMPLETE, r.end());
        assertTrue(r.instants().size() >= minimumCrossings,
                "crossings of " + altitude + ": " + r.instants());
        Reference.checkAgainstEvaluation(CATALOG, path, EARTH.trajectory(), threshold, 0, span, r,
                2000, 25_000);
    }

    @Test
    void crossingsDuringAndAfterABurn() {
        PoweredTrajectory path = craft(4000,
                new Burn(100 * S, 140 * S, 0.5, PROGRADE, Vector3.ZERO));
        for (double altitude : new double[] {310e3, 500e3, 900e3}) {
            check(path, altitude, 9000 * S, 1);
        }
        // The periapsis stays at 300 km: 250 km is never reached.
        check(path, 250e3, 9000 * S, 0);
    }

    @Test
    void crossingsAcrossExhaustion() {
        // 1,500 kg last 25 s at full throttle, in a burn that was asked to last 200 s.
        PoweredTrajectory path = craft(1500, new Burn(60 * S, 260 * S, 1.0, PROGRADE, Vector3.ZERO));
        for (double altitude : new double[] {320e3, 400e3, 700e3}) {
            check(path, altitude, 9000 * S, 1);
        }
        // The exhaustion instant is the start of the last segment: the boundary is exact.
        long exhausted = path.segment(60 * S).end();
        assertTrue(exhausted > 60 * S && exhausted < 260 * S);
        assertEquals(spacemod.trajectory.Segment.Cause.PROPELLANT_EXHAUSTED,
                path.segment(exhausted).cause());
    }

    @Test
    void crossingsOfAnOpenEndedBurn() {
        PoweredTrajectory path = craft(20_000,
                new Burn(30 * S, Long.MAX_VALUE, 0.25, PROGRADE, Vector3.ZERO));
        // Thrust at a quarter, for as long as the propellant lasts (about 5 minutes).
        for (double altitude : new double[] {330e3, 600e3, 1500e3}) {
            check(path, altitude, 4000 * S, 1);
        }
    }

    @Test
    void anObjectThatBurnsIntoTheGroundIsFound() {
        // Retrograde burn lowering the periapsis below the surface.
        PoweredTrajectory path = craft(4000,
                new Burn(10 * S, 70 * S, 1.0, new Vector3(0, -1, 0), Vector3.ZERO));
        check(path, 0, 9000 * S, 1);
    }
}
