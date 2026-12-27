package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.bodies.BodyCatalog;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance criterion 5 (R6): the segment, bounds, apsides, crossings and the schedule, far from the anchor. */
@Timeout(1800)
class TrajectoryTest {
    private static final double EPS = 0x1p-53;
    private static final long S = 1_000_000L;
    private static final double AIR = Paths.radius(1) + Paths.CATALOG.body(BodyCatalog.EARTH).atmosphereLimit();

    /** A year; less only when the suite is tried out on its slow stand-in with little effort. */
    private static final double SHARE = System.getProperty("core14.standin") == null ? 1
        : Math.min(1, Double.parseDouble(System.getProperty("core14.effort", "1")));
    private static final long A_YEAR = (long) (SHARE * Paths.YEAR);

    private static KeplerCoast coast(int body, long from, double[] s) {
        return new KeplerCoast(Paths.CATALOG, Paths.anchor(Paths.BODIES[body], from, s), false);
    }

    private static double[] position(KeplerCoast c, long t) {
        return c.at(t) instanceof TrajectoryResult.Success s ? Paths.six(s.state().state()) : null;
    }

    @Test
    void oneSegmentFromTheAnchorOn() {
        double[][] states = {{7e6, 0, 0, 0, 7546, 100}, {7e6, 0, 0, 0, 12_000, 0}, {7e6, 0, 0, -100, 0.001, 0},
            {7e6, 0, 0, 0, 0, 0}};
        for (double[] s : states) {
            for (long from : new long[] {0, 5, Paths.LIMIT}) {
                KeplerCoast c = coast(1, from, s);
                Segment expected = new Segment(from, Long.MAX_VALUE, BodyCatalog.EARTH, Paths.mu(1), KeplerCoast.MODEL,
                    true, Segment.Cause.ANCHOR);
                for (long t : new long[] {from, from + 1, from + Paths.HOP - 1, from + Paths.HOP, from + Paths.HOP + 1,
                    from + 1000 * Paths.YEAR, Long.MAX_VALUE - 1}) {
                    assertEquals(expected, c.segment(t), "at " + t);
                }
            }
        }
    }

    // Bounds

    @ParameterizedTest
    @EnumSource(Paths.Family.class)
    void bounds(Paths.Family family) {
        var bad = new Checks.Failures();
        long[] counts = new long[2];
        IntStream.range(0, Paths.count(2500)).parallel().forEach(i -> {
            Random g = Paths.rng("bounds " + family, i);
            int body = i % 3;
            Orbit o = Paths.draw(g, body, family);
            if (o == null) {
                return;
            }
            long start = i % 4 == 0 ? (long) (g.nextDouble() * (1L << 60)) : 0;
            KeplerCoast c = coast(body, start, o.s);
            for (int k = 0; k < 8; k++) {
                // From 1 us to 100,000 years, starting anywhere up to the clock limit.
                long width = (long) Math.max(1, Paths.log(g, 1, 100_000.0 * Paths.YEAR));
                long from = k == 0 ? 0 : Math.abs(Paths.elapsed(g, o));
                if (k % 3 == 1) {
                    from -= Math.min(from, width / 2);
                }
                width = Math.min(width, Paths.LIMIT - from);
                int smooth = interval(o, body, c, start, from, from + width, g, bad);
                synchronized (counts) {
                    counts[0]++;
                    counts[1] += smooth;
                }
            }
        });
        bad.check("R6 bounds, " + family.text);
        assertTrue(counts[0] > Paths.count(5000) && counts[1] > Paths.count(1000),
            "suite defect: " + counts[0] + ", smooth " + counts[1]);
    }

