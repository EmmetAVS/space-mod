package spacemod.orbit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Checks the engine's near-radial rule against near_one.py: wrong answers and the slowest call. */
public final class Fractions {
    public static void main(String[] a) throws Exception {
        List<String> rows = Files.readAllLines(Path.of(a[0]));
        int[] tally = new int[4];
        double slowest = 0;
        String slow = "";
        long limit = System.nanoTime() + 50_000_000_000L;
        int done = 0;
        for (String row : rows) {
            if (System.nanoTime() > limit) {
                break;
            }
            done++;
            String[] p = row.split(",");
            double[] n = new double[9];
            for (int i = 0; i < 9; i++) {
                n[i] = Double.parseDouble(p[i]);
            }
            boolean inside = p[9].equals("1");
            StateVector s = new StateVector(new Vector3(n[1], n[2], n[3]), new Vector3(n[4], n[5], n[6]));
            long t = System.nanoTime();
            PropagationResult r = new KeplerPropagator(new SolverSettings(64, 0x1p-51, n[8])).propagate(s, n[0], n[7]);
            double ms = (System.nanoTime() - t) / 1e6;
            if (ms > slowest && done > 200) {
                slowest = ms;
                slow = row;
            }
            boolean refused = r instanceof PropagationResult.Failure f
                    && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE;
            boolean other = r instanceof PropagationResult.Failure && !refused;
            tally[inside ? 0 : 1]++;
            if (refused != inside || other) {
                tally[inside ? 2 : 3]++;
                if (tally[2] + tally[3] <= 3) {
                    System.out.println("wrong: expected inside=" + inside + ", got "
                            + (r instanceof PropagationResult.Failure f ? f.reason() + " " + f.message() : "Success") + " in " + ms
                            + " ms: " + row);
                }
            }
        }
        System.out.printf("%d of %d rows; inside %d (wrongly accepted %d), outside %d (wrong %d); slowest %.1f ms: %s%n",
                done, rows.size(), tally[0], tally[2], tally[1], tally[3], slowest, slow);
    }
}
