package core07;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.time.UniverseClock;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Trajectory;

/** Acceptance item 11: each rule of R11. */
@Timeout(300)
final class ErrorsTest {
    private record Case(String name, Class<? extends Throwable> type, Executable run) {}

    private static Case npe(String name, Executable run) {
        return new Case(name, NullPointerException.class, run);
    }

    private static Case iae(String name, Executable run) {
        return new Case(name, IllegalArgumentException.class, run);
    }

    private static Stream<DynamicTest> tests(List<Case> cases) {
        return cases.stream()
            .map(c -> DynamicTest.dynamicTest(c.name(), () -> assertThrows(c.type(), c.run())));
    }

    private static final double[] BAD = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1,
        -Double.MIN_VALUE};

    private static final long T0 = 1000;
    private static final AstroState ANCHOR = new AstroState(K.EARTH, T0, K.sv(8e6, 0, 0, 0, 7000, 0));
    private static final KeplerCoast COAST = new KeplerCoast(K.CATALOG, ANCHOR, false);
    private static final Propulsion ENGINE = new Propulsion(1000, 1000, 3000);
    private static final FlightState FLIGHT = new FlightState(T0, ANCHOR.state(), 10);
    private static final Subject A = Subject.object(K.uuid(1), COAST);
    private static final Subject B = Subject.object(K.uuid(2), Paths.still(3e7, 0, 0));

    private static PoweredTrajectory powered() {
        return new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, FLIGHT, List.of(), false);
    }

    private static List<Trajectory> shipped() {
        return List.of(COAST, powered(), BodyTrajectories.of(K.CATALOG, K.MOON),
            BodyTrajectories.centreOf(K.CATALOG, K.EARTH));
    }

    @TestFactory
    Stream<DynamicTest> trajectories() {
        List<Case> out = new java.util.ArrayList<>(List.of(
            npe("coast catalog", () -> new KeplerCoast(null, ANCHOR, false)),
            npe("coast anchor", () -> new KeplerCoast(K.CATALOG, null, false)),
            iae("coast unknown body", () -> new KeplerCoast(K.CATALOG,
                new AstroState("spacemod:vulcan", 0, ANCHOR.state()), false).segment(0)),
            npe("powered catalog", () -> new PoweredTrajectory(null, K.EARTH, ENGINE, FLIGHT, List.of(), false)),
            npe("powered body", () -> new PoweredTrajectory(K.CATALOG, null, ENGINE, FLIGHT, List.of(), false)),
            npe("powered engine", () -> new PoweredTrajectory(K.CATALOG, K.EARTH, null, FLIGHT, List.of(), false)),
            npe("powered anchor", () -> new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, null, List.of(), false)),
            npe("powered burns", () -> new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, FLIGHT, null, false)),
            iae("powered unknown body", () -> new PoweredTrajectory(K.CATALOG, "spacemod:vulcan", ENGINE,
                FLIGHT, List.of(), false)),
            iae("powered burn before the anchor", () -> new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, FLIGHT,
                List.of(new Burn(0, 5000, 1, K.v(1, 0, 0), K.v(0, 0, 0))), false)),
            npe("rails catalog", () -> BodyTrajectories.of(null, K.MOON)),
            npe("rails body", () -> BodyTrajectories.of(K.CATALOG, null)),
            npe("centre catalog", () -> BodyTrajectories.centreOf(null, K.MOON)),
            npe("centre body", () -> BodyTrajectories.centreOf(K.CATALOG, null)),
            iae("rails unknown", () -> BodyTrajectories.of(K.CATALOG, "spacemod:vulcan")),
            iae("rails root", () -> BodyTrajectories.of(K.CATALOG, K.SUN)),
            iae("centre unknown", () -> BodyTrajectories.centreOf(K.CATALOG, "spacemod:vulcan"))));
        int i = 0;
        for (Trajectory t : shipped()) {
            String n = "provider " + i++;
            long start = t.start();
            out.add(iae(n + " at before start", () -> t.at(start - 1)));
            out.add(iae(n + " segment before start", () -> t.segment(start - 1)));
            out.add(iae(n + " bound before start", () -> t.bound(start - 1, start + 5)));
            out.add(iae(n + " bound reversed", () -> t.bound(start + 6, start + 5)));
        }
        out.add(iae("coast bound past its segment", () -> COAST.bound(T0, T0 + K.HOP + 1)));
        PoweredTrajectory burning = new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, FLIGHT,
            List.of(new Burn(5000, 9000, 1, K.v(1, 0, 0), K.v(0, 0, 0))), false);
        out.add(iae("powered bound past its segment", () -> burning.bound(T0, 5001)));
        return tests(out);
    }

    @TestFactory
    Stream<DynamicTest> searches() {
        EventSearch s = K.search();
        Subject late = Subject.object(K.uuid(3), new KeplerCoast(K.CATALOG,
            new AstroState(K.EARTH, 5000, ANCHOR.state()), false));
        List<Case> out = new java.util.ArrayList<>(List.of(
            npe("catalog", () -> new EventSearch(null)),
            npe("catalog with limits", () -> new EventSearch(null, EventSearch.Limits.defaults())),
            npe("limits", () -> new EventSearch(K.CATALOG, null)),
            iae("limit 999", () -> new EventSearch(K.CATALOG, new EventSearch.Limits(999))),
            iae("limit 0", () -> new EventSearch(K.CATALOG, new EventSearch.Limits(0))),
            iae("limit negative", () -> new EventSearch(K.CATALOG, new EventSearch.Limits(Long.MIN_VALUE))),
            npe("crossings a", () -> s.crossings(null, B, 1, T0, T0 + 5)),
            npe("crossings b", () -> s.crossings(A, null, 1, T0, T0 + 5)),
            iae("crossings reversed", () -> s.crossings(A, B, 1, T0 + 5, T0 + 4)),
            iae("crossings before a starts", () -> s.crossings(A, B, 1, T0 - 1, T0 + 4)),
            iae("crossings before b starts", () -> s.crossings(B, late, 1, T0, 6000)),
            npe("extremum a", () -> s.extremum(null, B, true, T0, T0 + 5, 0)),
            npe("extremum b", () -> s.extremum(A, null, true, T0, T0 + 5, 0)),
            iae("extremum reversed", () -> s.extremum(A, B, true, T0 + 5, T0 + 4, 0)),
            iae("extremum before start", () -> s.extremum(A, B, false, T0 - 1, T0 + 4, 0)),
            npe("apsides subject", () -> s.apsides(null, T0, T0 + 5)),
            iae("apsides reversed", () -> s.apsides(A, T0 + 5, T0 + 4)),
            iae("apsides before start", () -> s.apsides(A, T0 - 1, T0 + 4)),
            iae("apsides of a suite trajectory", () -> s.apsides(B, T0, T0 + 5)),
            iae("apsides of powered flight", () -> s.apsides(Subject.object(K.uuid(4), powered()), T0, T0 + 5)),
            iae("apsides of a body", () -> s.apsides(K.centre(K.MOON), T0, T0 + 5)),
            npe("object id", () -> Subject.object(null, COAST)),
            npe("object trajectory", () -> Subject.object(K.uuid(1), null)),
            npe("body catalog", () -> Subject.body(null, K.MOON)),
            npe("body name", () -> Subject.body(K.CATALOG, null)),
            iae("body unknown", () -> Subject.body(K.CATALOG, "spacemod:vulcan")),
            npe("subject null id", () -> s.crossings(new Subject(null, COAST, 0), B, 1, T0, T0 + 5)),
            npe("subject null trajectory", () -> s.crossings(new Subject("x", null, 0), B, 1, T0, T0 + 5))));
        for (double bad : BAD) {
            out.add(iae("threshold " + bad, () -> s.crossings(A, B, bad, T0, T0 + 5)));
            out.add(iae("tolerance " + bad, () -> s.extremum(A, B, true, T0, T0 + 5, bad)));
        }
        return tests(out);
    }

    private static EventSchedule schedule(long now) {
        return new EventSchedule(K.CATALOG, UniverseClock.ofMicros(now), EventSchedule.Settings.defaults());
    }

    private static EventSchedule.Registration reg() {
        return new EventSchedule.Registration(COAST, 1);
    }

    private static EventSchedule with() {
        EventSchedule s = schedule(5000);
        s.add(K.uuid(1), reg());
        return s;
    }

    @TestFactory
    Stream<DynamicTest> schedules() {
        UniverseClock clock = UniverseClock.ofMicros(0);
        EventSchedule.Settings settings = EventSchedule.Settings.defaults();
        List<Case> out = new java.util.ArrayList<>(List.of(
            npe("catalog", () -> new EventSchedule(null, clock, settings)),
            npe("clock", () -> new EventSchedule(K.CATALOG, null, settings)),
            npe("settings", () -> new EventSchedule(K.CATALOG, clock, null)),
            npe("settings limits", () -> new EventSchedule(K.CATALOG, clock, new EventSchedule.Settings(1, null))),
            iae("horizon 0", () -> new EventSchedule(K.CATALOG, clock,
                new EventSchedule.Settings(0, EventSearch.Limits.defaults()))),
            iae("horizon negative", () -> new EventSchedule(K.CATALOG, clock,
                new EventSchedule.Settings(-1, EventSearch.Limits.defaults()))),
            npe("add id", () -> schedule(5000).add(null, reg())),
            npe("add registration", () -> schedule(5000).add(K.uuid(1), null)),
            npe("add trajectory", () -> schedule(5000).add(K.uuid(1), new EventSchedule.Registration(null, 1))),
            npe("replace id", () -> with().replace(null, reg())),
            npe("replace registration", () -> with().replace(K.uuid(1), null)),
            npe("remove", () -> with().remove(null)),
            npe("watch", () -> with().watch(null)),
            npe("unwatch", () -> with().unwatch(null)),
            npe("trajectory", () -> with().trajectory(null)),
            npe("revision", () -> with().revision(null)),
            npe("predictableUntil", () -> with().predictableUntil(null)),
            npe("isCurrent", () -> with().isCurrent(null)),
            iae("duplicate", () -> with().add(K.uuid(1), reg())),
            iae("replace unknown", () -> with().replace(K.uuid(2), reg())),
            iae("remove unknown", () -> with().remove(K.uuid(2))),
            iae("trajectory unknown", () -> with().trajectory(K.uuid(2))),
            iae("revision unknown", () -> with().revision(K.uuid(2))),
            iae("predictableUntil unknown", () -> with().predictableUntil(K.uuid(2))),
            iae("trajectory starts later", () -> schedule(T0 - 1).add(K.uuid(1), reg())),
            iae("replacement starts later", () -> {
                EventSchedule s = with();
                s.replace(K.uuid(1), new EventSchedule.Registration(new KeplerCoast(K.CATALOG,
                    new AstroState(K.EARTH, 5001, ANCHOR.state()), false), 1));
            }),
            iae("committed before now", () -> schedule(5000).add(K.uuid(1),
                new EventSchedule.Registration(COAST, 1, 4999))),
            iae("watch unknown body", () -> with().watch(new EventSchedule.Watch("spacemod:vulcan", 5))),
            iae("advance before now", () -> with().advance(4999))));
        for (double bad : BAD) {
            out.add(iae("bounding radius " + bad,
                () -> schedule(5000).add(K.uuid(1), new EventSchedule.Registration(COAST, bad))));
            out.add(iae("watch distance " + bad, () -> with().watch(new EventSchedule.Watch(null, bad))));
            out.add(iae("watch body distance " + bad, () -> with().watch(new EventSchedule.Watch(K.MOON, bad))));
        }
        return tests(out);
    }

    @TestFactory
    Stream<DynamicTest> edgesThatAreAccepted() {
        return Stream.of(
            DynamicTest.dynamicTest("lowest limit, zero threshold and tolerance, zero radius", () -> {
                new EventSearch(K.CATALOG, new EventSearch.Limits(1000));
                assertDoesNotThrow(() -> K.search().crossings(A, B, 0, T0, T0));
                assertDoesNotThrow(() -> K.search().extremum(A, B, true, T0, T0, 0));
                EventSchedule s = schedule(T0);
                s.add(K.uuid(1), new EventSchedule.Registration(COAST, 0, T0));
                s.watch(new EventSchedule.Watch(null, 0));
                s.watch(new EventSchedule.Watch(K.SUN, 0));
            }),
            DynamicTest.dynamicTest("a rejected call changes nothing", () -> {
                EventSchedule s = with();
                List<Event> before = s.upcoming();
                assertThrows(IllegalArgumentException.class,
                    () -> s.add(K.uuid(1), new EventSchedule.Registration(COAST, 7)));
                assertThrows(IllegalArgumentException.class, () -> s.advance(1));
                assertEquals(before, s.upcoming());
                assertEquals(0, s.revision(K.uuid(1)));
                assertEquals(5000, s.now());
            }),
            DynamicTest.dynamicTest("an id may be registered again after removal", () -> {
                EventSchedule s = with();
                s.remove(K.uuid(1));
                s.add(K.uuid(1), reg());
                assertEquals(0, s.revision(K.uuid(1)));
            }),
            DynamicTest.dynamicTest("declaration order of kinds", () -> assertEquals(List.of("SEGMENT_CHANGE",
                    "BURN_START", "BURN_END", "PROPELLANT_EXHAUSTED", "PERIAPSIS", "APOAPSIS", "ATMOSPHERE_ENTRY",
                    "ATMOSPHERE_EXIT", "SURFACE_CONTACT", "RANGE_ENTRY", "RANGE_EXIT", "IMPACT_CANDIDATE",
                    "NEAREST", "FARTHEST", "CLOSEST_APPROACH", "PREDICTION_END", "SEARCH_LIMIT"),
                Stream.of(EventKind.values()).map(Enum::name).toList())));
    }
}