    /** One interval, in microseconds from the anchor; 1 if it lies in the smooth range. */
    private static int interval(Orbit o, int body, KeplerCoast c, long start, long from, long to, Random g,
            Checks.Failures bad) {
        String where = " on [" + from + ", " + to + "] us from " + start + ": " + Paths.describe(o);
        Optional<Bound> maybe = c.bound(start + from, start + to);
        double[] a = position(c, start + from);
        double[] b = position(c, start + to);
        if (a == null || b == null) {
            if (maybe.isPresent()) {
                bad.add("a bound without a state at an end" + where);
            }
            return 0;
        }
        if (maybe.isEmpty()) {
            bad.add("no bound" + where);
            return 0;
        }
        Bound bound = maybe.get();
        Orbit.State first = o.at(BigInteger.valueOf(from));
        Orbit.State last = o.at(BigInteger.valueOf(to));
        Big least = first.distance().compareTo(last.distance()) < 0 ? first.distance() : last.distance();
        Big lo = Orbit.seconds(BigInteger.valueOf(from));
        Big hi = Orbit.seconds(BigInteger.valueOf(to));
        Big passage = o.periapsis(0);
        if (o.period != null) {
            passage = passage.add(o.period.mul(Big.of(lo.sub(passage).div(o.period).rint())));
            if (passage.compareTo(lo) < 0) {
                passage = passage.add(o.period);
            }
        }
        boolean through = passage.compareTo(lo) >= 0 && passage.compareTo(hi) <= 0;
        if (through) {
            least = o.q;
        }
        Big most = o.period != null ? o.apoapsis() : first.distance().max(last.distance());
        if (!(bound.minDistance() >= (1 - 1e-8) * least.value())) {
            bad.add("minDistance " + bound.minDistance() + ", smallest distance " + least + where);
        }
        if (!(bound.maxDistance() <= (1 + 1e-8) * most.value())) {
            bad.add("maxDistance " + bound.maxDistance() + ", largest " + most + where);
        }
        if (bound.otherAcceleration() != 0 || !(bound.error() >= 0) || !(bound.minDistance() > 0)
                || !(bound.error() <= 4096 * EPS * bound.maxDistance())) {
            bad.add(bound + where);
        }
        // B1 at random instants, at the ends, and where the distance is smallest and largest.
        long width = to - from;
        List<Long> ts = new ArrayList<>(List.of(from, to, from + 1, to - 1, from + width / 2));
        for (int k = 0; k < 12; k++) {
            ts.add(from + (long) (g.nextDouble() * width));
        }
        List<Big> extremes = new ArrayList<>();
        if (through) {
            extremes.add(passage);
        }
        if (o.period != null) {
            Big top = passage.sub(o.period.shift(-1));
            extremes.add(top.compareTo(lo) >= 0 ? top : top.add(o.period));
        }
        for (Big x : extremes) {
            if (x.compareTo(lo) >= 0 && x.compareTo(hi) <= 0) {
                long at = x.mul(1_000_000).rint().longValueExact();
                for (long d = -2; d <= 2; d++) {
                    ts.add(at + d);
                }
            }
        }
        boolean smooth = least.value() >= Paths.radius(body) / 2;
        List<double[]> states = new ArrayList<>();
        List<Long> used = new ArrayList<>();
        for (long t : ts) {
            double[] x = t < from || t > to ? null : position(c, start + t);
            if (x == null) {
                continue;
            }
            double r = c.at(start + t) instanceof TrajectoryResult.Success s ? s.state().state().position().norm() : 0;
            if (!(r >= bound.minDistance() && r <= bound.maxDistance())) {
                bad.add("B1: |p| = " + r + " at " + t + " outside " + bound + where);
            }
            states.add(x);
            used.add(t);
            if (smooth && t > from && t < to) {
                double[] p = position(c, start + t - 1);
                double[] q = position(c, start + t + 1);
                double[] d = new double[3];
                for (int j = 0; p != null && q != null && j < 3; j++) {
                    d[j] = (q[j] - x[j]) - (x[j] - p[j]);
                }
                if (!(SmoothnessTest.norm(d[0], d[1], d[2]) <= bound.error())) {
                    bad.add("R3.4: second difference " + SmoothnessTest.norm(d[0], d[1], d[2]) + " at " + t + " above "
                        + bound + where);
                }
            }
        }
        if (!smooth) {
            return 0;
        }
        Big half = o.bmu.div(Big.of(bound.minDistance()).sq()).shift(-1);
        for (int k = 0; k < states.size(); k++) {
            int j = g.nextInt(states.size());
            Big tau = Orbit.seconds(BigInteger.valueOf(used.get(k) - used.get(j)));
            Big[] d = new Big[3];
            for (int m = 0; m < 3; m++) {
                d[m] = Big.of(states.get(k)[m]).sub(Big.of(states.get(j)[m])).sub(Big.of(states.get(j)[m + 3]).mul(tau));
            }
            if (Orbit.norm(d).sub(half.mul(tau.sq())).sub(Big.of(bound.error())).signum() > 0) {
                bad.add("B2 from " + used.get(j) + " to " + used.get(k) + where);
            }
        }
        return 1;
    }

