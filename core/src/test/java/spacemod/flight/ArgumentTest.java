package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static spacemod.flight.FlightFixtures.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Every row of the exception table in the task spec's R1, and what is accepted. */
class ArgumentTest {
    private static void illegal(org.junit.jupiter.api.function.Executable call) {
        assertThrows(IllegalArgumentException.class, call);
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
        0.0, -0.0, -1.0})
    void propulsionComponents(double bad) {
        illegal(() -> new Propulsion(bad, 1, 1));
        illegal(() -> new Propulsion(1, bad, 1));
        illegal(() -> new Propulsion(1, 1, bad));
    }

    @Test
    void flightState() {
        illegal(() -> new FlightState(-1, leo(), 1));
        illegal(() -> new FlightState(0, state(Double.NaN, 0, 0, 0, 0, 0), 1));
        illegal(() -> new FlightState(0, state(1, 0, 0, 0, Double.POSITIVE_INFINITY, 0), 1));
        illegal(() -> new FlightState(0, leo(), -Double.MIN_VALUE));
        illegal(() -> new FlightState(0, leo(), Double.NaN));
        illegal(() -> new FlightState(0, leo(), Double.POSITIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> new FlightState(0, null, 1));
        assertDoesNotThrow(() -> new FlightState(0, leo(), -0.0));
    }

    @Test
    void burnArguments() {
        illegal(() -> new Burn(5, 5, 1, X, Vector3.ZERO));
        illegal(() -> new Burn(6, 5, 1, X, Vector3.ZERO));
        for (double throttle : new double[] {0, -0.5, Math.nextUp(1.0), Double.NaN}) {
            illegal(() -> new Burn(0, 1, throttle, X, Vector3.ZERO));
        }
        illegal(() -> new Burn(0, 1, 1, new Vector3(Double.NaN, 0, 0), Vector3.ZERO));
        illegal(() -> new Burn(0, 1, 1, X, new Vector3(0, Double.POSITIVE_INFINITY, 0)));
        illegal(() -> new Burn(0, 1, 1, new Vector3(1 + 2e-9, 0, 0), Vector3.ZERO));
        illegal(() -> new Burn(0, 1, 1, new Vector3(1 - 2e-9, 0, 0), Vector3.ZERO));
        illegal(() -> new Burn(0, 1, 1, Vector3.ZERO, Vector3.ZERO));
        assertDoesNotThrow(() -> new Burn(0, 1, 1, new Vector3(1 + 5e-10, 0, 0), Vector3.ZERO));
        assertThrows(NullPointerException.class, () -> new Burn(0, 1, 1, null, Vector3.ZERO));
        assertThrows(NullPointerException.class, () -> new Burn(0, 1, 1, X, null));
    }

    @Test
    void pathConstructor() {
        FlightState anchor = new FlightState(100, leo(), 10);
        for (double mu : new double[] {Double.NaN, Double.POSITIVE_INFINITY, -1.0}) {
            illegal(() -> path(mu, ENGINE, anchor));
        }
        FlightState centre = anchor(new StateVector(new Vector3(-0.0, 0, 0), X), 10);
        illegal(() -> path(EARTH, ENGINE, centre));
        assertDoesNotThrow(() -> path(0, ENGINE, centre));
        illegal(() -> path(EARTH, ENGINE, anchor, burn(99, 200, X)));
        illegal(() -> path(EARTH, ENGINE, anchor, burn(300, 400, X), burn(100, 200, X)));
        illegal(() -> path(EARTH, ENGINE, anchor, burn(100, 201, X), burn(200, 300, X)));
        assertDoesNotThrow(() -> path(EARTH, ENGINE, anchor, burn(100, 200, X),
                burn(200, 300, X), burn(400, Long.MAX_VALUE, X)));
    }

    @Test
    void nullReferences() {
        FlightState anchor = anchor(leo(), 10);
        assertThrows(NullPointerException.class,
                () -> new FlightPath(EARTH, null, anchor, List.of()));
        assertThrows(NullPointerException.class,
                () -> new FlightPath(EARTH, ENGINE, null, List.of()));
        assertThrows(NullPointerException.class,
                () -> new FlightPath(EARTH, ENGINE, anchor, null));
        assertThrows(NullPointerException.class,
                () -> new FlightPath(EARTH, ENGINE, anchor, Arrays.asList((Burn) null)));
    }

    @Test
    void timeBeforeAnchor() {
        FlightPath path = path(EARTH, ENGINE, new FlightState(100, leo(), 10));
        illegal(() -> path.at(99));
        illegal(() -> path.at(Long.MIN_VALUE));
    }

    @Test
    void burnListIsCopied() {
        List<Burn> burns = new ArrayList<>(List.of(burn(0, 10_000_000, Y)));
        FlightPath path = new FlightPath(EARTH, ENGINE, anchor(leo(), 15000), burns);
        burns.clear();
        assertSameState(success(path(EARTH, ENGINE, anchor(leo(), 15000), burn(0, 10_000_000, Y))
                .at(10_000_000)).state(), success(path.at(10_000_000)).state());
    }

    @Test
    void directionIsNormalised() {
        Vector3 longer = new Vector3(1 + 9e-10, 0, 0);
        FlightState anchor = anchor(state(0, 0, 0, 0, 0, 0), 15000);
        assertSameState(success(path(0, ENGINE, anchor, burn(0, 100_000_000, X))
                .at(100_000_000)).state(), success(path(0, ENGINE, anchor,
                        burn(0, 100_000_000, longer)).at(100_000_000)).state());
    }
}
