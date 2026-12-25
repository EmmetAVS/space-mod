package spacemod.orbit;

import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Hashes of results about the Sun, Earth and Moon from outside half a radius, by outcome, to compare
 * the engine in core/src (CORE=1) with the patched one bit for bit. -Dcount per population, -Dseed.
 */
public final class Bits {
    public static void main(String[] a) {
        double[][] bodies = {{1.3271244e20, 695_700_000}, {3.98600435507e14, 6_371_008.8}, {4.902800118e12, 1_737_400}};
        int blocks = Integer.getInteger("count", 600_000) / 1000;
        for (String pop : System.getProperty("pops", "general,radial,hyp,flyout,ell,near1").split(",")) {
            String[] kinds = {"elliptic", "other success", "inside success", "failure"};
            long[][] h = IntStream.range(0, blocks).parallel().mapToObj(b -> {
                Random r = new Random(Long.getLong("seed", 77) * 1_000_003 + b);
                KeplerPropagator k = new KeplerPropagator();
                long[] o = new long[8];
                double[] body = bodies[b % 3];
                for (int i = 0; i < 1000; i++) {
                    Sweep.Case c = Sweep.draw(r, pop, body[0], body[0], body[1] / 2, 1.5e13);
                    if (c == null) {
                        continue;
                    }
                    PropagationResult res = k.propagate(c.s(), c.mu(), c.dt());
                    int kind = !(res instanceof PropagationResult.Success s) ? 3
                            : s.state().position().norm() < body[1] / 2 ? 2 : s.diagnostics().conic() == Conic.ELLIPTIC ? 0 : 1;
                    String text = res instanceof PropagationResult.Failure f ? f.reason().toString() : res.toString();
                    o[kind] = o[kind] * 31 + text.hashCode();
                    o[4 + kind]++;
                }
                return o;
            }).toArray(long[][]::new);
            StringBuilder out = new StringBuilder(pop);
            for (int j = 0; j < 4; j++) {
                int q = j;
                out.append(String.format(" | %s %d %016x", kinds[j], Arrays.stream(h).mapToLong(x -> x[4 + q]).sum(),
                        Arrays.hashCode(Arrays.stream(h).mapToLong(x -> x[q]).toArray()) * 0x9E3779B97F4A7C15L));
            }
            System.out.println(out);
        }
    }
}
