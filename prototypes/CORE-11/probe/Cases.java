import spacemod.orbit.*;

/** Fixed regression states, with J round a chosen instant under the old and the new trigger. */
public class Cases {
    static StateVector run(StateVector s, double mu, long t) {
        return ((PropagationResult.Success) Exact.propagate(s, mu, t)).state();
    }
    static void report(String name, StateVector s, double mu, long t0) {
        System.out.println(name + " mu=" + mu + " t0=" + t0);
        System.out.println("  r0=(" + s.position().x() + ", " + s.position().y() + ", " + s.position().z() + ")");
        System.out.println("  v0=(" + s.velocity().x() + ", " + s.velocity().y() + ", " + s.velocity().z() + ")");
        for (double q : new double[] {1e-3, 0.25}) {
            for (boolean rem : new boolean[] {false, true}) {
                Toggle.ratio(q); Exact.remainder = rem;
                double j = 0;
                for (long t = t0 - 1000; t <= t0 + 1000; t++) {
                    var p = run(s, mu, t).position();
                    j = Math.max(j, run(s, mu, t + 1).position().minus(p).minus(p.minus(run(s, mu, t - 1).position())).norm() / (Probe.EPS * p.norm()));
                }
                System.out.printf("  trigger %.3f remainder %-5s J=%.0f  |r(t0)|=%.6g%n", q, rem, j, run(s, mu, t0).position().norm());
            }
        }
    }
    public static void main(String[] args) {
        report("moon far infall", new StateVector(
                new Vector3(7.173467144971739E7, 7.50899209430781E7, 3.5983490408529806E8),
                new Vector3(-39.404231404005685, -33.63943534407223, -153.28877224439154)), Probe.MU_M, 1549993978466L);
        report("low orbit, day 29", new StateVector(
                new Vector3(6771008.8, 0, 0), new Vector3(0, 6750.0, 3650.0)), Probe.MU_E, 2505600000000L);
    }
}
