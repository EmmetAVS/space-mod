package spacemod.flight;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-14 R5's flight path by the verifier, in front of core's class when the suite is validated:
 * burns by the core of main at approval (package core14.earlier), coasts by {@code Coast}, and after
 * the tank runs dry a new arc from the state at that instant (CR-1).
 *
 * <p>{@code -Dcore14.usersMode} makes it wrong on purpose: {@code dry6h} keeps the 6 h limit on the
 * whole burn interval, {@code drycore} takes the earlier core's coast from the internal exhaustion state.
 */
public final class FlightPath {
    private static final String MODE = System.getProperty("core14.usersMode", "exact");
    private static final long SIX_HOURS = 21_600_000_000L;
    private static final long THIRTY_DAYS = 2_592_000_000_000L;

    private final double mu;
    private final Propulsion engine;
    private final FlightState anchor;
    private final List<Burn> burns;
    private final Map<Object, Coast> coasts = new ConcurrentHashMap<>();
    private final Map<Object, core14.earlier.flight.FlightPath> flown = new ConcurrentHashMap<>();
    private final Map<Object, FlightResult> ends = new ConcurrentHashMap<>();

    public FlightPath(double mu, Propulsion engine, FlightState anchor, List<Burn> burns) {
        this.mu = mu;
        this.engine = engine;
        this.anchor = anchor;
        this.burns = List.copyOf(burns);
        java.util.Objects.requireNonNull(engine);
        java.util.Objects.requireNonNull(anchor);
        burn(anchor, burns);        // checks the arguments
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
        if (mu == 0) {
            long span = t - from.state().time();
            Vector3 v = from.state().state().velocity();
            Vector3 r = from.state().state().position().plus(v.scale(span / 1e6));
            if (!(Double.isFinite(r.x()) && Double.isFinite(r.y()) && Double.isFinite(r.z()))) {
                return new FlightResult.Failure(FlightFailure.NUMERICAL_FAILURE, "not representable");
            }
            return new FlightResult.Success(new FlightState(t, new StateVector(r, v), from.state().propellant()), false,
                from.accuracyGuaranteed() && span <= THIRTY_DAYS);
        }
        AstroState start = new AstroState("spacemod:body", from.state().time(), from.state().state());
        CoastResult r = coasts.computeIfAbsent(start, k -> Coast.of(start, mu)).at(t);
        if (r instanceof CoastResult.Success s) {
            return new FlightResult.Success(new FlightState(t, s.state().state(), from.state().propellant()), false,
                from.accuracyGuaranteed() && s.accuracyGuaranteed());
        }
        return new FlightResult.Failure(FlightFailure.COAST_FAILED, ((CoastResult.Failure) r).reason().name());
    }

    public FlightResult at(long t) {
        if (t <= anchor.time()) {
            return result(burn(anchor, burns).at(t));
        }
        // Thrust and exhaustion follow from the burns alone, so the earlier core tells them.
        return follow(t) instanceof FlightResult.Success s
            ? new FlightResult.Success(s.state(), thrusting(t, s.state().propellant()), s.accuracyGuaranteed()) : follow(t);
    }

    private boolean thrusting(long t, double propellant) {
        return propellant > 0 && burns.stream().anyMatch(b -> b.start() <= t && t < b.end());
    }

    /** The flag of {@code r} with that of the earlier intervals. */
    private static FlightResult after(FlightResult.Success earlier, FlightResult r) {
        return r instanceof FlightResult.Success s
            ? new FlightResult.Success(s.state(), s.thrusting(), s.accuracyGuaranteed() && earlier.accuracyGuaranteed()) : r;
    }

    private FlightResult follow(long t) {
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
            var burn = flown.computeIfAbsent(List.of(from.state(), b), k -> burn(from.state(), List.of(b)));
            long dry = burn.propellantExhaustedAt().orElse(Long.MAX_VALUE);
            long last = Math.min(end, dry);
            if (MODE.equals("drycore") && dry < end && from.state().propellant() > 0) {
                at = after(from, result(burn.at(end)));
                if (at instanceof FlightResult.Success s && s.state().time() < end) {
                    at = coast(s, end);
                }
                continue;
            }
            at = after(from, last == t ? result(burn.at(last))
                : ends.computeIfAbsent(List.of(from.state(), b, last), k -> result(burn.at(last))));
            if (dry < end && at instanceof FlightResult.Success s) {
                at = coast(s, end);
                if (MODE.equals("dry6h") && from.state().propellant() > 0 && end - b.start() > SIX_HOURS
                        && at instanceof FlightResult.Success x) {
                    at = new FlightResult.Success(x.state(), false, false);
                }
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
