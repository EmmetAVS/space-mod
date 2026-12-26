package spacemod.orbit;

import java.util.SplittableRandom;
import java.util.stream.IntStream;

/** How far the instant from which the prototype refuses is from the exact near-radial limit, in us. */
final class NearRadial {
    public static void main(String[] args) {
        double[] w = IntStream.range(0, Integer.parseInt(args[0])).parallel().mapToDouble(i -> {
            SplittableRandom g = new SplittableRandom(i * 57L);
            double mu = new double[] {Orbits.EARTH, Orbits.MOON, Orbits.SUN}[i % 3];
            double r0 = Orbits.logUniform(g, 1e6, 1e12);
            double q = Orbits.logUniform(g, 1e-9, 0.99e-6) * r0;
            double e = i % 2 == 0 ? 1 - q / r0 * (1 + g.nextDouble()) / 1.0 : 1 + Orbits.logUniform(g, 1e-9, 1);
            double cos = (q * (1 + e) / r0 - 1) / e;
            if (!(Math.abs(cos) <= 1)) {
                return -1;
            }
            StateVector s = Orbits.conic(g, mu, q, e, -Math.acos(cos));
            LongCoast c = new LongCoast(s, mu);
            if (c.enters == null || !(c.enters.hi() > 1e-3 && c.enters.hi() < 9e12)) {
                return -1;
            }
            long lo = 0;
            long hi = (long) (c.enters.hi() * 1e6) + 1_000_000;
            while (hi - lo > 1) {
                long m = lo + (hi - lo) / 2;
                if (c.at(m) == null) {
                    hi = m;
                } else {
                    lo = m;
                }
            }
            // Distance over radial speed at the first refused instant, from the reference.
            Ref r = new Ref(s, mu).at(hi);
            double d = r.distance();
            double rate = Ref.dot(r.pos, r.vel).doubleValue() / d;
            return Math.abs((d - 1e-6 * s.position().norm()) / rate) * 1e6;
        }).filter(x -> x >= 0).toArray();
        System.out.printf("near-radial: %d falls, first refused instant at most %.3f us from the exact limit%n", w.length, java.util.Arrays.stream(w).max().orElse(-1));
    }
}
