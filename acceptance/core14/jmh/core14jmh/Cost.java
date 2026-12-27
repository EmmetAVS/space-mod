package core14jmh;

import core14.CostCases;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import spacemod.motion.Coast;

/** R10: the average cost of {@code at} and {@code of}. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class Cost {
    private final CostCases cases = new CostCases();
    private int i;

    private int next() {
        i = i + 1 == CostCases.N ? 0 : i + 1;
        return i;
    }

    @Benchmark
    public Object atAny() {
        int n = next();
        return cases.coasts[n].at(cases.any[n]);
    }

    @Benchmark
    public Object atNear() {
        int n = next();
        return cases.coasts[n].at(cases.near[n]);
    }

    @Benchmark
    public Object atFar() {
        int n = next();
        return cases.coasts[n].at(cases.far[n]);
    }

    @Benchmark
    public Object of() {
        int n = next();
        return Coast.of(cases.anchors[n], cases.mu[n]);
    }
}
