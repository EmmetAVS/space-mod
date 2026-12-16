package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertTimeout;
import static spacemod.flight.FlightFixtures.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;

/** R8: ceilings against algorithmic mistakes, far above the expected times. */
class CostTest {
    @Test
    void everyTickOfASixHourBurn() {
        FlightPath path = path(EARTH, new Propulsion(900, 0.5, 30000), anchor(leo(), 100),
                burn(0, 21_600_000_000L, Y));
        assertTimeout(Duration.ofSeconds(30), () -> {
            for (long tick = 1; tick <= 432_000; tick++) {
                success(path.at(tick * 50_000));
            }
        });
    }

    @Test
    void theCostliestSingleCallStopsAtTheWorkLimit() {
        // Turning thrust has the most expensive step, and this burn needs far too many of them.
        FlightPath path = path(EARTH, new Propulsion(900, 1e-6, 30000), anchor(leo(), 100),
                new Burn(0, Long.MAX_VALUE, 1.0, Y, new Vector3(0, 0, 10)));
        assertTimeout(Duration.ofSeconds(30), () -> failure(path.at(Long.MAX_VALUE)));
    }
}
