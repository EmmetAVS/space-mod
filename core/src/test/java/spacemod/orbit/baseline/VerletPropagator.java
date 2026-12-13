package spacemod.orbit.baseline;

/**
 * PROTOTYPE (ExecPlan 001, Milestone 2): velocity Verlet, a second-order symplectic method, on
 * a = −μr/|r|³. Comparison evidence only; never used by production code.
 */
final class VerletPropagator {

    /** Number of acceleration evaluations performed by the last call. */
    long evaluations;

    /** Propagates the state {x, y, z, vx, vy, vz} in place by n steps of size h. */
    void propagate(double[] s, double mu, double h, long n) {
        double[] a = new double[3];
        evaluations = 0;
        acceleration(s, mu, a);
        for (long i = 0; i < n; i++) {
            for (int j = 0; j < 3; j++) {
                s[3 + j] += 0.5 * h * a[j];
                s[j] += h * s[3 + j];
            }
            acceleration(s, mu, a);
            for (int j = 0; j < 3; j++) {
                s[3 + j] += 0.5 * h * a[j];
            }
        }
    }

    private void acceleration(double[] s, double mu, double[] a) {
        evaluations++;
        double r2 = s[0] * s[0] + s[1] * s[1] + s[2] * s[2];
        double k = -mu / (r2 * Math.sqrt(r2));
        a[0] = k * s[0];
        a[1] = k * s[1];
        a[2] = k * s[2];
    }
}
