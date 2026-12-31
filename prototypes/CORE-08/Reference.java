package proto;

import java.util.*;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** Closed forms and Lambert values for the task spec, and Lambert inputs for which the iteration fails. */
final class Reference {
    public static void main(String[] args) {
        double mu = Windows.E, a = 6.771e6;
        for (double b : new double[] {6.791e6, 4.2164e7}) {
            double t = (a + b) / 2, d1 = Math.sqrt(mu * (2 / a - 1 / t)) - Math.sqrt(mu / a), d2 = Math.sqrt(mu / b) - Math.sqrt(mu * (2 / b - 1 / t));
            double wait = 2 * Math.PI / (Math.sqrt(mu / a / a / a) - Math.sqrt(mu / b / b / b));
            System.out.printf("Hohmann %.0f -> %.0f: %.6f + %.6f = %.6f m/s, %.6f s, synodic %.3f s%n", a, b, d1, d2, d1 + d2, Math.PI * Math.sqrt(t * t * t / mu), wait);
        }
        Object[][] legs = {
            {mu, new Vector3(1.594534e7, 0, 0), new Vector3(1.221483899e7, 1.024946731e7, 0), 4_560_000_000L, new Vector3(0, 0, 1), 0, false},
            {mu, new Vector3(1.594534e7, 0, 0), new Vector3(1.221483899e7, 1.024946731e7, 0), 4_560_000_000L, new Vector3(0, 0, -1), 0, false},
            {mu, new Vector3(7e6, 0, 0), new Vector3(-4e6, 6e6, 1e6), 1_500_000_000L, new Vector3(0, 0, 1), 0, false},
            {mu, new Vector3(7e6, 0, 0), new Vector3(-4e6, 6e6, 1e6), 21_600_000_000L, new Vector3(0, 0, 1), 2, false},
            {mu, new Vector3(7e6, 0, 0), new Vector3(-4e6, 6e6, 1e6), 21_600_000_000L, new Vector3(0, 0, 1), 2, true},
            {mu, new Vector3(7e6, 0, 0), new Vector3(-4e6, 6e6, 1e6), 600_000_000L, new Vector3(0, 0, 1), 0, false},
            {mu, new Vector3(7e6, 0, 0), new Vector3(-9e6, 0, 0), 3_600_000_000L, new Vector3(0, 0, 1), 0, false}};
        for (Object[] k : legs) {
            Vector3 r1 = (Vector3) k[1], r2 = (Vector3) k[2];
            long us = (Long) k[3];
            Lambert.Leg l = Lambert.solve((Double) k[0], r1, r2, us / 1e6, (Vector3) k[4], (Integer) k[5], (Boolean) k[6]);
            double[] m = LambertCheck.miss((Double) k[0], r1, r2, us, l);
            Vector3 v = l.v1(), w = l.v2();
            System.out.printf("%s s, normal z %.0f, rev %s %s: v1 (%.6f, %.6f, %.6f) v2 (%.6f, %.6f, %.6f) miss %.1e m %.1e m/s a %.0f%n", us / 1e6, ((Vector3) k[4]).z(), k[5], k[6],
                    v.x(), v.y(), v.z(), w.x(), w.y(), w.z(), m[0], m[1], 1 / (2 / r1.norm() - v.dot(v) / mu));
        }
        // Zero revolutions always has a solution: where does the iteration miss it?
        SplittableRandom q = new SplittableRandom(5);
        int failed = 0, shown = 0;
        for (int i = 0; i < 3_000_000; i++) {
            double l = 1 - Math.pow(10, -9 * q.nextDouble());
            if (q.nextBoolean()) l = -l;
            double t = Math.pow(10, -4 + 7 * q.nextDouble());
            if (Double.isNaN(Lambert.root(l, t, 0, false))) {
                failed++;
                if (shown++ < 6) System.out.printf("  no root: lambda %.10f T %.4g%n", l, t);
            }
        }
        System.out.println(failed + " of 3000000 without a root");
    }
}
