package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static spacemod.flight.FlightFixtures.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** R6 "Chained intervals": a 600 s burn flown as 12,000 touching one-tick burns. */
class ChainedBurnTest {
    @Test
    void tickSizedBurnsStayOnTheExactSolutionOfTheWholeBurn() {
        List<Burn> ticks = new ArrayList<>();
        for (long t = 0; t < 600_000_000L; t += 50_000) {
            ticks.add(burn(t, t + 50_000, Y));
        }
        FlightPath path = new FlightPath(EARTH, new Propulsion(5000, 60000, 3400),
                anchor(leo(), 15000), ticks);
        FlightState end = success(path.at(600_000_000L)).state();
        // 34-digit RK4 with Richardson extrapolation of the single 600 s burn.
        assertNear(state(5290297.829029463, 4920410.369957856, 0,
                -4627.079671158156, 8504.483394928715, 0), end.state(), 0.01, 1e-4);
        assertEquals(4411.764705882353, end.propellant(), 1e-6);
    }
}