    // Apsides

    /** R1's 1 ms, and a microsecond because instants are whole ones. In seconds. */
    private static final Big ALLOWANCE = Orbit.seconds(BigInteger.valueOf(1001));

    /** {@code optional}: due so soon after the path comes too close that R1 lets a state exist there or not. */
    private record Apsis(EventKind kind, Big micros, Big distance, boolean optional) {}

    /**
     * The apsides with exact times in [from, to] and a state, in microseconds from the anchor. The
     * failure starts within 1 ms of the instant the path comes too close (R1), so for that long an
     * apsis may have a state; if it has one, reporting it is right.
     */
    private static List<Apsis> apsides(Orbit o, long from, long to) {
        List<Apsis> out = new ArrayList<>();
        Big close = o.tooClose(1);
        Big end = Orbit.seconds(BigInteger.valueOf(to));
        Big start = Orbit.seconds(BigInteger.valueOf(from));
        if (close != null && close.add(ALLOWANCE).compareTo(end) < 0) {
            end = close.add(ALLOWANCE);
        }
        if (o.period == null) {
            Big t = o.periapsis(0);
            if (t.compareTo(start) >= 0 && t.compareTo(end) <= 0) {
                out.add(new Apsis(EventKind.PERIAPSIS, t.mul(1_000_000), o.q, close != null && t.compareTo(close) >= 0));
            }
            return out;
        }
        Big half = o.period.shift(-1);
        long k = start.sub(o.periapsis(0)).div(half).rint().longValueExact() - 2;
        for (Big t = o.periapsis(0).add(half.mul(k)); t.compareTo(end) <= 0; t = t.add(half), k++) {
            if (t.compareTo(start) >= 0) {
                boolean low = Math.floorMod(k, 2) == 0;
                out.add(new Apsis(low ? EventKind.PERIAPSIS : EventKind.APOAPSIS, t.mul(1_000_000), low ? o.q : o.apoapsis(),
                    close != null && t.compareTo(close) >= 0));
            }
        }
        return out;
    }

    /** {@code (from, to]} in microseconds from the anchor. Returns the number of apsides matched. */
    private static int check(Orbit o, int body, long start, long from, long to, Checks.Failures bad) {
        String where = " in (" + from + ", " + to + "] us from " + start + ": " + Paths.describe(o);
        KeplerCoast c = coast(body, start, o.s);
        List<Event> got = new EventSearch(Paths.CATALOG).apsides(new Subject("object", c, 3), start + from, start + to);
        List<Apsis> expected = o.e.value() < 1e-3 ? List.of() : apsides(o, Math.max(0, from - 20), Math.min(to, Long.MAX_VALUE - 20) + 20);
        int i = 0;
        int matched = 0;
        long previous = Long.MIN_VALUE;
        for (Event e : got) {
            long t = e.instant() - start;
            if (t <= from || t > to || t < previous) {
                bad.add("apsis at " + t + " out of order or outside the span" + where);
            }
            previous = t;
            while (i < expected.size() && Big.of(t).sub(expected.get(i).micros).value() > 10) {
                missing(expected.get(i++), from, to, bad, where);
            }
            if (i == expected.size() || Big.of(t).sub(expected.get(i).micros).value() < -10 || expected.get(i).kind != e.kind()) {
                bad.add("unexpected " + e.kind() + " at " + t + where);
                continue;
            }
            Apsis a = expected.get(i++);
            matched++;
            if (!(Math.abs(e.value() / a.distance.value() - 1) <= 1e-9)) {
                bad.add("value " + e.value() + ", exact " + a.distance + where);
            }
            if (position(c, e.instant()) == null) {
                bad.add("an apsis without a state at " + t + where);
            }
        }
        while (i < expected.size()) {
            missing(expected.get(i++), from, to, bad, where);
        }
        return matched;
    }

    private static void missing(Apsis a, long from, long to, Checks.Failures bad, String where) {
        if (a.optional) {
            return;
        }
        // Within 10 us of an end the event may fall on either side of it.
        if (Big.of(from).add(Big.of(10)).compareTo(a.micros) < 0 && a.micros.compareTo(Big.of(to).sub(Big.of(10))) < 0) {
            bad.add("missing " + a.kind + " at " + a.micros + where);
        }
    }

