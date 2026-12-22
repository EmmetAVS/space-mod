package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.trajectory.KeplerCoast;

/** Acceptance item 5: crossings so slow that the computed distance changes side many times. */
@Timeout(900)
final class SlowCrossingTest {
    /** A noisy pass: distance {@code distance} from the centre, radial speed {@code speed}. */
    record Slow(double distance, double speed) {
        @Override
        public String toString() {
            return "d=" + distance + " v=" + speed;
        }

        double amplitude() {
            return Math.max(speed * 100e-6, 4 * Math.ulp(distance));
        }

        /** Crosses the threshold {@code distance} near instant {@code centre}. */
        Subject subject(long centre) {
            double x = distance - speed * (centre / 1e6);
            return K.object(1, new Paths.Noisy(0, new double[] {x, 0, 0}, new double[] {speed, 0, 0},
                amplitude()));
        }

        long halfWindow() {
            return (long) (3 * amplitude() / speed * 1e6) + 200;
        }
    }

    static Stream<Slow> noisy() {
        return Stream.of(new Slow(7e6, 1e-5), new Slow(7e6, 1e-3), new Slow(7e6, 1e-2),
            new Slow(4e8, 1e-4), new Slow(4e8, 1e-2), new Slow(1.5e11, 1e-2), new Slow(1.5e11, 1e-3));
    }

    /** Searches the whole span, retrying after each work limit, and returns every instant. */
    static List<Long> all(EventSearch search, Subject a, Subject b, double threshold, long from, long to) {
        List<Long> out = new ArrayList<>();
        long at = from;
        for (int i = 0; i < 1000; i++) {
            EventSearch.Crossings c = search.crossings(a, b, threshold, at, to);
            out.addAll(c.instants());
            if (c.end() == EventSearch.End.COMPLETE) {
                assertEquals(to, c.completeThrough());
                return out;
            }
            assertEquals(EventSearch.End.WORK_LIMIT, c.end());
            assertTrue(c.completeThrough() > at && c.completeThrough() < to, "no progress from " + at);
            at = c.completeThrough();
        }
        throw new AssertionError("no end after 1000 retries, reached " + at);
    }

    @ParameterizedTest
    @MethodSource("noisy")
    void everyAlternationIsReported(Slow s) {
        for (long centre : new long[] {50 * K.S + 17, 3600 * K.S}) {
            Subject a = s.subject(centre);
            Subject b = K.centre(K.EARTH);
            LongToDoubleFunction d = Ref.d(a, b);
            long from = centre - s.halfWindow();
            long to = centre + s.halfWindow();
            List<Long> truth = Ref.brute(d, s.distance(), from, to);
            assertTrue(truth.size() > 3, "suite setup: only " + truth.size() + " changes");
            EventSearch search = K.search();
            assertEquals(truth, all(search, a, b, s.distance(), from, to), "centre " + centre);
            assertEquals(d.applyAsDouble(from) <= s.distance(),
                search.crossings(a, b, s.distance(), from, to).insideAtStart());
            // The same crossing inside a long span.
            List<Long> found = all(search, a, b, s.distance(), 0, 2 * centre);
            assertEquals(truth, found, "long span, centre " + centre);
        }
    }

    @Test
    void marginCoversBothSubjectsNoise() {
        double distance = 2e7;
        double speed = 1e-3;
        Subject a = K.object(1, new Paths.Noisy(0, new double[] {distance - speed * 100, 0, 0},
            new double[] {speed, 0, 0}, 2e-7));
        Subject b = K.object(2, new Paths.Noisy(0, new double[] {0, 0, 0}, new double[] {0, 0, 0}, 2e-7, 1L << 40));
        long from = 100 * K.S - 1500;
        long to = 100 * K.S + 1500;
        List<Long> truth = Ref.brute(Ref.d(a, b), distance, from, to);
        assertTrue(truth.size() > 10, "suite setup: " + truth.size());
        assertEquals(truth, all(K.search(), a, b, distance, from, to));
        assertEquals(truth, all(K.search(), a, b, distance, 0, 200 * K.S));
    }

    /** A real coast: the threshold is met near an apsis, where the radial speed is {@code speed}. */
    record Real(String body, double a, double e, double speed, long half) {
        @Override
        public String toString() {
            return body + " a=" + a + " radial speed=" + speed;
        }
    }

    static Stream<Real> coasts() {
        return Stream.of(
            new Real(K.EARTH, 7e6, 0.01, 1e-5, 800_000), new Real(K.EARTH, 7e6, 0.01, 1e-3, 100_000),
            new Real(K.EARTH, 7e6, 0.01, 1e-2, 40_000), new Real(K.EARTH, 4e8, 0.05, 1e-4, 200_000),
            new Real(K.EARTH, 4e8, 0.05, 1e-2, 40_000), new Real(K.SUN, 1.5e11, 0.02, 1e-2, 150_000),
            new Real(K.SUN, 1.5e11, 0.02, 1e-3, 500_000));
    }

    @ParameterizedTest
    @MethodSource("coasts")
    void realCoastNearAnApsis(Real r) {
        double mu = K.CATALOG.body(r.body()).mu();
        long periapsis = 10 * K.S;
        KeplerCoast coast = K.coastThrough(r.body(), 0, periapsis, K.elements(mu, r.a(), r.e(), 0, 0.3, 0.2, 0.1));
        // Radial acceleration at periapsis is e mu / r^2, so this is when the radial speed is reached.
        double rp = r.a() * (1 - r.e());
        long centre = periapsis + Math.round(r.speed() / (r.e() * mu / (rp * rp)) * 1e6);
        Subject a = K.object(1, coast);
        Subject b = K.centre(r.body());
        LongToDoubleFunction d = Ref.d(a, b);
        double threshold = d.applyAsDouble(centre);
        long from = centre - r.half();
        long to = centre + r.half();
        List<Long> truth = Ref.brute(d, threshold, from, to);
        assertTrue(!truth.isEmpty(), "suite setup: no change");
        assertEquals(truth, all(K.search(), a, b, threshold, from, to));
        long mid = centre + 1;
        List<Long> parts = new ArrayList<>(all(K.search(), a, b, threshold, from, mid));
        parts.addAll(all(K.search(), a, b, threshold, mid, to));
        assertEquals(truth, parts, "split at " + mid);
    }
}
