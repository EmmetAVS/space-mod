import java.util.*;
import spacemod.orbit.*;

/** Any periapsis, including steep falls: worst J and B2 at instants at least half a radius out. */
public class Fall {
    public static void main(String[] args) {
        double[][] bodies = {{Probe.MU_E, Probe.R_E}, {Probe.MU_M, Probe.R_M}, {Probe.MU_S, Probe.R_S}};
        String[] names = {"Earth", "Moon", "Sun"};
        for (int bi = 0; bi < 3; bi++) {
            double mu = bodies[bi][0], R = bodies[bi][1];
            Random r = new Random(4242 + bi);
            double j = 0, b = 0; int n = 0, unguaranteed = 0; String jw = "", bw = "";
            for (int k = 0; k < 60_000; k++) {
                double e = switch (k % 4) { case 0 -> r.nextDouble() * 0.999999; case 1 -> 1 - Probe.log(r, 1e-9, 0.1);
                    case 2 -> 1 + (r.nextBoolean() ? 1 : -1) * Probe.log(r, 1e-14, 1e-2); default -> 1 + Probe.log(r, 0.01, 9); };
                double r0 = R * Probe.log(r, 0.5, 1000);
                double rp = r0 * Probe.log(r, 1e-5, 1);
                double cos = (rp * (1 + e) / r0 - 1) / e;
                if (!(Math.abs(cos) <= 1) || r0 > 1.5e13) continue;
                StateVector s = Probe.conic(mu, rp, e, (r.nextBoolean() ? 1 : -1) * Math.acos(cos), r);
                double scale = Math.sqrt(r0 * r0 * r0 / mu) * 1e6;
                for (int i = 0; i < 60; i++) {
                    long t = 2 + (long) Math.min(Probe.HOP - 4, i % 2 == 0 ? Probe.log(r, 1e-4, 30) * scale : r.nextDouble() * Math.min(Probe.HOP, 4 * scale));
                    if (!(Exact.propagate(s, mu, t) instanceof PropagationResult.Success m)) continue;
                    var p = m.state().position();
                    double d = p.norm();
                    if (d < 0.5 * R) continue;
                    if (!m.diagnostics().accuracyGuaranteed()) { unguaranteed++; continue; }
                    if (!(Exact.propagate(s, mu, t - 1) instanceof PropagationResult.Success a)
                            || !(Exact.propagate(s, mu, t + 1) instanceof PropagationResult.Success c)) continue;
                    n++;
                    double v = c.state().position().minus(p).minus(p.minus(a.state().position())).norm() / (Probe.EPS * d);
                    if (v > j) { j = v; jw = "e=" + e + " rp/r0=" + rp / r0 + " r0/R=" + r0 / R + " t=" + t + " d/R=" + d / R; }
                    long delta = Probe.DELTAS[r.nextInt(Probe.DELTAS.length - 3)] * (r.nextBoolean() ? 1 : -1);
                    if (t + delta < 0 || !(Exact.propagate(s, mu, t + delta) instanceof PropagationResult.Success o)) continue;
                    double od = o.state().position().norm(), near = Math.min(d, od), tau = delta / 1e6;
                    if (near < 0.5 * R) continue;
                    double x = (o.state().position().minus(p).minus(m.state().velocity().scale(tau)).norm() - mu / (near * near) * tau * tau / 2) / (Probe.EPS * Math.max(d, od));
                    if (x > b) { b = x; bw = "e=" + e + " rp/r0=" + rp / r0 + " r0/R=" + r0 / R + " t=" + t + " delta=" + delta + " d/R=" + d / R; }
                }
            }
            System.out.printf("%-5s n=%d (not guaranteed, skipped: %d) J=%.0f B2=%.0f%n   J at %s%n   B2 at %s%n", names[bi], n, unguaranteed, j, b, jw, bw);
        }
    }
}
