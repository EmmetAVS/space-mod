package proto;

import java.util.*;
import java.util.stream.IntStream;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** A tiny burn long after a large one: how far the first burn's leftovers have grown. */
final class Chains {
    /** Relative difference between the periods of the orbit reached and the one intended, just after the burn. */
    static double drift(double mu, FlightState got, AstroState after) {
        StateVector w = ((CoastResult.Success) Coast.of(after, mu).at(got.time())).state().state(), g = got.state();
        double rw = w.position().norm(), dr = g.position().minus(w.position()).dot(w.position()) / rw;
        double de = g.velocity().minus(w.velocity()).dot(g.velocity().plus(w.velocity())) / 2 + mu * dr / (rw * rw);
        double e = w.velocity().dot(w.velocity()) / 2 - mu / rw;
        return -1.5 * de / e;
    }

    public static void main(String[] args) {
        int n = Integer.parseInt(args[0]);
        // Second argument "sun" for heliocentric orbits; the coast lasts up to 40 periods of the orbit it is on.
        boolean sun = args.length > 1 && args[1].equals("sun");
        double mu = sun ? Windows.S : Windows.E;
        double[][] rows = IntStream.range(0, n).parallel().mapToObj(i -> {
            Random q = new Random(31L * i + 7);
            double r = (sun ? 1e11 : 6.6e6) * Math.pow(6, q.nextDouble()), c = Math.sqrt(mu / r), rate = c / r;
            Vector3 x = Burns.unit(q), h = x.cross(Burns.unit(q));
            h = h.scale(1 / h.norm());
            AstroState at = new AstroState("b", 0, new StateVector(x.scale(r), h.cross(x).scale(c)));
            double ve = 3000, dv = 0.3 * c * Math.pow(q.nextDouble(), 2) + 1, arc = 0.5 * q.nextDouble();
            double T = Math.max(Math.min(arc / rate, 18000), dv / 50), m0 = 5000 * Math.exp(dv / ve) * 1.1;
            Propulsion p = new Propulsion(5000, m0 * (1 - Math.exp(-dv / ve)) * ve / T, ve);
            FlightState start = new FlightState(0, at.state(), m0 - 5000);
            long node = (long) (T * 1.2e6) + 1_000_000;
            StateVector b = ((CoastResult.Success) Coast.of(at, mu).at(node)).state().state();
            Vector3 d = Burns.unit(q).scale(dv);
            AstroState after = new AstroState("b", node, new StateVector(b.position(), b.velocity().plus(d)));
            BurnFit.Fit one = new BurnFit(mu, p, start, after, d).fit();
            double turns = 0.5 + 39.5 * q.nextDouble();
            double a = 1 / (2 / b.position().norm() - after.state().velocity().dot(after.state().velocity()) / mu);
            if (!(a > 0)) return null;
            long second = node + (long) (turns * 2 * Math.PI * Math.sqrt(a * a * a / mu) * 1e6);
            if (one.failure() != null || !(Coast.of(after, mu).at(second) instanceof CoastResult.Success s)
                    || !(new FlightPath(mu, p, start, List.of(one.burn())).at(one.burn().end()) instanceof FlightResult.Success mid)) return null;
            Vector3 tiny = Burns.unit(q).scale(0.01 * Math.pow(1000, q.nextDouble()));
            double r2 = s.state().state().position().norm(), full = tiny.norm() * 5500 / p.maxThrust();
            if (!s.accuracyGuaranteed() || r2 < 1.3e6 || full > 18000 || full * Math.sqrt(mu / r2) / r2 > 0.5) return null;
            BurnFit.Fit two = new BurnFit(mu, p, mid.state(), new AstroState("b", second,
                    new StateVector(s.state().state().position(), s.state().state().velocity().plus(tiny))), tiny).fit();
            if (two.failure() != null) System.out.printf("  %s: second %.4f m/s, full time %.4f s, first %.0f m/s in %.0f s, r %.0f -> %.0f km%n", two.failure(), tiny.norm(),
                    tiny.norm() * 5000 / p.maxThrust(), dv, T, r / 1e3, s.state().state().position().norm() / 1e3);
            return new double[] {two.failure() == null ? 0 : 1, two.position(), two.velocity(), dv, turns, tiny.norm(), one.position(), one.velocity(),
                    drift(mu, mid.state(), after), one.burn().throttle(), r, 1 - b.position().norm() / a, T};
        }).filter(Objects::nonNull).toArray(double[][]::new);
        System.out.printf("%d plans, %.0f second burns not found%n", rows.length, Arrays.stream(rows).mapToDouble(r -> r[0]).sum());
        Arrays.sort(rows, Comparator.comparingDouble(r -> -r[1]));
        for (int i = 0; i < 5; i++) System.out.printf("  %.2e m %.2e m/s after %.0f m/s, %.1f turns, second %.3f m/s; first burn left %.1e m %.1e m/s, period off by %.1e, throttle %.9f, r %.2e, r/a %.3f, T %.0f s%n", rows[i][1], rows[i][2], rows[i][3], rows[i][4], rows[i][5],
                rows[i][6], rows[i][7], rows[i][8], rows[i][9], rows[i][10], 1 - rows[i][11], rows[i][12]);
        System.out.printf("  worst velocity %.2e m/s%n", Arrays.stream(rows).mapToDouble(r -> r[2]).max().orElse(0));
    }
}
