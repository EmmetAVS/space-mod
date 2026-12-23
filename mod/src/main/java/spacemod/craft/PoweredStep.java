package spacemod.craft;

import java.util.List;
import spacemod.coast.Bodies;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;
import spacemod.universe.CraftRecord;

/** Adapts a single committed craft interval to CORE-06. */
final class PoweredStep {
    static final double TANK_KG = CraftRecord.FULL_TANK_KG;
    private static final Propulsion ENGINE = new Propulsion(1000, 20_000, 3000);
    /** What one craft interval consumes at full throttle. */
    static final double TICK_PROPELLANT_KG = ENGINE.maxThrust() / ENGINE.exhaustVelocity()
            * UniverseClock.NORMAL_TICK_MICROS / 1e6;

    static FlightResult advance(AstroState start, long end, double fuel, double throttle,
            Vector3 direction, Vector3 angularVelocity) {
        double mu = Bodies.CATALOG.body(start.body()).mu();
        FlightState initial = new FlightState(start.t(), start.state(), fuel);
        Burn burn = new Burn(start.t(), end, throttle, direction, angularVelocity);
        return new FlightPath(mu, ENGINE, initial, List.of(burn)).at(end);
    }

    private PoweredStep() {}
}
