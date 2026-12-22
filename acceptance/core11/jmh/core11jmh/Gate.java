package core11jmh;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;

/** Runs {@link Envelope} and applies R6's limits. Arguments: forks, warm-up and measured iterations. */
public final class Gate {
    private Gate() {}

    public static void main(String[] args) throws Exception {
        var options = new OptionsBuilder()
            .include("core11jmh.Envelope.*")
            .forks(Integer.parseInt(args[0]))
            .warmupIterations(Integer.parseInt(args[1]))
            .warmupTime(TimeValue.seconds(1))
            .measurementIterations(Integer.parseInt(args[2]))
            .measurementTime(TimeValue.seconds(1))
            .addProfiler(GCProfiler.class)
            .build();
        Collection<RunResult> results = new Runner(options).run();
        StringBuilder out = new StringBuilder();
        double candidate = Double.NaN;
        for (RunResult r : results) {
            var p = r.getPrimaryResult();
            out.append(String.format("%s: %.1f +- %.1f ns/op%n", r.getParams().getBenchmark(), p.getScore(),
                p.getScoreError()));
            if (r.getParams().getBenchmark().endsWith(".candidate")) {
                candidate = p.getScore();
            }
        }
        boolean pass = candidate <= 2500 && candidate <= 518.8;
        out.append(String.format("R6 (mean <= 518.8 ns and <= 2500 ns): %s%n", pass ? "pass" : "FAIL"));
        System.out.print(out);
        Path dir = Path.of(System.getProperty("core11.reportDir"));
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("performance.txt"), out.toString());
        System.exit(pass ? 0 : 1);
    }
}
