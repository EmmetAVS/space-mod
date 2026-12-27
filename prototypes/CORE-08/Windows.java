package proto;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongFunction;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** The search against a grid several times finer, over representative rendezvous. */
final class Windows {
    static final double E = 3.98600435507e14, S = 1.3271244e20, M = 4.902800118e12;

    /** Elements: a, e, degrees of inclination, node, argument, true anomaly. */
    static LongFunction<StateVector> orbit(double mu, double... k) {
        double i = Math.toRadians(k[2]), o = Math.toRadians(k[3]), u = Math.toRadians(k[4]), f = Math.toRadians(k[5]);
        double p = k[0] * (1 - k[1] * k[1]), r = p / (1 + k[1] * Math.cos(f)), q = Math.sqrt(mu / p);
        Vector3 n = new Vector3(Math.cos(o), Math.sin(o), 0);
        Vector3 m = new Vector3(-Math.sin(o) * Math.cos(i), Math.cos(o) * Math.cos(i), Math.sin(i));
        Vector3 x = n.scale(Math.cos(u)).plus(m.scale(Math.sin(u))), y = n.scale(-Math.sin(u)).plus(m.scale(Math.cos(u)));
        StateVector s = new StateVector(x.scale(r * Math.cos(f)).plus(y.scale(r * Math.sin(f))),
                x.scale(-q * Math.sin(f)).plus(y.scale(q * (k[1] + Math.cos(f)))));
        Coast c = Coast.of(new AstroState("b", 0, s), mu);
        return t -> ((CoastResult.Success) c.at(t)).state().state();
    }

    record Case(String name, double mu, double floor, LongFunction<StateVector> chaser,
            LongFunction<StateVector> target, double hours, double flight, int rev, int slices, double fine) {}

    public static void main(String[] args) throws Exception {
        double R = 6.4710088e6, a = 6.771e6;
        List<Case> cases = List.of(
            new Case("LEO 400->420 km, 10 deg ahead", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a + 2e4, 0, 51.6, 0, 0, 10), 24, 3, 1, 8, 4),
            new Case("same orbit, 5 deg ahead", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a, 0, 51.6, 0, 0, 5), 6, 12, 7, 4, 3),
            new Case("same orbit, 90 deg behind", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a, 0, 51.6, 0, 0, -90), 6, 18, 11, 4, 3),
            new Case("1 km ahead", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a, 0, 51.6, 0, 0, 0.00846), 3, 3, 1, 3, 4),
            new Case("LEO, planes 0.1 deg apart", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a + 2e4, 0, 51.7, 0, 0, 10), 24, 3, 1, 8, 4),
            new Case("LEO, planes 5 deg apart", E, R, orbit(E, a, 0, 51.6, 0, 0, 0), orbit(E, a + 3e5, 0.01, 56.6, 0, 30, 40), 24, 3, 1, 8, 4),
            new Case("LEO->GEO coplanar", E, R, orbit(E, a, 0, 0, 0, 0, 0), orbit(E, 4.2164e7, 0, 0, 0, 0, 200), 24, 12, 1, 4, 4),
            new Case("LEO->GEO 28.5 deg", E, R, orbit(E, a, 0, 28.5, 0, 0, 0), orbit(E, 4.2164e7, 0, 0, 0, 0, 200), 24, 12, 1, 4, 4),
            new Case("e 0.3 -> e 0.2", E, R, orbit(E, 1e7, 0.3, 20, 10, 40, 0), orbit(E, 1.3e7, 0.2, 22, 15, 100, 80), 24, 8, 2, 6, 4),
            new Case("e 0.7 -> circular", E, R, orbit(E, 2.4e7, 0.7, 10, 0, 180, 0), orbit(E, 2e7, 0, 12, 0, 0, 80), 24, 16, 1, 4, 4),
            new Case("Moon 100->60 km", M, 1.7374e6, orbit(M, 1.8374e6, 0, 90, 0, 0, 0), orbit(M, 1.7974e6, 0, 90, 0, 0, -30), 24, 4, 1, 8, 4),
            new Case("Sun 1->1.524 au", S, 6.957e8, orbit(S, 1.495978707e11, 0, 0, 0, 0, 0), orbit(S, 2.28e11, 0, 0, 0, 0, 120), 24 * 365 * 4, 24 * 400, 0, 8, 4),
            new Case("Sun, Mars-like", S, 6.957e8, orbit(S, 1.495978707e11, 0.0167, 0, 0, 103, 0), orbit(S, 2.2794e11, 0.0934, 1.85, 49.6, 286.5, 19), 24 * 365 * 4, 24 * 500, 0, 8, 4));
        double perTurn = Double.parseDouble(args[0]);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> out = new ArrayList<>();
        for (Case c : cases) out.add(pool.submit(() -> {
            long H = 3_600_000_000L;
            Search s = new Search(c.mu, c.floor, c.chaser, c.target, 0, Math.round(c.hours * H), Math.round(c.flight * H), c.rev);
            s.slices(c.slices, perTurn, true);
            s.solves = 0;
            long t0 = System.nanoTime();
            Search.Found[] f = s.slices(c.slices, perTurn, true);
            double ms = (System.nanoTime() - t0) / 1e6;
            long solves = s.solves;
            Search.Found[] g = s.slices(c.slices, 24 * c.fine, false);
            StringBuilder b = new StringBuilder(String.format("%s: %.0f ms, %,d solves%n", c.name, ms, solves));
            for (int i = 0; i < f.length; i++)
                b.append(f[i] == null ? "    none" : String.format("    %9.2f m/s (grid %9.2f, %+6.2f %%) dep %.3f h flight %.3f h rev %d%n",
                        f[i].cost(), g[i].cost(), 100 * (f[i].cost() / g[i].cost() - 1), f[i].departure() / 3.6e9,
                        (f[i].arrival() - f[i].departure()) / 3.6e9, f[i].revolutions()));
            return b.toString();
        }));
        for (Future<String> f : out) System.out.print(f.get());
        pool.shutdown();
    }
}
