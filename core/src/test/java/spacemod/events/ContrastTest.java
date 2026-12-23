package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.Synthetic.Motion;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Bound;
import spacemod.trajectory.Trajectory;

/**
 * The failure modes that CORE-04 §5 and §10 name, each as a small naive implementation written
 * here that gets a case wrong which the real search gets right.
 */
class ContrastTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);
    private static final long S = Orbits.S;

    /** Sampling once a second: a side change is whatever differs between two samples. */
    @Test
    void samplingOnceASecondMissesShortPasses() {
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        List<Long> real = SEARCH.crossings(a, b, 2000, 0, Orbits.DAY).instants();
        assertEquals(6, real.size());
        List<Long> naive = new ArrayList<>();
        boolean inside = Reference.distance(CATALOG, a.trajectory(), b.trajectory(), 0) <= 2000;
        for (long t = S; t <= Orbits.DAY; t += S) {
            boolean now = Reference.distance(CATALOG, a.trajectory(), b.trajectory(), t) <= 2000;
            if (now != inside) {
                naive.add(t);
            }
            inside = now;
        }
        // The passes at 27,227 s and 32,772 s last 0.45 s: one second steps skip some of them.
        assertTrue(naive.size() < real.size(),
                "sampling found " + naive.size() + " of " + real.size());
    }

    /** A trajectory whose shells are exact (the radius itself) and whose error is declared 0. */
    private record ExactShell(Motion inner, double radius) implements Trajectory {
        public long start() {
            return inner.start();
        }

        public spacemod.trajectory.Segment segment(long t) {
            return inner.segment(t);
        }

        public spacemod.trajectory.TrajectoryResult at(long t) {
            return inner.at(t);
        }

        public Optional<Bound> bound(long from, long to) {
            return Optional.of(new Bound(radius, radius, 1e-3 * 1e-3 * radius, 0.0));
        }
    }

    /** Exclusion with no margin: an interval whose shells are farther than the threshold is out. */
    private static void walkNoMargin(Trajectory a, Trajectory b, double threshold, long lo, long hi,
            List<Long> out) {
        Bound ba = a.bound(lo, hi).orElseThrow();
        Bound bb = b.bound(lo, hi).orElseThrow();
        double gap = Math.max(ba.minDistance() - bb.maxDistance(), bb.minDistance() - ba.maxDistance());
        if (hi - lo > 1 && gap > threshold) {
            return;
        }
        if (hi - lo <= 1) {
            boolean in0 = Reference.distance(CATALOG, a, b, lo) <= threshold;
            boolean in1 = Reference.distance(CATALOG, a, b, hi) <= threshold;
            if (in0 != in1) {
                out.add(hi);
            }
            return;
        }
        long mid = lo + (hi - lo) / 2;
        walkNoMargin(a, b, threshold, lo, mid, out);
        walkNoMargin(a, b, threshold, mid, hi, out);
    }

    /**
     * A point on a circle of radius R about the origin, with a threshold one ulp below R: the
     * shells say it is always outside, but the computed distance rounds across the threshold.
     */
    @Test
    void exclusionWithoutMarginMissesChangesOfSideThatRoundingMakes() {
        double radius = 7.0e6;
        double threshold = Math.nextDown(radius);
        Motion still = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        Trajectory origin = new ExactShell(still, 0.0);
        Motion circle = Synthetic.motion(Synthetic.circular(radius, 1e-3, 0.3));
        Trajectory shelled = new ExactShell(circle, radius);
        long from = 0;
        long to = 20_000;
        List<Long> truth = Reference.everyMicrosecond(CATALOG, origin, shelled, threshold, from, to);
        assertTrue(truth.size() > 4, "the computed distance changes side: " + truth.size());
        List<Long> naive = new ArrayList<>();
        walkNoMargin(origin, shelled, threshold, from, to, naive);
        assertNotEquals(truth, naive, "exclusion with no margin cannot see the roundings");
        // The search allows for rounding in the margin and reports every change.
        assertEquals(truth, SEARCH.crossings(Subject.object(Orbits.id(1), origin),
                Subject.object(Orbits.id(2), shelled), threshold, from, to).instants());
    }

    /**
     * Two straight-moving points whose computed distance crosses the threshold in the last
     * microsecond of an odd-width interval, found by taking the half-width as (b - a)/2.
     */
    @Test
    void aHalfWidthOfBMinusAOverTwoLosesACrossingAtTheFarEndOfAnOddInterval() {
        double speed = 1000; // m/s: 1 mm per microsecond
        Motion still = Synthetic.motion(Synthetic.linear(Vector3.ZERO, Vector3.ZERO));
        // d(t) = 1000 m + (t - 10 s) * speed ... crossing 1000 m at t = 10 s plus 0.6 microseconds
        double threshold = 1000.0;
        Motion moving = Synthetic.motion(Synthetic.linear(
                new Vector3(threshold + speed * 0.4e-6, 0, 0), new Vector3(-speed, 0, 0)));
        // The first microsecond of the span: d(0) = 1000.0004 m (outside), d(1 us) = 999.9994 (inside).
        long lo = 0;
        long hi = 1;
        // Naive: the odd width 1 has half-width (1 - 0)/2 = 0 in integer arithmetic; the line
        // through the midpoint (= lo) and widened by that is the point d(lo) alone.
        double mid = Reference.distance(CATALOG, still, moving, lo);
        double naiveHalf = (hi - lo) / 2; // 0: integer division, as a naive reading of the interval
        double naiveLow = mid - naiveHalf * 1e-6 * speed;
        assertTrue(naiveLow > threshold, "the naive enclosure stays outside");
        assertTrue(Reference.distance(CATALOG, still, moving, hi) <= threshold,
                "yet the far end is inside");
        EventSearch.Crossings r = SEARCH.crossings(Subject.object(Orbits.id(1), still),
                Subject.object(Orbits.id(2), moving), threshold, lo, hi);
        assertEquals(List.of(1L), r.instants());
    }

    /** A schedule that moves the clock to the target past events delivers them late. */
    @Test
    void aClockThatMovesToTheTargetLeavesEventsBehindIt() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        schedule.add(Orbits.id(1), new EventSchedule.Registration(Orbits.s3(), 10));
        long target = 3 * 3600 * S;
        // The naive step: take every known event up to the target and move the clock to it.
        List<Event> known = schedule.upcoming().stream().filter(e -> e.instant() <= target)
                .toList();
        long late = known.stream().filter(e -> e.instant() < target).count();
        assertTrue(late > 0, "events lie inside the step");
        // The schedule instead stops at the first of them.
        EventSchedule.Delivery d = schedule.advance(target);
        assertTrue(d.reached() < target);
        assertEquals(known.get(0).instant(), d.reached());
        assertNotEquals(target, clock.micros());
    }
}
