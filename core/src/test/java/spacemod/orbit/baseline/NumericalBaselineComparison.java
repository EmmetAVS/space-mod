package spacemod.orbit.baseline;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * PROTOTYPE (ExecPlan 001, Milestone 2): evidence for D1. Runs RK4 and velocity Verlet with
 * h = P/n for n in {1e2, 1e3, 1e4, 1e5} on the circular and e = 0.5 cases at 1 and 100 periods,
 * and e = 0.97 at 1 period, and prints position error, energy drift, force evaluations and wall
 * time next to the analytical propagator. Printed, not asserted. Run with
 * {@code ./gradlew :core:comparisonTest}.
 */
@Tag("comparison")
class NumericalBaselineComparison {

    private static final double MU = 3.986004418e14;

    private record Scenario(String name, double[] state, double period, int periods) {
    }

    @Test
    void printComparisonTable() {
        double rp = 7.0e6;
        List<Scenario> scenarios = new ArrayList<>();
        double[] circular = {rp, 0, 0, 0, 7546.053290107542, 0};
        double[] elliptic = {rp, 0, 0, 0, 9241.990066306838, 0};
        double e97 = 0.97;
        double[] high = {rp, 0, 0, 0, Math.sqrt(MU * (1 + e97) / rp), 0};
        for (int periods : new int[] {1, 100}) {
            scenarios.add(new Scenario("circular", circular, period(circular), periods));
            scenarios.add(new Scenario("e=0.5", elliptic, period(elliptic), periods));
        }
        scenarios.add(new Scenario("e=0.97", high, period(high), 1));

        KeplerPropagator kepler = new KeplerPropagator();
        System.out.printf("%-9s %5s %-7s %8s %14s %12s %12s %10s%n", "case", "revs", "method",
                "n/orbit", "pos err (m)", "energy drift", "force evals", "wall ms");
        for (Scenario sc : scenarios) {
            double duration = sc.period * sc.periods;
            StateVector initial = state(sc.state);
            long t0 = System.nanoTime();
            PropagationResult.Success exact =
                    (PropagationResult.Success) kepler.propagate(initial, MU, duration);
            double keplerMs = (System.nanoTime() - t0) / 1e6;
            System.out.printf("%-9s %5d %-7s %8s %14s %12.2e %12s %10.3f%n", sc.name, sc.periods,
                    "kepler", "-", "(reference)", exact.diagnostics().energyDrift(), "0",
                    keplerMs);
            for (long n : new long[] {100, 1_000, 10_000, 100_000}) {
                double h = sc.period / n;
                long steps = n * sc.periods;
                for (String method : new String[] {"rk4", "verlet"}) {
                    double[] s = sc.state.clone();
                    long t1 = System.nanoTime();
                    long evals;
                    if (method.equals("rk4")) {
                        Rk4Propagator p = new Rk4Propagator();
                        p.propagate(s, MU, h, steps);
                        evals = p.evaluations;
                    } else {
                        VerletPropagator p = new VerletPropagator();
                        p.propagate(s, MU, h, steps);
                        evals = p.evaluations;
                    }
                    double ms = (System.nanoTime() - t1) / 1e6;
                    StateVector fin = state(s);
                    double posErr = fin.position().minus(exact.state().position()).norm();
                    double drift = Math.abs(energy(fin) - energy(initial)) * sc.state[0] / MU;
                    System.out.printf("%-9s %5d %-7s %8d %14.3e %12.2e %12d %10.1f%n", sc.name,
                            sc.periods, method, n, posErr, drift, evals, ms);
                }
            }
        }
    }

    private static double period(double[] s) {
        StateVector st = state(s);
        double alpha = 2.0 / st.position().norm() - st.velocity().dot(st.velocity()) / MU;
        return 2.0 * Math.PI / (Math.sqrt(MU) * Math.pow(alpha, 1.5));
    }

    private static StateVector state(double[] s) {
        return new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]));
    }

    private static double energy(StateVector s) {
        return 0.5 * s.velocity().dot(s.velocity()) - MU / s.position().norm();
    }
}
