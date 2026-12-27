package proto;

import java.util.*;
import java.util.stream.IntStream;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** A tiny burn long after a large one: how far the first burn's leftovers have grown. */
final class Chains {
    public static void main(String[] args) {
        int n = Integer.parseInt(args[0]);
        double mu = Windows.E;
        double[][] rows = IntStream.range(0, n).parallel().mapToObj(i -> {
            Random q = new Random(31L * i + 7);
            double r = 6.6e6 * Math.pow(6, q.nextDouble()), c = Math.sqrt(mu / r), rate = c / r;
            Vector3 x = Burns.unit(q), h = x.cross(Burns.unit(q));
            h = h.scale(1 / h.norm());
            AstroState at = new AstroState("b", 0, new StateVector(x.scale(r), h.cross(x).scale(c)));
            double ve = 3000, dv = 0.3 * c * Math.pow(q.nextDouble(), 2) + 1, arc = 0.5 * q.nextDouble();
            double T = Math.max(arc / rate, dv / 50), m0 = 5000 * Math.exp(dv / ve) * 1.1;
            Propulsion p = new Propulsion(5000, m0 * (1 - Math.exp(-dv / ve)) * ve / T, ve);
            FlightState start = new FlightState(0, at.state(), m0 - 5000);
            long node = (long) (T * 1.2e6) + 1_000_000;
            StateVector b = ((CoastResult.Success) Coast.of(at, mu).at(node)).state().state();
            Vector3 d = Burns.unit(q).scale(dv);
            AstroState after = new AstroState("b", node, new StateVector(b.position(), b.velocity().plus(d)));
            BurnFit.Fit one = new BurnFit(mu, p, start, after, d).fit();
            double turns = 0.5 + 19.5 * q.nextDouble();
            long second = node + (long) (turns * 2 * Math.PI / rate * 1e6);
            if (one.failure() != null || !(Coast.of(after, mu).at(second) instanceof CoastResult.Success s)
                    || !(new FlightPath(mu, p, start, List.of(one.burn())).at(one.burn().end()) instanceof FlightResult.Success mid)) return null;
            Vector3 tiny = Burns.unit(q).scale(0.01 * Math.pow(1000, q.nextDouble()));
            BurnFit.Fit two = new BurnFit(mu, p, mid.state(), new AstroState("b", second,
                    new StateVector(s.state().state().position(), s.state().state().velocity().plus(tiny))), tiny).fit();
            if (two.failure() != null) System.out.printf("  %s: second %.4f m/s, full time %.4f s, first %.0f m/s in %.0f s, r %.0f -> %.0f km%n", two.failure(), tiny.norm(),
                    tiny.norm() * 5000 / p.maxThrust(), dv, T, r / 1e3, s.state().state().position().norm() / 1e3);
            return new double[] {two.failure() == null ? 0 : 1, two.position(), two.velocity(), dv, turns, tiny.norm()};
        }).filter(Objects::nonNull).toArray(double[][]::new);
        System.out.printf("%d plans, %.0f second burns not found%n", rows.length, Arrays.stream(rows).mapToDouble(r -> r[0]).sum());
        Arrays.sort(rows, Comparator.comparingDouble(r -> -r[1]));
        for (int i = 0; i < 3; i++) System.out.printf("  %.2e m %.2e m/s after %.0f m/s, %.1f turns, second %.3f m/s%n", rows[i][1], rows[i][2], rows[i][3], rows[i][4], rows[i][5]);
        System.out.printf("  worst velocity %.2e m/s%n", Arrays.stream(rows).mapToDouble(r -> r[2]).max().orElse(0));
    }
}
