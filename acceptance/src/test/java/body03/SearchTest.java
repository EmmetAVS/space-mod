package body03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.LongToDoubleFunction;
import org.junit.jupiter.api.Test;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/**
 * Acceptance criterion 4: R5. The reference walks the whole span, stepping no further than the
 * distance to the threshold divided by a speed bound, so no crossing can hide between samples, and
 * steps by single microseconds wherever the distance is near the threshold.
 */
class SearchTest {
    private static final BodyTree TREE = BodyTree.of(B.CATALOG);
    private static final EventSearch SEARCH = new EventSearch(B.CATALOG);
    private static final long ENCOUNTER = 3 * B.DAY;

    private static String common(String a, String b) {
        for (String x = a; x != null; x = B.CATALOG.body(x).parentId()) {
            for (String y = b; y != null; y = B.CATALOG.body(y).parentId()) {
                if (x.equals(y)) {
                    return x;
                }
            }
        }
        throw new AssertionError("no common ancestor");
    }

    private static StateVector[] states(Subject a, Subject b, long t) {
        AstroState sa = ((TrajectoryResult.Success) a.trajectory().at(t)).state();
        AstroState sb = ((TrajectoryResult.Success) b.trajectory().at(t)).state();
        String c = common(sa.body(), sb.body());
        return new StateVector[] {BodyFrames.convert(TREE, sa, c).state(), BodyFrames.convert(TREE, sb, c).state()};
    }

    /** CORE-07 R4. */
    private static double distance(Subject a, Subject b, long t) {
        StateVector[] s = states(a, b, t);
        return s[0].position().minus(s[1].position()).norm();
    }

    private static double speedBound(Subject a, Subject b, long from, long to) {
        double most = 0;
        for (int i = 0; i <= 4000; i++) {
            StateVector[] s = states(a, b, from + (to - from) / 4000 * i);
            most = Math.max(most, s[0].velocity().minus(s[1].velocity()).norm());
        }
        return most * 1.5 + 1;
    }

    /** Every change of side in (from, to]. */
    private static List<Long> walk(LongToDoubleFunction d, double threshold, long from, long to, double speed) {
        List<Long> out = new ArrayList<>();
        long t = from;
        double here = d.applyAsDouble(t);
        boolean inside = here <= threshold;
        long evaluations = 0;
        while (t < to) {
            double gap = Math.abs(here - threshold) - 1e-3;
            long step = gap <= 0 ? 1 : Math.max(1, (long) (gap / speed * 1e6));
            t = step >= to - t ? to : t + step;
            here = d.applyAsDouble(t);
            boolean now = here <= threshold;
            if (now != inside) {
                assertEquals(1, step, "speed bound of the reference was too small near " + t);
                out.add(t);
                inside = now;
            }
            assertTrue(++evaluations < 200_000_000L, "reference too slow");
        }
        return out;
    }

    private static List<Long> check(Subject a, Subject b, double threshold, long from, long to) {
        LongToDoubleFunction d = t -> distance(a, b, t);
        List<Long> want = walk(d, threshold, from, to, speedBound(a, b, from, to));
        EventSearch.Crossings got = SEARCH.crossings(a, b, threshold, from, to);
        String what = a.id() + " / " + b.id() + " at " + threshold + " over (" + from + ", " + to + "]";
        assertEquals(EventSearch.End.COMPLETE, got.end(), what);
        assertEquals(to, got.completeThrough(), what);
        assertEquals(d.applyAsDouble(from) <= threshold, got.insideAtStart(), what);
        assertEquals(want, got.instants(), what);
        return want;
    }

    /** The extreme of d, from 20,000 samples refined by ternary search. */
    private static long extreme(LongToDoubleFunction d, long from, long to, boolean min) {
        long step = Math.max(1, (to - from) / 20_000);
        long best = from;
        double value = d.applyAsDouble(from);
        for (long t = from; t <= to; t += step) {
            double x = d.applyAsDouble(t);
            if (min ? x < value : x > value) {
                best = t;
                value = x;
            }
        }
        long lo = Math.max(from, best - step);
        long hi = Math.min(to, best + step);
        while (hi - lo > 200) {
            long third = (hi - lo) / 3;
            double p = d.applyAsDouble(lo + third);
            double q = d.applyAsDouble(hi - third);
            if (min ? p <= q : p >= q) {
                hi -= third;
            } else {
                lo += third;
            }
        }
        return lo + (hi - lo) / 2;
    }

