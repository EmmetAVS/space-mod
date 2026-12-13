package spacemod.orbit.bench;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Throughput of {@link KeplerPropagator} on the same workloads the accuracy report uses
 * (ExecPlan 001, Milestone 5): every task reference case cycled ({@code referenceMix}), the
 * 2000-case envelope cycled ({@code envelope}), and one 1/20 s step from an evolving state
 * ({@code chainedStep}). {@code mathMix} and {@code strictMathMix} measure the cost of D5.
 *
 * <p>Run with {@code ./gradlew :core:jmh}; results in core/build/results/jmh/results.txt.
 */
@BenchmarkMode({Mode.AverageTime, Mode.SampleTime})
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(3)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 10, time = 1)
public class PropagatorBenchmark {

    /** One fixture row: μ, initial state and duration. */
    record Row(double mu, StateVector state, double dt) {
    }

    @State(Scope.Thread)
    public static class Workload {
        final KeplerPropagator propagator = new KeplerPropagator();
        Row[] referenceMix;
        Row[] envelope;
        int ref;
        int env;
        StateVector chained;
        double angle;

        @Setup
        public void setUp() {
            referenceMix = PropagatorBenchmark.load("spec_cases.csv");
            envelope = PropagatorBenchmark.load("envelope.csv");
            chained = new StateVector(new Vector3(7_000_000.0, 0, 0),
                    new Vector3(0, 7546.053290107542, 0));
        }
    }

    @Benchmark
    public PropagationResult referenceMix(Workload w) {
        Row r = w.referenceMix[w.ref];
        w.ref = w.ref + 1 == w.referenceMix.length ? 0 : w.ref + 1;
        return w.propagator.propagate(r.state, r.mu, r.dt);
    }

    @Benchmark
    public PropagationResult envelope(Workload w) {
        Row r = w.envelope[w.env];
        w.env = w.env + 1 == w.envelope.length ? 0 : w.env + 1;
        return w.propagator.propagate(r.state, r.mu, r.dt);
    }

    @Benchmark
    public PropagationResult chainedStep(Workload w) {
        PropagationResult r = w.propagator.propagate(w.chained, 3.986004418e14, 0.05);
        w.chained = ((PropagationResult.Success) r).state();
        return r;
    }

    @Benchmark
    public double mathMix(Workload w) {
        double x = w.angle += 0.001;
        return Math.sin(x) + Math.cos(x) + Math.sinh(x) + Math.cosh(x);
    }

    @Benchmark
    public double strictMathMix(Workload w) {
        double x = w.angle += 0.001;
        return StrictMath.sin(x) + StrictMath.cos(x) + StrictMath.sinh(x) + StrictMath.cosh(x);
    }

    static Row[] load(String name) {
        try (InputStream in = PropagatorBenchmark.class.getResourceAsStream("/reference/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + name);
            }
            BufferedReader reader =
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            reader.readLine();
            List<Row> rows = new ArrayList<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] c = line.split(",", -1);
                rows.add(new Row(Double.parseDouble(c[1]),
                        new StateVector(new Vector3(d(c[2]), d(c[3]), d(c[4])),
                                new Vector3(d(c[5]), d(c[6]), d(c[7]))), d(c[8])));
            }
            return rows.toArray(new Row[0]);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double d(String s) {
        return Double.parseDouble(s);
    }
}
