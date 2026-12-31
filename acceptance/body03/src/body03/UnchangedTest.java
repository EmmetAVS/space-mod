package body03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Acceptance criterion 6: R7, bit equality with the build on main at approval. */
class UnchangedTest {
    private static final double[] MU = {3.98600435507e14, 4.902800118e12};
    private static final double[] RADIUS = {6_371_008.8, 1_737_400};
    private static final String[] BODY = {"spacemod:earth", "spacemod:moon"};

    private static double[] orbit(Random g, int body) {
        double r = RADIUS[body] * (1.05 + Math.pow(g.nextDouble(), 3) * 20);
        double v = Math.sqrt(MU[body] / r) * (0.6 + 1.1 * g.nextDouble());
        double a = g.nextDouble() * 6.28;
        double tilt = g.nextDouble() * 3;
        double climb = g.nextDouble() - 0.5;
        double tx = -Math.sin(a);
        double ty = Math.cos(a);
        return new double[] {r * Math.cos(a), r * Math.sin(a) * Math.cos(tilt), r * Math.sin(a) * Math.sin(tilt),
            v * (tx * Math.cos(climb) + Math.cos(a) * Math.sin(climb)),
            v * (ty * Math.cos(climb) + Math.sin(a) * Math.sin(climb)) * Math.cos(tilt),
            v * (ty * Math.cos(climb) + Math.sin(a) * Math.sin(climb)) * Math.sin(tilt)};
    }

    private static long micros(Random g, double hi) {
        return (long) Math.exp(g.nextDouble() * Math.log(hi));
    }

    private static void same(List<String> was, List<String> now, String what) {
        assertEquals(was.size(), now.size(), what);
        for (int i = 0; i < was.size(); i++) {
            assertEquals(was.get(i), now.get(i), what);
        }
    }

    @Test
    void coasts() {
        Random g = new Random(7);
        long states = 0;
        for (int i = 0; i < 1500; i++) {
            int body = i % 2;
            double[] s = orbit(g, body);
            long anchor = i % 3 == 0 ? 0 : micros(g, 1e17);
            long[] times = new long[40];
            for (int k = 0; k < times.length; k++) {
                times[k] = k == 0 ? 0 : micros(g, k % 4 == 0 ? 4e18 : 1e13);
            }
            List<String> was = Was.coast(BODY[body], MU[body], s, anchor, times);
            same(was, Now.coast(BODY[body], MU[body], s, anchor, times), "orbit " + i);
            states += was.stream().filter(x -> x.contains("Success")).count();
        }
        assertTrue(states > 100_000, "suite setup: " + states);
    }

    @Test
    void poweredFlight() {
        Random g = new Random(11);
        long states = 0;
        for (int i = 0; i < 400; i++) {
            int body = i % 2;
            double[] s = orbit(g, body);
            double[][] burns = new double[3][];
            long start = micros(g, 1e9);
            for (int b = 0; b < 3; b++) {
                long end = start + 1 + micros(g, 6e8);
                double x = g.nextDouble() - 0.5;
                double y = g.nextDouble() - 0.5;
                double z = g.nextDouble() - 0.5;
                double n = Math.sqrt(x * x + y * y + z * z);
                burns[b] = new double[] {start, end, 0.1 + 0.9 * g.nextDouble(), x / n, y / n, z / n,
                    0, 0, b == 1 ? 0.002 : 0};
                start = end + 1 + micros(g, 1e9);
            }
            long[] times = new long[60];
            for (int k = 0; k < times.length; k++) {
                times[k] = k < 6 ? (long) burns[k / 2][k % 2] : micros(g, 2e10);
            }
            double propellant = i % 4 == 0 ? 20 : 2000;
            List<String> was = Was.flight(MU[body], s, propellant, burns, times);
            same(was, Now.flight(MU[body], s, propellant, burns, times), "flight " + i);
            states += was.stream().filter(x -> x.contains("Success")).count();
        }
        assertTrue(states > 10_000, "suite setup: " + states);
    }

    @Test
    void constantsAndTheOtherBodiesAxes() {
        assertEquals(Was.bodies(), Now.bodies());
        Random g = new Random(13);
        for (int i = 0; i < 20_000; i++) {
            long t = micros(g, 9e18) * (i % 5 == 0 ? -1 : 1);
            same(Was.axes(t), Now.axes(t), "axes at " + t);
        }
    }
}
