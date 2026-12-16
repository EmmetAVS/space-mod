package core06;

import static core06.C.NONE;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;

/** Contract, "Reference cases" A to F, against the published values. */
class ReferenceCasesTest {
    record Case(String id, C.Spec spec, long t, String[] r, String[] v) {}

    static List<Case> cases() {
        return List.of(
            new Case("A", spec(0, 1000, 50000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 4000,
                burn(0, 120_000_000L, 1, a(1, 0, 0), NONE)), 120_000_000L,
                new String[] {"84154.163166", "0", "0"}, new String[] {"1532.476871298", "0", "0"}),
            new Case("B", spec(0, 1000, 50000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 4000,
                burn(0, 360_000_000L, 1, a(1, 0, 0), NONE)), 360_000_000L,
                new String[] {"1009698.824238", "0", "0"}, new String[] {"4828.313737302", "0", "0"}),
            new Case("C", spec(3.98600435507e14, 5000, 200000, 3400, 0, a(6771000, 0, 0), a(0, 7672.6, 0), 15000,
                burn(0, 200_000_000L, 1, a(0, 1, 0), NONE)), 200_000_000L,
                new String[] {"6598277.178623", "1778151.510843", "0"},
                new String[] {"-1713.119716565", "10475.074668180", "0"}),
            new Case("D", spec(3.98600435507e14, 5000, 100000, 3400, 0, a(7000000, 0, 0), a(0, 7546, 0), 15000,
                burn(0, 1_000_000_000L, 0.5, a(0.6, 0.8, 0), a(0, 0, 0.5))), 1_000_000_000L,
                new String[] {"3307280.037367", "6169041.955038", "0"},
                new String[] {"-6670.666492053", "3572.800294296", "0"}),
            new Case("E", spec(4.902800118e12, 5000, 45000, 3050, 0, a(1838000, 0, 0), a(0, 1633, 0), 10000,
                burn(0, 500_000_000L, 1, a(0, -1, 0), NONE)), 500_000_000L,
                new String[] {"1654890.657064", "337539.178742", "0"},
                new String[] {"-748.501318150", "-542.931551729", "0"}),
            new Case("F", spec(1e9, 999, 1, 100000, 0, a(-900000, 25000, 0), a(90000, 0, 0), 1,
                burn(0, 20_000_000L, 1, a(0, 0, 1), NONE)), 20_000_000L,
                new String[] {"900000.809153", "24991.114530", "0.199982"},
                new String[] {"89999.999995606", "-0.888546274", "0.019998220"}));
    }

    @TestFactory
    Stream<DynamicTest> publishedValuesWithinR6() {
        return cases().stream().map(c -> DynamicTest.dynamicTest("case " + c.id(), () -> {
            FlightPath path = c.spec().path();
            FlightResult.Success got = C.ok(path, c.t());
            BigDecimal[] r = new BigDecimal[3];
            BigDecimal[] v = new BigDecimal[3];
            for (int i = 0; i < 3; i++) {
                r[i] = new BigDecimal(c.r()[i]);
                v[i] = new BigDecimal(c.v()[i]);
            }
            double mdot = c.spec().burns().get(0).throttle() * c.spec().thrust() / c.spec().ve();
            BigDecimal p = c.id().equals("B") ? BigDecimal.ZERO
                : Hp.bd(c.spec().p()).subtract(Hp.bd(mdot).multiply(Hp.seconds(c.t()), Hp.MC), Hp.MC);
            Hp.Solution published = new Hp.Solution(r, v, p,
                c.id().equals("B") ? BigDecimal.valueOf(240) : null, null);
            C.assertWithinR6(c.spec(), c.spec().anchor(), got.state(), published, "reference case " + c.id());
        }));
    }

    @Test
    void caseBExhaustionTime() {
        long t = cases().get(1).spec().path().propellantExhaustedAt().orElseThrow();
        // R6: within 1 us + 1e-12 * (T - anchor.time) of exactly 240 s.
        assertTrue(Math.abs(t - 240_000_000L) <= 1.00024, "case B exhaustion at " + t + " us, expected 240000000");
    }
}
