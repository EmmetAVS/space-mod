package core14jmh;

import core14.CostCases;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;

/** Runs {@link Cost} and the search for a slow single call. Arguments: forks, warm-up and measured iterations, inputs. */
public final class Gate {
    private static Object sink;

    private Gate() {}

    public static void main(String[] args) throws Exception {
        var out = new StringBuilder();
        boolean pass = slowestCall(out, args.length > 3 ? Integer.parseInt(args[3]) : 300_000);
        var options = new OptionsBuilder().include("core14jmh.Cost.*").forks(Integer.parseInt(args[0]))
            .warmupIterations(Integer.parseInt(args[1])).warmupTime(TimeValue.seconds(1))
            .measurementIterations(Integer.parseInt(args[2])).measurementTime(TimeValue.seconds(1)).build();
        Map<String, Double> ns = new HashMap<>();
        for (RunResult r : new Runner(options).run()) {
            var p = r.getPrimaryResult();
            String name = r.getParams().getBenchmark().replaceAll(".*\\.", "");
            ns.put(name, p.getScore());
            out.append(String.format("%s: %.1f +- %.1f ns%n", name, p.getScore(), p.getScoreError()));
        }
        double ratio = ns.get("atFar") / ns.get("atNear");
        out.append(String.format("atFar / atNear = %.3f (limit 1.5)%n", ratio));
        pass &= ns.get("atAny") <= 1000 && ns.get("atNear") <= 1000 && ns.get("atFar") <= 1000 && ns.get("of") <= 5000
            && ratio <= 1.5;
        out.append("R10 (at <= 1000 ns, of <= 5000 ns, ratio <= 1.5, no call above 1 ms): " + (pass ? "pass" : "FAIL") + "\n");
        System.out.print(out);
        Path dir = Path.of(System.getProperty("core14.reportDir"));
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("cost.txt"), out.toString());
        System.exit(pass ? 0 : 1);
    }

    /**
     * Times each call once. The slowest are timed again, and count with their fastest repeat, so
     * that only the time a call takes because of its inputs is left, not a pause of the machine.
     */
    private static boolean slowestCall(StringBuilder out, int count) {
        List<Object[]> inputs = CostCases.inputs(count);
        for (int round = 0; round < 2; round++) {       // the first warms up
            for (Object[] x : inputs) {
                sink = Coast.of((AstroState) x[0], (Double) x[1]).at((Long) x[2]);
            }
        }
        double worstOf = 0;
        double worstAt = 0;
        Object[] slow = null;
        for (Object[] x : inputs) {
            double[] best = time(x);
            for (int k = 0; k < 20 && Math.max(best[0], best[1]) > 50_000; k++) {
                double[] again = time(x);
                best[0] = Math.min(best[0], again[0]);
                best[1] = Math.min(best[1], again[1]);
            }
            if (Math.max(best[0], best[1]) > Math.max(worstOf, worstAt)) {
                slow = x;
            }
            worstOf = Math.max(worstOf, best[0]);
            worstAt = Math.max(worstAt, best[1]);
        }
        out.append(String.format("slowest single call of %d inputs: of %.1f us, at %.1f us (limit 1000), for %s mu=%s t=%s%n",
            inputs.size(), worstOf / 1000, worstAt / 1000, slow[0], slow[1], slow[2]));
        return worstOf <= 1e6 && worstAt <= 1e6;
    }

    private static double[] time(Object[] x) {
        long a = System.nanoTime();
        Coast c = Coast.of((AstroState) x[0], (Double) x[1]);
        long b = System.nanoTime();
        sink = c.at((Long) x[2]);
        long d = System.nanoTime();
        return new double[] {b - a, d - b};
    }
}
