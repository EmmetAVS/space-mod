package core11jmh;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;

/** Runs {@link Envelope} as the stand-in for R6. Arguments: forks, warm-up and measured iterations. */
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
        double earlier = Double.NaN;
        for (RunResult r : results) {
            var p = r.getPrimaryResult();
            out.append(String.format("%s: %.1f +- %.1f ns/op%n", r.getParams().getBenchmark(), p.getScore(),
                p.getScoreError()));
            if (r.getParams().getBenchmark().endsWith(".candidate")) {
                candidate = p.getScore();
            } else if (r.getParams().getBenchmark().endsWith(".earlier")) {
                earlier = p.getScore();
            }
        }
        // B was set on the engine's own workload, which the verifier cannot read. On this stand-in
        // the matching statement is the ratio to the earlier propagator, B being its mean there.
        double ratio = candidate / earlier;
        boolean pass = candidate <= 2500 && ratio <= 518.8 / 345.9;
        out.append(String.format("candidate / earlier = %.3f%n", ratio));
        out.append(String.format("Stand-in workload (mean <= 2500 ns, ratio <= 1.5): %s%n", pass ? "pass" : "FAIL"));
        out.append("R6's 518.8 ns limit applies to the engine's envelope workload and is not decided here.%n"
            .formatted());
        System.out.print(out);
        Path dir = Path.of(System.getProperty("core11.reportDir"));
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("performance.txt"), out.toString());
        System.exit(pass ? 0 : 1);
    }
}
