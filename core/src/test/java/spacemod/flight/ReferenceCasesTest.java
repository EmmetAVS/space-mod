package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.flight.FlightFixtures.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The task spec's reference table (cases A to F) and closed-form free-space burns. */
class ReferenceCasesTest {
    private static void check(double mu, Propulsion propulsion, double p0, StateVector start,
            double throttle, Vector3 direction, Vector3 turn, long end, StateVector expected) {
        FlightPath path = path(mu, propulsion, anchor(start, p0),
                new Burn(0, end, throttle, direction, turn));
        FlightState state = success(path.at(end)).state();
        double r = Math.max(start.position().norm(), expected.position().norm());
        double v = Math.max(start.velocity().norm(), expected.velocity().norm());
        assertNear(expected, state.state(), 0.01 + 1e-12 * r, 1e-5 + 1e-12 * v);
        double p = Math.max(0.0,
                p0 - throttle * propulsion.maxThrust() / propulsion.exhaustVelocity() * end / 1e6);
        assertEquals(p, state.propellant(), 1e-9 + 1e-12 * (propulsion.dryMass() + p0));
    }

    @Test
    void caseA() {
        check(0, new Propulsion(1000, 50000, 3000), 4000, state(0, 0, 0, 0, 0, 0), 1, X,
                Vector3.ZERO, 120_000_000L,
                state(84154.163166, 0, 0, 1532.476871298, 0, 0));
    }

    @Test
    void caseB() {
        Propulsion propulsion = new Propulsion(1000, 50000, 3000);
        check(0, propulsion, 4000, state(0, 0, 0, 0, 0, 0), 1, X, Vector3.ZERO, 360_000_000L,
                state(1009698.824238, 0, 0, 4828.313737302, 0, 0));
        long exhausted = path(0, propulsion, anchor(state(0, 0, 0, 0, 0, 0), 4000),
                burn(0, 360_000_000L, X)).propellantExhaustedAt().orElseThrow();
        assertTrue(Math.abs(exhausted - 240_000_000L) <= 1 + 1e-12 * 240e6);
    }

    @Test
    void caseC() {
        check(EARTH, ENGINE, 15000, leo(), 1, Y, Vector3.ZERO, 200_000_000L,
                state(6598277.178623, 1778151.510843, 0, -1713.119716565, 10475.074668180, 0));
    }

    @Test
    void caseD() {
        check(EARTH, new Propulsion(5000, 100000, 3400), 15000,
                state(7000000, 0, 0, 0, 7546, 0), 0.5, new Vector3(0.6, 0.8, 0),
                new Vector3(0, 0, 0.5), 1_000_000_000L,
                state(3307280.037367, 6169041.955038, 0, -6670.666492053, 3572.800294296, 0));
    }

    @Test
    void caseE() {
        check(4.902800118e12, new Propulsion(5000, 45000, 3050), 10000,
                state(1838000, 0, 0, 0, 1633, 0), 1, new Vector3(0, -1, 0), Vector3.ZERO,
                500_000_000L,
                state(1654890.657064, 337539.178742, 0, -748.501318150, -542.931551729, 0));
    }

    @Test
    void caseF() {
        check(1e9, new Propulsion(999, 1, 100000), 1, state(-900000, 25000, 0, 90000, 0, 0), 1,
                new Vector3(0, 0, 1), Vector3.ZERO, 20_000_000L,
                state(900000.809153, 24991.114530, 0.199982,
                        89999.999995606, -0.888546274, 0.019998220));
    }

    @ParameterizedTest
    @CsvSource({
        "1000, 10,     1000,  3000,  5",
        "1000, 1000,   50000, 3000,  30",
        "1000, 9000,   80000, 4500,  450",
        "500,  49000,  90000, 2500,  1300",
        "20,   1900,   300,   30000, 20000",
    })
    void freeSpaceBurnMatchesRocketEquation(double dry, double p0, double thrust,
            double exhaust, double seconds) {
        Vector3 v0 = new Vector3(120, -40, 7);
        StateVector start = new StateVector(new Vector3(1000, 2000, -500), v0);
        Vector3 d = new Vector3(2.0 / 3, -1.0 / 3, 2.0 / 3);
        FlightPath path = path(0, new Propulsion(dry, thrust, exhaust), anchor(start, p0),
                burn(0, Math.round(seconds * 1e6), d));
        FlightResult.Success result = success(path.at(Math.round(seconds * 1e6)));
        double mdot = thrust / exhaust;
        double m0 = dry + p0;
        double m = m0 - mdot * seconds;
        assertTrue(m > dry, "case must not run dry");
        double logRatio = -Math.log1p(-mdot * seconds / m0);
        double deltaV = exhaust * logRatio;
        double deltaX = exhaust * (seconds - m / mdot * logRatio);
        StateVector expected = new StateVector(
                start.position().plus(v0.scale(seconds)).plus(d.scale(deltaX)),
                v0.plus(d.scale(deltaV)));
        double r = Math.max(start.position().norm(), expected.position().norm());
        double v = Math.max(v0.norm(), expected.velocity().norm());
        assertNear(expected, result.state().state(), 0.01 + 1e-12 * r, 1e-5 + 1e-12 * v);
        assertFalse(result.thrusting(), "a burn does not cover its own end");
    }
}
