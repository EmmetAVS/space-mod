package spacemod.motion;

import spacemod.frames.AstroState;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** Lets the FlightPath of a tree without CORE-14 coast with Coast when the suite is validated. */
public final class ExactPropagation {
    private ExactPropagation() {}

    public static PropagationResult propagate(StateVector state, double mu, long micros) {
        PropagationResult near = new KeplerPropagator().propagate(state, mu, 1e-3);
        Diagnostics d = near instanceof PropagationResult.Success s ? s.diagnostics()
            : ((PropagationResult.Failure) near).diagnostics();
        CoastResult r = Coast.of(new AstroState("spacemod:body", 0, state), mu).at(micros);
        if (r instanceof CoastResult.Failure f) {
            return new PropagationResult.Failure(f.reason(), f.message(), d);
        }
        var ok = (CoastResult.Success) r;
        return new PropagationResult.Success(ok.state().state(), micros / 1e6, new Diagnostics(d.algorithm(), d.settings(),
            d.iterations(), d.bisections(), d.revolutionsSkipped(), d.conic(), d.keplerResidualSeconds(),
            d.lagrangeIdentityResidual(), d.initial(), d.finalInvariants(), d.energyDrift(), d.angularMomentumDrift(),
            d.minimumDistanceInSpan(), ok.accuracyGuaranteed()));
    }
}
