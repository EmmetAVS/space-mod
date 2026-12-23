package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance item 2: KeplerCoast crossings against times from Kepler's equation. */
@Timeout(900)
final class KeplerReferenceTest {
    record Orbit(String name, String body, StateVector state, double threshold, long to) {
        @Override
        public String toString() {
            return name;
        }
    }

    static StateVector atmosphereOrbit() {
        double e = 0.038;
        double a = (K.R_EARTH + 90_000) / (1 - e);
        return K.elements(K.MU_EARTH, a, e, 0, 0.5, 0.3, 0.2);
    }

    static Stream<Orbit> orbits() {
        return Stream.of(
            new Orbit("atmosphere top, 90 km periapsis", K.EARTH, atmosphereOrbit(), K.ATMOSPHERE, K.DAY),
            new Orbit("suborbital, surface", K.EARTH, K.elements(K.MU_EARTH, 6.6e6, 0.1, 3.0, 1.0, 0, 0),
                K.R_EARTH + 3, K.DAY),
            new Orbit("eccentric e=0.7", K.EARTH, K.elements(K.MU_EARTH, 2.4e7, 0.7, 2.0, 0.4, 1, 2), 2e7,
                5 * K.DAY),
            new Orbit("near-parabolic e=0.999", K.EARTH, K.elements(K.MU_EARTH, 7e9, 0.999, -2.0, 0.4, 1, 2),
                5e8, 5 * K.DAY),
            new Orbit("lunar distance, 40 days", K.EARTH, K.elements(K.MU_EARTH, 3.844e8, 0.055, 1, 0.1, 0, 0),
                3.844e8, 40 * K.DAY),
            new Orbit("low lunar", K.MOON, K.elements(K.MU_MOON, 1.85e6, 0.02, 2, 1.5, 0, 0), 1.85e6, K.DAY),
            new Orbit("heliocentric", K.SUN, K.elements(K.MU_SUN, 1.6e11, 0.1, 0.3, 0.02, 0, 0), 1.6e11,
                400 * K.DAY),
            new Orbit("Earth hyperbola", K.EARTH, K.elements(K.MU_EARTH, -2e7, 1.4, -2.0, 0.3, 0.1, 0.2),
                5e7, K.DAY),
            new Orbit("Earth hyperbola e=4", K.EARTH, K.elements(K.MU_EARTH, -3e6, 4, -1.7, 0.3, 0.1, 0.2),
                1.5e7, K.DAY),
            new Orbit("lunar hyperbola", K.MOON, K.elements(K.MU_MOON, -5e6, 1.6, -1.8, 1.3, 0.1, 0.2),
                6e6, K.DAY),
            new Orbit("heliocentric hyperbola", K.SUN, K.elements(K.MU_SUN, -2e11, 1.8, -1.2, 0.01, 0, 0),
                3e11, 300 * K.DAY));
    }

    private static double radialSpeed(KeplerCoast c, long t) {
        StateVector s = K.state(c, t);
        return Math.abs(s.position().dot(s.velocity()) / s.position().norm());
    }

    @ParameterizedTest
    @MethodSource("orbits")
    void radiusCrossingsAtExactTimes(Orbit o) {
        double mu = K.CATALOG.body(o.body()).mu();
        KeplerCoast coast = K.coast(o.body(), 0, o.state());
        Kep kep = new Kep(o.state(), mu);
        List<Double> exact = kep.radiusCrossings(o.threshold(), 1e-6, o.to() / 1e6);
        assertTrue(!exact.isEmpty(), "suite setup: no crossing");
        EventSearch.Crossings got = K.search()
            .crossings(K.object(1, coast), K.centre(o.body()), o.threshold(), 0, o.to());
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(exact.size(), got.instants().size(), "number of crossings; exact " + exact);
        for (int i = 0; i < exact.size(); i++) {
            long t = got.instants().get(i);
            double speed = radialSpeed(coast, t);
            assertTrue(speed >= 10, "suite setup: radial speed " + speed);
            assertEquals(exact.get(i), (double) t, 2.0, "crossing " + i + " of " + o.name());
        }
        LongToDoubleFunction d = Ref.d(K.object(1, coast), K.centre(o.body()));
        Ref.verify(got, d, o.threshold(), 0, o.to(), got.instants(), 500);
    }

