package spacemod.motion;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import spacemod.frames.AstroState;
import spacemod.motion.CoastCases.Family;

/**
 * The cost of {@link Coast} (CORE-14 R10) over 2,048 supported ellipses and hyperbolas, cycled: making
 * one, and asking for a state within 30 days, about 100,000 years away, and near the clock limit.
 *
 * <p>Run with {@code ./gradlew :core:jmh}.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(3)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 10, time = 1)
public class CoastBenchmark {
    private static final int SIZE = 2048;
    private static final Family[] FAMILIES = {Family.NEARLY_CIRCULAR, Family.ORDINARY, Family.ORDINARY,
        Family.ELONGATED, Family.VERY_ELONGATED, Family.HYPERBOLIC};

    @State(Scope.Thread)
    public static class Workload {
        final AstroState[] anchors = new AstroState[SIZE];
        final double[] mu = new double[SIZE];
        final Coast[] coasts = new Coast[SIZE];
        final long[] month = new long[SIZE];
        final long[] centuries = new long[SIZE];
        final long[] limit = new long[SIZE];
        int next;

        @Setup
        public void setUp() {
            SplittableRandom g = new SplittableRandom(14);
            for (int i = 0; i < SIZE; i++) {
                CoastCases.Case c = CoastCases.random(g, FAMILIES[i % FAMILIES.length]);
                anchors[i] = new AstroState("body", 0, c.start());
                mu[i] = c.mu();
                coasts[i] = c.coast(0);
                month[i] = g.nextLong(1, 30 * 86_400_000_000L);
                centuries[i] = 100_000 * CoastCases.YEAR + g.nextLong(CoastCases.YEAR);
                limit[i] = CoastCases.LIMIT - g.nextLong(CoastCases.YEAR);
            }
        }

        int next() {
            return next = next + 1 & SIZE - 1;
        }
    }

    @Benchmark
    public Coast of(Workload w) {
        int i = w.next();
        return Coast.of(w.anchors[i], w.mu[i]);
    }

    @Benchmark
    public CoastResult atWithin30Days(Workload w) {
        int i = w.next();
        return w.coasts[i].at(w.month[i]);
    }

    @Benchmark
    public CoastResult at100000Years(Workload w) {
        int i = w.next();
        return w.coasts[i].at(w.centuries[i]);
    }

    @Benchmark
    public CoastResult atTheClockLimit(Workload w) {
        int i = w.next();
        return w.coasts[i].at(w.limit[i]);
    }
}
