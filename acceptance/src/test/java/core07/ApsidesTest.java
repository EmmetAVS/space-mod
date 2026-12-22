package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.KeplerCoast;

/** Acceptance item 3 and R7. */
@Timeout(900)
final class ApsidesTest {
    record Orbit(String name, String body, StateVector state, long anchor, long from, long to) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Orbit> orbits() {
        List<Orbit> out = new ArrayList<>();
        Object[][] sizes = {
            {"Earth orbit", K.EARTH, 9e6, 75L * K.DAY},
            {"lunar distance", K.EARTH, 3.844e8, 200L * K.DAY},
            {"heliocentric", K.SUN, 1.5e11, 1000L * K.DAY},
        };
        for (Object[] s : sizes) {
            double mu = K.CATALOG.body((String) s[1]).mu();
            for (double e : new double[] {1.01e-3, 0.01, 0.1, 0.5}) {
                double a = (Double) s[2] / (e > 0.2 && s[1].equals(K.EARTH) && (Double) s[2] < 1e7 ? 0.5 : 1);
                out.add(new Orbit(s[0] + " e=" + e, (String) s[1], K.elements(mu, a, e, 1.0, 0.4, 0.7, 1.1),
                    3, 3, 3 + (Long) s[3]));
            }
        }
        out.add(new Orbit("Earth hyperbola, inbound", K.EARTH,
            K.elements(K.MU_EARTH, -2e7, 1.5, -2.2, 0.3, 0, 0), 0, 0, 10 * K.DAY));
        out.add(new Orbit("lunar hyperbola, inbound", K.MOON,
            K.elements(K.MU_MOON, -5e6, 1.5, -2.0, 0.3, 0, 0), 0, 0, 40 * K.DAY));
        out.add(new Orbit("heliocentric hyperbola, periapsis in the third hop", K.SUN,
            farOut(), 0, 0, 200 * K.DAY));
        out.add(new Orbit("starting in a later hop", K.EARTH, K.elements(K.MU_EARTH, 1e7, 0.2, 1, 1, 0, 0),
            0, 2 * K.HOP + 12_345, 3 * K.HOP + 5 * K.DAY));
        return out.stream();
    }

    /** A hyperbolic state 70 days before periapsis. */
    private static StateVector farOut() {
        StateVector atPeriapsis = K.elements(K.MU_SUN, -2e11, 1.3, 0, 0.1, 0, 0);
        return K.propagate(atPeriapsis, K.MU_SUN, -70 * 86400.0);
    }

    private record Apsis(EventKind kind, double micros, double distance) {}

