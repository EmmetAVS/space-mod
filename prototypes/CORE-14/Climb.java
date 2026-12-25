package spacemod.orbit;

import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Targeted search: from the worst of some random cases, keep small changes that make them worse.
 * "smooth": CORE-11's S1 over u x distance (2048 allowed). "error": error over the proposed limit.
 */
final class Climb {
    /** x: body, eccentricity (coded), log periapsis, anomaly fraction, log time, phase in the orbit. */
    static double score(boolean smooth, int body, double[] x) {
        double mu = new double[] {Orbits.EARTH, Orbits.MOON, Orbits.SUN}[body];
        double radius = new double[] {Orbits.R_EARTH, Orbits.R_MOON, Orbits.R_SUN}[body];
        double away = Math.pow(10, -x[0]);
        double e = x[1] < 0 ? 1 - away : 1 + away;
        if (!(e >= 0 && e <= 10)) {
            return -1;
        }
        double rp = radius * Math.exp(x[2]);
        double nu = x[3] * (e < 1 ? Math.PI : Math.acos(-1 / e));
        StateVector s = Orbits.conic(new SplittableRandom(11), mu, rp, e, nu);
        double r0 = s.position().norm();
        if (!(Math.abs(x[3]) < 1 && r0 > 0.5 * radius && r0 < 1.5e13)) {
            return -1;
        }
        LongCoast c = new LongCoast(s, mu);
        double near = Math.sinh(x[5]) * Math.sqrt(rp * rp * rp / mu);
        double at = near - c.start.hi();
        if (c.period != null) {
            if (Math.abs(near) > c.half) {
                return -1;
            }
            at += Math.rint(Math.exp(x[4]) / 1e6 / c.period.hi()) * c.period.hi();
        }
        long t = (long) (at * 1e6);
        if (!(at * 1e6 < 9e18 && t > 1)) {
            return -1;
        }
        double worst = -1;
        for (int k = -2; k <= 2; k++) {
            StateVector h = c.at(t + k);
            if (h == null || h.position().norm() < 0.5 * radius) {
                return -1;
            }
            if (smooth) {
                StateVector a = c.at(t + k + 1);
                StateVector z = c.at(t + k - 1);
                worst = Math.max(worst, a.position().minus(h.position()).minus(h.position().minus(z.position())).norm()
                        / (0x1p-53 * h.position().norm()));
            } else if (k == 0) {
                Ref ref = new Ref(s, mu).at(t);
                worst = Math.max(ref.positionError(h.position()) / (0.01 + 1e-14 * Math.max(r0, ref.distance())),
                        ref.velocityError(h.velocity()) / (1e-5 + 1e-14 * Math.max(s.velocity().norm(), ref.speed())));
            }
        }
        return worst;
    }

    static double[] random(SplittableRandom g) {
        return new double[] {16 * g.nextDouble() - 1, g.nextInt(3) == 0 ? 1 : -1, Math.log(0.5) + 8 * g.nextDouble(),
            2 * g.nextDouble() - 1, 43 * g.nextDouble(), 20 * g.nextDouble() - 10};
    }

    public static void main(String[] args) {
        boolean smooth = args[0].equals("smooth");
        int climbers = Integer.parseInt(args[1]);
        int steps = Integer.parseInt(args[2]);
        String[] name = {"Earth", "Moon", "Sun"};
        for (int b = 0; b < 3; b++) {
            final int body = b;
            double[][] best = IntStream.range(0, climbers).parallel().mapToObj(i -> {
                SplittableRandom g = new SplittableRandom(i * 7L + body);
                double[] x = null;
                double w = -1;
                for (int k = 0; k < steps / 4; k++) {
                    double[] y = random(g);
                    double v = score(smooth, body, y);
                    if (v > w) {
                        w = v;
                        x = y;
                    }
                }
                double size = 0.3;
                for (int k = 0; k < steps && x != null; k++) {
                    double[] y = x.clone();
                    int j = new int[] {0, 2, 3, 4, 5}[g.nextInt(5)];
                    y[j] += (g.nextDouble() - 0.5) * size * Math.pow(10, -6 * g.nextDouble());
                    double v = score(smooth, body, y);
                    if (v > w) {
                        w = v;
                        x = y;
                    }
                }
                return x == null ? new double[] {-1} : new double[] {w, x[0] * x[1], x[2], x[3], x[4], x[5]};
            }).toArray(double[][]::new);
            double[] top = Arrays.stream(best).max(Comparator.comparingDouble(x -> x[0])).orElseThrow();
            System.out.printf("%s %s: worst %.3f  at %s%n", name[b], args[0], top[0], Arrays.toString(top));
        }
    }
}
