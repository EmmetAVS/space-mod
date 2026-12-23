package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Trajectory;

/** Acceptance item 8, R5.2 to R5.4 and R5.6. */
@Timeout(600)
final class FailureLimitTest {
    private static final Subject EARTH = K.centre(K.EARTH);

    /** Enters 1000 m at 4 s and leaves it after 6 s. */
    private static Trajectory pass() {
        return Paths.linear(0, -5000, 0, 0, 1000, 0, 0);
    }

    private static void assertFailure(Subject a, Subject b, long from, long to, long failAt,
                                      List<Long> expected) {
        EventSearch.Crossings got = K.search().crossings(a, b, 1000, from, to);
        assertEquals(EventSearch.End.FAILURE, got.end(), "failure at " + failAt);
        long through = Math.max(from, failAt - 1);
        assertEquals(through, got.completeThrough(), "failure at " + failAt);
        assertEquals(expected.stream().filter(t -> t > from && t <= through).toList(), got.instants(),
            "failure at " + failAt);
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 1_234_567, 4_000_000 - 1, 4_000_000, 4_000_000 + 1, 5_000_001, 6_000_001,
        6_000_002, 9_999_999, 10_000_000})
    void failureIsLocatedToTheMicrosecond(long failAt) {
        List<Long> expected = List.of(4 * K.S, 6 * K.S + 1);
        Subject failing = K.object(1, new Paths.Failing(pass(), failAt));
        assertFailure(failing, EARTH, 0, 10 * K.S, failAt, expected);
        // Either side may be the one that fails.
        assertFailure(EARTH, failing, 0, 10 * K.S, failAt, expected);
        // The earlier of two failures counts.
        Subject later = K.object(2, new Paths.Failing(Paths.still(0, 0, 0), failAt + 101));
        assertFailure(later, failing, 0, 10 * K.S, failAt, expected);
    }

    @Test
    void failureAfterTheSpanDoesNotMatter() {
        Subject a = K.object(1, new Paths.Failing(pass(), 10 * K.S + 1));
        EventSearch.Crossings got = K.search().crossings(a, EARTH, 1000, 0, 10 * K.S);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(10 * K.S, got.completeThrough());
    }

    @Test
    void failureAtTheStart() {
        Subject a = K.object(1, new Paths.Failing(pass(), 7));
        for (long from : new long[] {7, 8, 5 * K.S}) {
            EventSearch.Crossings got = K.search().crossings(a, EARTH, 1000, from, 10 * K.S);
            assertEquals(EventSearch.End.FAILURE, got.end());
            assertEquals(from, got.completeThrough());
            assertEquals(List.of(), got.instants());
        }
    }

    @Test
    void failureIsFoundEvenWhereTheShellsAreFarApart() {
        long failAt = 40 * K.DAY + 12_345;
        Subject a = K.object(1, new Paths.Failing(Paths.circle(7e6, 1e-3, 0), failAt));
        Subject b = K.object(2, Paths.circle(5e7, 1e-4, 0));
        EventSearch.Crossings got = K.search().crossings(a, b, 1000, 0, 365 * K.DAY);
        assertEquals(EventSearch.End.FAILURE, got.end());
        assertEquals(failAt - 1, got.completeThrough());
        assertEquals(List.of(), got.instants());
    }

    static KeplerCoast falling() {
        return K.coast(K.EARTH, 0, K.sv(7e6, 0, 0, -100, 0.001, 0));
    }

    @Test
    void aCoastThatFailsNearTheCentre() {
        KeplerCoast coast = falling();
        long end = 3000 * K.S;
        assertTrue(K.fails(coast, end), "suite setup: does not fail");
        long failAt = K.firstFailure(coast, 0, end);
        Subject a = K.object(1, coast);
        EventSearch.Crossings got = K.search().crossings(a, EARTH, K.R_EARTH, 0, K.DAY);
        assertEquals(EventSearch.End.FAILURE, got.end());
        assertEquals(failAt - 1, got.completeThrough());
        assertEquals(1, got.instants().size());
        Ref.verify(new EventSearch.Crossings(got.insideAtStart(), got.instants(), failAt - 1,
                EventSearch.End.COMPLETE, got.evaluations()), Ref.d(a, EARTH), K.R_EARTH, 0, failAt - 1,
            got.instants(), 1000);
    }

    private static final class Limit {
        final EventSearch search;
        final long max;

        Limit(long max) {
            this.max = max;
            search = new EventSearch(K.CATALOG, new EventSearch.Limits(max));
        }
    }

    /** Runs to the limit three times in a row, checking each part against every microsecond. */
    private static void holds(Trajectory ta, Trajectory tb, double threshold, long max) {
        Paths.Counting a = new Paths.Counting(ta);
        Paths.Counting b = new Paths.Counting(tb);
        Subject sa = K.object(1, a);
        Subject sb = K.object(2, b);
        LongToDoubleFunction d = Ref.d(K.object(1, ta), K.object(2, tb));
        Limit limit = new Limit(max);
        long from = 0;
        for (int i = 0; i < 3; i++) {
            a.reset();
            b.reset();
            EventSearch.Crossings got = limit.search.crossings(sa, sb, threshold, from, K.DAY);
            assertEquals(EventSearch.End.WORK_LIMIT, got.end(), "retry " + i);
            assertTrue(got.completeThrough() < K.DAY, "claims the whole day");
            assertTrue(got.completeThrough() > from, "no progress from " + from);
            assertTrue(got.evaluations() >= max, "stopped early: " + got.evaluations());
            assertTrue(got.evaluations() <= max + 64, "evaluations " + got.evaluations());
            assertTrue(a.calls() + b.calls() <= max + 64, "calls " + (a.calls() + b.calls()));
            assertEquals(d.applyAsDouble(from) <= threshold, got.insideAtStart());
            assertEquals(Ref.brute(d, threshold, from, got.completeThrough()), got.instants(), "retry " + i);
            from = got.completeThrough();
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {1000, 5000, 1_000_000})
    void twoPointsHoldingExactlyTheThreshold(long max) {
        holds(Paths.still(0, 0, 0), Paths.still(2000, 0, 0), 2000, max);
    }

    @ParameterizedTest
    @ValueSource(longs = {1000, 20_000})
    void aNoisyPairHoldingTheThreshold(long max) {
        holds(Paths.still(0, 0, 0), new Paths.Noisy(0, new double[] {2000, 0, 0}, new double[] {0, 0, 0}, 1e-9),
            2000, max);
    }

    @Test
    void twoCoastsHoldingTheThresholdToWithinRounding() {
        KeplerCoast a = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0, 0, 0.5, 0, 0));
        KeplerCoast b = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0, 0.001, 0.5, 0, 0));
        holds(a, b, Ref.distance(K.object(1, a), K.object(2, b), 0), 20_000);
    }

    @Test
    void theDefaultLimitIsAMillion() {
        assertEquals(1_000_000L, EventSearch.Limits.defaults().maxEvaluations());
        EventSearch.Crossings got = new EventSearch(K.CATALOG).crossings(K.object(1, Paths.still(0, 0, 0)),
            K.object(2, Paths.still(2000, 0, 0)), 2000, 0, K.DAY);
        assertEquals(EventSearch.End.WORK_LIMIT, got.end());
        assertTrue(got.evaluations() >= 1_000_000 && got.evaluations() <= 1_000_064,
            "evaluations " + got.evaluations());
    }

    /** Just outside the largest margin R5 allows, a standing pair costs almost nothing. */
    @Test
    void theMarginIsNotWiderThanAllowed() {
        for (double distance : new double[] {2000, 4e8, 1.5e11}) {
            Trajectory far = Paths.still(distance, 0, 0);
            double error = far.bound(0, K.DAY).orElseThrow().error();
            double margin = 16 * error + 0x1p-40 * distance + 1e-12;
            double slack = 2 * margin + 4 * Math.ulp(distance);
            for (double threshold : new double[] {distance - slack, distance + slack}) {
                EventSearch.Crossings got = new EventSearch(K.CATALOG)
                    .crossings(K.object(1, far), EARTH, threshold, 0, K.DAY);
                assertEquals(EventSearch.End.COMPLETE, got.end(), "distance " + distance);
                assertEquals(List.of(), got.instants());
                assertTrue(got.evaluations() <= 128, "evaluations " + got.evaluations());
            }
        }
    }

    private static int segments(Trajectory t, long from, long to) {
        int n = 1;
        for (long end = t.segment(from).end(); end < to; end = t.segment(end).end()) {
            n++;
        }
        return n;
    }

    private static void cheap(Trajectory ta, Trajectory tb, Subject body, double threshold, long to) {
        Paths.Counting a = new Paths.Counting(ta);
        Paths.Counting b = tb == null ? null : new Paths.Counting(tb);
        Subject sa = K.object(1, a);
        Subject sb = b == null ? body : K.object(2, b);
        EventSearch.Crossings got = new EventSearch(K.CATALOG).crossings(sa, sb, threshold, 0, to);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(to, got.completeThrough());
        assertEquals(List.of(), got.instants());
        long allowed = 64L * (segments(ta, 0, to) + segments(sb.trajectory(), 0, to));
        assertTrue(got.evaluations() <= allowed, got.evaluations() + " evaluations, allowed " + allowed);
        long calls = a.calls() + (b == null ? 0 : b.calls());
        assertTrue(calls <= allowed, calls + " calls, allowed " + allowed);
    }

    @Test
    void aYearOfSubjectsThatNeverComeNear() {
        long year = 365 * K.DAY;
        KeplerCoast low = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7.2e6, 0.01, 0, 0.9, 0, 0));
        KeplerCoast high = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 4.2e7, 0.001, 2, 0.1, 0, 0));
        cheap(low, high, null, 1e6, year);
        cheap(low, null, EARTH, K.R_EARTH + 5, year);
        cheap(high, null, EARTH, K.ATMOSPHERE, year);
        cheap(low, null, EARTH, 2e7, year);
        cheap(Paths.circle(7e6, 1e-3, 0), Paths.circle(5e7, 1e-4, 1), null, 1e6, 1000 * year);
    }

    @Test
    void manySegmentsStayCheap() {
        List<spacemod.trajectory.Segment.Cause> causes = new ArrayList<>();
        long[] cuts = new long[200];
        for (int i = 0; i < cuts.length; i++) {
            cuts[i] = (i + 1) * 1_000_001L;
            causes.add(spacemod.trajectory.Segment.Cause.MODEL_CHANGE);
        }
        cheap(new Paths.Segmented(Paths.circle(7e6, 1e-3, 0), cuts, causes), Paths.circle(5e7, 1e-4, 1), null,
            1e6, 300 * K.S);
    }
}
