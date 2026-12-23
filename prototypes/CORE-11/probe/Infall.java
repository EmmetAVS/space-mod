import java.util.*;
import spacemod.orbit.*;

/** Targeted search: far inbound or outbound starts, sampled round the periapsis passage. */
public class Infall {
    static PropagationResult.Success run(StateVector s, double mu, long t) {
        return Exact.propagate(s, mu, t) instanceof PropagationResult.Success ok ? ok : null;
    }
    static double radial(StateVector s) { return s.position().dot(s.velocity()); }

    public static void main(String[] args) {
        double[][] bodies = {{Probe.MU_E, Probe.R_E}, {Probe.MU_M, Probe.R_M}, {Probe.MU_S, Probe.R_S}};
        String[] names = {"Earth", "Moon", "Sun"};
        double[] rpEdges = {0.001, 0.1, 0.5, 1, 1.5, 10};
        double[] ratioEdges = {1.01, 10, 100, 1000, 1e6};
        String[] eccName = {"e<0.99", "|1-e|<=1e-2", "e>1.01"};
        for (int b = 0; b < 3; b++) {
            double mu = bodies[b][0], R = bodies[b][1];
            for (int ec = 0; ec < 3; ec++) {
                for (int i = 0; i + 1 < rpEdges.length; i++) {
                    StringBuilder line = new StringBuilder(String.format("%-5s %-13s rp %5.3f-%5.3fR:", names[b], eccName[ec], rpEdges[i], rpEdges[i + 1]));
                    Random r = new Random(1000 * b + 100 * ec + i);
                    for (int q = 0; q + 1 < ratioEdges.length; q++) {
                        double worstAbove = 0, worstAll = 0;
                        for (int k = 0; k < 150; k++) {
                            double e = ec == 0 ? 1 - Probe.log(r, 1e-2, 0.9) : ec == 1
                                    ? (r.nextInt(5) == 0 ? 1 : 1 + (r.nextBoolean() ? 1 : -1) * Probe.log(r, 1e-14, 1e-2))
                                    : 1 + Probe.log(r, 0.01, 9);
                            double rp = Probe.log(r, rpEdges[i], rpEdges[i + 1]) * R;
                            double r0 = rp * Probe.log(r, ratioEdges[q], ratioEdges[q + 1]);
                            double cos = (rp * (1 + e) / r0 - 1) / e;
                            if (!(Math.abs(cos) <= 1) || r0 > 1.5e13) continue;
                            boolean inbound = r.nextInt(4) != 0;
                            double nu = (inbound ? -1 : 1) * Math.acos(cos);
                            StateVector s = Probe.conic(mu, rp, e, nu, r);
                            long tp = 0;
                            if (inbound) {
                                long lo = 0, hi = Probe.HOP;
                                var end = run(s, mu, hi);
                                if (end == null) continue;
                                while (hi - lo > 1000) {
                                    long mid = (lo + hi) / 2;
                                    var m = run(s, mu, mid);
                                    if (m == null) break;
                                    // Before periapsis: still closing, and not yet past a whole period.
                                    if (radial(m.state()) < 0 && m.diagnostics().minimumDistanceInSpan() > rp * 1.0000001) lo = mid; else hi = mid;
                                }
                                tp = hi;
                            }
                            double scale = Math.sqrt(rp * rp * rp / mu) * 1e6;
                            for (int n = 0; n < 60; n++) {
                                double off = Probe.log(r, 1e-3, 1e3) * scale * (r.nextBoolean() ? 1 : -1);
                                long t = inbound ? tp + (long) off : (long) Math.abs(off);
                                if (t < 2 || t > Probe.HOP - 2) continue;
                                var a = run(s, mu, t - 1); var m = run(s, mu, t); var c = run(s, mu, t + 1);
                                if (a == null || m == null || c == null) continue;
                                var p = m.state().position();
                                double d = p.norm();
                                double j = c.state().position().minus(p).minus(p.minus(a.state().position())).norm() / (Probe.EPS * d);
                                worstAll = Math.max(worstAll, j);
                                if (d >= R) worstAbove = Math.max(worstAbove, j);
                            }
                        }
                        line.append(String.format("  [r0/rp<%.0e] %8.0f/%8.0f", ratioEdges[q + 1], worstAbove, worstAll));
                    }
                    System.out.println(line);
                }
            }
        }
    }
}
