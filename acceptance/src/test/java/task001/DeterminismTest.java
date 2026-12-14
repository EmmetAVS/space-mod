package task001;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;
import spacemod.orbit.PropagationResult;

/**
 * Identical inputs give bit-identical physical results: repeated calls, fresh engine
 * instances, concurrent calls from 8 threads and a separate JVM process.
 */
class DeterminismTest {

    static final List<DeterminismProbe.Input> WORK = DeterminismProbe.workload();

    static void same(List<PropagationResult> a, List<PropagationResult> b, String what) {
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) {
            int k = i;
            assertArrayEquals(DeterminismProbe.bits(a.get(i)), DeterminismProbe.bits(b.get(i)),
                    () -> what + ": results differ for input " + WORK.get(k) + ": " + Accuracy.describe(a.get(k)) + " vs "
                            + Accuracy.describe(b.get(k)));
        }
    }

    @Test
    void repeatedAndFreshInstances() {
        Engine e = Engines.standard();
        var first = DeterminismProbe.runAll(e, WORK);
        same(first, DeterminismProbe.runAll(e, WORK), "same instance, repeated");
        same(first, DeterminismProbe.runAll(Engines.standard(), WORK), "fresh instance");
    }

    @Test
    void concurrentCalls() throws Exception {
        Engine shared = Engines.standard();
        var sequential = DeterminismProbe.runAll(shared, WORK);
        ForkJoinPool pool = new ForkJoinPool(8);
        try {
            var parallel = pool.submit(() -> WORK.parallelStream().map(i -> shared.propagate(i.s(), i.mu(), i.dt())).toList()).get();
            same(sequential, parallel, "8 threads sharing one instance");
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void separateProcess() throws Exception {
        String inProcess = DeterminismProbe.fingerprint(DeterminismProbe.runAll(Engines.standard(), WORK));
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        List<String> cmd = new ArrayList<>(List.of(java, "-cp", System.getProperty("java.class.path")));
        String engine = System.getProperty("acceptance.engine");
        if (engine != null) {
            cmd.add(1, "-Dacceptance.engine=" + engine);
        }
        cmd.add(DeterminismProbe.class.getName());
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String last = null;
        StringBuilder all = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                all.append(line).append('\n');
                last = line.trim();
            }
        }
        assertEquals(0, p.waitFor(), "probe process failed:\n" + all);
        assertEquals(inProcess, last, "fingerprint differs between JVM processes:\n" + all);
    }
}
