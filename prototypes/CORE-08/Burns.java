package proto;

import java.util.*;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** How far a fitted burn ends from the impulsive arc, by the arc angle the burn covers. */
final class Burns {
    static Vector3 unit(Random q) {
        while (true) {
            Vector3 v = new Vector3(q.nextGaussian(), q.nextGaussian(), q.nextGaussian());
            if (v.norm() > 0.1) return v.scale(1 / v.norm());
        }
    }

    /** Arguments: cases in each bin, first seed, and "wide" for any speed, slope and larger changes. */
    public static void main(String[] args) {
        java.util.stream.IntStream.range(0, 3).parallel().mapToObj(b -> body(args, b)).toList().forEach(System.out::print);
    }

    static String body(String[] args, int b) {
        StringBuilder out = new StringBuilder();
        int n = Integer.parseInt(args[0]);
        boolean wide = args.length > 2;
        double[] edges = {0, 1e-3, 1e-2, 0.03, 0.1, 0.2, 0.3, 0.5, 0.7, 1.0, 1.5};
        double[][] bodies = {{3.98600435507e14, 6.471e6, 4e8}, {4.902800118e12, 1.75e6, 6e7},
                {1.3271244e20, 5e10, 1e12}};
        String[] names = {"earth", "moon", "sun"};
        {
            double mu = bodies[b][0];
            int bins = edges.length - 1;
            int[] ok = new int[bins], all = new int[bins];
            double[] pos = new double[bins], vel = new double[bins], loss = new double[bins];
            long early2 = Long.MIN_VALUE;
            long evals = 0, nanos = 0;
            List<String> odd = new ArrayList<>();
            Random q = new Random(Integer.parseInt(args[1]) + b);
            for (int i = 0; i < n * bins; i++) {
                int bin = i % bins;
                double r = bodies[b][1] * Math.pow(bodies[b][2] / bodies[b][1], q.nextDouble() * q.nextDouble());
                double circ = Math.sqrt(mu / r);
                Vector3 rhat = unit(q);
                Vector3 h = rhat.cross(unit(q));
                h = h.scale(1 / h.norm());
                Vector3 th = h.cross(rhat);
                double sp = circ * (wide ? 0.2 + 2.3 * q.nextDouble() : 0.75 + 0.75 * q.nextDouble());
                double fpa = (q.nextDouble() - 0.5) * (wide ? 2.6 : 1.0);
                StateVector pre = new StateVector(rhat.scale(r),
                        rhat.scale(sp * Math.sin(fpa)).plus(th.scale(sp * Math.cos(fpa))));
                double rate = Math.sqrt(mu / (r * r * r));
                double arc = edges[bin] + (edges[bin + 1] - edges[bin]) * q.nextDouble();
                double T = arc / rate;
                double ve = 1000 + 9000 * q.nextDouble();
                double dv = 0.01 * Math.pow(Math.min((wide ? 1.5 : 0.5) * circ, 1.6 * ve) / 0.01, q.nextDouble());
                double m1 = 1000 * Math.pow(10, 3 * q.nextDouble());
                double m0 = m1 * Math.exp(dv / ve);
                double F = (m0 - m1) * ve / T;
                double acc = F / m1;
                if (acc > 150 || acc < 1e-3 || T > 18000) { i--; if (q.nextInt(400) == 0) i++; continue; }
                Vector3 d = unit(q).scale(dv);
                long node = 40_000_000_000L;
                AstroState at = new AstroState("b", node, pre);
                long early = node - (long) (T * 1.2e6) - 1_000_000;
                if (!(Coast.of(at, mu).at(early) instanceof CoastResult.Success s)) continue;
                all[bin]++;
                double extra = m0 * 0.1;
                Propulsion p = new Propulsion(m1, F, ve);
                FlightState from = new FlightState(early, s.state().state(), (m0 - m1) + extra);
                long t0 = System.nanoTime();
                BurnFit.Fit f = new BurnFit(mu, p, from, new AstroState("b", node,
                        new StateVector(pre.position(), pre.velocity().plus(d))), d).fit();
                nanos += System.nanoTime() - t0;
                evals += f.evaluations();
                if (f.failure() != null || f.position() > 1 || f.velocity() > 1e-2) {
                    if (odd.size() < 12 && bin < 7) odd.add(String.format("arc %.3g dv %.4g r %.3g T %.3g sp/c %.2f acc %.3g: %s %.3g %.3g",
                            arc, dv, r, T, sp / circ, acc, f.failure(), f.position(), f.velocity()));
                    continue;
                }
                ok[bin]++;
                if (arc <= 0.5) early2 = Math.max(early2, Math.max(f.burn().start() - node, node - f.burn().end()));
                pos[bin] = Math.max(pos[bin], f.position());
                vel[bin] = Math.max(vel[bin], f.velocity());
                double used = ve * Math.log((m0 + extra) / (m0 + extra - f.propellant()));
                loss[bin] = Math.max(loss[bin], used / dv - 1);
            }
            out.append(String.format("%s  %.1f evaluations, %.2f ms each fit%n", names[b],
                    evals / (double) (n * bins), nanos / 1e6 / (n * bins)));
            out.append("  node outside its burn by at most " + early2 + " us (negative: inside)\n");
            for (int j = 0; j < bins; j++)
                out.append(String.format("  arc %.3f-%.3f rad: %5d/%5d fitted, worst %.2e m %.2e m/s, extra dv %.2f %%%n",
                        edges[j], edges[j + 1], ok[j], all[j], pos[j], vel[j], 100 * loss[j]));
            odd.forEach(o -> out.append("    " + o + "\n"));
        }
        return out.toString();
    }
}
