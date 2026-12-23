import java.util.*;
import spacemod.orbit.*;

/** Old against new restart trigger: how far results move, what newly fails, and the cost. */
public class Diff {
    public static void main(String[] args) throws Exception {
        KeplerPropagator k = new KeplerPropagator();
        double[][] bodies = {{Probe.MU_E, Probe.R_E}, {Probe.MU_M, Probe.R_M}, {Probe.MU_S, Probe.R_S}};
        for (double rpLo : new double[] {0.5, 1e-6}) {
            Random r = new Random(99);
            int n = 0, changed = 0, changedOutside = 0, newFail = 0, fixedFail = 0;
            double worstM = 0, worstRel = 0, worstHopM = 0; String what = "";
            for (int i = 0; i < 1_000_000; i++) {
                double mu = bodies[i % 3][0], R = bodies[i % 3][1];
                double e = switch (i % 4) { case 0 -> r.nextDouble() * 0.99; case 1 -> 1; case 2 -> 1 + (r.nextBoolean() ? 1 : -1) * Probe.log(r, 1e-12, 1e-2); default -> 1 + Probe.log(r, 0.01, 9); };
                double rp = Probe.log(r, rpLo, 30) * R;
                double r0 = rp * Probe.log(r, 1.0001, 3000);
                double cos = (rp * (1 + e) / r0 - 1) / e;
                if (!(Math.abs(cos) <= 1) || r0 > 1.5e13) continue;
                StateVector s = Probe.conic(mu, rp, e, (r.nextInt(4) == 0 ? 1 : -1) * Math.acos(cos), r);
                boolean hop = i % 5 == 0;
                double dt = hop ? 2_592_000 : Probe.log(r, 1, 2_592_000);
                Toggle.ratio(1e-3); var a = k.propagate(s, mu, dt);
                Toggle.ratio(0.25); var b = k.propagate(s, mu, dt);
                n++;
                if (a instanceof PropagationResult.Success x && b instanceof PropagationResult.Success y) {
                    if (x.state().equals(y.state())) continue;
                    changed++;
                    double d = y.state().position().norm();
                    if (!(d < 0.2500001 * s.position().norm())) changedOutside++;
                    double m = x.state().position().minus(y.state().position()).norm();
                    if (m > worstM) { worstM = m; what = "e=" + e + " rp/R=" + rp / R + " r0/rp=" + r0 / rp + " dt=" + dt + " r=" + d; }
                    worstRel = Math.max(worstRel, m / (Probe.EPS * d));
                    if (hop) worstHopM = Math.max(worstHopM, m);
                } else if (a instanceof PropagationResult.Success) newFail++;
                else if (b instanceof PropagationResult.Success) fixedFail++;
            }
            System.out.printf("rp >= %.0e R: spans %d, changed %d (end >= 1/4 start: %d), new failures %d, fixed failures %d%n   worst move %.3g m (%.0f eps*r), at a whole hop %.3g m; %s%n",
                    rpLo, n, changed, changedOutside, newFail, fixedFail, worstM, worstRel, worstHopM, what);
        }
        // Cost on CORE-01's envelope fixture (rough timing, not the JMH benchmark).
        List<String> lines = java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]));
        List<double[]> cases = new ArrayList<>();
        String header = lines.stream().filter(l -> !l.startsWith("#")).findFirst().get();
        System.out.println("envelope columns: " + header);
        List<String> cols = Arrays.asList(header.split(","));
        String[] want = {"rx", "ry", "rz", "vx", "vy", "vz", "mu", "dt"};
        if (!cols.containsAll(Arrays.asList(want))) return;
        for (String l : lines) {
            if (l.startsWith("#") || l.equals(header)) continue;
            String[] f = l.split(",");
            double[] c = new double[8];
            for (int i = 0; i < 8; i++) c[i] = Double.parseDouble(f[cols.indexOf(want[i])]);
            cases.add(c);
        }
        for (int round = 0; round < 4; round++) {
            for (double q : new double[] {1e-3, 0.25}) {
                Toggle.ratio(q);
                long t0 = System.nanoTime(); double sink = 0;
                for (int rep = 0; rep < 100; rep++) for (double[] c : cases) {
                    var res = k.propagate(new StateVector(new Vector3(c[0], c[1], c[2]), new Vector3(c[3], c[4], c[5])), c[6], c[7]);
                    if (res instanceof PropagationResult.Success ok) sink += ok.state().position().x();
                }
                if (round > 0) System.out.printf("round %d ratio %.3f: %.1f ns per call%s%n", round, q, (System.nanoTime() - t0) / (100.0 * cases.size()), sink == 0 ? " " : "");
            }
        }
    }
}
