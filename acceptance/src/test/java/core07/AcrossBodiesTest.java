package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.LongToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.orbit.StateVector;
import spacemod.trajectory.BodyTrajectories;

/** Acceptance item 7, R4 and R5.7: subjects about different bodies. */
@Timeout(900)
final class AcrossBodiesTest {
    static final long ENCOUNTER = 2 * K.DAY;

    /** An Earth-orbit craft, anchored a day before it passes 220 km from the Moon's centre. */
    static Subject moonBound() {
        StateVector moon = K.CATALOG.state(K.MOON, ENCOUNTER);
        StateVector at = new StateVector(moon.position().plus(K.v(2e5, 1e5, 0)),
            moon.velocity().plus(K.v(300, -900, 100)));
        return K.object(1, K.coastThrough(K.EARTH, ENCOUNTER - K.DAY, ENCOUNTER, at));
    }

    @Test
    void anEarthCraftReachesTheMoonsSurface() {
        Subject craft = moonBound();
        Subject moon = K.centre(K.MOON);
        long from = ENCOUNTER - K.DAY;
        long to = ENCOUNTER + K.DAY;
        EventSearch.Crossings got = Ref.check(craft, moon, K.R_MOON + 3, from, to, 30 * K.S, 2000);
        assertEquals(2, got.instants().size(), "in and out of the Moon");
        assertTrue(got.instants().get(0) < ENCOUNTER && got.instants().get(1) > ENCOUNTER);
        EventSearch.Crossings swapped = K.search().crossings(moon, craft, K.R_MOON + 3, from, to);
        assertEquals(got.instants(), swapped.instants());
        Ref.check(craft, moon, 6.6e7, from, to, 30 * K.S, 500);
    }

    @Test
    void theMoonsOwnTrajectoryAsASubjectMatchesItsCentre() {
        Subject craft = moonBound();
        Subject asRails = new Subject(K.MOON, BodyTrajectories.of(K.CATALOG, K.MOON), 0);
        long from = ENCOUNTER - K.DAY;
        long to = ENCOUNTER + K.DAY;
        assertEquals(K.search().crossings(craft, K.centre(K.MOON), K.R_MOON + 3, from, to).instants(),
            Ref.check(craft, asRails, K.R_MOON + 3, from, to, 30 * K.S, 500).instants());
    }

    @Test
    void aLunarCraftAndAnEarthCraftCrossARange() {
        Subject lunar = K.object(1,
            K.coast(K.MOON, 0, K.elements(K.MU_MOON, 1.85e6, 0.01, 0.5, 1.2, 0.2, 0)));
        Subject low = K.object(2, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0.001, 0, 0.3, 0, 0)));
        double threshold = Ref.distance(lunar, low, 40_000 * K.S);
        EventSearch.Crossings got = Ref.check(lunar, low, threshold, 0, K.DAY, 10 * K.S, 500);
        assertTrue(got.instants().size() >= 2, "suite setup: " + got.instants().size());
    }

    @Test
    void aHeliocentricCraftAndAnEarthCraft() {
        StateVector earth = K.CATALOG.state(K.EARTH, 0);
        Subject solar = K.object(1, K.coast(K.SUN, 0, new StateVector(
            earth.position().plus(K.v(1.2e7, 0, 0)), earth.velocity().plus(K.v(0, 5, 0)))));
        Subject low = K.object(2, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0.001, 0, 0.3, 0, 0)));
        EventSearch.Crossings got = Ref.check(solar, low, 1.2e7, 0, K.DAY / 2, 10 * K.S, 500);
        assertTrue(got.instants().size() >= 4, "suite setup: " + got.instants().size());
    }

    @Test
    void aShallowExcursionOfTheMoonInsidePerigeeIsFound() {
        Subject moon = K.centre(K.MOON);
        Subject earth = K.centre(K.EARTH);
        LongToDoubleFunction d = t -> K.CATALOG.state(K.MOON, t).position().norm();
        long span = 62 * K.DAY;
        double perigee = Double.MAX_VALUE;
        for (Ref.Point p : Ref.breakpoints(d, 0, span, 3600 * K.S)) {
            perigee = Math.min(perigee, p.d());
        }
        double threshold = perigee + 100;
        List<Long> expected = Ref.pieces(d, threshold, 0, span, 3600 * K.S);
        assertTrue(expected.size() >= 2, "suite setup: " + expected);
        EventSearch.Crossings got = K.search().crossings(moon, earth, threshold, 0, span);
        Ref.verify(got, Ref.d(moon, earth), threshold, 0, span, expected, 2000);
    }

    @Test
    void aShallowExcursionOfTheEarthInsidePerihelionIsFound() {
        Subject earth = K.centre(K.EARTH);
        Subject sun = K.centre(K.SUN);
        LongToDoubleFunction d = t -> K.CATALOG.state(K.EARTH, t).position().norm();
        long span = 370 * K.DAY;
        double perihelion = Double.MAX_VALUE;
        for (Ref.Point p : Ref.breakpoints(d, 0, span, 6 * 3600 * K.S)) {
            perihelion = Math.min(perihelion, p.d());
        }
        double threshold = perihelion + 1e4;
        List<Long> near = Ref.pieces(d, threshold, 0, span, 6 * 3600 * K.S);
        assertTrue(near.size() >= 2, "suite setup: " + near);
        EventSearch.Crossings got = K.search().crossings(earth, sun, threshold, 0, span);
        Ref.verify(got, Ref.d(earth, sun), threshold, 0, span, got.instants(), 3000);
        for (long t : near) {
            assertTrue(got.instants().stream().anyMatch(x -> Math.abs(x - t) < K.S), "no change near " + t);
        }
        for (long x : got.instants()) {
            assertTrue(near.stream().anyMatch(t -> Math.abs(x - t) < K.S), "unexpected change at " + x);
        }
    }
}
