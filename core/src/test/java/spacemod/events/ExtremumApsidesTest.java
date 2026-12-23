package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.Synthetic.Motion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/** Closest approach, farthest and nearest searches, and the analytic apsides. */
class ExtremumApsidesTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);
    private static final long S = Orbits.S;

    @Test
    void closestApproachOfTheCrossingOrbitsIsWhereEvaluationSaysAndIsReportedWithinTolerance() {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        long from = 29_990 * S;
        long to = 30_010 * S;
        EventSearch.Extremum r = SEARCH.extremum(a, b, true, from, to, 0.001);
        assertEquals(EventSearch.End.COMPLETE, r.end());
        assertEquals(to, r.completeThrough());
        Event e = r.event().orElseThrow();
        assertEquals(EventKind.CLOSEST_APPROACH, e.kind());
        // Evaluate every 50 ms for the least value.
        double least = Double.POSITIVE_INFINITY;
        for (long t = from; t <= to; t += 50_000) {
            least = Math.min(least, Reference.distance(CATALOG, a.trajectory(), b.trajectory(), t));
        }
        assertTrue(e.value() <= least + r.effectiveTolerance(),
                "value " + e.value() + " vs sampled " + least);
        assertEquals(e.value(), Reference.distance(CATALOG, a.trajectory(), b.trajectory(),
                e.instant()), 1e-6);
        assertEquals(300.0, e.value(), 1.0);
        assertEquals(List.of(Orbits.id(1).toString(), Orbits.id(2).toString()), e.subjects());
        assertTrue(r.evaluations() < 5000, "evaluations " + r.evaluations());
    }

    @Test
    void theGreatestDistanceIsFarthestAndTheOneAgainstABodyIsNearest() {
        Motion a = Synthetic.motion(Synthetic.circular(1e7, 1e-3, 0));
        Motion b = Synthetic.motion(Synthetic.circular(2e7, 0.5e-3, 0));
        Subject sa = Subject.object(Orbits.id(1), a);
        Subject sb = Subject.object(Orbits.id(2), b);
        // d^2 = R1^2 + R2^2 - 2 R1 R2 cos((w1 - w2) t): greatest 3e7 at (w1-w2) t = pi
        long expected = Math.round(Math.PI / 0.5e-3 * 1e6);
        EventSearch.Extremum far = SEARCH.extremum(sa, sb, false, 0, 2 * expected, 0.01);
        assertEquals(EventKind.FARTHEST, far.event().orElseThrow().kind());
        assertEquals(3e7, far.event().orElseThrow().value(), 0.02);
        // Flat extremum: the instant need only be where d is within the tolerance of the value.
        double there = Reference.distance(CATALOG, a, b, far.event().orElseThrow().instant());
        assertTrue(3e7 - there <= far.effectiveTolerance() + 1e-6);

        Subject craft = Subject.object(Orbits.id(5), Orbits.s3());
        Subject earth = Subject.body(CATALOG, BodyCatalog.EARTH);
        EventSearch.Extremum near = SEARCH.extremum(craft, earth, true, 0, Orbits.DAY, 0.001);
        assertEquals(EventKind.NEAREST, near.event().orElseThrow().kind());
        assertEquals(Orbits.R_EARTH + 90e3, near.event().orElseThrow().value(), 0.01);
    }

    @Test
    void anEndpointExtremumIsReportedAtTheEndpoint() {
        Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        Motion b = Synthetic.motion(Synthetic.linear(new Vector3(1000, 0, 0),
                new Vector3(10, 0, 0)));
        EventSearch.Extremum near = SEARCH.extremum(Subject.object(Orbits.id(1), a),
                Subject.object(Orbits.id(2), b), true, 5 * S, 20 * S, 1e-6);
        assertEquals(5 * S, near.event().orElseThrow().instant());
        EventSearch.Extremum far = SEARCH.extremum(Subject.object(Orbits.id(1), a),
                Subject.object(Orbits.id(2), b), false, 5 * S, 20 * S, 1e-6);
        assertEquals(20 * S, far.event().orElseThrow().instant());
        assertEquals(1200.0, far.event().orElseThrow().value(), 1e-6);
    }

    @Test
    void aMissingStateShortensTheSearchAndASmallBudgetReturnsAPrefix() {
        Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        Motion b = Synthetic.motion(Synthetic.circular(1e6, 0.01, 0));
        long failure = 100 * S + 7;
        EventSearch.Extremum failing = SEARCH.extremum(Subject.object(Orbits.id(1), a),
                Subject.object(Orbits.id(2), b.failingFrom(failure)), false, 0, 400 * S, 0.001);
        assertEquals(EventSearch.End.FAILURE, failing.end());
        assertEquals(failure - 1, failing.completeThrough());
        assertEquals(1e6, failing.event().orElseThrow().value(), 0.01);

        EventSearch tiny = new EventSearch(CATALOG, new EventSearch.Limits(1000));
        EventSearch.Extremum limited = tiny.extremum(
                Subject.object(Orbits.id(1), Orbits.s1First()),
                Subject.object(Orbits.id(2), Orbits.s1Second()), true, 0, 365 * Orbits.DAY, 1e-9);
        assertTrue(limited.end() == EventSearch.End.WORK_LIMIT
                || limited.end() == EventSearch.End.COMPLETE);
        assertTrue(limited.completeThrough() > 0);
        assertTrue(limited.evaluations() <= 1000 + 64, "evaluations " + limited.evaluations());
        // The prefix answer is the answer for that prefix.
        EventSearch.Extremum direct = SEARCH.extremum(
                Subject.object(Orbits.id(1), Orbits.s1First()),
                Subject.object(Orbits.id(2), Orbits.s1Second()), true, 0, limited.completeThrough(),
                1e-9);
        assertEquals(direct.event().orElseThrow().value(), limited.event().orElseThrow().value(),
                limited.effectiveTolerance() + direct.effectiveTolerance());
    }

    // ---- apsides ----

    /** The period of a two-body orbit with the given radii, to 50 digits, in µs (a real number). */
    private static BigDecimal periodMicros(double rp, double ra) {
        MathContext mc = new MathContext(50);
        BigDecimal a = new BigDecimal(rp).add(new BigDecimal(ra)).divide(BigDecimal.TWO, mc);
        BigDecimal t = a.pow(3).divide(new BigDecimal(Orbits.MU), mc).sqrt(mc);
        return t.multiply(BigDecimal.valueOf(2)).multiply(pi(mc))
                .multiply(BigDecimal.valueOf(1_000_000));
    }

    private static BigDecimal pi(MathContext mc) {
        // Machin's formula
        return arctanInverse(5, mc).multiply(BigDecimal.valueOf(16))
                .subtract(arctanInverse(239, mc).multiply(BigDecimal.valueOf(4)));
    }

    private static BigDecimal arctanInverse(int n, MathContext mc) {
        BigDecimal x = BigDecimal.ONE.divide(BigDecimal.valueOf(n), mc);
        BigDecimal x2 = x.multiply(x, mc);
        BigDecimal term = x;
        BigDecimal sum = x;
        for (int k = 1; k < 80; k++) {
            term = term.multiply(x2, mc).negate();
            sum = sum.add(term.divide(BigDecimal.valueOf(2L * k + 1), mc));
        }
        return sum;
    }

    /** Apses of a periapsis start: periapsis at multiples of the period, apoapsis halfway. */
    private static void checkApsides(KeplerCoast coast, double rp, double ra, long to,
            long toleranceMicros) {
        Subject craft = Subject.object(Orbits.id(7), coast);
        List<Event> events = SEARCH.apsides(craft, 0, to);
        BigDecimal period = periodMicros(rp, ra);
        BigDecimal half = period.divide(BigDecimal.TWO);
        int expectedCount = 0;
        for (int k = 1; half.multiply(BigDecimal.valueOf(k)).compareTo(BigDecimal.valueOf(to)) <= 0;
                k++) {
            expectedCount++;
        }
        assertEquals(expectedCount, events.size());
        for (int k = 1; k <= events.size(); k++) {
            Event e = events.get(k - 1);
            BigDecimal exact = half.multiply(BigDecimal.valueOf(k));
            boolean apoapsis = k % 2 == 1;
            assertEquals(apoapsis ? EventKind.APOAPSIS : EventKind.PERIAPSIS, e.kind());
            double error = Math.abs(new BigDecimal(e.instant()).subtract(exact).doubleValue());
            assertTrue(error <= toleranceMicros,
                    "apsis " + k + " instant " + e.instant() + " vs " + exact + " error " + error);
            assertEquals(apoapsis ? ra : rp, e.value(), 1e-6 * (apoapsis ? ra : rp) * 1e-3 + 1e-3);
            assertEquals(2, e.subjects().size());
            assertEquals(BodyCatalog.EARTH, e.subjects().get(1));
        }
    }

    private static KeplerCoast periapsisStart(double rp, double ra) {
        double a = (rp + ra) / 2;
        return Orbits.coast(new StateVector(new Vector3(rp, 0, 0),
                new Vector3(0, Math.sqrt(Orbits.MU * (2 / rp - 1 / a)), 0)), 0);
    }

    @Test
    void ellipseApsidesMatchTheHighPrecisionPeriodForSeveralEccentricities() {
        double rp = Orbits.R_EARTH + 400e3;
        // e = 0.0011, 0.01, 0.1, 0.5, 0.9
        for (double e : new double[] {0.0011, 0.01, 0.1, 0.5, 0.9}) {
            double ra = rp * (1 + e) / (1 - e);
            checkApsides(periapsisStart(rp, ra), rp, ra, 3 * Orbits.DAY, 3);
        }
    }

    @Test
    void anAlmostCircularOrbitHasNoApsides() {
        double r = Orbits.R_EARTH + 400e3;
        KeplerCoast circular = Orbits.coast(Orbits.circular(400e3, 10, 0), 0);
        assertEquals(List.of(), SEARCH.apsides(Subject.object(Orbits.id(1), circular), 0,
                Orbits.DAY));
        // Just below the 1e-3 floor of R7.
        double e = 5e-4;
        double ra = r * (1 + e) / (1 - e);
        KeplerCoast nearly = periapsisStart(r, ra);
        assertEquals(List.of(), SEARCH.apsides(Subject.object(Orbits.id(1), nearly), 0,
                Orbits.DAY));
    }

    @Test
    void apsidesAcrossManyHopsStayOnTheSchedule() {
        double rp = Orbits.R_EARTH + 400e3;
        double ra = Orbits.R_EARTH + 5000e3;
        long span = 100 * Orbits.DAY; // four hops of thirty days
        Subject craft = Subject.object(Orbits.id(1), periapsisStart(rp, ra));
        List<Event> events = SEARCH.apsides(craft, 0, span);
        BigDecimal half = periodMicros(rp, ra).divide(BigDecimal.TWO);
        assertEquals(half.multiply(BigDecimal.valueOf(1)).longValue() > 0
                ? new BigDecimal(span).divide(half, 0, java.math.RoundingMode.FLOOR).intValue()
                : 0, events.size());
        for (int k = 1; k <= events.size(); k++) {
            double error = Math.abs(new BigDecimal(events.get(k - 1).instant())
                    .subtract(half.multiply(BigDecimal.valueOf(k))).doubleValue());
            assertTrue(error < 2_000, "apsis " + k + " drifted by " + error + " µs");
        }
        // Each apsis is where the radial velocity vanishes, by the object's own states.
        for (Event e : events) {
            AstroState s = ((TrajectoryResult.Success) craft.trajectory().at(e.instant())).state();
            double rv = s.state().position().dot(s.state().velocity());
            double scale = s.state().position().norm() * s.state().velocity().norm();
            assertTrue(Math.abs(rv) / scale < 1e-6 * 3, "radial velocity at " + e.instant());
        }
    }

    @Test
    void everyApsisIsReturnedHoweverManyAHopHolds() {
        // R002 F1: an orbit 20 to 60 km from the centre has a period of 2.5 s, so one hop holds
        // over a million apsides of each kind. R7 asks for all of them.
        double rp = 20_000;
        double ra = 60_000;
        long span = spacemod.trajectory.KeplerCoast.HOP_MICROS;
        List<Apsides.Apsis> apsides = Apsides.in(periapsisStart(rp, ra), 0, span);
        BigDecimal half = periodMicros(rp, ra).divide(BigDecimal.TWO);
        int expected = new BigDecimal(span).divide(half, 0, java.math.RoundingMode.FLOOR)
                .intValueExact();
        assertTrue(expected > 2_000_000, "expected " + expected);
        assertEquals(expected, apsides.size());
        for (int k = 1; k <= expected; k++) {
            Apsides.Apsis apsis = apsides.get(k - 1);
            assertEquals(k % 2 == 1 ? EventKind.APOAPSIS : EventKind.PERIAPSIS, apsis.kind());
            double error = Math.abs(new BigDecimal(apsis.instant())
                    .subtract(half.multiply(BigDecimal.valueOf(k))).doubleValue());
            assertTrue(error <= 10, "apsis " + k + " is off by " + error + " µs");
        }
    }

    @Test
    void aHyperbolicOrbitHasOnlyItsPeriapsisAndOnlyIfAhead() {
        double rp = Orbits.R_EARTH + 400e3;
        double v = Math.sqrt(Orbits.MU / rp) * 1.5; // above escape speed 1.414
        // 400 km above the surface with the velocity perpendicular: periapsis at t = 0.
        KeplerCoast fly = Orbits.coast(new StateVector(new Vector3(rp, 0, 0), new Vector3(0, v, 0)),
                1000 * S);
        Subject craft = Subject.object(Orbits.id(1), fly);
        assertEquals(List.of(), SEARCH.apsides(craft, 1000 * S, 5000 * S));
        // Started before periapsis: radial inward.
        StateVector before = Orbits.propagate(new StateVector(new Vector3(rp, 0, 0),
                new Vector3(0, v, 0)), Orbits.MU, -3000);
        KeplerCoast incoming = Orbits.coast(before, 0);
        List<Event> events = SEARCH.apsides(Subject.object(Orbits.id(1), incoming), 0,
                10_000 * S);
        assertEquals(1, events.size());
        assertEquals(EventKind.PERIAPSIS, events.get(0).kind());
        assertEquals(3000 * S, events.get(0).instant(), 3);
        assertEquals(rp, events.get(0).value(), 1e-3);
    }

    @Test
    void apsidesRejectTrajectoriesThatAreNotKeplerCoasts() {
        Subject synthetic = Subject.object(Orbits.id(1),
                Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> SEARCH.apsides(synthetic, 0, S));
        Subject craft = Subject.object(Orbits.id(1), Orbits.s3());
        assertThrows(IllegalArgumentException.class, () -> SEARCH.apsides(craft, 10, 5));
    }
}
