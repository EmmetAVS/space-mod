package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/**
 * Reproducible performance measurement with the accuracy achieved on the same workload.
 * Run with: ./gradlew :acceptance:performanceTest (report: performance.txt).
 *
 * <p>Workloads: (1) every supported reference case except the 1-year ones, cycled
 * (circular to e = 10, near-parabolic, near-radial, 3-D, envelope); (2) one 1/20 s step
 * from an evolving circular low orbit. Warm-up 5 s, then 10 measured rounds of at least
 * 1 s each, single thread. The only pass limit is the documented product ceiling of
 * 2.5 us mean per propagation (docs/orbit-engine.md, "Threshold"), chosen because it
 * is a requirement-level number robust to machine noise; the documented 585 ns
 * regression threshold refers to the engine's own JMH workload and is not re-asserted.
 */
@Tag("performance")
class PerformanceMeasurementTest {

    static volatile double sink;

    record Input(StateVector s, double mu, double dt) {}

    static double round(Engine e, Input[] work, long minNanos) {
        long ops = 0;
        double acc = 0;
        long t0 = System.nanoTime();
        long t;
        do {
            for (Input in : work) {
                PropagationResult r = e.propagate(in.s(), in.mu(), in.dt());
                if (r instanceof PropagationResult.Success s) {
                    acc += s.state().position().x();
                }
            }
            ops += work.length;
            t = System.nanoTime();
        } while (t - t0 < minNanos);
        sink = acc;
        return (double) (t - t0) / ops;
    }

    static double chainedRound(Engine e, Fixture start, long minNanos) {
        StateVector s = start.initial();
        long ops = 0;
        long t0 = System.nanoTime();
        long t;
        do {
            for (int i = 0; i < 10000; i++) {
                PropagationResult r = e.propagate(s, start.mu(), 0.05);
                s = ((PropagationResult.Success) r).state();
            }
            ops += 10000;
            t = System.nanoTime();
        } while (t - t0 < minNanos);
        sink = s.position().x();
        return (double) (t - t0) / ops;
    }

    static String stats(double[] r) {
        double mean = Arrays.stream(r).average().orElse(0);
        double sd = Math.sqrt(Arrays.stream(r).map(x -> (x - mean) * (x - mean)).sum() / Math.max(1, r.length - 1));
        double[] s = r.clone();
        Arrays.sort(s);
        return String.format("mean %.1f ns/op, sd %.1f, min %.1f, median %.1f, max %.1f (%d rounds)", mean, sd, s[0],
                s[s.length / 2], s[s.length - 1], r.length);
    }

    @Test
    void measure() {
        Engine e = Engines.standard();
        List<Fixture> fx = Fixture.where(f -> f.expectSuccess() && !f.group().equals("year"));
        Input[] work = fx.stream().map(f -> new Input(f.initial(), f.mu(), f.dt())).toArray(Input[]::new);

        // accuracy on the same workload
        double worstRatio = 0;
        double maxPos = 0;
        double[] posErr = new double[fx.size()];
        for (int i = 0; i < fx.size(); i++) {
            Fixture f = fx.get(i);
            var s = (PropagationResult.Success) e.propagate(f.initial(), f.mu(), f.dt());
            Accuracy.Measured m = Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v());
            worstRatio = Math.max(worstRatio, m.worstRatio(Accuracy.limits(f)));
            maxPos = Math.max(maxPos, m.pos());
            posErr[i] = m.pos();
        }
        Arrays.sort(posErr);

        long warm = System.nanoTime();
        while (System.nanoTime() - warm < 5_000_000_000L) {
            round(e, work, 100_000_000L);
            chainedRound(e, Fixture.byId("chained-circ-1"), 100_000_000L);
        }
        double[] mix = new double[10];
        double[] chain = new double[10];
        for (int i = 0; i < 10; i++) {
            mix[i] = round(e, work, 1_000_000_000L);
            chain[i] = chainedRound(e, Fixture.byId("chained-circ-1"), 1_000_000_000L);
        }
        var rt = ManagementFactory.getRuntimeMXBean();
        List<String> out = new ArrayList<>();
        out.add("Task 001 acceptance performance measurement");
        out.add("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
        out.add("CPUs available: " + Runtime.getRuntime().availableProcessors() + ", max heap " + Runtime.getRuntime().maxMemory() / (1 << 20) + " MiB");
        out.add("JVM: " + System.getProperty("java.vm.name") + " " + System.getProperty("java.runtime.version") + " (" + System.getProperty("java.vendor") + ")");
        out.add("JVM arguments: " + rt.getInputArguments());
        out.add("Warm-up: 5 s alternating both workloads; measurement: 10 rounds >= 1 s each; single thread.");
        out.add(String.format("Workload 'reference mix' (%d supported reference cases, cycled): %s", work.length, stats(mix)));
        out.add(String.format("  accuracy on this workload: max position error %.3e m, median %.3e m, worst error/limit %.3f",
                maxPos, posErr[posErr.length / 2], worstRatio));
        out.add("Workload 'chained step' (one 0.05 s step from an evolving circular LEO state): " + stats(chain));
        Reports.write("performance.txt", out);
        out.forEach(System.out::println);
        double mean = Arrays.stream(mix).average().orElse(0);
        assertTrue(mean <= 2500, "mean " + mean + " ns per propagation exceeds the documented 2.5 us ceiling");
    }
}
