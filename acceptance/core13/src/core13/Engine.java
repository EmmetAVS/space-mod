package core13;

import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The propagator under test, the earlier one, or (to validate the suite) the rounded reference. */
interface Engine {
    /** {@code reason} is null on success; {@code text} holds every field of the result. */
    record Out(double[] state, boolean guaranteed, String reason, String text) {
        boolean ok() {
            return reason == null;
        }
    }

    /** Settings as three numbers. */
    record Set(int iterations, double tolerance, double fraction) {
        static final Set DEFAULT = new Set(64, 0x1p-51, 1e-6);

        static Set fraction(double f) {
            return new Set(64, 0x1p-51, f);
        }
    }

    /** With {@code text}, the result's text is filled in, which costs more than the propagation. */
    Out run(double[] s, double mu, double dt, Set set, boolean text);

    default Out run(double[] s, double mu, double dt) {
        return run(s, mu, dt, Set.DEFAULT, false);
    }

    Engine CANDIDATE = (s, mu, dt, set, text) -> {
        var result = new KeplerPropagator(new SolverSettings(set.iterations(), set.tolerance(), set.fraction()))
            .propagate(new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5])), mu, dt);
        String all = text ? result.toString() : null;
        if (result instanceof PropagationResult.Success ok) {
            var p = ok.state().position();
            var v = ok.state().velocity();
            return new Out(new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()},
                ok.diagnostics().accuracyGuaranteed(), null, all);
        }
        return new Out(null, result.diagnostics().accuracyGuaranteed(),
            ((PropagationResult.Failure) result).reason().name(), all);
    };

    Engine EARLIER = (s, mu, dt, set, text) -> {
        var result = new core13.earlier.orbit.KeplerPropagator(
            new core13.earlier.orbit.SolverSettings(set.iterations(), set.tolerance(), set.fraction()))
            .propagate(new core13.earlier.orbit.StateVector(new core13.earlier.orbit.Vector3(s[0], s[1], s[2]),
                new core13.earlier.orbit.Vector3(s[3], s[4], s[5])), mu, dt);
        String all = text ? result.toString() : null;
        if (result instanceof core13.earlier.orbit.PropagationResult.Success ok) {
            var p = ok.state().position();
            var v = ok.state().velocity();
            return new Out(new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()},
                ok.diagnostics().accuracyGuaranteed(), null, all);
        }
        return new Out(null, result.diagnostics().accuracyGuaranteed(),
            ((core13.earlier.orbit.PropagationResult.Failure) result).reason().name(), all);
    };

    Engine IDEAL = (s, mu, dt, set, text) -> {
        boolean fails = Rule.minimum(s, mu, dt).sub(Rule.limit(s, set.fraction())).hi() < 0;
        return fails ? new Out(null, false, "UNSUPPORTED_MIN_DISTANCE", "")
            : new Out(Ref.propagate(s, mu, dt).doubles(), Orbits.supported(s, mu, dt), null, "");
    };

    /** The engine the searches run on. Anything but "candidate" only validates the suite. */
    static Engine chosen() {
        return switch (System.getProperty("core13.engine", "candidate")) {
            case "earlier" -> EARLIER;
            case "ideal" -> IDEAL;
            default -> CANDIDATE;
        };
    }
}
