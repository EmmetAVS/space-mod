package spacemod.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class PoweredStepTest {
    @Test
    void usesTheCoreEndpointIncludingExhaustionWithinTheInterval() {
        double mu = Bodies.CATALOG.body(BodyCatalog.EARTH).mu();
        double radius = 6_771_008.8;
        AstroState start = new AstroState(BodyCatalog.EARTH, 1_000_000L,
                new StateVector(new Vector3(radius, 0, 0), new Vector3(0, Math.sqrt(mu / radius), 0)));
        long end = start.t() + 50_000;
        Vector3 nose = new Vector3(0, 1, 0);
        Vector3 turn = new Vector3(0, 0, Math.PI / 4);
        for (double fuel : new double[] {200, 0.01}) {
            FlightResult expected = new FlightPath(mu, new Propulsion(1000, 20_000, 3000),
                    new FlightState(start.t(), start.state(), fuel),
                    List.of(new Burn(start.t(), end, 0.5, nose, turn))).at(end);
            FlightResult.Success actual = assertInstanceOf(FlightResult.Success.class,
                    PoweredStep.advance(start, end, fuel, 0.5, nose, turn));
            assertEquals(expected, actual);
            assertEquals(Math.max(0, fuel - 1.0 / 6), actual.state().propellant(), 1e-12);
        }
    }
}
