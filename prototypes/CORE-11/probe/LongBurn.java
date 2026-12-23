import java.util.*;
import spacemod.orbit.*;
import spacemod.flight.*;

public class LongBurn {
    public static void main(String[] args) {
        Exact.remainder = args.length == 0;
        double[] mus = {Probe.MU_E, Probe.MU_M, Probe.MU_S};
        double[] radii = {Probe.R_E, Probe.R_M, 100 * Probe.R_S};
        Random r = new Random(31337);
        double j = 0; int n = 0, failed = 0; String what = "";
        for (int k = 0; k < 150; k++) {
            double mu = mus[k % 3];
            StateVector s = Probe.conic(mu, Probe.log(r, 1.1, 4) * radii[k % 3], 0.3 * r.nextDouble(), (2 * r.nextDouble() - 1) * 3, r);
            long length = (long) Probe.log(r, 6 * 3_600e6, 30.0 * Probe.DAY);
            double[] u = Probe.unit(r), w = Probe.unit(r);
            double rate = r.nextBoolean() ? 0 : Probe.log(r, 1e-7, 1000 / (length / 1e6));
            double force = Probe.log(r, 0.01, 5);
            FlightPath path = new FlightPath(mu, new Propulsion(1000, force, 40_000), new FlightState(0, s, 5000),
                    List.of(new Burn(0, length, 1, new Vector3(u[0], u[1], u[2]), new Vector3(w[0] * rate, w[1] * rate, w[2] * rate))));
            long[] times = new long[60];
            for (int i = 0; i < times.length; i++) times[i] = 2 + (long) (r.nextDouble() * (length - 4));
            Arrays.sort(times);
            for (long t : times) {
                if (!(path.at(t - 1) instanceof FlightResult.Success a && path.at(t) instanceof FlightResult.Success m
                        && path.at(t + 1) instanceof FlightResult.Success c)) { failed++; continue; }
                Vector3 p = m.state().state().position();
                double d = p.norm();
                if (d < 0.5 * radii[k % 3] / (k % 3 == 2 ? 100 : 1)) continue;
                n++;
                double v = c.state().state().position().minus(p).minus(p.minus(a.state().state().position())).norm() / (Probe.EPS * d);
                if (v > j) { j = v; what = "k=" + k + " t=" + t + " d=" + d + " length=" + length + " rate=" + rate; }
            }
        }
        System.out.println("long burns 6 h to 30 days: n=" + n + " failed=" + failed + " worst J=" + j + "  " + what);
    }
}
