package spacemod.orbit;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Inputs next to CORE-01 verification report R001's defects D2 to D5, to see whether decision D36
 * removed each cause or only the reported cases. D3's neighbours go to a CSV for reference.py.
 */
public final class Neighbours {
    static final KeplerPropagator K = new KeplerPropagator();

    static String outcome(StateVector s, double mu, double dt, Map<String, Integer> tally) {
        String key;
        try {
            PropagationResult r = K.propagate(s, mu, dt);
            key = r instanceof PropagationResult.Success ? "success"
                    : ((PropagationResult.Failure) r).reason() + " (" + ((PropagationResult.Failure) r).message() + ")";
        } catch (RuntimeException e) {
            key = "THROWN " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        tally.merge(key, 1, Integer::sum);
        return key;
    }

    static void print(String title, Map<String, Integer> tally) {
        System.out.println(title);
        tally.forEach((k, v) -> System.out.println("   " + v + "  " + k));
    }

    static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    public static void main(String[] args) throws IOException {
        Random r = new Random(36);
        // D2: durations near zero, over random in-range states.
        Map<String, Integer> tiny = new TreeMap<>();
        for (int i = 0; i < 100_000; i++) {
            Seams.Case c = Seams.random(r, i % 3 == 0 ? "general" : i % 3 == 1 ? "near-circular-or-parabolic" : "near-radial");
            double[] sizes = {Double.MIN_VALUE, 1e-320, 1e-310, Double.MIN_NORMAL, 1e-300, 1e-200, 1e-100, 1e-30, 1e-12, 1e-6};
            double dt = (r.nextBoolean() ? 1 : -1) * sizes[i % sizes.length];
            if (outcome(c.s(), c.mu(), dt, tiny).startsWith("UNSUPPORTED")) {
                // The object must be able to cover its distance from the centre in |dt|.
                double r0 = c.s().position().norm();
                // |dt| over the shorter of the straight-line and free-fall times to the centre.
                double reach = Math.abs(dt) * Math.max(c.s().velocity().norm() / r0, Math.sqrt(c.mu() / (r0 * r0 * r0)));
                tiny.merge(reach < 0.5 ? "of those, too short to reach the centre" : "of those, long enough", 1, Integer::sum);
            }
        }
        print("D2 neighbours: 100,000 in-range states, |dt| from 4.9e-324 to 1e-6", tiny);

        // D4: states parallel to within rounding, in range.
        Map<String, Integer> parallel = new TreeMap<>();
        for (int i = 0; i < 100_000; i++) {
            double mu = Seams.logU(r, 1e-2, 2e20);
            double r0 = Seams.logU(r, 10, 1.5e13);
            double speed = Math.sqrt(2 * mu / r0) * Seams.logU(r, 0.05, 1.5) * (r.nextBoolean() ? 1 : -1);
            Vector3 hat = i % 2 == 0 ? Seams.unit(r) : v(0.6, 0.8, 0);
            Vector3 pos = hat.scale(r0);
            Vector3 vel = hat.scale(speed);
            if (i % 2 == 1) { // a subnormal or tiny third component
                double[] sizes = {Double.MIN_VALUE, 1e-320, 1e-310, 1e-300, 1e-200, 1e-160, 1e-100};
                vel = v(vel.x(), vel.y(), sizes[i % sizes.length]);
            }
            double dt = (r.nextBoolean() ? 1 : -1) * Math.min(30 * 86400.0, Math.sqrt(r0 * r0 * r0 / mu) * Seams.logU(r, 1e-4, 10));
            outcome(new StateVector(pos, vel), mu, dt, parallel);
        }
        print("D4 neighbours: 100,000 states parallel to within rounding", parallel);

        // D3: the six reported spans with the duration moved, for reference.py.
        double[][] d3 = {
            {398600441800000.0, 33565785.78737957, 241611.6441605562, -25244398.35466779, -176905.43706630138, -1270.9163670717437, 133052.79811902664, 189.46996854392694},
            {1.32712440018e+20, 124937148501.4859, 7121107151.025187, -82704284999.39574, -3077361047.2850146, -175401936.25416318, 2037111845.1040304, 40.59875375837505},
            {398600441800000.0, 26915126.793971855, 23549188.33249218, 22022980.691660073, -5922607.894647886, -5181934.12744973, -4846090.009215582, 4.544466738210179},
            {398600441800000.0, 26915126.79400365, 23549188.332487132, 22022980.691626612, -5922610.855947473, -5181936.718412979, -4846092.432257019, 4.54446446598705},
            {1.32712440018e+20, 138172954396.64297, 58380046322.01604, -69747705.94362241, -19374389.60592545, -8185933.113043045, 9821.82103243955, 7131.5651740707235},
            {1.32712440018e+20, 138172954396.6429, 58380046322.01618, -69747705.94332379, -19374389.59624798, -8185933.1089541875, 9821.82102753357, 7131.565177632778}};
        Map<String, Integer> moved = new TreeMap<>();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(System.getProperty("file"))))) {
            for (double[] c : d3) {
                StateVector s = new StateVector(v(c[1], c[2], c[3]), v(c[4], c[5], c[6]));
                for (int i = 0; i < 400; i++) {
                    double dt = c[7] * (1 + (i < 200 ? (i - 100) * 1e-9 : (i - 300) * 1e-4));
                    if (outcome(s, c[0], dt, moved).equals("success")) {
                        StateVector end = ((PropagationResult.Success) K.propagate(s, c[0], dt)).state();
                        String row = c[0] + "," + Seams.csv(s) + "," + dt + "," + Seams.csv(end);
                        out.println("D3,neighbour," + row + "," + Seams.csv(end));
                    }
                }
            }
        }
        print("D3 neighbours: the six spans with the duration moved by up to 1%", moved);
        // D5: extreme finite inputs never throw.
        double[] extremes = {Double.MAX_VALUE, -Double.MAX_VALUE, 1e300, -1e300, 1e155, 1e-155, 1e-300, 4.9e-324, -4.9e-324,
            0.0, -0.0, 1.0, -1.0, 7e6, 3.986004418e14};
        Map<String, Integer> extreme = new TreeMap<>();
        long slowest = 0;
        int overSecond = 0;
        int calls = Integer.getInteger("extreme", 2_000);
        for (int i = 0; i < calls; i++) {
            double[] x = new double[8];
            for (int j = 0; j < 8; j++) {
                x[j] = r.nextInt(3) == 0 ? (r.nextBoolean() ? 1 : -1) * Seams.logU(r, 1e-308, 1e308)
                        : extremes[r.nextInt(extremes.length)];
            }
            long start = System.nanoTime();
            outcome(new StateVector(v(x[0], x[1], x[2]), v(x[3], x[4], x[5])), Math.abs(x[6]), x[7], extreme);
            long took = System.nanoTime() - start;
            slowest = Math.max(slowest, took);
            overSecond += took > 1_000_000_000L ? 1 : 0;
        }
        Map<String, Integer> grouped = new TreeMap<>();
        extreme.forEach((k, n) -> grouped.merge(k.startsWith("THROWN") ? k : k.split(" \\(")[0], n, Integer::sum));
        print("D5 neighbours: " + calls + " extreme finite inputs", grouped);
        System.out.printf("   slowest call %.1f s, %d over 1 s%n", slowest / 1e9, overSecond);

    }
}
