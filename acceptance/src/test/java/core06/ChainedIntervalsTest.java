package core06;

import static core06.C.NONE;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.flight.FlightResult;

/** Acceptance criterion 7, first half: R6 "Chained intervals". */
class ChainedIntervalsTest {
    @Test
    void twelveThousandOneTickBurns() {
        C.Spec single = spec(C.EARTH, 5000, 60_000, 3400, 0, a(6771000, 0, 0), a(0, 7672.6, 0), 15_000,
            burn(0, 600_000_000L, 1, a(0, 1, 0), NONE));
        List<C.BurnSpec> ticks = new ArrayList<>();
        for (int k = 0; k < 12_000; k++) {
            ticks.add(burn(k * 50_000L, (k + 1) * 50_000L, 1, a(0, 1, 0), NONE));
        }
        FlightResult.Success got = C.ok(single.withBurns(ticks).path(), 600_000_000L);
        Hp.Solution exact = Hp.solve(single.mu(), single.dry(), single.thrust(), single.ve(), single.r(), single.v(),
            single.p(), single.burns().get(0), 600_000_000L);
        double r = Hp.distance(exact.r(), C.arr(got.state().state().position()));
        double v = Hp.distance(exact.v(), C.arr(got.state().state().velocity()));
        double p = exact.propellant().subtract(new BigDecimal(got.state().propellant())).abs().doubleValue();
        assertTrue(r <= 0.01, "chained position error " + r + " m > 0.01 m");
        assertTrue(v <= 1e-4, "chained velocity error " + v + " m/s > 1e-4 m/s");
        assertTrue(p <= 1e-6, "chained propellant error " + p + " kg > 1e-6 kg");
    }
}
