package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.trajectory.Trajectory;

/** Acceptance item 1 (and 5): trajectories with exact answers. R5 and R6. */
@Timeout(600)
final class ClosedFormTest {
    /** Two subjects, a threshold, a span, and the exact crossing times in seconds. */
    record Case(String name, Trajectory a, Trajectory b, double threshold, long from, long to, double[] exact) {
        Subject sa() {
            return K.object(1, a);
        }

        Subject sb(Trajectory t) {
            return t == null ? K.centre(K.EARTH) : K.object(2, t);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static List<Double> inSpan(List<Double> all, long from, long to) {
        List<Double> out = new ArrayList<>();
        for (double s : all) {
            if (s * 1e6 > from && s * 1e6 <= to) {
                out.add(s);
            }
        }
        out.sort(Double::compare);
        return out;
    }

    private static double[] array(List<Double> x) {
        return x.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** All tau in the span with cos(w tau + phase) = c. */
    private static List<Double> cosine(double c, double w, double phase, long from, long to) {
        List<Double> out = new ArrayList<>();
        double base = Math.acos(c);
        for (int k = -2000; k <= 2000; k++) {
            for (double theta : new double[] {base, -base}) {
                out.add((theta + 2 * Math.PI * k - phase) / w);
            }
        }
        return inSpan(out, from, to);
    }

    private static double[] line(double[] q, double[] u, double threshold, long from, long to) {
        double uu = u[0] * u[0] + u[1] * u[1] + u[2] * u[2];
        double qu = q[0] * u[0] + q[1] * u[1] + q[2] * u[2];
        // Closest approach first, then the half chord; stable for grazing passes.
        double tc = -qu / uu;
        double px = q[0] + u[0] * tc;
        double py = q[1] + u[1] * tc;
        double pz = q[2] + u[2] * tc;
        double half = Math.sqrt(threshold * threshold - (px * px + py * py + pz * pz)) / Math.sqrt(uu);
        return array(inSpan(List.of(tc - half, tc + half), from, to));
    }

    private static Case linear(String name, double[] p, double[] v, double threshold, long to) {
        Trajectory a = Paths.linear(0, p[0], p[1], p[2], v[0], v[1], v[2]);
        return new Case(name, a, null, threshold, 0, to, line(p, v, threshold, 0, to));
    }

    static Stream<Case> cases() {
        List<Case> out = new ArrayList<>();
        out.add(linear("line 1 m/s", new double[] {-500, 30, 40}, new double[] {1, 0, 0}, 130, 1000 * K.S));
        out.add(linear("line 7.7 km/s", new double[] {-4e7, 7e6, 0}, new double[] {7700, 0, 0}, 7.1e6, K.DAY));
        out.add(linear("line 30 km/s, 1 m target", new double[] {-3e7, 0.5, 0.25},
            new double[] {30000, 0, 0}, 1, K.DAY));
        out.add(linear("line grazing by 1 mm", new double[] {-1e6 + 0.123456, 1000, 0},
            new double[] {3000, 0, 0}, 1000.001, 3600 * K.S));
        out.add(linear("line, start inside", new double[] {10, 0, 0}, new double[] {2.5, 1.5, -1}, 5000,
            K.DAY));

        double[] p1 = {-2e6 + 0.7, 3e5, 1e5};
        double[] v1 = {1500, -100, 20};
        double[] p2 = {2e6, -2e5, 5e4 + 0.3};
        double[] v2 = {-1400, 150, -30};
        double[] q = {p1[0] - p2[0], p1[1] - p2[1], p1[2] - p2[2]};
        double[] u = {v1[0] - v2[0], v1[1] - v2[1], v1[2] - v2[2]};
        out.add(new Case("two lines", Paths.linear(0, p1[0], p1[1], p1[2], v1[0], v1[1], v1[2]),
            Paths.linear(0, p2[0], p2[1], p2[2], v2[0], v2[1], v2[2]), 2e5, 0, 4000 * K.S,
            line(q, u, 2e5, 0, 4000 * K.S)));

        double r = 7e6;
        double w = 1.1e-3;
        double x = 9e6;
        for (double d : new double[] {4e6, 1.2e7, 2.0001e6, 1.59999e7}) {
            out.add(new Case("circle and point, D=" + d, Paths.circle(r, w, 0.3), Paths.still(x, 0, 0), d, 0,
                K.DAY, array(cosine((r * r + x * x - d * d) / (2 * r * x), w, 0.3, 0, K.DAY))));
        }
        double r2 = 7.3e6;
        double w2 = -9e-4;
        for (double d : new double[] {3.1e5, 5e6, 1.42e7}) {
            out.add(new Case("two circles, D=" + d, Paths.circle(r, w, 0.3), Paths.circle(r2, w2, 2.0), d, 0,
                K.DAY, array(cosine((r * r + r2 * r2 - d * d) / (2 * r * r2), w - w2, 0.3 - 2.0, 0, K.DAY))));
        }

        double a = 8e6;
        double b = 5e6;
        for (double d : new double[] {5.001e6, 6.5e6, 7.999e6}) {
            double c = Math.sqrt((d * d - b * b) / (a * a - b * b));
            List<Double> t = new ArrayList<>(cosine(c, 8e-4, 0.1, 0, K.DAY));
            t.addAll(cosine(-c, 8e-4, 0.1, 0, K.DAY));
            out.add(new Case("oscillator and centre, D=" + d,
                new Paths.Harmonic(0, 0, a, b, 8e-4, 0.1), null, d, 0, K.DAY, array(inSpan(t, 0, K.DAY))));
        }
        // A shuttle along a line that misses the centre by y.
        double cx = 1e6;
        double amp = 4e6;
        double y = 3e5;
        double ws = 2e-3;
        double d = 2e6;
        double root = Math.sqrt(d * d - y * y);
        List<Double> t = new ArrayList<>(cosine((root - cx) / amp, ws, 0, 0, K.DAY));
        t.addAll(cosine((-root - cx) / amp, ws, 0, 0, K.DAY));
        out.add(new Case("shuttle and centre", new Paths.Harmonic(cx, y, amp, 0, ws, 0), null, d, 0, K.DAY,
            array(inSpan(t, 0, K.DAY))));
        return out.stream();
    }

    private static EventSearch.Crossings run(Case c, Trajectory a, Trajectory b, long from, long to) {
        return K.search().crossings(c.sa(), c.sb(b), c.threshold(), from, to);
    }

    @ParameterizedTest
    @MethodSource("cases")
    void crossingsMatchTheExactTimes(Case c) {
        EventSearch.Crossings got = run(c, c.a(), c.b(), c.from(), c.to());
        assertTrue(c.exact().length > 0, "suite setup: case has no crossing");
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(c.to(), got.completeThrough());
        assertEquals(c.exact().length, got.instants().size(), "number of crossings");
        for (int i = 0; i < c.exact().length; i++) {
            double error = got.instants().get(i) - c.exact()[i] * 1e6;
            assertTrue(Math.abs(error) <= 1.06,
                "crossing " + i + " at " + got.instants().get(i) + ", exact " + c.exact()[i] + " s");
        }
        var d = Ref.d(c.sa(), c.sb(c.b()));
        Ref.verify(got, d, c.threshold(), c.from(), c.to(), got.instants(), 1500);
    }

    @ParameterizedTest
    @MethodSource("cases")
    void looseBoundsGiveTheSameAnswer(Case c) {
        EventSearch.Crossings tight = run(c, c.a(), c.b(), c.from(), c.to());
        EventSearch.Crossings loose = run(c, new Paths.Loose(c.a()),
            c.b() == null ? null : new Paths.Loose(c.b()), c.from(), c.to());
        assertEquals(EventSearch.End.COMPLETE, loose.end());
        assertEquals(tight.insideAtStart(), loose.insideAtStart());
        assertEquals(tight.instants(), loose.instants());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void noBoundsGiveTheSameAnswer(Case c) {
        EventSearch.Crossings tight = run(c, c.a(), c.b(), c.from(), c.to());
        List<Long> instants = tight.instants();
        List<long[]> windows = new ArrayList<>();
        windows.add(new long[] {c.from(), c.from() + 60_000});
        for (int i = 0; i < Math.min(3, instants.size()); i++) {
            long t = instants.get(i);
            windows.add(new long[] {Math.max(c.from(), t - 40_001), Math.min(c.to(), t + 33_332)});
        }
        for (long[] w : windows) {
            EventSearch.Crossings withBound = run(c, c.a(), c.b(), w[0], w[1]);
            EventSearch.Crossings without = run(c, new Paths.NoBound(c.a()),
                c.b() == null ? null : new Paths.NoBound(c.b()), w[0], w[1]);
            assertEquals(EventSearch.End.COMPLETE, without.end(), "window from " + w[0]);
            assertEquals(withBound.insideAtStart(), without.insideAtStart());
            assertEquals(withBound.instants(), without.instants(), "window from " + w[0]);
        }
    }

    @Test
    void thresholdZeroAndAChangeThatLastsOneMicrosecond() {
        // d is exactly zero at t = 1 s and nowhere else.
        Subject a = K.object(1, Paths.linear(0, -1000, 0, 0, 1000, 0, 0));
        Subject b = K.centre(K.EARTH);
        EventSearch.Crossings got = K.search().crossings(a, b, 0.0, 0, 3 * K.S);
        assertEquals(List.of(K.S, K.S + 1), got.instants());
        assertEquals(false, got.insideAtStart());
    }

    @Test
    void exactlyAtTheThresholdIsInside() {
        Subject a = K.object(1, Paths.linear(0, -1000, 0, 0, 1000, 0, 0));
        Subject b = K.centre(K.EARTH);
        EventSearch.Crossings got = K.search().crossings(a, b, 1000.0, 0, 3 * K.S);
        assertEquals(true, got.insideAtStart());
        assertEquals(List.of(2 * K.S + 1), got.instants());
    }

    @Test
    void emptySpan() {
        Subject a = K.object(1, Paths.linear(0, -1000, 0, 0, 1000, 0, 0));
        EventSearch.Crossings got = K.search().crossings(a, K.centre(K.EARTH), 10.0, K.S, K.S);
        assertEquals(List.of(), got.instants());
        assertEquals(true, got.insideAtStart());
        assertEquals(K.S, got.completeThrough());
        assertEquals(EventSearch.End.COMPLETE, got.end());
    }

    @Test
    void crossingsAreSymmetricInTheSubjects() {
        Subject a = K.object(1, Paths.circle(7e6, 1.1e-3, 0.3));
        Subject b = K.object(2, Paths.circle(7.3e6, -9e-4, 2.0));
        assertEquals(K.search().crossings(a, b, 5e6, 0, K.DAY).instants(),
            K.search().crossings(b, a, 5e6, 0, K.DAY).instants());
    }
}
