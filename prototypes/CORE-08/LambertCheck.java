package proto;

import java.util.*;
import java.util.stream.IntStream;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** Miss distance and velocity error at arrival when a Lambert leg is flown with the engine's coast. */
final class LambertCheck {
    static double[] miss(double mu, Vector3 r1, Vector3 r2, long micros, Lambert.Leg leg) {
        var c = Coast.of(new AstroState("b", 0, new StateVector(r1, leg.v1())), mu).at(micros);
        if (!(c instanceof CoastResult.Success s)) return new double[] {1e99, 1e99, 0};
        StateVector e = s.state().state();
        return new double[] {e.position().minus(r2).norm(), e.velocity().minus(leg.v2()).norm(),
                s.accuracyGuaranteed() ? 1 : 0};
    }

    public static void main(String[] args) {
        // Vallado's example 7-5 and Curtis's example 5.2, in km.
        for (double[] k : new double[][] {{398600.4418, 15945.34, 0, 0, 12214.83899, 10249.46731, 0, 4560},
                {398600, 5000, 10000, 2100, -14600, 2500, 7000, 3600}})
            System.out.println(Lambert.solve(k[0], new Vector3(k[1], k[2], k[3]), new Vector3(k[4], k[5], k[6]),
                    k[7], new Vector3(0, 0, 1), 0, false));
        int n = Integer.parseInt(args[0]);
        double[] degrees = {0.01, 0.1, 1, 5, 175, 179, 179.9, 179.99};
        for (int kind = 0; kind < 8; kind++) {
            final int kd = kind;
            double[] worst = IntStream.range(0, n).parallel().mapToObj(i -> {
                SplittableRandom q = new SplittableRandom(kd * 1_000_003L + i);
                Random g = new Random(q.nextLong());
                double mu = kd == 5 ? 1.3271244e20 : 3.98600435507e14;
                double base = kd == 5 ? 5e10 : 6.5e6, span = kd == 5 ? 100 : 60;
                Vector3 a = Burns.unit(g), h = a.cross(Burns.unit(g));
                h = h.scale(1 / h.norm());
                double ra = base * Math.pow(span, q.nextDouble()), rb = base * Math.pow(span, q.nextDouble());
                double th = kd == 1 ? Math.toRadians(degrees[q.nextInt(4)] * (q.nextBoolean() ? 1 : -1))
                        : kd == 2 ? Math.toRadians(degrees[4 + q.nextInt(4)]) : 2 * Math.PI * q.nextDouble();
                if (kd == 3) rb = ra;
                Vector3 r1 = a.scale(ra), r2 = a.scale(rb * Math.cos(th)).plus(h.cross(a).scale(rb * Math.sin(th)));
                double p = 2 * Math.PI * Math.sqrt(Math.pow((ra + rb) / 2, 3) / mu);
                int rev = kd == 4 ? 1 + q.nextInt(10) : kd == 7 ? 1 + q.nextInt(20) : 0;
                double t = p * (kd == 6 ? 0.02 * Math.pow(2500, q.nextDouble()) : kd == 4 || kd == 7 ? rev + 0.3 + 1.5 * q.nextDouble() : 0.05 * Math.pow(60, q.nextDouble()));
                long us = Math.round(t * 1e6);
                Lambert.Leg leg = Lambert.solve(mu, r1, r2, us / 1e6, h, rev, q.nextBoolean());
                if (leg == null) return new double[] {0, 0, 1, 0, 0};
                double[] m = miss(mu, r1, r2, us, leg);
                if (m[2] == 0) return new double[] {0, 0, 0, 1, 0};
                double speed = Math.max(leg.v1().norm(), leg.v2().norm());
                return new double[] {m[0] / Math.max(ra, rb), m[1] / speed, 0, 0, 1};
            }).reduce(new double[5], (x, y) -> new double[] {Math.max(x[0], y[0]), Math.max(x[1], y[1]),
                    x[2] + y[2], x[3] + y[3], x[4] + y[4]});
            System.out.printf("kind %d: worst miss %.2e of r, velocity %.2e of v; %.0f no solution, %.0f unsupported, %.0f checked%n",
                    kind, worst[0], worst[1], worst[2], worst[3], worst[4]);
        }
        long t0 = System.nanoTime();
        double sum = 0;
        Random g = new Random(1);
        for (int i = 0; i < 1_000_000; i++) {
            var l = Lambert.solve(4e14, new Vector3(7e6, g.nextDouble() * 1e6, 0), new Vector3(-4e6, 6e6, 1e6),
                    3000 + 9000 * g.nextDouble(), new Vector3(0, 0, 1), i % 2, false);
            if (l != null) sum += l.v1().x();
        }
        System.out.printf("%.0f ns each %s%n", (System.nanoTime() - t0) / 1e6, sum > 0 ? "" : ".");
    }
}