    @ParameterizedTest
    @EnumSource(Paths.Family.class)
    void apsidesFarFromTheAnchor(Paths.Family family) {
        var bad = new Checks.Failures();
        int matched = IntStream.range(0, Paths.count(1500)).parallel().map(i -> {
            Random g = Paths.rng("apsides " + family, i);
            int body = i % 3;
            Orbit o = Paths.draw(g, body, family);
            if (o == null || Math.abs(o.e.value() / 1e-3 - 1) < 1e-9) {
                return 0;
            }
            long start = i % 4 == 0 ? (long) (g.nextDouble() * (1L << 60)) : 0;
            double half = o.period == null ? 0 : o.period.value() * 0.5e6;
            int n = 0;
            for (long far : new long[] {0, Paths.YEAR, 1000 * Paths.YEAR, 100_000 * Paths.YEAR, Paths.LIMIT}) {
                // Thirty or so apsides of a closed path; for an open one, up to and past its passage.
                double span = o.period == null ? Paths.log(g, 1, Paths.LIMIT) : Math.min(half * (1 + 30 * g.nextDouble()), Paths.LIMIT);
                long from = Math.max(0, far - (long) (g.nextDouble() * span));
                long to = from + Math.min(Paths.LIMIT - from, (long) span);
                if (o.period == null && far == 0) {
                    to = Paths.LIMIT;
                }
                n += check(o, body, start, from, to, bad);
            }
            return n;
        }).sum();
        bad.check("R6 apsides, " + family.text);
        assertTrue(family == Paths.Family.CIRCULAR || matched > Paths.count(200), "suite defect: " + matched);
    }

    /** A lunar-distance orbit for 1,000 years in one call, and the same span in pieces. */
    @Test
    void everyApsisOnceOverAThousandYears() {
        var bad = new Checks.Failures();
        double[] s = Paths.state(Paths.rng("lunar distance", 0), Paths.mu(1), 3.8e8, 3.5e8, 0.9, 1);
        Orbit o = new Orbit(s, Paths.mu(1));
        long to = 1000 * Paths.YEAR;
        int n = check(o, 1, 0, 0, to, bad);
        bad.check("R6 apsides over 1,000 years");
        assertTrue(n > 20_000, "suite defect: " + n);
        Subject object = new Subject("object", coast(1, 0, s), 0);
        var search = new EventSearch(Paths.CATALOG);
        List<Event> whole = search.apsides(object, 0, to);
        List<Event> parts = new ArrayList<>();
        long at = 0;
        // Cuts at an apsis, just before and just after it, and anywhere.
        for (long cut : new long[] {Paths.HOP, whole.get(5).instant() - 1, whole.get(5).instant(),
            whole.get(6).instant() + 1, 500 * Paths.YEAR, to}) {
            parts.addAll(search.apsides(object, at, cut));
            at = cut;
        }
        assertEquals(whole.stream().map(Event::instant).toList(), parts.stream().map(Event::instant).toList());
    }

    /** The eccentricity threshold, and a fall that ends before its periapsis. */
    @Test
    void noApsisBelowTheThresholdOrAfterTheStatesEnd() {
        var search = new EventSearch(Paths.CATALOG);
        Random g = Paths.rng("threshold", 0);
        for (double e : new double[] {0, 1e-9, 5e-4, 9.99999e-4, 1.000001e-3, 1.1e-3}) {
            double[] s = Paths.state(g, Paths.mu(1), 9e6, 9e6 / (1 + 0.5 * e), 1 - e, 1);
            Orbit o = new Orbit(s, Paths.mu(1));
            var object = new Subject("object", coast(1, 0, s), 0);
            boolean some = o.e.value() >= 1e-3;
            assertEquals(e > 1e-3, some, "suite defect");
            assertEquals(some, !search.apsides(object, 1000 * Paths.YEAR, 1000 * Paths.YEAR + Paths.DAY).isEmpty(), "e " + e);
        }
        for (int i = 0; i < 50; i++) {
            double r = Paths.log(g, 1e8, 1e9);
            double[] s = Paths.state(g, Paths.mu(1), r, r * 1e-7, 1e-7 * (0.5 + g.nextDouble()), 1);    // rises, then falls
            Orbit o = new Orbit(s, Paths.mu(1));
            var c = coast(1, 0, s);
            long fails = o.tooClose(1).mul(1_000_000).rint().longValueExact();
            var events = search.apsides(new Subject("object", c, 0), 0, Paths.LIMIT);
            // The periapsis is due within 1 ms of the failure, so it may still have a state (R1).
            assertEquals(EventKind.APOAPSIS, events.get(0).kind(), "falls at " + fails);
            assertTrue(events.size() == 1 || events.size() == 2 && events.get(1).kind() == EventKind.PERIAPSIS
                && position(c, events.get(1).instant()) != null, "falls at " + fails + ": " + events);
            assertEquals(List.of(), search.apsides(new Subject("object", c, 0), fails + 2000, Paths.LIMIT));
        }
    }

