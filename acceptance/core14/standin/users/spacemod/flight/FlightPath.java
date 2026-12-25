package spacemod.flight;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-14 R5's flight path by the verifier, in front of core's class when the suite is validated:
 * burns by the core of main at approval (package core14.earlier), coasts by {@code Coast}.
 */
public final class FlightPath {
    private final double mu;
    private final Propulsion engine;
    private final FlightState anchor;
    private final List<Burn> burns;

    public FlightPath(double mu, Propulsion engine, FlightState anchor, List<Burn> burns) {
        this.mu = mu;
        this.engine = engine;
        this.anchor = anchor;
        this.burns = List.copyOf(burns);
    }

    private static core14.earlier.orbit.Vector3 old(Vector3 v) {
        return new core14.earlier.orbit.Vector3(v.x(), v.y(), v.z());
    }

    private static Vector3 now(core14.earlier.orbit.Vector3 v) {
        return new Vector3(v.x(), v.y(), v.z());
    }

    private core14.earlier.flight.FlightPath burn(FlightState from, List<Burn> some) {
        List<core14.earlier.flight.Burn> out = new ArrayList<>();
        for (Burn b : some) {
            out.add(new core14.earlier.flight.Burn(b.start(), b.end(), b.throttle(), old(b.direction()), old(b.angularVelocity())));
        }
        return new core14.earlier.flight.FlightPath(mu,
            new core14.earlier.flight.Propulsion(engine.dryMass(), engine.maxThrust(), engine.exhaustVelocity()),
            new core14.earlier.flight.FlightState(from.time(), new core14.earlier.orbit.StateVector(
                old(from.state().position()), old(from.state().velocity())), from.propellant()), out);
    }

    private static FlightResult result(core14.earlier.flight.FlightResult r) {
        if (r instanceof core14.earlier.flight.FlightResult.Success s) {
            var x = s.state();
            return new FlightResult.Success(new FlightState(x.time(), new StateVector(now(x.state().position()),
                now(x.state().velocity())), x.propellant()), s.thrusting(), s.accuracyGuaranteed());
        }
        var f = (core14.earlier.flight.FlightResult.Failure) r;
        return new FlightResult.Failure(FlightFailure.valueOf(f.reason().name()), f.message());
    }

    private FlightResult coast(FlightResult.Success from, long t) {
        CoastResult r = Coast.of(new AstroState("spacemod:body", from.state().time(), from.state().state()), mu).at(t);
        if (r instanceof CoastResult.Success s) {
            return new FlightResult.Success(new FlightState(t, s.state().state(), from.state().propellant()), false,
                from.accuracyGuaranteed() && s.accuracyGuaranteed());
        }
        return new FlightResult.Failure(FlightFailure.COAST_FAILED, ((CoastResult.Failure) r).reason().name());
    }

    public FlightResult at(long t) {
        FlightResult at = new FlightResult.Success(anchor, false, true);
        for (Burn b : burns) {
            if (b.start() >= t || !(at instanceof FlightResult.Success)) {
                break;
            }
            at = b.start() == ((FlightResult.Success) at).state().time() ? at : coast((FlightResult.Success) at, b.start());
            if (!(at instanceof FlightResult.Success from)) {
                break;
            }
            long end = Math.min(t, b.end());
            var burn = burn(from.state(), List.of(b));
            long dry = burn.propellantExhaustedAt().orElse(Long.MAX_VALUE);
            at = result(burn.at(Math.min(end, dry)));
            if (dry < end && at instanceof FlightResult.Success s) {
                at = coast(s, end);
            }
        }
        if (at instanceof FlightResult.Success s && s.state().time() < t) {
            return coast(s, t);
        }
        return at;
    }

    public OptionalLong propellantExhaustedAt() {
        return burn(anchor, burns).propellantExhaustedAt();
    }
}
