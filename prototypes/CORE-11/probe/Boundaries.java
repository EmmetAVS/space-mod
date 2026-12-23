import java.util.*;
import spacemod.orbit.*;
import spacemod.flight.*;

/** S1 at every microsecond round burn starts and ends, late in universe time and in the path. */
public class Boundaries {
    public static void main(String[] args) {
        double[] mus = {Probe.MU_E, Probe.MU_M, Probe.MU_S};
        double[] radii = {Probe.R_E, Probe.R_M, 100 * Probe.R_S};
        Random r = new Random(8);
        double j = 0; int n = 0;
        for (int k = 0; k < 600; k++) {
            double mu = mus[k % 3];
            StateVector s = Probe.conic(mu, Probe.log(r, 1.1, 4) * radii[k % 3], 0.3 * r.nextDouble(), (2 * r.nextDouble() - 1) * 3, r);
            List<Burn> burns = new ArrayList<>();
            long at = 0;
            for (int i = 0; i < 3; i++) {
                long start = at + (long) Probe.log(r, 1e6, 8 * Probe.DAY), end = start + (long) Probe.log(r, 1e6, 600e6);
                double[] u = Probe.unit(r);
                burns.add(new Burn(start, end, 1, new Vector3(u[0], u[1], u[2]), Vector3.ZERO));
                at = end;
            }
            FlightPath path = new FlightPath(mu, new Propulsion(1000, Probe.log(r, 100, 20_000), 3000), new FlightState(0, s, 5000), burns);
            for (Burn b : burns) {
                for (long edge : new long[] {b.start(), b.end()}) {
                    for (long t = edge - 3; t <= edge + 3; t++) {
                        if (!(path.at(t - 1) instanceof FlightResult.Success a && path.at(t) instanceof FlightResult.Success m
                                && path.at(t + 1) instanceof FlightResult.Success c)) continue;
                        Vector3 p = m.state().state().position();
                        n++;
                        j = Math.max(j, c.state().state().position().minus(p).minus(p.minus(a.state().state().position())).norm() / (Probe.EPS * p.norm()));
                    }
                }
            }
        }
        System.out.println("burn starts and ends: n=" + n + " worst J=" + j);
    }
}
