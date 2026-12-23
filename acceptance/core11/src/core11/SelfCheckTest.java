package core11;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Checks of the suite itself; no candidate code is judged here. */
class SelfCheckTest {
    /** The reference against CORE-01's 80-digit fixtures. */
    @Test
    void referenceAgreesWithTheEightyDigitFixtures() throws IOException {
        int checked = 0;
        double worst = 0;
        for (String line : Files.readAllLines(Path.of(System.getProperty("core11.fixtures")))) {
            String[] x = line.split(",");
            // The "chained" rows are solved for the sum of the steps, not for the printed dt.
            if (x.length < 23 || !x[2].equals("OK") || x[1].equals("chained")) {
                continue;
            }
            double[] r = {num(x[3]), num(x[4]), num(x[5])};
            double[] v = {num(x[6]), num(x[7]), num(x[8])};
            double mu = num(x[9]);
            Ref.State got = Ref.propagate(r, v, mu, DD.of(num(x[10])));
            double off = 0;
            double size = 0;
            for (int i = 0; i < 3; i++) {
                double d = new BigDecimal(x[11 + i]).subtract(exact(got.r()[i])).doubleValue();
                off += d * d;
                size += Math.pow(num(x[11 + i]), 2);
            }
            double relative = Math.sqrt(off / Math.max(size, C.dot(r, r)));
            worst = Math.max(worst, relative);
            checked++;
            assertTrue(relative < 1e-18, x[0] + ": relative error " + relative);
        }
        System.out.println("reference vs fixtures: " + checked + " cases, worst " + worst);
        assertTrue(checked > 700, "only " + checked);
    }

    private static double num(String s) {
        return Double.parseDouble(s);
    }

    private static BigDecimal exact(DD x) {
        return new BigDecimal(x.hi()).add(new BigDecimal(x.lo()));
    }

    /** Flying forwards and back, including millions of revolutions. */
    @Test
    void referenceReturnsOverManyRevolutions() {
        double[] r = {7e6, 0, 0};
        double[] v = {0, 7546.053290107542, 100};
        Ref.State far = Ref.at(r, v, C.EARTH, Long.MAX_VALUE);
        Ref.State a = Ref.at(r, v, C.EARTH, Long.MAX_VALUE - 1);
        Ref.State b = Ref.at(r, v, C.EARTH, Long.MAX_VALUE - 2);
        DD second = far.r()[0].sub(a.r()[0]).sub(a.r()[0].sub(b.r()[0]));
        assertTrue(Math.abs(second.value()) < 2e-11, "second difference " + second.value());
        assertTrue(Math.abs(far.radius() - C.norm(r)) < 2e4);
    }

    /** The ratios the spec quotes for main at approval, reproduced by this suite's S1. */
    @Test
    void earlierPropagatorReproducesTheSpecsRatios() {
        double[][] states = {Coasts.SPEC_A, Coasts.SPEC_B, Coasts.SPEC_C};
        double[] mus = {C.EARTH, C.MOON, C.EARTH};
        long[] t0 = {Coasts.T0_A, Coasts.T0_B, Coasts.T0_C};
        double[] quoted = {5025, 45586, 4775};
        var earlier = new core11.earlier.KeplerPropagator();
        for (int i = 0; i < 3; i++) {
            double[] s = states[i];
            var state = new core11.earlier.StateVector(new core11.earlier.Vector3(s[0], s[1], s[2]),
                new core11.earlier.Vector3(s[3], s[4], s[5]));
            double mu = mus[i];
            Smooth.Path p = t -> {
                var x = ((core11.earlier.PropagationResult.Success) earlier.propagate(state, mu, t / 1e6)).state();
                return new double[] {x.position().x(), x.position().y(), x.position().z(),
                    x.velocity().x(), x.velocity().y(), x.velocity().z()};
            };
            Smooth.Family f = new Smooth.Family("self");
            Smooth.scan(f, p, t0[i] - 1000, t0[i] + 1000, 0, "spec " + i);
            System.out.println("spec case " + "ABC".charAt(i) + " on the earlier propagator: " + f.s1);
            assertTrue(f.s1 > quoted[i] * 0.9 && f.s1 < quoted[i] * 1.1, i + ": " + f.s1);
            assertTrue(!f.failures.isEmpty(), "the checker must reject the earlier propagator");
        }
    }

    /** The statements can be met: the exact path rounded to doubles meets them with room. */
    @Test
    void exactPathsMeetBothStatements() {
        Random g = C.rng("self-ideal");
        Smooth.Family f = new Smooth.Family("ideal");
        for (var cases : java.util.List.of(Coasts.farReturns(), Coasts.steep(), Coasts.low(), Coasts.hopArrivals())) {
            for (int i = 0; i < cases.size(); i += 4) {
                Coasts.Coast c = cases.get(i);
                Smooth.Path p = t -> Ref.at(C.pos(c.state()), C.vel(c.state()), c.body().mu(), t).doubles();
                C.Elements el = c.elements();
                for (int k = 0; k < 200; k++) {
                    long t = 2 + C.logMicros(g, 1, c.horizon() - 4);
                    Smooth.s1(f, p, t, c.body().minDistance(), c.describe());
                    long s = t + C.logMicros(g, 1, 10 * C.S);
                    double[] ps = p.at(s);
                    double[] pt = p.at(t);
                    Smooth.s2(f, ps, pt, s, t, Smooth.coastDistance(ps, pt, s, t, el), c.body().mu(), 0,
                        c.body().minDistance(), c::describe);
                }
            }
        }
        System.out.println(f.summary());
        assertTrue(f.failures.isEmpty() && f.s1 < 16 && f.s2 < 64 && f.s1Count > 3000, f.summary());
    }
}
