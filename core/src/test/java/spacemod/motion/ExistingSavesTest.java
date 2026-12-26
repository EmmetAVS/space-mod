package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;

/**
 * CORE-14 R8: how far a craft of an existing save moves from where the previous build, which computed
 * {@link HopCoast}, would have put it within 30 days of its saved state.
 */
@SuppressWarnings("deprecation") // the former 30-day hops
class ExistingSavesTest {
    /** @param metres the change, or 0 if the orbit reaches beyond 10¹² m, which the spec's table leaves out */
    private record Change(double metres, double overLimit) {
        Change max(Change o) {
            return new Change(Math.max(metres, o.metres), Math.max(overLimit, o.overLimit));
        }
    }

    private static Change largest(int body, boolean elongated, int count) {
        double mu = CoastCases.BODIES[body][0];
        double radius = CoastCases.BODIES[body][1];
        return IntStream.range(0, count).parallel().mapToObj(i -> {
            SplittableRandom g = new SplittableRandom(100L * i + 10 * body + (elongated ? 1 : 0));
            double e = elongated ? 0.72 + 0.27 * g.nextDouble() : 0.72 * g.nextDouble();
            double rp = radius * CoastCases.logUniform(g, 1, body == 2 ? 2000 : 200);
            StateVector s = CoastCases.conic(g, mu, rp, e, Math.PI * (2 * g.nextDouble() - 1));
            AstroState saved = new AstroState("body", 1_234_567, s);
            long t = saved.t() + g.nextLong(HopCoast.HOP_MICROS + 1);
            StateVector now = ((CoastResult.Success) Coast.of(saved, mu).at(t)).state().state();
            StateVector before = ((CoastResult.Success) HopCoast.stateAt(saved, mu, t)).state().state();
            double metres = now.position().minus(before.position()).norm();
            // CORE-01's limit is at least 0.01 m + 1e-14·max(|r₀|, |r|), and R2's is that.
            double limit = 2 * (0.01 + 1e-14 * Math.max(s.position().norm(), now.position().norm()));
            return new Change(rp * (1 + e) / (1 - e) > 1e12 ? 0 : metres, metres / limit);
        }).reduce(new Change(0, 0), Change::max);
    }

    private static void check(int count) {
        for (int kind = 0; kind < 2; kind++) {
            for (int body = 0; body < 3; body++) {
                Change worst = largest(body, kind == 1, count);
                System.out.printf("%s about %s: worst change %.3g m, %.3f of the limit%n",
                        kind == 1 ? "e 0.72 to 0.99" : "e below 0.72",
                        new String[] {"Earth", "Moon", "Sun"}[body], worst.metres, worst.overLimit);
                assertTrue(worst.overLimit <= 1, worst::toString);
            }
        }
    }

    @Test
    void existingOrbitsBarelyMove() {
        check(5_000);
    }

    @Test
    @Tag("slow")
    void existingOrbitsBarelyMoveLarge() {
        check(100_000);
    }
}
