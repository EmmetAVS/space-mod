package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.Synthetic.Mode;
import spacemod.events.Synthetic.Motion;
import spacemod.orbit.Vector3;

/** The crossing search against closed forms and against evaluating every microsecond. */
class CrossingsTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);
    private static final long S = Orbits.S;

    private static Subject object(int n, Motion m) {
        return Subject.object(Orbits.id(n), m);
    }

    private static EventSearch.Crossings cross(Subject a, Subject b, double threshold, long from,
            long to) {
        return SEARCH.crossings(a, b, threshold, from, to);
    }

    /** The times (s) at which |p + v t| = d, or an empty list; exact to well below a microsecond. */
    private static List<BigDecimal> exactRoots(Vector3 p, Vector3 v, double d) {
        MathContext mc = new MathContext(60);
        BigDecimal vv = dot(v, v);
        BigDecimal pv = dot(p, v);
        BigDecimal pp = dot(p, p);
        BigDecimal disc = pv.multiply(pv).subtract(vv.multiply(pp.subtract(
                new BigDecimal(d).multiply(new BigDecimal(d)))));
        List<BigDecimal> roots = new ArrayList<>();
        if (disc.signum() < 0) {
            return roots;
        }
        BigDecimal root = disc.sqrt(mc);
        roots.add(pv.negate().subtract(root).divide(vv, mc));
        roots.add(pv.negate().add(root).divide(vv, mc));
        return roots;
    }

    private static BigDecimal dot(Vector3 a, Vector3 b) {
        return new BigDecimal(a.x()).multiply(new BigDecimal(b.x()))
                .add(new BigDecimal(a.y()).multiply(new BigDecimal(b.y())))
                .add(new BigDecimal(a.z()).multiply(new BigDecimal(b.z())));
    }

    @Test
    void uniformLinearPairsMatchTheExactRoots() {
        Random random = new Random(7);
        int checked = 0;
        for (int k = 0; k < 60; k++) {
            Vector3 p = new Vector3(random.nextGaussian() * 1e5, random.nextGaussian() * 1e5,
                    random.nextGaussian() * 1e5);
            // moving roughly towards the origin, so that the threshold sphere is crossed
            double speed = 2 + random.nextDouble() * 2000;
            Vector3 aim = p.scale(-speed / p.norm());
            Vector3 v = aim.plus(new Vector3(random.nextGaussian() * speed * 0.2,
                    random.nextGaussian() * speed * 0.2, random.nextGaussian() * speed * 0.2));
            double d = p.norm() * (0.2 + random.nextDouble() * 0.5);
            // a sits still at the origin; b moves on p + v t relative to it
            Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
            Motion b = Synthetic.motion(Synthetic.linear(p, v));
            List<BigDecimal> roots = exactRoots(p, v, d);
            long span = 2000 * S;
            EventSearch.Crossings r = cross(object(1, a), object(2, b), d, 0, span);
            List<Long> expected = new ArrayList<>();
            for (BigDecimal root : roots) {
                double micros = root.multiply(BigDecimal.valueOf(1_000_000)).doubleValue();
                if (micros > 0 && micros <= span) {
                    expected.add(Math.round(micros));
                }
            }
            assertEquals(expected.size(), r.instants().size(), "case " + k);
            for (int i = 0; i < expected.size(); i++) {
                assertTrue(Math.abs(r.instants().get(i) - expected.get(i)) <= 1,
                        "case " + k + " root " + expected.get(i) + " found " + r.instants().get(i));
            }
            assertEquals(EventSearch.End.COMPLETE, r.end());
            assertEquals(span, r.completeThrough());
            checked += expected.size();
        }
        assertTrue(checked > 20, "the cases must contain crossings");
    }

    @Test
    void emptyAndLooseBoundsGiveTheSameAnswer() {
        Random random = new Random(11);
        for (int k = 0; k < 12; k++) {
            Vector3 p = new Vector3(random.nextGaussian() * 1e3, random.nextGaussian() * 1e3, 0);
            Vector3 v = new Vector3(random.nextGaussian() * 300, random.nextGaussian() * 300, 0);
            double d = p.norm() * 0.5;
            long span = 6 * S; // few enough microseconds for the empty-bound search to evaluate all
            Motion b = Synthetic.motion(Synthetic.linear(p, v));
            Motion still = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
            EventSearch.Crossings tight = cross(object(1, still), object(2, b), d, 0, span);
            EventSearch big = new EventSearch(CATALOG, new EventSearch.Limits(100_000_000L));
            EventSearch.Crossings none = big.crossings(object(1, still.mode(Mode.EMPTY)),
                    object(2, b.mode(Mode.EMPTY)), d, 0, span);
            EventSearch.Crossings loose = cross(object(1, still.mode(Mode.LOOSE)),
                    object(2, b.mode(Mode.LOOSE)), d, 0, span);
            assertEquals(tight.instants(), none.instants(), "empty bounds, case " + k);
            assertEquals(tight.instants(), loose.instants(), "loose bounds, case " + k);
            assertTrue(none.evaluations() > tight.evaluations());
        }
    }

    @Test
    void circularMotionCrossesAtTheExactAngles() {
        // Two circles: relative angle (w1 - w2) t + phi; d^2 = R1^2 + R2^2 - 2 R1 R2 cos(angle).
        double r1 = 7.0e6;
        double r2 = 7.0e6 + 1.0e5;
        double w1 = 1.1e-3;
        double w2 = 0.9e-3;
        double phi = 0.3;
        double d = 5.0e5;
        double cosTheta = (r1 * r1 + r2 * r2 - d * d) / (2 * r1 * r2);
        double theta = Math.acos(cosTheta);
        Motion a = Synthetic.motion(Synthetic.circular(r1, w1, 0));
        Motion b = Synthetic.motion(Synthetic.circular(r2, w2, phi));
        long span = 100_000 * S;
        EventSearch.Crossings r = cross(object(1, a), object(2, b), d, 0, span);
        List<Double> exact = new ArrayList<>();
        double rate = w1 - w2;
        for (int n = -2; n < 200; n++) {
            for (double sign : new double[] {-1, 1}) {
                double t = (sign * theta + 2 * Math.PI * n + phi) / rate;
                // angle of a minus angle of b = rate t - phi
                if (t > 0 && t <= span / 1e6) {
                    exact.add(t);
                }
            }
        }
        exact.sort(null);
        assertEquals(exact.size(), r.instants().size());
        for (int i = 0; i < exact.size(); i++) {
            assertTrue(Math.abs(r.instants().get(i) - exact.get(i) * 1e6) <= 1.5,
                    "crossing " + i);
        }
        assertEquals(EventSearch.End.COMPLETE, r.end());
    }

    @Test
    void harmonicOscillatorCrossesWhereTheCosineSquaredSays() {
        double amplitude = 1.0e4;
        double omega = 0.05;
        double offset = 3.0e3;
        double d = 8.0e3;
        Motion a = Synthetic.motion(Synthetic.oscillator(amplitude, omega, offset));
        Motion b = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        // d(t)^2 = A^2 cos^2(w t) + offset^2 crosses d^2 where |cos| = c
        double c = Math.sqrt(d * d - offset * offset) / amplitude;
        double base = Math.acos(c);
        long span = 400 * S;
        EventSearch.Crossings r = cross(object(1, a), object(2, b), d, 0, span);
        List<Double> exact = new ArrayList<>();
        for (int n = 0; n < 40; n++) {
            for (double t : new double[] {base + n * Math.PI, (n + 1) * Math.PI - base}) {
                double s = t / omega;
                if (s > 0 && s <= span / 1e6) {
                    exact.add(s);
                }
            }
        }
        exact.sort(null);
        assertEquals(exact.size(), r.instants().size());
        for (int i = 0; i < exact.size(); i++) {
            assertTrue(Math.abs(r.instants().get(i) - exact.get(i) * 1e6) <= 2.5,
                    "crossing " + i + " " + r.instants().get(i) + " vs " + exact.get(i) * 1e6);
        }
    }

    @Test
    void crossingOrbitsOfTheCoreFourPrototypeAgreeWithEvaluation() {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        EventSearch.Crossings r = cross(a, b, 2000, 0, Orbits.DAY);
        assertEquals(6, r.instants().size());
        assertEquals(EventSearch.End.COMPLETE, r.end());
        Reference.checkAgainstEvaluation(CATALOG, a.trajectory(), b.trajectory(), 2000, 0,
                Orbits.DAY, r, 3000, 50_000);
        assertTrue(r.evaluations() < 20_000, "evaluations " + r.evaluations());
    }

    @Test
    void atmosphereTopOfAnEllipseIsCrossedThirtyOneTimesADay() {
        Subject craft = Subject.object(Orbits.id(5), Orbits.s3());
        Subject earth = Subject.body(CATALOG, BodyCatalog.EARTH);
        double top = Orbits.R_EARTH + 100e3;
        EventSearch.Crossings r = cross(craft, earth, top, 0, Orbits.DAY);
        assertEquals(31, r.instants().size());
        Reference.checkAgainstEvaluation(CATALOG, craft.trajectory(), earth.trajectory(), top, 0,
                Orbits.DAY, r, 3000, 20_000);
        // The surface is never reached.
        assertEquals(0, cross(craft, earth, Orbits.R_EARTH, 0, Orbits.DAY).instants().size());
    }

    @Test
    void splittingTheSpanDoesNotChangeTheAnswer() {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        List<Long> whole = cross(a, b, 2000, 0, Orbits.DAY).instants();
        Random random = new Random(3);
        for (int parts : new int[] {1, 2, 24, 1000}) {
            for (boolean equal : new boolean[] {true, false}) {
                long[] ends = new long[parts + 1];
                for (int i = 1; i < parts; i++) {
                    ends[i] = equal ? Orbits.DAY / parts * i : random.nextLong(Orbits.DAY);
                }
                ends[parts] = Orbits.DAY;
                java.util.Arrays.sort(ends);
                List<Long> joined = new ArrayList<>();
                for (int i = 0; i < parts; i++) {
                    if (ends[i + 1] > ends[i]) {
                        EventSearch.Crossings piece = cross(a, b, 2000, ends[i], ends[i + 1]);
                        assertEquals(EventSearch.End.COMPLETE, piece.end());
                        joined.addAll(piece.instants());
                    }
                }
                assertEquals(whole, joined, parts + " parts, equal=" + equal);
            }
        }
    }

    @Test
    void spansOfOneTwoAndThreeMicrosecondsAroundACrossing() {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        long first = cross(a, b, 2000, 0, Orbits.DAY).instants().get(0);
        for (long width = 1; width <= 3; width++) {
            for (long offset = -4; offset <= 2; offset++) {
                long from = first + offset;
                EventSearch.Crossings r = cross(a, b, 2000, from, from + width);
                List<Long> expected = Reference.everyMicrosecond(CATALOG, a.trajectory(),
                        b.trajectory(), 2000, from, from + width);
                assertEquals(expected, r.instants(), "from " + from + " width " + width);
            }
        }
    }

    @Test
    void shiftingTheAnchorsMovesEveryCrossingByTheShift() {
        double mu = Orbits.MU;
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        List<Long> whole = cross(a, b, 2000, 0, Orbits.DAY).instants();
        for (long shift : new long[] {1, 3}) {
            Subject c = Subject.object(Orbits.id(1), Orbits.coast(Orbits.propagate(
                    Orbits.circular(400e3, 0, 0), mu, -30_000 - shift / 1e6), 0));
            Subject d = Subject.object(Orbits.id(2), Orbits.coast(Orbits.propagate(
                    Orbits.circular(400.3e3, 51.6, 0), mu, -30_000 - shift / 1e6), 0));
            List<Long> moved = cross(c, d, 2000, 0, Orbits.DAY).instants();
            assertEquals(whole.size(), moved.size());
            for (int i = 0; i < whole.size(); i++) {
                assertTrue(Math.abs(moved.get(i) - whole.get(i) - shift) <= 1,
                        "crossing " + i + " moved by " + (moved.get(i) - whole.get(i)));
            }
        }
    }

    /** Two craft about 1 cm apart in altitude drift across 2 km at 17 micrometres a second. */
    @Test
    void aSlowCrossingChangesSideManyTimesAndEveryChangeIsReported() {
        double r = Orbits.R_EARTH + 400e3;
        Subject a = Subject.object(Orbits.id(1),
                Orbits.coast(Orbits.circular(400e3, 30, 0), 0));
        Subject b = Subject.object(Orbits.id(2),
                Orbits.coast(Orbits.circular(400e3 + 0.01, 30, 2000.01 / r), 0));
        long span = 1_200 * S;
        // The truth near the crossing: every microsecond.
        long lo = 0;
        long hi = span;
        while (hi - lo > 1) {
            long mid = lo + (hi - lo) / 2;
            if (Reference.distance(CATALOG, a.trajectory(), b.trajectory(), mid) > 2000) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        long first = hi - 200_000;
        List<Long> truth = Reference.everyMicrosecond(CATALOG, a.trajectory(), b.trajectory(),
                2000, first, first + 400_000);
        assertTrue(truth.size() > 10, "the computed distance changes side many times: "
                + truth.size());
        List<long[]> splits = new ArrayList<>();
        splits.add(new long[] {0, span});
        for (long k = 0; k < 8; k++) {
            splits.add(new long[] {0, truth.get(0) + 1 + 23 * k, span});
        }
        // This crossing takes slightly more than the default work limit: the search says so, and
        // resuming from where it stopped gives the same list.
        List<Long> resumed = new ArrayList<>();
        long at = 0;
        int searches = 0;
        EventSearch.Crossings part;
        do {
            part = cross(a, b, 2000, at, span);
            resumed.addAll(part.instants());
            assertTrue(part.completeThrough() > at, "no progress from " + at);
            at = part.completeThrough();
        } while (part.end() == EventSearch.End.WORK_LIMIT && ++searches < 10);
        assertEquals(EventSearch.End.COMPLETE, part.end());
        assertEquals(truth, resumed);
        EventSearch roomy = new EventSearch(CATALOG, new EventSearch.Limits(10_000_000L));
        for (long[] ends : splits) {
            List<Long> joined = new ArrayList<>();
            for (int i = 0; i + 1 < ends.length; i++) {
                EventSearch.Crossings piece = roomy.crossings(a, b, 2000, ends[i], ends[i + 1]);
                assertEquals(EventSearch.End.COMPLETE, piece.end());
                joined.addAll(piece.instants());
            }
            assertEquals(truth, joined, java.util.Arrays.toString(ends));
        }
    }

    @Test
    void slowCrossingsAtThreeDistances() {
        // Straight uniform motion with the relative speeds of CORE-07 acceptance item 5.
        double[] distances = {7e6, 4e8, 1.5e11};
        double[] speeds = {1e-2, 1e-4};
        for (double distance : distances) {
            for (double speed : speeds) {
                Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
                // b moves along x through the threshold sphere at t = 50 s
                Motion b = Synthetic.motion(Synthetic.linear(
                        new Vector3(distance - 50 * speed, 0, 0), new Vector3(speed, 0, 0)));
                // Choose the threshold so that the crossing is at 50 s, to within the arithmetic.
                EventSearch big = new EventSearch(CATALOG,
                        new EventSearch.Limits(500_000_000L));
                long from = 49 * S + 999_000;
                long to = 50 * S + 1_000;
                EventSearch.Crossings r = big.crossings(object(1, a), object(2, b), distance,
                        from, to);
                List<Long> truth = Reference.everyMicrosecond(CATALOG, a, b, distance, from, to);
                assertEquals(truth, r.instants(), "distance " + distance + " speed " + speed);
                assertEquals(EventSearch.End.COMPLETE, r.end());
            }
        }
    }

    @Test
    void aStateThatGoesMissingEndsTheSearchOneBeforeTheFirstMissingInstant() {
        // Crossings of the 150 km sphere at about 8.9 s and 11.1 s.
        Motion b = Synthetic.motion(Synthetic.linear(new Vector3(-1e6, 0, 1e5),
                new Vector3(100_000, 0, 0)));
        Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        for (long failure : new long[] {10 * S + 1, 10 * S + 2, 11_000_001L, 12 * S + 3}) {
            EventSearch.Crossings r = cross(object(1, a), object(2, b.failingFrom(failure)),
                    1.5e5, 0, 40 * S);
            assertEquals(EventSearch.End.FAILURE, r.end());
            assertEquals(failure - 1, r.completeThrough());
            List<Long> expected = Reference.everyMicrosecond(CATALOG, a, b, 1.5e5, 0, failure - 1);
            assertEquals(expected, r.instants());
        }
        EventSearch.Crossings missingAtStart = cross(object(1, a),
                object(2, b.failingFrom(0)), 1.5e5, 0, 10);
        assertEquals(EventSearch.End.FAILURE, missingAtStart.end());
        assertEquals(0, missingAtStart.completeThrough());
    }

    @Test
    void aPairSittingOnTheThresholdStopsAtTheWorkLimitWithoutInventingAnInstant() {
        Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        Motion b = Synthetic.motion(Synthetic.linear(new Vector3(5000, 0, 0), Vector3.ZERO));
        EventSearch limited = new EventSearch(CATALOG, new EventSearch.Limits(10_000));
        long from = 0;
        for (int round = 0; round < 3; round++) {
            EventSearch.Crossings r = limited.crossings(object(1, a), object(2, b), 5000, from,
                    Orbits.DAY);
            assertEquals(EventSearch.End.WORK_LIMIT, r.end());
            assertTrue(r.insideAtStart());
            assertEquals(List.of(), r.instants());
            assertTrue(r.completeThrough() > from, "a retry from the end makes progress");
            assertTrue(r.evaluations() <= 10_000 + 64, "evaluations " + r.evaluations());
            from = r.completeThrough();
        }
    }

    @Test
    void subjectsThatNeverMeetCostAtMostSixtyFourEvaluationsForEachMonth() {
        Subject a = Subject.object(Orbits.id(1), Orbits.coast(Orbits.circular(400e3, 0, 0), 0));
        Subject b = Subject.object(Orbits.id(2),
                Orbits.coast(Orbits.circular(35_786e3, 0, 1.0), 0));
        long year = 365 * Orbits.DAY;
        EventSearch.Crossings r = cross(a, b, 1000, 0, year);
        assertEquals(List.of(), r.instants());
        long months = 2 * (year / (30 * Orbits.DAY) + 1);
        assertTrue(r.evaluations() <= 64 * months, "evaluations " + r.evaluations());
        assertEquals(year, r.completeThrough());
    }

    @Test
    void anEventExactlyOnASegmentBoundaryIsFoundOnceWhateverTheSpan() {
        // b crosses the threshold sphere exactly where its segment begins.
        Motion a = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        Motion b = Synthetic.motion(Synthetic.linear(new Vector3(-3000, 4000, 0),
                new Vector3(100, 0, 0)));
        // d = 5000 at t = 0 and decreasing: inside for t in (0, 60 s)
        List<Long> truth = Reference.everyMicrosecond(CATALOG, a, b.splitAt(), 4000, 0, 120 * S);
        for (long boundary : new long[] {truth.get(0), truth.get(0) - 1, truth.get(0) + 1}) {
            Motion split = b.splitAt(boundary);
            EventSearch.Crossings r = cross(object(1, a), object(2, split), 4000, 0, 120 * S);
            assertEquals(truth, r.instants(), "boundary " + boundary);
            for (long from : new long[] {boundary - 1, boundary, boundary + 1}) {
                EventSearch.Crossings part = cross(object(1, a), object(2, split), 4000, from,
                        120 * S);
                assertEquals(truth.stream().filter(t -> t > from).toList(), part.instants());
            }
        }
    }

    @Test
    void anEarthCraftThatReachesTheMoonIsFoundAtTheSurface() {
        long arrival = 432_000 * S;
        long span = 864_000 * S;
        Subject craft = Subject.object(Orbits.id(9), toTheMoon(0, arrival));
        Subject moon = Subject.body(CATALOG, BodyCatalog.MOON);
        double surface = CATALOG.body(BodyCatalog.MOON).radius() + 5;
        EventSearch.Crossings r = cross(craft, moon, surface, 0, span);
        assertEquals(2, r.instants().size());
        Reference.checkAgainstEvaluation(CATALOG, craft.trajectory(), moon.trajectory(), surface,
                0, span, r, 3000, S);
    }

    @Test
    void aLunarOrbitAndAnEarthOrbitCrossARange() {
        long arrival = 432_000 * S;
        long span = 864_000 * S;
        double muMoon = CATALOG.body(BodyCatalog.MOON).mu();
        double low = CATALOG.body(BodyCatalog.MOON).radius() + 100e3;
        spacemod.trajectory.KeplerCoast lunar = new spacemod.trajectory.KeplerCoast(CATALOG,
                new spacemod.frames.AstroState(BodyCatalog.MOON, 0,
                        new spacemod.orbit.StateVector(new Vector3(low, 0, 0),
                                new Vector3(0, Math.sqrt(muMoon / low), 0))), false);
        Subject a = Subject.object(Orbits.id(1), lunar);
        Subject b = Subject.object(Orbits.id(2), toTheMoon(5_000e3, arrival));
        EventSearch.Crossings r = cross(a, b, 8_000e3, 0, span);
        assertTrue(r.instants().size() >= 2, "instants " + r.instants());
        Reference.checkAgainstEvaluation(CATALOG, a.trajectory(), b.trajectory(), 8_000e3, 0, span,
                r, 3000, S);
    }

    /** BODY-03 R5: the Moon's rails against an Earth craft, at a distance only just reached. */
    @Test
    void theMoonsRailsAndCentreAreOnlyJustReached() {
        long arrival = 432_000 * S;
        long span = 864_000 * S;
        Subject craft = Subject.object(Orbits.id(9), toTheMoon(5_000e3, arrival));
        Subject rails = Subject.object(Orbits.id(8),
                spacemod.trajectory.BodyTrajectories.of(CATALOG, BodyCatalog.MOON));
        // The rails' state is about the Earth, as the craft's is; the centre's is about the Moon.
        for (Subject moon : List.of(rails, Subject.body(CATALOG, BodyCatalog.MOON))) {
            long closest = SEARCH.extremum(craft, moon, true, 0, span, 1e-3).event()
                    .orElseThrow().instant();
            double threshold = Reference.distance(
                    CATALOG, craft.trajectory(), moon.trajectory(), closest) + 0.5;
            EventSearch.Crossings r = cross(craft, moon, threshold, 0, span);
            assertEquals(2, r.instants().size(), "instants " + r.instants());
            Reference.checkAgainstEvaluation(CATALOG, craft.trajectory(), moon.trajectory(),
                    threshold, 0, span, r, 3000, S);
        }
    }

    @Test
    void severalThreadsSearchingSharedTrajectoriesGetTheSameAnswer() throws Exception {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        Subject craft = Subject.object(Orbits.id(3), Orbits.s3());
        Subject earth = Subject.body(CATALOG, BodyCatalog.EARTH);
        List<Long> expectedPair = cross(a, b, 2000, 0, Orbits.DAY).instants();
        List<Long> expectedTop = cross(craft, earth, Orbits.R_EARTH + 100e3, 0, Orbits.DAY)
                .instants();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors
                .newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<Boolean>> results = new ArrayList<>();
            for (int k = 0; k < 16; k++) {
                results.add(pool.submit(() -> cross(a, b, 2000, 0, Orbits.DAY).instants()
                                .equals(expectedPair)
                        && cross(craft, earth, Orbits.R_EARTH + 100e3, 0, Orbits.DAY).instants()
                                .equals(expectedTop)));
            }
            for (java.util.concurrent.Future<Boolean> r : results) {
                assertTrue(r.get());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** A craft about Earth whose apogee, at {@code arrival}, is at the Moon's position plus an offset. */
    static spacemod.trajectory.KeplerCoast toTheMoon(double offset, long arrival) {
        double mu = Orbits.MU;
        spacemod.orbit.StateVector moon = CATALOG.state(BodyCatalog.MOON, arrival);
        Vector3 pole = moon.position().cross(moon.velocity());
        Vector3 aim = moon.position().plus(pole.scale(offset / pole.norm()));
        double ra = aim.norm();
        double a = (7_000e3 + ra) / 2;
        Vector3 along = pole.cross(aim);
        spacemod.orbit.StateVector apogee = new spacemod.orbit.StateVector(aim,
                along.scale(Math.sqrt(mu * (2 / ra - 1 / a)) / along.norm()));
        return Orbits.coast(Orbits.propagate(apogee, mu, -arrival / 1e6), 0);
    }
}
