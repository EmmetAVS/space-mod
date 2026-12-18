package region01.math;

import java.util.ArrayList;
import java.util.List;
import spacemod.frames.AstroState;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;

/**
 * The motion of craft B relative to craft A, calculated without subtracting two large positions:
 * the difference itself is integrated (Encke's method, fourth-order Runge-Kutta), with A's position
 * from the propagator only setting the strength and direction of gravity, where its error does not
 * matter. This is the yardstick the product's {@code r_B − r_A} is measured against.
 */
public final class RelativeReference {
    private final KeplerPropagator propagator = new KeplerPropagator();
    private final AstroState a0;
    private final double mu;

    private RelativeReference(AstroState a0, double mu) {
        this.a0 = a0;
        this.mu = mu;
    }

    /**
     * The relative state (position, velocity) of B from A at each of {@code times}, which are
     * ascending and not before {@code a0.t()}. Steps are at most {@code maxStepSeconds}.
     */
    public static List<StateVector> relativeStates(AstroState a0, AstroState b0, double mu, long[] times,
            double maxStepSeconds) {
        if (a0.t() != b0.t() || !a0.body().equals(b0.body())) {
            throw new IllegalArgumentException("states about different bodies or times");
        }
        RelativeReference reference = new RelativeReference(a0, mu);
        // Exact in doubles: the two states are nearly equal.
        Vector3 d = b0.state().position().minus(a0.state().position());
        Vector3 w = b0.state().velocity().minus(a0.state().velocity());
        long t = a0.t();
        Vector3 here = a0.state().position();
        List<StateVector> out = new ArrayList<>(times.length);
        for (long target : times) {
            if (target < t) {
                throw new IllegalArgumentException("times must be ascending");
            }
            if (target > t) {
                double span = UniverseTime.secondsBetween(t, target);
                int steps = (int) Math.ceil(span / maxStepSeconds);
                double h = span / steps;
                double start = UniverseTime.secondsBetween(a0.t(), t);
                for (int i = 0; i < steps; i++) {
                    Vector3 middle = reference.positionOfA(start + (i + 0.5) * h);
                    Vector3 end = reference.positionOfA(start + (i + 1) * h);
                    Vector3 k1d = w;
                    Vector3 k1w = reference.acceleration(here, d);
                    Vector3 k2d = w.plus(k1w.scale(h / 2));
                    Vector3 k2w = reference.acceleration(middle, d.plus(k1d.scale(h / 2)));
                    Vector3 k3d = w.plus(k2w.scale(h / 2));
                    Vector3 k3w = reference.acceleration(middle, d.plus(k2d.scale(h / 2)));
                    Vector3 k4d = w.plus(k3w.scale(h));
                    Vector3 k4w = reference.acceleration(end, d.plus(k3d.scale(h)));
                    d = d.plus(k1d.plus(k2d.scale(2)).plus(k3d.scale(2)).plus(k4d).scale(h / 6));
                    w = w.plus(k1w.plus(k2w.scale(2)).plus(k3w.scale(2)).plus(k4w).scale(h / 6));
                    here = end;
                }
                t = target;
            }
            out.add(new StateVector(d, w));
        }
        return out;
    }

    private Vector3 positionOfA(double seconds) {
        PropagationResult result = propagator.propagate(a0.state(), mu, seconds);
        if (result instanceof PropagationResult.Failure failed) {
            throw new IllegalStateException(failed.reason() + ": " + failed.message());
        }
        return ((PropagationResult.Success) result).state().position();
    }

    /** Gravity at {@code r + d} less gravity at {@code r}, without forming that difference. */
    private Vector3 acceleration(Vector3 r, Vector3 d) {
        double squared = r.dot(r);
        double q = (2 * r.dot(d) + d.dot(d)) / squared;
        double g = Math.expm1(-1.5 * Math.log1p(q));
        double distance = Math.sqrt(squared);
        return d.plus(r.plus(d).scale(g)).scale(-mu / (squared * distance));
    }
}