    /**
     * Thresholds that the distance only just reaches, and only just misses, around the extreme in
     * [from, to], over several windows so that the search divides the time differently.
     */
    private static void graze(Subject a, Subject b, long from, long to, boolean min, double... depths) {
        // Compared about the Sun, the providers' own error reaches centimetres each and the margin of
        // CORE-07 R5 metres: a miss by less than that may rightly use up the work limit.
        double miss = depths[0] >= 100 ? 100 : 1;
        LongToDoubleFunction d = t -> distance(a, b, t);
        long at = extreme(d, from, to, min);
        assertTrue(at > from + B.S && at < to - B.S, "suite setup: extreme at an end, " + at);
        double value = d.applyAsDouble(at);
        Random g = B.rng("graze" + a.id() + b.id() + min);
        for (double depth : depths) {
            double reached = min ? value + depth : value - depth;
            assertEquals(2, atLeastTwo(check(a, b, reached, from, to)), "reached by " + depth);
            for (int i = 0; i < 6; i++) {
                long f = from + (long) (g.nextDouble() * (at - from) * 0.9);
                long u = to - (long) (g.nextDouble() * (to - at) * 0.9);
                EventSearch.Crossings got = SEARCH.crossings(a, b, reached, f, u);
                assertEquals(SEARCH.crossings(a, b, reached, from, to).instants().stream()
                    .filter(x -> x > f && x <= u).toList(), got.instants(), "window " + f + " " + u);
                assertEquals(EventSearch.End.COMPLETE, got.end());
            }
        }
        double missed = min ? value - miss : value + miss;
        assertEquals(List.of(), check(a, b, missed, from, to));
        EventSearch.Extremum found = SEARCH.extremum(a, b, min, from, to, 0);
        assertEquals(EventSearch.End.COMPLETE, found.end());
        var event = found.event().orElseThrow();
        assertEquals(d.applyAsDouble(event.instant()), event.value());
        double over = min ? event.value() - value : value - event.value();
        assertTrue(over <= found.effectiveTolerance(), "extremum off by " + over);
        assertTrue(found.effectiveTolerance() < miss, "tolerance " + found.effectiveTolerance());
    }

    /** At the smallest depth rounding may make a crossing alternate, so only two or more is asked. */
    private static int atLeastTwo(List<Long> instants) {
        return instants.size() >= 2 ? 2 : instants.size();
    }

    private static Subject craft(int n, String body, long anchor, StateVector state) {
        return Subject.object(new UUID(0, n),
            new KeplerCoast(B.CATALOG, new AstroState(body, anchor, state), false));
    }

    private static Subject rails(String body) {
        return new Subject(body, BodyTrajectories.of(B.CATALOG, body), 0);
    }

    private static Subject centre(String body) {
        return Subject.body(B.CATALOG, body);
    }

    private static StateVector circular(double mu, double r, double angle, double tilt) {
        double v = Math.sqrt(mu / r);
        return B.sv(B.v(r * Math.cos(angle), r * Math.sin(angle) * Math.cos(tilt), r * Math.sin(angle) * Math.sin(tilt)),
            B.v(-v * Math.sin(angle), v * Math.cos(angle) * Math.cos(tilt), v * Math.cos(angle) * Math.sin(tilt)));
    }

    /** An Earth craft whose Earth-only path comes within 220 km of the Moon's centre. */
    private static Subject moonBound(int n) {
        StateVector moon = B.CATALOG.state(B.MOON, ENCOUNTER);
        StateVector there = B.sv(moon.position().plus(B.v(2e5, 1e5, 0)), moon.velocity().plus(B.v(300, -900, 100)));
        var back = (PropagationResult.Success) ExactPropagation.propagate(there, B.MU_EARTH, -B.DAY);
        return craft(n, B.EARTH, ENCOUNTER - B.DAY, back.state());
    }