    // Crossings and the schedule

    private record Crossing(Big micros, boolean in, double tolerance) {}

    /** Exact atmosphere crossings in (from, to], microseconds from the anchor. */
    private static List<Crossing> air(Orbit o, long from, long to) {
        List<Crossing> out = new ArrayList<>();
        Big reach = o.reach(Big.of(AIR));
        Big start = Orbit.seconds(BigInteger.valueOf(from));
        Big end = Orbit.seconds(BigInteger.valueOf(to));
        // R2's position limit over the radial speed, both generous.
        double radial = Math.sqrt(o.mu * (2 / AIR - o.alpha.value()) - o.mu * o.p.value() / (AIR * AIR));
        double tolerance = 2 + 1.1e4 / radial;
        long k = start.sub(o.periapsis(0)).div(o.period).rint().longValueExact() - 2;
        for (Big t = o.periapsis(0).add(o.period.mul(k)); t.sub(reach).compareTo(end) <= 0; t = t.add(o.period)) {
            for (int side = -1; side <= 1; side += 2) {
                Big x = t.add(reach.mul(side));
                if (x.compareTo(start) > 0 && x.compareTo(end) <= 0) {
                    out.add(new Crossing(x.mul(1_000_000), side < 0, tolerance));
                }
            }
        }
        return out;
    }

    /** Through the top of the atmosphere: periapsis 60 to 95 km up. */
    private static double[] grazing(Random g, double apoapsis) {
        double q = Paths.radius(1) + 60_000 + 35_000 * g.nextDouble();
        double e = (apoapsis - q) / (apoapsis + q);
        double r = q + (apoapsis - q) * (0.2 + 0.7 * g.nextDouble());
        return Paths.state(g, Paths.mu(1), r, q, 1 - e, g.nextBoolean() ? 1 : -1);
    }

    private static void match(List<Crossing> expected, List<Long> got, String where) {
        assertEquals(expected.size(), got.size(), "number of crossings " + where);
        for (int i = 0; i < got.size(); i++) {
            double late = Big.of(got.get(i)).sub(expected.get(i).micros).value();
            // The event is the first whole microsecond on the new side.
            assertTrue(late >= -expected.get(i).tolerance && late <= 1 + expected.get(i).tolerance,
                "crossing " + late + " us from the exact time " + expected.get(i).micros + " " + where);
        }
    }

    static Stream<Long> distances() {
        return Stream.of(0L, Paths.YEAR, 1000 * Paths.YEAR, 100_000 * Paths.YEAR, Paths.LIMIT - 2 * Paths.DAY);
    }

    @ParameterizedTest
    @MethodSource("distances")
    void atmosphereCrossingsAtTheirExactTimes(long far) {
        Random g = Paths.rng("atmosphere", far);
        var search = new EventSearch(Paths.CATALOG);
        Subject earth = Subject.body(Paths.CATALOG, BodyCatalog.EARTH);
        for (int i = 0; i < 25; i++) {
            double[] s = grazing(g, Paths.log(g, 7e6, 4e8));
            Orbit o = new Orbit(s, Paths.mu(1));
            var c = coast(1, 0, s);
            Subject object = new Subject("object", c, 0);
            long to = far + Math.min(2 * Paths.DAY, (long) (o.period.value() * 3e6));
            to = Math.min(to, Paths.LIMIT);
            String where = "from " + far + ": " + Paths.describe(o);
            var got = search.crossings(object, earth, AIR, far, to);
            assertEquals(EventSearch.End.COMPLETE, got.end(), where);
            assertEquals(to, got.completeThrough());
            match(air(o, far, to), got.instants(), where);
            for (long t : got.instants()) {         // the change of side is where it says, to the microsecond
                double now = norm(c, t);
                double before = norm(c, t - 1);
                assertTrue((now <= AIR) != (before <= AIR), "no change of side at " + t + " " + where);
            }
            long mid = far + (to - far) / 3 + 1;
            List<Long> parts = new ArrayList<>(search.crossings(object, earth, AIR, far, mid).instants());
            parts.addAll(search.crossings(object, earth, AIR, mid, to).instants());
            assertEquals(got.instants(), parts, "R5.5 " + where);
        }
    }

