package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;

/** Acceptance item 6 and R5.5: splitting, tiny spans, segment boundaries and shifted anchors. */
@Timeout(900)
final class SplitShiftTest {
    record Pair(String name, Subject a, Subject b, double threshold, long from, long to) {
        @Override
        public String toString() {
            return name;
        }

        List<Long> search(long f, long t) {
            EventSearch.Crossings c = K.search().crossings(a, b, threshold, f, t);
            assertEquals(EventSearch.End.COMPLETE, c.end(), "(" + f + ", " + t + "]");
            assertEquals(t, c.completeThrough());
            assertEquals(Ref.distance(a, b, f) <= threshold, c.insideAtStart());
            return c.instants();
        }
    }

    static KeplerCoastPair crossingOrbits(long anchor) {
        return new KeplerCoastPair(
            K.coast(K.EARTH, anchor, K.elements(K.MU_EARTH, 7e6, 0, 0.4, 0, 0, 0)),
            K.coast(K.EARTH, anchor, K.elements(K.MU_EARTH, 7.0003e6, 0, 0.001, 0.9, 0.4, 0)));
    }

    record KeplerCoastPair(Trajectory a, Trajectory b) {}

    static Stream<Pair> pairs() {
        KeplerCoastPair x = crossingOrbits(0);
        Subject atmosphere = K.object(3,
            K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 6716225, 0.038, 0, 0.5, 0.2, 0.3)));
        Subject noisy = K.object(4, new Paths.Noisy(0, new double[] {7e6 - 0.05, 0, 0},
            new double[] {1e-3, 0, 0}, 2e-7));
        return Stream.of(
            new Pair("crossing orbits", K.object(1, x.a()), K.object(2, x.b()), 50_000, 0, K.DAY),
            new Pair("atmosphere top", atmosphere, K.centre(K.EARTH), K.ATMOSPHERE, 0, K.DAY),
            new Pair("circles", K.object(1, Paths.circle(7e6, 1.1e-3, 0.3)),
                K.object(2, Paths.circle(7.3e6, -9e-4, 2.0)), 5e6, 0, K.DAY),
            new Pair("slow noisy", noisy, K.centre(K.EARTH), 7e6, 49 * K.S + 998_000, 50 * K.S + 2_001),
            new Pair("moon range", atmosphere, K.centre(K.MOON),
                Ref.distance(atmosphere, K.centre(K.MOON), 40_000 * K.S), 0, K.DAY));
    }

    private static List<Long> split(Pair p, TreeSet<Long> cuts) {
        List<Long> out = new ArrayList<>();
        long at = p.from();
        for (long cut : cuts) {
            if (cut > at && cut < p.to()) {
                out.addAll(p.search(at, cut));
                at = cut;
            }
        }
        out.addAll(p.search(at, p.to()));
        return out;
    }

    @ParameterizedTest
    @MethodSource("pairs")
    void anySplitGivesTheSameList(Pair p) {
        List<Long> whole = p.search(p.from(), p.to());
        assertTrue(!whole.isEmpty(), "suite setup: no crossing");
        long span = p.to() - p.from();
        Random random = new Random(7);

        List<TreeSet<Long>> splits = new ArrayList<>();
        TreeSet<Long> once = new TreeSet<>(List.of(p.from() + span / 2 + 1));
        splits.add(once);
        for (int parts : new int[] {24, 1000}) {
            TreeSet<Long> equal = new TreeSet<>();
            TreeSet<Long> odd = new TreeSet<>();
            TreeSet<Long> any = new TreeSet<>();
            long width = Math.max(1, span / parts) | 1;
            for (int i = 1; i < parts; i++) {
                equal.add(p.from() + span / parts * i);
                odd.add(p.from() + width * i);
                any.add(p.from() + 1 + (long) (random.nextDouble() * (span - 1)));
            }
            splits.add(equal);
            splits.add(odd);
            splits.add(any);
        }
        // Cuts at, just before and just after crossings.
        TreeSet<Long> at = new TreeSet<>();
        TreeSet<Long> before = new TreeSet<>();
        TreeSet<Long> after = new TreeSet<>();
        for (long t : whole) {
            at.add(t);
            before.add(t - 1);
            after.add(t + 1);
        }
        splits.add(at);
        splits.add(before);
        splits.add(after);
        for (int i = 0; i < splits.size(); i++) {
            assertEquals(whole, split(p, splits.get(i)), "split number " + i);
        }
    }

    @ParameterizedTest
    @MethodSource("pairs")
    void spansOfOneTwoAndThreeMicroseconds(Pair p) {
        List<Long> whole = p.search(p.from(), p.to());
        for (long t : whole.subList(0, Math.min(8, whole.size()))) {
            for (int width = 1; width <= 3; width++) {
                for (int offset = -1; offset <= width; offset++) {
                    long f = t - offset - 1;
                    long to = f + width;
                    if (f < p.from() || to > p.to()) {
                        continue;
                    }
                    List<Long> expected = whole.stream().filter(x -> x > f && x <= to).toList();
                    assertEquals(expected, p.search(f, to), "(" + f + ", " + to + "]");
                }
            }
        }
    }

    /** A threshold that makes the side change exactly at {@code boundary}. */
    private static void crossingAt(Subject a, Subject b, long boundary, long half) {
        double before = Ref.distance(a, b, boundary - 1);
        double after = Ref.distance(a, b, boundary);
        assertTrue(before != after, "suite setup: distance does not move at " + boundary);
        double threshold = Math.min(before, after);
        Pair p = new Pair("boundary", a, b, threshold, boundary - half, boundary + half);
        List<Long> whole = p.search(p.from(), p.to());
        assertTrue(whole.contains(boundary), "missing the change at " + boundary + ": " + whole);
        assertEquals(Ref.brute(Ref.d(a, b), threshold, p.from(), p.to()), whole);
        for (long cut : new long[] {boundary - 1, boundary, boundary + 1}) {
            assertEquals(whole, split(p, new TreeSet<>(List.of(cut))), "cut at " + cut);
        }
        assertEquals(List.of(boundary), p.search(boundary - 1, boundary));
    }

    @Test
    void eventsExactlyOnHopStarts() {
        Subject a = K.object(1, K.coast(K.EARTH, 5, K.elements(K.MU_EARTH, 1.2e7, 0.3, 1.0, 0.5, 0.2, 0.3)));
        for (int k = 1; k <= 3; k++) {
            crossingAt(a, K.centre(K.EARTH), 5 + k * K.HOP, 20_000);
        }
    }

    @Test
    void eventsExactlyOnBurnStartsAndEnds() {
        Propulsion engine = new Propulsion(1000, 20_000, 3000);
        FlightState anchor = new FlightState(0, K.elements(K.MU_EARTH, 7e6, 0.05, 1.0, 0.2, 0, 0), 500);
        PoweredTrajectory t = new PoweredTrajectory(K.CATALOG, K.EARTH, engine, anchor,
            List.of(new Burn(100 * K.S + 1, 200 * K.S + 3, 1, K.v(0, 1, 0), K.v(0, 0, 0))), false);
        Subject a = K.object(1, t);
        crossingAt(a, K.centre(K.EARTH), 100 * K.S + 1, 20_000);
        crossingAt(a, K.centre(K.EARTH), 200 * K.S + 3, 20_000);
    }

    @Test
    @SuppressWarnings("deprecation")     // REANCHOR, which no core trajectory reports any more
    void eventsExactlyOnSegmentBoundariesOfASuiteTrajectory() {
        Trajectory line = Paths.linear(0, -5000, 0, 0, 1000, 0, 0);
        Subject b = K.centre(K.EARTH);
        // The entry at d <= 1000 is at 4 s exactly.
        for (long cut : new long[] {4 * K.S - 1, 4 * K.S, 4 * K.S + 1}) {
            Subject a = K.object(1, new Paths.Segmented(line, new long[] {cut},
                List.of(Segment.Cause.MODEL_CHANGE)));
            assertEquals(List.of(4 * K.S, 6 * K.S + 1),
                K.search().crossings(a, b, 1000, 0, 10 * K.S).instants(), "cut at " + cut);
        }
        long[] many = new long[41];
        List<Segment.Cause> causes = new ArrayList<>();
        for (int i = 0; i < many.length; i++) {
            many[i] = 4 * K.S - 20 + i;
            causes.add(Segment.Cause.REANCHOR);
        }
        Subject a = K.object(1, new Paths.Segmented(line, many, causes));
        assertEquals(List.of(4 * K.S, 6 * K.S + 1), K.search().crossings(a, b, 1000, 0, 10 * K.S).instants());
    }

    @Test
    void anchorsShiftedByOneAndThreeMicrosecondsShiftEveryCrossing() {
        KeplerCoastPair base = crossingOrbits(0);
        Pair p = new Pair("base", K.object(1, base.a()), K.object(2, base.b()), 50_000, 0, K.DAY);
        List<Long> at0 = p.search(0, K.DAY);
        Subject low0 = K.object(3, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 6716225, 0.038, 0, 0, 0, 0)));
        List<Long> atmosphere0 = K.search()
            .crossings(low0, K.centre(K.EARTH), K.ATMOSPHERE, 0, K.DAY).instants();
        for (long shift : new long[] {1, 3}) {
            KeplerCoastPair moved = crossingOrbits(shift);
            Pair q = new Pair("moved", K.object(1, moved.a()), K.object(2, moved.b()), 50_000, shift,
                K.DAY + shift);
            assertEquals(at0.stream().map(t -> t + shift).toList(), q.search(shift, K.DAY + shift));
            Subject low = K.object(3,
                K.coast(K.EARTH, shift, K.elements(K.MU_EARTH, 6716225, 0.038, 0, 0, 0, 0)));
            assertEquals(atmosphere0.stream().map(t -> t + shift).toList(), K.search()
                .crossings(low, K.centre(K.EARTH), K.ATMOSPHERE, shift, K.DAY + shift).instants());
        }
    }
}
