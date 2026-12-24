package spacemod.orbit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Chooses finding 5's guard cases. Arguments: files of candidates whose last ten fields before any
 * result are mu, r, v, dt (dumps of Climb and Guard). For each degraded threshold it prints the
 * cases that the shipped engine passes most clearly and the degraded one misses most clearly:
 * loss in roundings beyond 8 kappa, and error/limit. -Dkeep, -Dout=file for the chosen inputs.
 */
public final class Cases {
    static final Object[][] VARIANTS = {{"anomaly*2", 0, 8.0}, {"anomaly off", 0, 1e300}, {"cancel*2", 2, 128.0},
        {"cancel off", 2, 1e300}, {"leg/8", 4, 4.0}, {"leg off", 4, 0.0}, {"late off", 5, 0.0},
        {"phase*100", 6, 1e6}, {"phase off", 6, 1e300}};

    static double[] measure(Sweep.Case c) {
        PropagationResult r = Guard.K.propagate(c.s(), c.mu(), c.dt());
        if (!(r instanceof PropagationResult.Success s) || !s.diagnostics().accuracyGuaranteed()) {
            return new double[] {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        }
        double[] q = Ref.score(c.mu(), c.s(), c.dt(), s.state(), 0);
        return new double[] {Guard.loss(c, 0), Math.max(q[0], q[1])};
    }

    public static void main(String[] a) throws Exception {
        java.util.Set<Sweep.Case> all = new java.util.LinkedHashSet<>();
        for (String file : a) {
            for (String line : Files.readAllLines(Path.of(file))) {
                String[] f = line.split(",");
                int at = file.contains("guard") ? 4 : 2;
                double[] d = new double[8];
                for (int i = 0; i < 8; i++) {
                    d[i] = Double.parseDouble(f[at + i]);
                }
                all.add(new Sweep.Case(d[0], new StateVector(new Vector3(d[1], d[2], d[3]),
                        new Vector3(d[4], d[5], d[6])), d[7]));
            }
        }
        int keep = Integer.getInteger("keep", 4);
        StringBuilder out = new StringBuilder("guards,mu,x,y,z,vx,vy,vz,dt,shipped_roundings,degraded_roundings,shipped_share,degraded_share\n");
        for (Object[] v : VARIANTS) {
            record Row(Sweep.Case c, double[] was, double[] is) {}
            List<Row> rows = new ArrayList<>();
            for (Sweep.Case c : all) {
                Guard.set(0, Guard.SHIPPED[0]);
                double[] was = measure(c);
                Guard.set((Integer) v[1], (Double) v[2]);
                double[] is = measure(c);
                if (Math.abs(was[0]) < 8 && is[0] > 4 * Math.max(was[0], 1)) {
                    rows.add(new Row(c, was, is));
                }
            }
            rows.sort(Comparator.comparingDouble(r -> -r.is[0] / Math.max(r.was[0], 4)));
            System.out.println(v[0] + ": " + rows.size() + " candidates");
            for (Row r : rows.subList(0, Math.min(keep, rows.size()))) {
                System.out.printf("   roundings %.3g -> %.4g, share of limit %.3f -> %.3f  mu %.3g r0 %.3g dt %.3g%n", r.was[0],
                        r.is[0], r.was[1], r.is[1], r.c.mu(), r.c.s().position().norm(), r.c.dt());
                out.append(v[0] + "," + r.c.mu() + "," + Climb.csv(r.c.s()) + "," + r.c.dt() + "," + r.was[0] + "," + r.is[0]
                        + "," + r.was[1] + "," + r.is[1] + "\n");
            }
        }
        if (System.getProperty("out") != null) {
            Files.writeString(Path.of(System.getProperty("out")), out);
        }
    }
}