    private static double norm(KeplerCoast c, long t) {
        return ((TrajectoryResult.Success) c.at(t)).state().state().position().norm();
    }

    /** One call over a year, a thousand years out, and its nearest and farthest points. */
    @Test
    void aYearLongSearch() {
        Random g = Paths.rng("year", 0);
        double[] s = grazing(g, 9e6);
        Orbit o = new Orbit(s, Paths.mu(1));
        var search = new EventSearch(Paths.CATALOG, new EventSearch.Limits(100_000_000L));
        Subject object = new Subject("object", coast(1, 0, s), 0);
        Subject earth = Subject.body(Paths.CATALOG, BodyCatalog.EARTH);
        long from = 1000 * Paths.YEAR;
        long to = from + A_YEAR;
        var got = search.crossings(object, earth, AIR, from, to);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        List<Crossing> exact = air(o, from, to);
        assertTrue(exact.size() > SHARE * 8000, "suite defect: " + exact.size());
        match(exact, got.instants(), "over a year");
        for (boolean nearest : new boolean[] {true, false}) {
            var e = search.extremum(object, earth, nearest, from, from + (long) (SHARE * 10 * Paths.DAY), 1);
            double best = (nearest ? o.q : o.apoapsis()).value();
            assertEquals(EventSearch.End.COMPLETE, e.end());
            // The nearest whole microsecond is within a millimetre of the extremum itself.
            assertEquals(best, e.event().orElseThrow().value(), e.effectiveTolerance() + 0.03);
            assertTrue(e.effectiveTolerance() <= 1.01, "margin " + e.effectiveTolerance());
        }
    }

    /**
     * CORE-07 R5.6: nothing near the threshold, so at most 64 evaluations for each subject's one
     * segment. It speaks of the shells of the two subjects, which are about one centre here; the
     * number for the Moon, whose centre is about another, is only reported.
     */
    @Test
    void shellsThatNeverMeetCostNothing() {
        var search = new EventSearch(Paths.CATALOG, new EventSearch.Limits(20_000));
        double[] s = {4.2e7, 0, 0, 0, 3074, 10};
        Subject object = new Subject("object", coast(1, 0, s), 0);
        var text = new StringBuilder();
        for (long to : new long[] {Paths.HOP, Paths.YEAR, 100_000 * Paths.YEAR, Paths.LIMIT}) {
            var got = search.crossings(object, Subject.body(Paths.CATALOG, BodyCatalog.EARTH), Paths.radius(1), 0, to);
            assertEquals(EventSearch.End.COMPLETE, got.end());
            assertEquals(List.of(), got.instants());
            assertTrue(got.evaluations() <= 128, got.evaluations() + " evaluations to " + to);
            var moon = search.crossings(object, Subject.body(Paths.CATALOG, BodyCatalog.MOON), Paths.radius(2), 0, to);
            assertEquals(List.of(), moon.instants());
            text.append("to " + to + " us: " + got.evaluations() + " evaluations about the Earth; against the Moon "
                + moon.evaluations() + ", " + moon.end() + " through " + moon.completeThrough() + "\n");
        }
        Checks.report("evaluations.txt", text.toString());
    }

