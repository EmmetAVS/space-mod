import java.util.*;
import spacemod.orbit.*;

/** Dense scan across the instant at which the propagator changes to restarting from periapsis. */
public class Switch {
    static PropagationResult.Success run(StateVector s, double mu, long t) {
        return Exact.propagate(s, mu, t) instanceof PropagationResult.Success ok ? ok : null;
    }
    public static void main(String[] args) {
        double ratio = Double.parseDouble(System.getProperty("ratio", "1e-3"));
        double[][] bodies = {{Probe.MU_E, Probe.R_E}, {Probe.MU_M, Probe.R_M}, {Probe.MU_S, Probe.R_S}};
        double worst = 0; int found = 0; String what = "";
        Random r = new Random(5);
        for (int k = 0; k < 6000; k++) {
            double mu = bodies[k % 3][0], R = bodies[k % 3][1];
            double e = switch (k % 4) { case 0 -> 1 - Probe.log(r, 1e-2, 0.5); case 1 -> 1; case 2 -> 1 + Probe.log(r, 1e-12, 1e-2); default -> 1 + Probe.log(r, 0.01, 9); };
            double rp = Probe.log(r, 0.5, 5) * R;
            double r0 = rp / ratio * Probe.log(r, 1.05, 100);
            double cos = (rp * (1 + e) / r0 - 1) / e;
            if (!(Math.abs(cos) <= 1) || r0 > 1.5e13) continue;
            StateVector s = Probe.conic(mu, rp, e, -Math.acos(cos), r);
            long lo = 0, hi = Probe.HOP;
            var end = run(s, mu, hi);
            if (end == null || end.state().position().norm() >= ratio * r0 && end.diagnostics().minimumDistanceInSpan() > rp * 1.001) continue;
            while (hi - lo > 1) {
                long mid = (lo + hi) / 2;
                var m = run(s, mu, mid);
                if (m.state().position().norm() < ratio * r0 || m.diagnostics().minimumDistanceInSpan() <= rp * 1.0000001) hi = mid; else lo = mid;
            }
            found++;
            for (long t = hi - 300; t <= hi + 300; t++) {
                if (t < 2 || t > Probe.HOP - 2) continue;
                var p = run(s, mu, t).state().position();
                double j = run(s, mu, t + 1).state().position().minus(p).minus(p.minus(run(s, mu, t - 1).state().position())).norm()
                        / (Probe.EPS * p.norm());
                if (j > worst) { worst = j; what = "e=" + e + " rp/R=" + rp / R + " r0/rp=" + r0 / rp + " t=" + t + " r=" + p.norm(); }
            }
        }
        System.out.println("switches scanned " + found + " worst J=" + worst + "  " + what);
    }
}
