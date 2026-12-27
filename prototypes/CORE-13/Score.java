package spacemod.orbit;

import java.nio.file.Files;
import java.nio.file.Path;

/** Error/limit of the engine for each row "label,mu,x,y,z,vx,vy,vz,dt[,...]" of a file. */
public final class Score {
    public static void main(String[] a) throws Exception {
        for (String line : Files.readAllLines(Path.of(a[0]))) {
            String[] f = line.split(",");
            if (f[1].equals("mu")) {
                continue;
            }
            double[] d = new double[8];
            for (int i = 0; i < 8; i++) {
                d[i] = Double.parseDouble(f[1 + i]);
            }
            StateVector s = new StateVector(new Vector3(d[1], d[2], d[3]), new Vector3(d[4], d[5], d[6]));
            PropagationResult r = new KeplerPropagator().propagate(s, d[0], d[7]);
            if (r instanceof PropagationResult.Success ok) {
                double[] q = Ref.score(d[0], s, d[7], ok.state(), 0);
                System.out.printf("%s position %.3f velocity %.3f of the limit, guaranteed %b, %s, revs %d%n", f[0], q[0], q[1],
                        ok.diagnostics().accuracyGuaranteed(), ok.diagnostics().conic(), ok.diagnostics().revolutionsSkipped());
                if (Boolean.getBoolean("states")) { // input for an mpmath check: label, 0, inputs, result
                    System.out.println(f[0] + ",0," + d[0] + "," + Climb.csv(s) + "," + d[7] + "," + Climb.csv(ok.state()));
                }
            } else {
                System.out.println(f[0] + " " + r);
            }
        }
    }
}
