package task001;

import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;

/**
 * The engine under test, seen only through the agreed public API
 * ({@code KeplerPropagator.propagate(StateVector, double, double)}).
 *
 * <p>The indirection exists so the suite can be evaluated against deliberately wrong
 * engines ("mutants", see {@code task001.mutants}). It adds no behaviour.
 */
@FunctionalInterface
public interface Engine {
    PropagationResult propagate(StateVector initial, double mu, double duration);

    /** Creates engines; implementations must have a public no-argument constructor. */
    interface Factory {
        /** The engine with its default settings, constructed exactly as a user would. */
        Engine defaults();

        /** The engine with explicit solver settings. */
        Engine with(SolverSettings settings);
    }
}