    @Test
    void anEarthCraftReachesTheMoonsSurface() {
        long from = ENCOUNTER - B.DAY;
        long to = ENCOUNTER + B.DAY;
        for (Subject moon : new Subject[] {centre(B.MOON), rails(B.MOON)}) {
            assertEquals(2, check(moonBound(1), moon, 1_737_403, from, to).size());
            assertEquals(2, check(moonBound(1), moon, 6.6e7, from, to).size());
        }
        graze(moonBound(1), centre(B.MOON), ENCOUNTER - 3600 * B.S, ENCOUNTER + 3600 * B.S, true, 0.01, 1, 100);
    }

    @Test
    void aLunarCraftAndAnEarthCraftCrossARange() {
        Subject lunar = craft(1, B.MOON, 0, circular(B.MU_MOON, 1.85e6, 0.4, 0.5));
        Subject low = craft(2, B.EARTH, 0, circular(B.MU_EARTH, 7e6, 0.3, 0.1));
        double threshold = distance(lunar, low, 40_000 * B.S);
        assertTrue(check(lunar, low, threshold, 0, B.DAY).size() >= 2);
        graze(lunar, low, 0, 20_000 * B.S, true, 0.01, 1, 100);
        graze(lunar, low, 0, 20_000 * B.S, false, 0.01, 1, 100);
    }

    @Test
    void theMoonsRailsAgainstEarthCraft() {
        Subject high = craft(3, B.EARTH, 0, circular(B.MU_EARTH, 4.2e7, 2.0, 0.05));
        double threshold = distance(rails(B.MOON), high, 30_000 * B.S);
        assertTrue(check(rails(B.MOON), high, threshold, 0, 3 * B.DAY).size() >= 2);
        graze(rails(B.MOON), high, 0, B.DAY, true, 0.01, 1, 100);
        graze(rails(B.MOON), high, 0, B.DAY, false, 0.01, 1, 100);
    }

    /** The bodies' own motion, where their acceleration is all that a search can bound it by. */
    @Test
    void theMoonsPerigeeAndApogee() {
        for (Subject moon : new Subject[] {centre(B.MOON), rails(B.MOON)}) {
            LongToDoubleFunction d = t -> distance(moon, centre(B.EARTH), t);
            for (boolean min : new boolean[] {true, false}) {
                long at = extreme(d, 0, 28 * B.DAY, min);
                graze(moon, centre(B.EARTH), at - 2 * B.DAY, at + 2 * B.DAY, min, 0.01, 1, 100, 1e4);
            }
        }
    }

    @Test
    void theEarthsPerihelion() {
        LongToDoubleFunction d = t -> distance(rails(B.EARTH), centre(B.SUN), t);
        long at = extreme(d, 100 * B.DAY, 466 * B.DAY, true);
        graze(rails(B.EARTH), centre(B.SUN), at - 3 * B.DAY, at + 3 * B.DAY, true, 1e5, 1e6);
    }

    /** Craft about the Sun and the Earth against the Moon: two bodies' accelerations add. */
    @Test
    void aHeliocentricCraftAndTheMoon() {
        StateVector earth = B.CATALOG.state(B.EARTH, 0);
        Subject solar = craft(4, B.SUN, 0, B.sv(earth.position().plus(B.v(5e8, 2e8, 0)),
            earth.velocity().plus(B.v(0, 100, 0))));
        graze(solar, centre(B.MOON), 0, 40 * B.DAY, true, 100, 1e4);
    }

    /** Long after the epoch, where the old period would have put the Moon elsewhere. */
    @Test
    void crossingsDecadesLater() {
        long from = 40 * B.YEAR;
        double threshold = distance(rails(B.MOON), centre(B.EARTH), from + 5 * B.DAY);
        assertTrue(check(rails(B.MOON), centre(B.EARTH), threshold, from, from + 56 * B.DAY).size() >= 2);
    }
}