    /** A year of the schedule, from the anchor and 1,000 years out, in one step and in steps of days. */
    @Test
    void aYearLongSchedule() {
        Random g = Paths.rng("schedule", 0);
        double[] s = grazing(g, 6e7);
        Orbit o = new Orbit(s, Paths.mu(1));
        for (long from : new long[] {0, 1000 * Paths.YEAR, Paths.LIMIT - A_YEAR}) {
            long to = from + A_YEAR;
            List<Event> once = run(s, from, to, A_YEAR);
            List<Event> daily = run(s, from, to, Paths.DAY + 1);
            assertEquals(ids(once), ids(daily), "R10.5 from " + from);
            List<Event> crossings = once.stream().filter(e -> e.kind() == EventKind.ATMOSPHERE_ENTRY
                || e.kind() == EventKind.ATMOSPHERE_EXIT).filter(e -> !e.initial()).toList();
            List<Crossing> exact = air(o, from, to);
            assertTrue(exact.size() > SHARE * 500, "suite defect: " + exact.size());
            match(exact, crossings.stream().map(Event::instant).toList(), "scheduled from " + from);
            for (int i = 0; i < exact.size(); i++) {
                assertEquals(exact.get(i).in, crossings.get(i).kind() == EventKind.ATMOSPHERE_ENTRY);
            }
            List<Event> turns = once.stream().filter(e -> e.kind() == EventKind.PERIAPSIS
                || e.kind() == EventKind.APOAPSIS).toList();
            List<Apsis> apsides = apsides(o, from, to);
            assertEquals(apsides.size(), turns.size(), "apsides scheduled from " + from);
            for (int i = 0; i < turns.size(); i++) {
                assertEquals(apsides.get(i).kind, turns.get(i).kind());
                assertTrue(Big.of(turns.get(i).instant()).sub(apsides.get(i).micros).abs().value() <= 10, "apsis time");
            }
            assertEquals(once.size(), crossings.size() + turns.size()
                + once.stream().filter(Event::initial).count(), "nothing else happens: " + ids(once).subList(0, 5));
        }
    }

    private static List<Object> ids(List<Event> events) {
        return events.stream().<Object>map(e -> List.of(e.kind(), e.instant(), e.subjects(), e.initial())).toList();
    }

    private static List<Event> run(double[] s, long from, long to, long step) {
        UniverseClock clock = UniverseClock.ofMicros(from);
        var schedule = new EventSchedule(Paths.CATALOG, clock, EventSchedule.Settings.defaults());
        UUID id = new UUID(1, 2);
        schedule.add(id, new EventSchedule.Registration(coast(1, 0, s), 5));
        assertEquals(Long.MAX_VALUE, schedule.predictableUntil(id), "R9: a supported coast is predictable");
        List<Event> out = new ArrayList<>();
        while (clock.micros() < to) {
            long target = Math.min(to, clock.micros() + step);
            do {
                out.addAll(schedule.advance(target).events());
            } while (clock.micros() < target);
        }
        assertEquals(to, clock.micros());
        assertFalse(out.stream().anyMatch(e -> e.kind() == EventKind.SEARCH_LIMIT || e.kind() == EventKind.PREDICTION_END));
        return out;
    }

    /** Two craft about a common body, years out: the same crossings as one microsecond at a time. */
    @Test
    void twoCraftAThousandYearsOut() {
        var search = new EventSearch(Paths.CATALOG);
        double[] a = {7e6, 0, 0, 0, Math.sqrt(Paths.mu(1) / 7e6), 0};
        double[] b = {7.0003e6, 0, 0, 0, 0.6 * Math.sqrt(Paths.mu(1) / 7.0003e6), 0.8 * Math.sqrt(Paths.mu(1) / 7.0003e6)};
        KeplerCoast ca = coast(1, 0, a);
        KeplerCoast cb = coast(1, 0, b);
        Subject sa = new Subject("a", ca, 0);
        Subject sb = new Subject("b", cb, 0);
        for (long from : new long[] {0, 1000 * Paths.YEAR, 100_000 * Paths.YEAR}) {
            long to = from + 6 * 3600 * S;
            var nearest = search.extremum(sa, sb, true, from, to, 0.5).event().orElseThrow();
            double threshold = nearest.value() + 5000;
            var got = search.crossings(sa, sb, threshold, from, to);
            assertEquals(EventSearch.End.COMPLETE, got.end());
            assertFalse(got.instants().isEmpty(), "suite defect");
            for (long t : got.instants()) {
                List<Long> each = new ArrayList<>();
                boolean inside = apart(ca, cb, t - 300) <= threshold;
                for (long x = t - 299; x <= t + 300; x++) {
                    boolean now = apart(ca, cb, x) <= threshold;
                    if (now != inside) {
                        each.add(x);
                    }
                    inside = now;
                }
                assertEquals(each, got.instants().stream().filter(x -> x > t - 300 && x <= t + 300).toList());
            }
        }
    }

    private static double apart(KeplerCoast a, KeplerCoast b, long t) {
        var x = ((TrajectoryResult.Success) a.at(t)).state().state().position();
        var y = ((TrajectoryResult.Success) b.at(t)).state().state().position();
        return x.minus(y).norm();
    }
}
