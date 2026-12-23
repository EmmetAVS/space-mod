import spacemod.orbit.*;

/**
 * The near-radial rule with a minimum-distance fraction close to 1, which the public API allows
 * ([1e-6, 1)): spans from apoapsis that reach periapsis, far inside c = f*|r0|.
 */
public final class FractionNearOne {
    public static void main(String[] args) {
        double mu = 3.986004418e14;
        double a = 7e6;
        for (double e : new double[] {0.01, 0.5}) {
            double ra = a * (1 + e);
            double va = Math.sqrt(mu / a * (1 - e) / (1 + e));
            double period = 2 * Math.PI * Math.sqrt(a * a * a / mu);
            StateVector apo = new StateVector(new Vector3(ra, 0, 0), new Vector3(0, va, 0));
            for (double gap : new double[] {1e-3, 1e-4, 1e-5, 3e-6, 1e-6, 1e-7, 1e-9}) {
                KeplerPropagator k = new KeplerPropagator(new SolverSettings(64, 0x1p-51, 1 - gap));
                for (double turns : new double[] {0.5, 1.25}) {
                    long start = System.nanoTime();
                    PropagationResult r = k.propagate(apo, mu, turns * period);
                    double ms = (System.nanoTime() - start) / 1e6;
                    String what = r instanceof PropagationResult.Success s
                            ? String.format("Success, |r|/|r0| = %.6f, reported minimum/|r0| = %.9f",
                                    s.state().position().norm() / ra,
                                    s.diagnostics().minimumDistanceInSpan() / ra)
                            : ((PropagationResult.Failure) r).reason().toString();
                    System.out.printf("e=%.2f f=1-%.0e span %.2f periods: %s  (%.1f ms; true minimum/|r0| = %.6f)%n",
                            e, gap, turns, what, ms, (1 - e) / (1 + e));
                }
            }
        }
    }
}