    @Test
    void atmosphereCaseHasThirtyOneEventsInADay() {
        EventSearch.Crossings got = K.search().crossings(K.object(1, K.coast(K.EARTH, 0, atmosphereOrbit())),
            K.centre(K.EARTH), K.ATMOSPHERE, 0, K.DAY);
        assertEquals(31, got.instants().size());
        assertTrue(got.insideAtStart());
    }

    /** Two coasts and a range: CORE-04 S1 (crossing orbits) and S2 (flying together). */
    record Range(String name, StateVector a, StateVector b, double threshold, int atLeast) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Range> ranges() {
        StateVector a = K.elements(K.MU_EARTH, 7e6, 0, 0, 0, 0, 0);
        // Meets a at t = 30000 s, 300 m higher and in a plane 50 degrees away.
        KeplerCoast ca = K.coast(K.EARTH, 0, a);
        StateVector meet = K.state(ca, 30_000 * K.S);
        double speed = meet.velocity().norm();
        var up = meet.position().scale(1 / meet.position().norm());
        var along = meet.velocity().scale(1 / speed);
        var side = up.cross(along);
        var turned = along.scale(Math.cos(0.87)).plus(side.scale(Math.sin(0.87))).scale(speed);
        StateVector other = K.propagate(new StateVector(meet.position().plus(up.scale(300)), turned),
            K.MU_EARTH, -30_000);
        StateVector together = K.elements(K.MU_EARTH, 7e6, 1e-4, 0, 0, 0, 0);
        StateVector ahead = K.elements(K.MU_EARTH, 7e6, 0, 1990 / 7e6, 0, 0, 0);
        return Stream.of(new Range("S1 crossing orbits", a, other, 2000, 2),
            new Range("S2 flying together", together, ahead, 2000, 20));
    }

    @ParameterizedTest
    @MethodSource("ranges")
    void rangeCrossingsAtExactTimes(Range r) {
        Kep ka = new Kep(r.a(), K.MU_EARTH);
        Kep kb = new Kep(r.b(), K.MU_EARTH);
        LongToDoubleFunction exact = t -> Kep.distance(ka.position(t), kb.position(t));
        List<Long> times = Ref.pieces(exact, r.threshold(), 0, K.DAY, 5 * K.S);
        assertTrue(times.size() >= r.atLeast(), "suite setup: " + times.size() + " crossings");
        Subject a = K.object(1, K.coast(K.EARTH, 0, r.a()));
        Subject b = K.object(2, K.coast(K.EARTH, 0, r.b()));
        EventSearch.Crossings got = K.search().crossings(a, b, r.threshold(), 0, K.DAY);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(times.size(), got.instants().size(), "exact " + times + " got " + got.instants());
        for (int i = 0; i < times.size(); i++) {
            long t = times.get(i);
            double rate = Math.abs(exact.applyAsDouble(t + 500) - exact.applyAsDouble(t - 500)) / 1e-3;
            double tolerance = 1 + 2 * Math.max(1, 10 / rate);
            assertEquals((double) t, (double) got.instants().get(i), tolerance, "rate " + rate);
        }
        Ref.verify(got, Ref.d(a, b), r.threshold(), 0, K.DAY, got.instants(), 1000);
    }

    static Stream<AstroState> outsideRange() {
        return Stream.of(
            new AstroState(K.SUN, 0, K.sv(2e13, 0, 0, 0, 3000, 0)),
            new AstroState(K.EARTH, 0, K.sv(7e6, 0, 0, 0, 40_000, 0)));
    }

    @ParameterizedTest
    @MethodSource("outsideRange")
    void coastsThatBeginOutsideTheRangeAreNotGuaranteed(AstroState anchor) {
        KeplerCoast c = new KeplerCoast(K.CATALOG, anchor, false);
        for (long t : new long[] {1, K.S, 1000 * K.S, K.DAY, K.HOP, K.HOP + 1, 2 * K.HOP + 17}) {
            if (c.at(t) instanceof TrajectoryResult.Success s) {
                assertFalse(s.accuracyGuaranteed(), "at " + t);
            }
        }
    }

    @Test
    void crossingTimesMoveWithTheThreshold() {
        // A guard against a reference that agrees with anything: exact times differ for different radii.
        Kep k = new Kep(atmosphereOrbit(), K.MU_EARTH);
        List<Double> a = new ArrayList<>(k.radiusCrossings(K.ATMOSPHERE, 0, 6000));
        List<Double> b = k.radiusCrossings(K.ATMOSPHERE + 1, 0, 6000);
        assertEquals(a.size(), b.size());
        assertTrue(Math.abs(a.get(0) - b.get(0)) > 1000);
    }
}
