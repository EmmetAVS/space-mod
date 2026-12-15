package spacemod.orbit.baseline;

/**
 * PROTOTYPE (ExecPlan 001, Milestone 2): classical fixed-step fourth-order Runge–Kutta on
 * a = −μr/|r|³. Comparison evidence only; never used by production code.
 */
final class Rk4Propagator {

    /** Number of acceleration evaluations performed by the last call. */
    long evaluations;

    /** Propagates the state {x, y, z, vx, vy, vz} in place by n steps of size h. */
    void propagate(double[] s, double mu, double h, long n) {
        double[] k1 = new double[6];
        double[] k2 = new double[6];
        double[] k3 = new double[6];
        double[] k4 = new double[6];
        double[] t = new double[6];
        evaluations = 0;
        for (long i = 0; i < n; i++) {
            derivative(s, mu, k1);
            for (int j = 0; j < 6; j++) {
                t[j] = s[j] + 0.5 * h * k1[j];
            }
            derivative(t, mu, k2);
            for (int j = 0; j < 6; j++) {
                t[j] = s[j] + 0.5 * h * k2[j];
            }
            derivative(t, mu, k3);
            for (int j = 0; j < 6; j++) {
                t[j] = s[j] + h * k3[j];
            }
            derivative(t, mu, k4);
            for (int j = 0; j < 6; j++) {
                s[j] += h / 6.0 * (k1[j] + 2.0 * k2[j] + 2.0 * k3[j] + k4[j]);
            }
        }
    }

    private void derivative(double[] s, double mu, double[] out) {
        evaluations++;
        double r2 = s[0] * s[0] + s[1] * s[1] + s[2] * s[2];
        double k = -mu / (r2 * Math.sqrt(r2));
        out[0] = s[3];
        out[1] = s[4];
        out[2] = s[5];
        out[3] = k * s[0];
        out[4] = k * s[1];
        out[5] = k * s[2];
    }
}