    @ParameterizedTest
    @MethodSource("orbits")
    void apsidesAtTheExactTimesOfEachHop(Orbit o) {
        double mu = K.CATALOG.body(o.body()).mu();
        KeplerCoast coast = K.coast(o.body(), o.anchor(), o.state());
        List<Apsis> expected = new ArrayList<>();
        StateVector hopState = o.state();
        for (long start = o.anchor(); start < o.to(); start += K.HOP) {
            long end = start + K.HOP;
            if (end > o.from()) {
                Kep k = new Kep(hopState, mu);
                assertTrue(k.eccentricity() >= 1e-3, "suite setup: e " + k.eccentricity());
                double limit = K.HOP / 1e6 - 1e-7;
                for (double x : k.periapsides(0, limit)) {
                    expected.add(new Apsis(EventKind.PERIAPSIS, start + x, k.periapsisDistance()));
                }
                for (double x : k.apoapsides(0, limit)) {
                    expected.add(new Apsis(EventKind.APOAPSIS, start + x, k.apoapsisDistance()));
                }
            }
            hopState = K.propagate(hopState, mu, K.HOP / 1e6);
        }
        Subject object = new Subject(K.uuid(1).toString(), coast, 7);
        List<Event> got = K.search().apsides(object, o.from(), o.to());
        assertTrue(!expected.isEmpty(), "suite setup: no apsis");

        for (Apsis a : expected) {
            if (nearBoundary(o, a.micros()) || a.micros() <= o.from() + 10 || a.micros() > o.to() - 10) {
                continue;
            }
            List<Event> match = got.stream()
                .filter(e -> e.kind() == a.kind() && Math.abs(e.instant() - a.micros()) <= 10).toList();
            assertEquals(1, match.size(), a.kind() + " at " + a.micros() + " reported " + match.size()
                + " times");
            assertEquals(a.distance(), match.get(0).value(), a.distance() * 1e-9, "value at " + a.micros());
        }
        long previous = o.from();
        for (Event e : got) {
            assertTrue(e.kind() == EventKind.PERIAPSIS || e.kind() == EventKind.APOAPSIS, e.toString());
            assertTrue(e.instant() > o.from() && e.instant() <= o.to(), "outside the span: " + e.instant());
            assertTrue(e.instant() >= previous, "not in order");
            previous = e.instant();
            assertTrue(nearBoundary(o, e.instant()) || expected.stream().anyMatch(
                    a -> a.kind() == e.kind() && Math.abs(e.instant() - a.micros()) <= 10),
                "unexpected " + e.kind() + " at " + e.instant());
        }
        for (Event e : got.subList(0, Math.min(5, got.size()))) {
            assertEquals(List.of(K.uuid(1).toString(), o.body()), e.subjects());
            assertEquals(0.0, e.parameter());
            assertFalse(e.initial());
            assertEquals(2, e.states().size());
            assertEquals(K.ok(coast, e.instant()).state(), e.states().get(0).state());
            assertEquals(K.ok(coast, e.instant()).accuracyGuaranteed(), e.states().get(0).accuracyGuaranteed());
            assertEquals(7, e.states().get(0).revision());
            assertEquals(0, e.states().get(1).revision());
            assertTrue(e.states().get(1).accuracyGuaranteed());
            assertEquals(bodyState(o.body(), e.instant()), e.states().get(1).state());
        }
    }

    static AstroState bodyState(String body, long t) {
        String parent = K.CATALOG.body(body).parentId();
        return parent == null ? new AstroState(body, t, K.sv(0, 0, 0, 0, 0, 0))
            : new AstroState(parent, t, K.CATALOG.state(body, t));
    }

    private static boolean nearBoundary(Orbit o, double t) {
        long k = Math.round((t - o.anchor()) / K.HOP);
        return k >= 1 && Math.abs(t - (o.anchor() + k * K.HOP)) <= 10;
    }

    @Test
    void theSpanIsOpenAtItsStartAndClosedAtItsEnd() {
        Subject object = K.object(1, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 9e6, 0.1, 1.0, 0, 0, 0)));
        List<Event> all = K.search().apsides(object, 0, K.DAY);
        Event third = all.get(2);
        assertEquals(List.of(third), K.search().apsides(object, third.instant() - 1, third.instant()));
        assertEquals(List.of(), K.search().apsides(object, third.instant(), third.instant() + 1000));
        assertEquals(all.subList(3, all.size()), K.search().apsides(object, third.instant(), K.DAY));
        assertEquals(all.subList(0, 3), K.search().apsides(object, 0, third.instant()));
        assertEquals(List.of(), K.search().apsides(object, K.S, K.S));
    }

    static Stream<StateVector> nearCircular() {
        return Stream.of(
            K.elements(K.MU_EARTH, 7e6, 5e-4, 1, 0.4, 0, 0),
            K.elements(K.MU_EARTH, 7e6, 9.9e-4, 1, 0.4, 0, 0),
            K.elements(K.MU_EARTH, 7e6, 0, 0, 0, 0, 0),
            K.sv(7e6, 0, 0, 0, Math.sqrt(K.MU_EARTH / 7e6), 0),
            K.elements(K.MU_EARTH, 3.844e8, 5e-4, 1, 0.4, 0, 0));
    }

    @ParameterizedTest
    @MethodSource("nearCircular")
    void nearCircularOrbitsHaveNoApsisEvents(StateVector s) {
        Subject object = K.object(1, K.coast(K.EARTH, 0, s));
        assertEquals(List.of(), K.search().apsides(object, 0, 75 * K.DAY));
    }
}
