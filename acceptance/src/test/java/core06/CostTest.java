package core06;

import static core06.C.DAY;
import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;

/** Acceptance criterion 7, second half: R8. Run alone, with no other heavy load. */
@Tag("performance")
class CostTest {
    @Test
    void everyTickOfASixHourBurn() throws Exception {
        C.Spec s = spec(EARTH, 900, 0.5, 30_000, 0, a(6771000, 0, 0), a(0, 7672.6, 0), 100,
            burn(0, 21_600 * S, 1, a(0, 1, 0), NONE));
        FutureTask<Long> task = new FutureTask<>(() -> {
            long begin = System.nanoTime();
            FlightPath path = s.path();
            for (int k = 1; k <= 432_000; k++) {
                if (!(path.at(k * 50_000L) instanceof FlightResult.Success)) {
                    throw new AssertionError("at(" + k * 50_000L + ") did not succeed");
                }
            }
            return System.nanoTime() - begin;
        });
        start(task);
        try {
            double seconds = task.get(120, TimeUnit.SECONDS) / 1e9;
            System.out.printf("R8: 432000 increasing calls took %.3f s%n", seconds);
            assertTrue(seconds < 30, "R8: 432000 calls took " + seconds + " s, limit 30 s");
        } catch (TimeoutException e) {
            fail("R8: 432000 calls had not finished after 120 s, limit 30 s");
        }
    }

    private static void start(FutureTask<?> task) {
        Thread t = new Thread(task, "core06-cost");
        t.setDaemon(true);
        t.start();
    }

    private static C.Spec one(double mu, double dry, double thrust, double ve, double[] r, double[] v, double p,
                              double[] omega) {
        return spec(mu, dry, thrust, ve, 0, r, v, p, burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), omega));
    }

    @TestFactory
    Stream<DynamicTest> everyCallOnASingleBurnPathReturns() {
        record Case(String id, C.Spec spec, long t) {}
        double[] o = a(0, 0, 0);
        double[] leoR = a(7e6, 0, 0);
        double[] leoV = a(0, 7546, 0);
        List<Case> cases = new ArrayList<>(List.of(
            new Case("open-ended at Long.MAX_VALUE, never dry", one(EARTH, 1000, 1e-12, 1e5, leoR, leoV, 1e9, NONE), Long.MAX_VALUE),
            new Case("free space at Long.MAX_VALUE, never dry", one(0, 1000, 1e-12, 1e5, o, o, 1e9, NONE), Long.MAX_VALUE),
            new Case("thirty days of thrust", one(EARTH, 1000, 1e-3, 1e5, leoR, leoV, 1e6, NONE), 30 * DAY),
            new Case("fast turning for 6 h", one(EARTH, 1000, 1, 3e4, leoR, leoV, 100, a(0, 0, 10)), 21_600 * S),
            new Case("huge turn rate", one(EARTH, 1000, 1, 3e4, leoR, leoV, 100, a(0, 0, 1e12)), 21_600 * S),
            new Case("maximal turn rate", one(0, 1000, 1, 3e4, o, o, 100, a(1e300, 1e300, 1e300)), 100 * S),
            new Case("deep in the well", one(2e20, 1000, 1, 3e4, a(10, 0, 0), a(0, 1, 0), 100, NONE), 21_600 * S),
            new Case("through the centre", one(EARTH, 1000, 1, 3e4, a(0, -7e6, 0), a(0, 9e4, 0), 100, NONE), 400 * S),
            new Case("enormous acceleration", one(EARTH, 1e-6, 1e12, 1e15, leoR, leoV, 1, NONE), 10 * S),
            new Case("enormous mass ratio", one(0, 1e-12, 1e3, 3e3, o, o, 1e12, NONE), Long.MAX_VALUE / 2),
            new Case("tiny exhaust velocity", one(EARTH, 1000, 1e6, 1e-12, leoR, leoV, 100, NONE), 100 * S),
            new Case("dry early, long coast", one(EARTH, 1000, 3e4, 3e3, leoR, leoV, 100, NONE), 40 * DAY),
            new Case("huge values", one(1e300, 1e300, 1e300, 1e300, a(1e300, 0, 0), a(0, 1e300, 0), 1e300, NONE), S)));
        return cases.stream().map(c -> DynamicTest.dynamicTest("R8 " + c.id, () -> {
            FlightPath path = c.spec.path();
            FutureTask<FlightResult> task = new FutureTask<>(() -> path.at(c.t));
            start(task);
            long begin = System.nanoTime();
            try {
                FlightResult result = task.get(30, TimeUnit.SECONDS);
                if (result instanceof FlightResult.Success ok) {
                    C.assertFinite(ok.state());
                }
                System.out.printf("R8: %s returned %s after %.3f s%n", c.id,
                    result instanceof FlightResult.Failure f ? f.reason() : "Success", (System.nanoTime() - begin) / 1e9);
            } catch (TimeoutException e) {
                fail("R8: at(" + c.t + ") had not returned after 30 s: " + c.id + " " + c.spec);
            } catch (ExecutionException e) {
                throw new AssertionError("R1: at(" + c.t + ") threw instead of returning a result: " + c.id + " " + c.spec, e.getCause());
            }
        }));
    }
}
