package core11;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** R3, the {@code ExactPropagation.propagate} row. */
class SmoothCoastTest {
    private static void sweep(String name, List<Coasts.Coast> cases, int atLeast) {
        if (cases.size() < atLeast) {
            throw new AssertionError("suite defect: only " + cases.size() + " cases in " + name);
        }
        Smooth.Family f = Smooth.family("propagate-" + name);
        Random g = C.rng("sweep-" + name);
        for (Coasts.Coast c : cases) {
            Coasts.sweepPropagate(f, c, g, 600, 300);
        }
        System.out.println(name + ": " + cases.size() + " cases");
        f.check(true);
    }

    @Test
    void low() {
        sweep("low", Coasts.low(), 20);
    }

    @Test
    void eccentric() {
        sweep("eccentric", Coasts.eccentric(), 20);
    }

    @Test
    void nearParabolic() {
        sweep("near-parabolic", Coasts.nearParabolic(), 25);
    }

    @Test
    void hyperbolic() {
        sweep("hyperbolic", Coasts.hyperbolic(), 20);
    }

    @Test
    void lunar() {
        sweep("lunar", Coasts.lunar(), 30);
    }

    @Test
    void heliocentric() {
        sweep("heliocentric", Coasts.heliocentric(), 30);
    }

    @Test
    void fallsAndReturnsFromFarOut() {
        sweep("far-returns", Coasts.farReturns(), 90);
    }

    @Test
    void steepFalls() {
        sweep("steep", Coasts.steep(), 40);
    }

    /** Low orbits late in the hop, where the duration is coarsest as a double. */
    @Test
    void lateInTheHop() {
        Smooth.Family f = Smooth.family("propagate-late");
        Random g = C.rng("late");
        List<Coasts.Coast> cases = new java.util.ArrayList<>(Coasts.low());
        cases.addAll(Coasts.lunar());
        for (Coasts.Coast c : cases) {
            Smooth.Path p = Coasts.propagatePath(c);
            C.Elements el = c.elements();
            for (int i = 0; i < 400; i++) {
                long t = C.HOP - (long) (g.nextDouble() * (i % 2 == 0 ? 3 * C.DAY : 2000));
                Smooth.s1(f, p, t - 1, c.body().minDistance(), c.describe());
                long s = t - C.logMicros(g, 1, 10 * C.S);
                double[] ps = p.at(s);
                double[] pt = p.at(t);
                if (ps != null && pt != null) {
                    Smooth.s2(f, ps, pt, s, t, Smooth.coastDistance(ps, pt, s, t, el), c.body().mu(), 0,
                        c.body().minDistance(), c::describe);
                }
            }
        }
        f.check(true);
    }

    private static void referenceCase(String name, double mu, C.Body body, double[] state, long t0) {
        if (body.mu() != mu) {
            throw new AssertionError("suite defect");
        }
        Coasts.Coast c = new Coasts.Coast("spec-" + name, body, state, C.HOP);
        Smooth.Family f = Smooth.family("reference-" + name);
        Smooth.Path p = Coasts.propagatePath(c);
        // "S1 holds at every instant from t0 - 1000 to t0 + 1000".
        Smooth.scan(f, p, t0 - 1000, t0 + 1000, body.minDistance(), c.describe());
        C.Elements el = c.elements();
        double[] ps = p.at(t0);
        for (long dt = -1000; dt <= 1000; dt++) {
            if (dt != 0) {
                double[] pt = p.at(t0 + dt);
                Smooth.s2(f, ps, pt, t0, t0 + dt, Smooth.coastDistance(ps, pt, t0, t0 + dt, el), mu, 0,
                    body.minDistance(), c::describe);
            }
        }
        f.check(true);
        if (f.skipped != 0) {
            throw new AssertionError("R3 reference case " + name + ": every instant must be usable: " + f.summary());
        }
    }

    @Test
    void specReferenceA() {
        referenceCase("A", 3.98600435507e14, C.EARTH_BODY, Coasts.SPEC_A, Coasts.T0_A);
    }

    @Test
    void specReferenceB() {
        referenceCase("B", 4.902800118e12, C.MOON_BODY, Coasts.SPEC_B, Coasts.T0_B);
    }

    @Test
    void specReferenceC() {
        referenceCase("C", 3.98600435507e14, C.EARTH_BODY, Coasts.SPEC_C, Coasts.T0_C);
    }
}
