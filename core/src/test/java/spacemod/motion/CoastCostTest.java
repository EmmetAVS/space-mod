package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** CORE-14 R10: no input makes one call slow. The average cost is measured by {@code CoastBenchmark}. */
class CoastCostTest {
    private static final long LIMIT_NANOS = 1_000_000;

    /** Any finite double: most are absurd as distances or speeds, and all are allowed. */
    private static double any(SplittableRandom g, int spread) {
        return switch (g.nextInt(12)) {
            case 0 -> 0;
            case 1 -> Double.MIN_VALUE;
            case 2 -> Double.MAX_VALUE;
            default -> Math.scalb(2 * g.nextDouble() - 1, g.nextInt(-spread, spread));
        };
    }

    private static long instant(SplittableRandom g) {
        return switch (g.nextInt(6)) {
            case 0 -> Long.MIN_VALUE;
            case 1 -> Long.MAX_VALUE;
            case 2 -> CoastCases.LIMIT;
            default -> g.nextLong() >> g.nextInt(63);
        };
    }

    @Test
    void noInputIsSlow() {
        SplittableRandom g = new SplittableRandom(21);
        CoastCases.Family[] families = CoastCases.Family.values();
        long worst = 0;
        for (int i = 0; i < 300_000; i++) {
            AstroState anchor;
            double mu;
            if (i % 3 == 0) {
                CoastCases.Case c = CoastCases.random(g, families[g.nextInt(families.length)]);
                anchor = new AstroState("body", instant(g), c.start());
                mu = c.mu();
            } else {
                int spread = i % 3 == 1 ? 1000 : 60;
                anchor = new AstroState("body", instant(g), new StateVector(
                        new Vector3(any(g, spread), any(g, spread), any(g, spread)),
                        new Vector3(any(g, spread), any(g, spread), any(g, spread))));
                mu = Math.abs(any(g, spread));
            }
            long t = instant(g);
            long least = Long.MAX_VALUE;
            // A pause of the machine is not a slow input: only the fastest of some tries counts.
            for (int k = 0; k < 20 && least > LIMIT_NANOS / 10; k++) {
                long start = System.nanoTime();
                CoastResult result = Coast.of(anchor, mu).at(t);
                least = Math.min(least, System.nanoTime() - start);
                assertTrue(result != null);
            }
            worst = Math.max(worst, least);
            assertTrue(least < LIMIT_NANOS, () -> anchor + " mu " + mu + " at " + t);
        }
        System.out.printf("worst input takes %d ns to make and ask%n", worst);
    }
}
