import java.util.*;
import spacemod.orbit.*;

public class Diff2 {
    public static void main(String[] args) {
        KeplerPropagator k = new KeplerPropagator();
        double[][] bodies = {{Probe.MU_E, Probe.R_E}, {Probe.MU_M, Probe.R_M}};
        for (double limit : new double[] {5e7, 1e9}) {
            Random r = new Random(123);
            double worst = 0, worstHop = 0; int n = 0, changed = 0, hops = 0, hopsChanged = 0;
            for (int i = 0; i < 2_000_000; i++) {
                double mu = bodies[i % 2][0], R = bodies[i % 2][1];
                double e = switch (i % 3) { case 0 -> r.nextDouble() * 0.99; case 1 -> 1 + (r.nextBoolean() ? 1 : -1) * Probe.log(r, 1e-12, 1e-2); default -> 1 + Probe.log(r, 0.01, 9); };
                double rp = Probe.log(r, 0.5, 30) * R, r0 = rp * Probe.log(r, 1.0001, 300);
                double cos = (rp * (1 + e) / r0 - 1) / e;
                if (!(Math.abs(cos) <= 1) || r0 > limit) continue;
                StateVector s = Probe.conic(mu, rp, e, (r.nextInt(4) == 0 ? 1 : -1) * Math.acos(cos), r);
                boolean hop = i % 4 == 0;
                double dt = hop ? 2_592_000 : Probe.log(r, 1, 2_592_000);
                Toggle.ratio(1e-3); var a = (PropagationResult.Success) k.propagate(s, mu, dt);
                Toggle.ratio(0.25); var b = (PropagationResult.Success) k.propagate(s, mu, dt);
                if (b.state().position().norm() > limit) continue;
                n++; if (hop) hops++;
                if (a.state().equals(b.state())) continue;
                changed++;
                double m = a.state().position().minus(b.state().position()).norm();
                worst = Math.max(worst, m);
                if (hop) { hopsChanged++; worstHop = Math.max(worstHop, m); }
            }
            System.out.printf("Earth and Moon, within %.0e m: changed %d of %d spans (%.2f%%), worst %.3g m; whole hops changed %d of %d, worst %.3g m%n",
                    limit, changed, n, 100.0 * changed / n, worst, hopsChanged, hops, worstHop);
        }
    }
}
