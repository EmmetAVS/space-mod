package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/** CORE-14 R5 and R6: everything that coasts is {@link Coast}, however far from the anchor. */
class CoastUsersTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();
    private static final double RADIUS = CATALOG.body(BodyCatalog.EARTH).radius();
    private static final long S = 1_000_000L;
    private static final long YEAR = CoastCases.YEAR;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);

    /** At periapsis on the x axis, in the xy plane. */
    private static StateVector atPeriapsis(double rp, double e) {
        return new StateVector(new Vector3(rp, 0, 0), new Vector3(0, Math.sqrt(MU * (1 + e) / rp), 0));
    }

    private static AstroState coasted(AstroState from, long t) {
        return assertInstanceOf(CoastResult.Success.class, Coast.of(from, MU).at(t)).state();
    }

    private static FlightResult.Success flown(FlightPath path, long t) {
        return assertInstanceOf(FlightResult.Success.class, path.at(t), () -> "at " + t);
    }

    private static AstroState boundary(FlightPath path, long t) {
        return new AstroState(BodyCatalog.EARTH, t, flown(path, t).state().state());
    }

    @Test
    void flightPathCoastsAreCoasts() {
        long first = 40 * YEAR;
        long second = 3000 * YEAR + 12_345;
        FlightPath path = new FlightPath(MU, new Propulsion(5000, 200_000, 3400),
                new FlightState(9, atPeriapsis(8e6, 0.3), 15_000),
                List.of(new Burn(first, first + 60 * S, 1, new Vector3(0, 1, 0), Vector3.ZERO),
                        new Burn(second, second + 30 * S, 0.5, new Vector3(1, 0, 0), Vector3.ZERO)));
        long[][] coasts = {{9, first}, {first + 60 * S, second}, {second + 30 * S, 1L << 62}};
        for (long[] c : coasts) {
            AstroState from = boundary(path, c[0]);
            for (long t : new long[] {c[0] + 1, c[0] + 31 * 86_400 * S, c[0] + (c[1] - c[0]) / 2 + 1, c[1]}) {
                FlightResult.Success out = flown(path, t);
                assertEquals(coasted(from, t).state(), out.state().state(), "from " + c[0] + " to " + t);
                assertTrue(out.accuracyGuaranteed());
            }
        }
    }

    @Test
    void aCoastThatFailsInAFlightNamesTheReason() {
        FlightPath fall = new FlightPath(MU, new Propulsion(5000, 200_000, 3400),
                new FlightState(0, new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 1e-3, 0)), 0), List.of());
        FlightResult.Failure failure = assertInstanceOf(FlightResult.Failure.class, fall.at(YEAR));
        assertTrue(failure.message().contains("UNSUPPORTED_MIN_DISTANCE"), failure.message());
    }

    private static final Propulsion ENGINE = new Propulsion(5000, 200_000, 3400);
    private static final long HOUR = 3600 * S;
    private static final long THIRTY_DAYS = 30 * 86_400 * S;

    /** A tank that is dry part-way through one burn command, which lasts until {@code end}. */
    private static FlightPath dryBurn(double mu, double propellant, long end) {
        return new FlightPath(mu, ENGINE, new FlightState(0, atPeriapsis(8e6, 0.1), propellant),
                List.of(new Burn(0, end, 1, new Vector3(0, 0, 1), new Vector3(0, 1e-3, 0))));
    }

    /** CR-1: after the tank runs dry at T, the path is a coast from the state it gives at T. */
    @Test
    void afterTheTankRunsDryThePathCoastsFromTheStateAtThatMicrosecond() {
        // Dry on a whole microsecond (85 s) and between two.
        for (double propellant : new double[] {5000, 5000.1234567}) {
            for (double mu : new double[] {MU, 0}) {
                long end = 2 * YEAR;
                FlightPath path = dryBurn(mu, propellant, end);
                long dry = path.propellantExhaustedAt().orElseThrow();
                StateVector at = flown(dryBurn(mu, propellant, end), dry).state().state();
                FlightPath anew = new FlightPath(mu, ENGINE, new FlightState(dry, at, 0), List.of());
                for (long t : new long[] {end, dry + 1, dry + HOUR, dry + 1, dry + THIRTY_DAYS,
                    end - 1, dry + 2, end + YEAR}) {
                    Vector3 p = flown(path, t).state().state().position();
                    assertEquals(flown(dryBurn(mu, propellant, end), t), flown(path, t), "at " + t);
                    if (t > end) {
                        continue; // a later interval: it starts at the end of the burn command
                    }
                    assertEquals(flown(anew, t).state().state(), flown(path, t).state().state(), "at " + t);
                    if (mu > 0) {
                        assertEquals(coasted(new AstroState(BodyCatalog.EARTH, dry, at), t).state().position(),
                                p, "at " + t);
                    }
                }
            }
        }
    }

    /** CR-1: the 6 h of a burn interval are counted up to where the tank runs dry, and no further. */
    @Test
    void aTankThatRunsDryEarlyInALongBurnKeepsTheGuarantee() {
        FlightPath path = dryBurn(MU, 5000, 100 * YEAR);
        for (long t : new long[] {HOUR, 6 * HOUR + 1, YEAR, 100 * YEAR, 100 * YEAR + 1, 1L << 62}) {
            assertTrue(flown(path, t).accuracyGuaranteed(), "at " + t);
        }
    }

    @Test
    void withoutGravityTheGuaranteeLastsThirtyDaysFromWhereTheTankRunsDry() {
        FlightPath path = dryBurn(0, 5000, 100 * YEAR);
        long dry = path.propellantExhaustedAt().orElseThrow();
        assertTrue(flown(path, dry + THIRTY_DAYS).accuracyGuaranteed());
        assertTrue(!flown(path, dry + THIRTY_DAYS + 1).accuracyGuaranteed());
        assertTrue(!flown(path, 100 * YEAR + 1).accuracyGuaranteed(), "a lost guarantee stays lost");
    }

    @Test
    void thrustForMoreThanSixHoursStillLosesTheGuarantee() {
        // 1 N for 1,000 kg of propellant: about 39 days of thrust.
        Propulsion trickle = new Propulsion(5000, 1, 3400);
        FlightPath path = new FlightPath(MU, trickle, new FlightState(0, atPeriapsis(8e6, 0.1), 2),
                List.of(new Burn(0, YEAR, 1, new Vector3(0, 0, 1), Vector3.ZERO)));
        assertEquals(6800 * S, path.propellantExhaustedAt().orElseThrow(), 1);
        assertTrue(flown(path, YEAR).accuracyGuaranteed());
        FlightPath longer = new FlightPath(MU, trickle, new FlightState(0, atPeriapsis(8e6, 0.1), 7),
                List.of(new Burn(0, YEAR, 1, new Vector3(0, 0, 1), Vector3.ZERO)));
        assertEquals(23_800 * S, longer.propellantExhaustedAt().orElseThrow(), 1);
        assertTrue(flown(longer, 6 * HOUR).accuracyGuaranteed());
        for (long t : new long[] {6 * HOUR + 1, 23_800 * S, 23_800 * S + 2, YEAR}) {
            assertTrue(!flown(longer, t).accuracyGuaranteed(), "at " + t);
        }
    }

    @Test
    void theCoastAfterThePropellantRunsOutIsAccurate() {
        // Dry after 85 s of a burn planned for six hours; then nearly four revolutions.
        FlightPath path = new FlightPath(MU, new Propulsion(5000, 200_000, 3400),
                new FlightState(0, atPeriapsis(RADIUS + 400e3, 0), 5000),
                List.of(new Burn(0, 21_600 * S, 1, new Vector3(0, 0, 1), Vector3.ZERO)));
        long dry = path.propellantExhaustedAt().orElseThrow();
        assertTrue(dry < 100 * S);
        StateVector from = flown(path, dry + 1).state().state();
        for (long t = dry + 100 * S; t <= 21_600 * S; t += 977 * S) {
            FlightResult.Success out = flown(path, t);
            assertTrue(out.accuracyGuaranteed());
            // The state it starts from is itself a double, hence the room.
            assertTrue(new CoastReference(from, MU).at(dry + 1, t).overLimit(from, out.state().state()) < 0.1);
        }
    }

    /** R001 D2: a double cannot hold these times in microseconds. */
    @Test
    void theCoastAfterThePropellantRunsOutIsAccurateForMillennia() {
        FlightPath path = new FlightPath(MU, new Propulsion(1000, 5000, 3000), new FlightState(0,
                new StateVector(new Vector3(7e6, 1e5, -3e4), new Vector3(20, 7560, 300)), 100),
                List.of(new Burn(7 * S, 146_000 * YEAR, 1, new Vector3(0.6, 0.8, 0), new Vector3(0, 0, 0.0001))));
        long dry = 67 * S;
        assertEquals(dry, path.propellantExhaustedAt().orElseThrow());
        StateVector from = flown(path, dry).state().state();
        CoastReference exact = new CoastReference(from, MU);
        SplittableRandom g = new SplittableRandom(2);
        for (long far : new long[] {S, 1_000_000_000_000_000L, 1L << 53, 10_000_000_000_000_000L, 1000 * YEAR,
            30_000_000_000_000_000L, 145_999 * YEAR}) {
            for (int i = 0; i < 40; i++) {
                long t = dry + far + g.nextLong(6000 * S);
                Vector3 p = flown(path, t).state().state().position();
                assertTrue(exact.at(dry, t).overLimit(from, flown(path, t).state().state()) < 0.1, "at " + t);
                Vector3 bend = flown(path, t + 1).state().state().position().minus(p)
                        .minus(p.minus(flown(path, t - 1).state().state().position()));
                assertTrue(bend.norm() <= 256 * 0x1p-53 * p.norm(), "S1 at " + t);
            }
        }
    }

    /** The same split of the time serves a coast without gravity. */
    @Test
    void aStraightCoastAfterThePropellantRunsOutIsSmoothForMillennia() {
        FlightPath path = new FlightPath(0, new Propulsion(1000, 5000, 3000), new FlightState(0,
                new StateVector(new Vector3(7e6, 1e5, -3e4), new Vector3(0, 0, 0)), 100),
                List.of(new Burn(7 * S, 146_000 * YEAR, 1, new Vector3(0.6, 0.8, 0), Vector3.ZERO)));
        for (long t = 67 * S + 1000 * YEAR; t < 67 * S + 1000 * YEAR + 3000; t += 7) {
            Vector3 p = flown(path, t).state().state().position();
            Vector3 bend = flown(path, t + 1).state().state().position().minus(p)
                    .minus(p.minus(flown(path, t - 1).state().state().position()));
            assertTrue(bend.norm() <= 16 * 0x1p-53 * p.norm(), "at " + t);
        }
    }

    /** R6 for fast, nearly radial coasts: bounds hold the exact distances, and there is no apsis to come. */
    @Test
    void boundsAndApsidesOfFastNearlyRadialCoasts() {
        SplittableRandom g = new SplittableRandom(12);
        int bounded = 0;
        for (int i = 0; i < 400; i++) {
            StateVector start = CoastCases.fastRadial(g, MU, RADIUS * CoastCases.logUniform(g, 1, 1e5),
                    1 + CoastCases.logUniform(g, 1e-6, 8.9));
            if (start == null || new PreparedCoast(start, MU).reachesPeriapsis()) {
                continue;
            }
            KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, 0, start), false);
            double crossing = 1e6 * start.position().norm() / start.velocity().norm();
            long to = (long) Math.min(1e18, Math.max(1, crossing * 2 * g.nextDouble()));
            assertEquals(List.of(), SEARCH.apsides(Subject.object(new UUID(0, 1), coast), 0, to));
            Optional<Bound> bound = coast.bound(0, to);
            assertEquals(coast.at(to) instanceof TrajectoryResult.Success, bound.isPresent());
            if (bound.isEmpty()) {
                continue;
            }
            bounded++;
            CoastReference exact = new CoastReference(start, MU);
            double a = start.position().norm();
            double b = exact.at(0, to).distance();
            assertEquals(Math.min(a, b), bound.get().minDistance(), 1.1e-8 * Math.min(a, b));
            assertEquals(Math.max(a, b), bound.get().maxDistance(), 1.1e-8 * Math.max(a, b));
        }
        assertTrue(bounded > 100, "bounded " + bounded);
    }

    /** Whether the exact motion is climbing at {@code t}. */
    private static boolean climbing(CoastReference exact, long anchor, long t) {
        exact.at(anchor, t);
        return CoastReference.dot(exact.pos, exact.vel).signum() > 0;
    }

    @Test
    void apsidesAreFoundOnceAndOnTimeHoweverFarAway() {
        long anchor = 555_555_555L;
        double[][] orbits = {{RADIUS + 300e3, 0.0011}, {RADIUS + 300e3, 0.3}, {RADIUS + 200e3, 0.95}, {2 * RADIUS, 0.9999}};
        for (double[] o : orbits) {
            StateVector start = CoastCases.conic(new SplittableRandom(3), MU, o[0], o[1], 1.3);
            KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, anchor, start), false);
            Subject craft = Subject.object(new UUID(0, 1), coast);
            CoastReference exact = new CoastReference(start, MU);
            BigDecimal period = exact.period().multiply(BigDecimal.valueOf(S));
            long p = period.longValue();
            for (long years : new long[] {0, 1, 1000, 100_000, 146_000}) {
                long from = anchor + years * YEAR + 12_345;
                List<Event> events = SEARCH.apsides(craft, from, from + 5 * p + p / 4);
                assertTrue(events.size() == 10 || events.size() == 11, "found " + events.size());
                for (int i = 0; i < events.size(); i++) {
                    long t = events.get(i).instant();
                    boolean periapsis = events.get(i).kind() == EventKind.PERIAPSIS;
                    assertEquals(!periapsis, climbing(exact, anchor, t - 10), "before " + i);
                    assertEquals(periapsis, climbing(exact, anchor, t + 10), "after " + i);
                    if (i > 0) {
                        assertNotEquals(events.get(i - 1).kind(), events.get(i).kind());
                        assertEquals(period.doubleValue() / 2, t - events.get(i - 1).instant(), 1.5);
                    }
                }
                // However the span is divided, each is in exactly one part.
                List<Event> parts = new ArrayList<>();
                for (Event e : events) {
                    parts.addAll(SEARCH.apsides(craft, e.instant() - 1, e.instant()));
                    assertEquals(List.of(), SEARCH.apsides(craft, e.instant(), e.instant() + p / 100));
                }
                assertEquals(events, parts);
            }
        }
    }

    @Test
    void theNumberOfApsidesOverCenturiesIsExact() {
        StateVector start = atPeriapsis(3e8, 0.5);
        KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, 0, start), false);
        long span = 5000 * YEAR;
        BigInteger halves = new BigDecimal(2 * span).divide(new CoastReference(start, MU).period()
                .multiply(BigDecimal.valueOf(S)), 0, RoundingMode.FLOOR).toBigInteger();
        assertEquals(halves.intValueExact(), SEARCH.apsides(Subject.object(new UUID(0, 1), coast), 0, span).size());
    }

    @Test
    void noApsisIsReportedOnceThereIsNoState() {
        // Climbs, and then falls past the centre: the apoapsis is found and the periapsis is not.
        StateVector up = new StateVector(new Vector3(7e6, 0, 0), new Vector3(5000, 1e-3, 0));
        KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, 0, up), false);
        List<Event> events = SEARCH.apsides(Subject.object(new UUID(0, 1), coast), 0, YEAR);
        assertEquals(1, events.size());
        assertEquals(EventKind.APOAPSIS, events.get(0).kind());
    }

    @Test
    void theAtmosphereIsCrossedOnTimeAThousandYearsAway() {
        double top = RADIUS + CATALOG.body(BodyCatalog.EARTH).atmosphereLimit();
        StateVector start = CoastCases.conic(new SplittableRandom(4), MU, RADIUS + 80e3, 0.4, 2.0);
        Subject craft = Subject.object(new UUID(0, 1),
                new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, 0, start), false));
        Subject earth = Subject.body(CATALOG, BodyCatalog.EARTH);
        CoastReference exact = new CoastReference(start, MU);
        for (long years : new long[] {1000, 146_000}) {
            long from = years * YEAR;
            EventSearch.Crossings found = SEARCH.crossings(craft, earth, top, from, from + 86_400 * S);
            assertEquals(EventSearch.End.COMPLETE, found.end());
            assertTrue(found.instants().size() >= 12, "found " + found.instants().size());
            for (long t : found.instants()) {
                assertNotEquals(exact.at(0, t - 2).distance() <= top, exact.at(0, t + 2).distance() <= top, "at " + t);
            }
        }
    }

    /** A schedule started at the end of time finds what one started at the anchor would. */
    @Test
    void aScheduleRunsUpToTheClockLimit() {
        long limit = 1L << 62;
        long now = limit - 40 * 86_400 * S;
        KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, 0,
                atPeriapsis(RADIUS + 90e3, 0.1)), false);
        UniverseClock clock = UniverseClock.ofMicros(now);
        EventSchedule schedule = new EventSchedule(CATALOG, clock, EventSchedule.Settings.defaults());
        UUID id = new UUID(0, 1);
        schedule.add(id, new EventSchedule.Registration(coast, 10));
        assertEquals(Long.MAX_VALUE, schedule.predictableUntil(id));
        int apsides = 0;
        while (clock.micros() < limit) {
            for (Event event : schedule.advance(limit).events()) {
                if (event.kind() == EventKind.APOAPSIS || event.kind() == EventKind.PERIAPSIS) {
                    apsides++;
                }
            }
        }
        assertEquals(SEARCH.apsides(Subject.object(id, coast), now, limit).size(), apsides);
        assertTrue(apsides > 1000);
    }
}
