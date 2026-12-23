package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;

/** The distance of R4 and reference crossing finders that use nothing but states. */
final class Ref {
    private static final BodyTree TREE = BodyTree.of(K.CATALOG);

    private Ref() {}

    static List<String> chain(String body) {
        List<String> out = new ArrayList<>();
        for (String b = body; b != null; b = K.CATALOG.body(b).parentId()) {
            out.add(b);
        }
        return out;
    }

    static String common(String a, String b) {
        List<String> ca = chain(a);
        for (String x : chain(b)) {
            if (ca.contains(x)) {
                return x;
            }
        }
        throw new AssertionError("no common ancestor");
    }

    /** R4, from the public API only. */
    static double distance(Subject a, Subject b, long t) {
        return distance(K.ok(a.trajectory(), t).state(), K.ok(b.trajectory(), t).state());
    }

    /** R4's arithmetic on two states at one instant, the only place the suite writes it. */
    static double distance(AstroState sa, AstroState sb) {
        String c = common(sa.body(), sb.body());
        return BodyFrames.convert(TREE, sa, c).state().position()
            .minus(BodyFrames.convert(TREE, sb, c).state().position()).norm();
    }

    static LongToDoubleFunction d(Subject a, Subject b) {
        return t -> distance(a, b, t);
    }

    /** Every change of side in (from, to], by evaluating every microsecond. */
    static List<Long> brute(LongToDoubleFunction d, double threshold, long from, long to) {
        List<Long> out = new ArrayList<>();
        boolean inside = d.applyAsDouble(from) <= threshold;
        for (long t = from + 1; t <= to; t++) {
            boolean now = d.applyAsDouble(t) <= threshold;
            if (now != inside) {
                out.add(t);
                inside = now;
            }
        }
        return out;
    }

    /** A breakpoint between monotone pieces: a window end or a local extremum. */
    record Point(long t, double d) {}

    /**
     * The window ends and every local extremum of {@code d}, found from samples {@code step} apart
     * and refined to the microsecond. Valid when extrema are more than two steps apart.
     */
    static List<Point> breakpoints(LongToDoubleFunction d, long from, long to, long step) {
        List<Point> out = new ArrayList<>();
        out.add(new Point(from, d.applyAsDouble(from)));
        long prevT = from;
        double prev = out.get(0).d();
        long t = Math.min(to, from + step);
        double cur = d.applyAsDouble(t);
        while (t < to) {
            long nextT = Math.min(to, t + step);
            double next = d.applyAsDouble(nextT);
            boolean min = cur <= prev && cur < next;
            boolean max = cur >= prev && cur > next;
            if (min || max) {
                out.add(extremum(d, prevT, nextT, min));
            }
            prevT = t;
            prev = cur;
            t = nextT;
            cur = next;
        }
        // An extremum can hide between an end and its neighbouring sample.
        for (long[] w : new long[][] {{from, Math.min(to, from + step)}, {Math.max(from, to - step), to}}) {
            out.add(extremum(d, w[0], w[1], true));
            out.add(extremum(d, w[0], w[1], false));
        }
        out.add(new Point(to, d.applyAsDouble(to)));
        out.sort((x, y) -> Long.compare(x.t(), y.t()));
        return out;
    }

    static Point extremum(LongToDoubleFunction d, long lo, long hi, boolean min) {
        while (hi - lo > 8) {
            long third = (hi - lo) / 3;
            long a = lo + third;
            long b = hi - third;
            double da = d.applyAsDouble(a);
            double db = d.applyAsDouble(b);
            if (min ? da <= db : da >= db) {
                hi = b;
            } else {
                lo = a;
            }
        }
        long best = lo;
        double value = d.applyAsDouble(lo);
        for (long t = lo + 1; t <= hi; t++) {
            double x = d.applyAsDouble(t);
            if (min ? x < value : x > value) {
                best = t;
                value = x;
            }
        }
        return new Point(best, value);
    }

    /**
     * Every change of side in (from, to], by bisecting each monotone piece. For crossings at speeds
     * high enough (about 1 m/s and more) that rounding cannot reverse a change within a microsecond.
     */
    static List<Long> pieces(LongToDoubleFunction d, double threshold, long from, long to, long step) {
        if (from == to) {
            return new ArrayList<>();
        }
        return pieces(d, threshold, breakpoints(d, from, to, step));
    }

    static List<Long> pieces(LongToDoubleFunction d, double threshold, List<Point> points) {
        List<Long> out = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1);
            Point b = points.get(i);
            boolean sa = a.d() <= threshold;
            if (a.t() == b.t() || sa == (b.d() <= threshold)) {
                continue;
            }
            long lo = a.t();
            long hi = b.t();
            while (hi - lo > 1) {
                long m = lo + (hi - lo) / 2;
                if ((d.applyAsDouble(m) <= threshold) == sa) {
                    lo = m;
                } else {
                    hi = m;
                }
            }
            out.add(hi);
        }
        return out;
    }

    /** Asserts a complete search result against the reference list, and each instant's window. */
    static void verify(EventSearch.Crossings c, LongToDoubleFunction d, double threshold, long from, long to,
                       List<Long> expected, long window) {
        assertNotNull(c);
        assertEquals(EventSearch.End.COMPLETE, c.end(), "end");
        assertEquals(to, c.completeThrough(), "completeThrough");
        assertEquals(d.applyAsDouble(from) <= threshold, c.insideAtStart(), "insideAtStart");
        assertEquals(expected, c.instants(), "instants for threshold " + threshold);
        for (long e : expected) {
            assertTrue((d.applyAsDouble(e) <= threshold) != (d.applyAsDouble(e - 1) <= threshold),
                "no change of side at " + e);
        }
        long checkedTo = from;
        for (long e : c.instants()) {
            long lo = Math.max(checkedTo, e - window);
            long hi = Math.min(to, e + window);
            if (hi <= lo) {
                continue;
            }
            List<Long> here = new ArrayList<>();
            for (long x : c.instants()) {
                if (x > lo && x <= hi) {
                    here.add(x);
                }
            }
            assertEquals(brute(d, threshold, lo, hi), here, "every microsecond around " + e);
            checkedTo = hi;
        }
    }

    /** Search a pair and check it against monotone pieces and every microsecond near each instant. */
    static EventSearch.Crossings check(Subject a, Subject b, double threshold, long from, long to, long step,
                                       long window) {
        LongToDoubleFunction d = d(a, b);
        EventSearch.Crossings c = K.search().crossings(a, b, threshold, from, to);
        verify(c, d, threshold, from, to, pieces(d, threshold, from, to, step), window);
        return c;
    }
}
