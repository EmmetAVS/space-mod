package core11;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** R3, the {@code HopCoast.stateAt} row: S1 everywhere, S2 within one closed hop. */
class SmoothHopTest {
    private static final long[] ANCHOR_TIMES = {0, 1, 2_505_600_000_123L, 3_000_000_000_000_007L, -5_000_000_000L,
        9_000_000_000_000_000_001L};

    private static void sweep(String name, List<Coasts.Coast> cases, int hops) {
        Smooth.Family f = Smooth.family("hop-" + name);
        Random g = C.rng("hop-" + name);
        int index = 0;
        for (Coasts.Coast c : cases) {
            long anchor = ANCHOR_TIMES[index++ % ANCHOR_TIMES.length];
            Smooth.Path p = Coasts.hopPath(c, anchor);
            C.Elements el = c.elements();
            double floor = c.body().minDistance();
            for (int k = 1; k <= hops; k++) {
                long boundary = anchor + k * C.HOP;
                Smooth.scan(f, p, boundary - 150, boundary + 150, floor, c.describe() + " anchor.t=" + anchor);
                for (long reach : new long[] {1, 2, 50, 10_000, C.S, 100 * C.S}) {
                    pair(f, p, boundary - reach, boundary, el, c);
                    pair(f, p, boundary, boundary - reach, el, c);
                    pair(f, p, boundary, boundary + reach, el, c);
                    pair(f, p, boundary + reach, boundary, el, c);
                }
            }
            // The interesting instants of the first hop, seen through the hop coast.
            for (long centre : Coasts.interesting(c)) {
                long from = anchor + Math.max(1, centre - 100);
                Smooth.scan(f, p, from, from + 200, floor, c.describe() + " anchor.t=" + anchor);
            }
            for (int i = 0; i < 400; i++) {
                int k = g.nextInt(hops + 1);
                long within = i % 3 == 0 ? C.logMicros(g, 1, C.HOP - 1)
                    : i % 3 == 1 ? C.HOP - C.logMicros(g, 1, C.HOP - 1) : (long) (g.nextDouble() * (C.HOP - 2)) + 1;
                long t = anchor + k * C.HOP + within;
                Smooth.s1(f, p, t, floor, c.describe() + " anchor.t=" + anchor);
                long reach = i % 4 == 0 ? C.logMicros(g, 1, C.HOP) : C.logMicros(g, 1, 100 * C.S);
                long s = g.nextBoolean() ? t + reach : t - reach;
                long low = anchor + k * C.HOP;
                s = Math.max(low, Math.min(low + C.HOP, s));
                pair(f, p, s, t, el, c);
            }
        }
        System.out.println("hop " + name + ": " + cases.size() + " cases");
        f.check(true);
    }

    private static void pair(Smooth.Family f, Smooth.Path p, long s, long t, C.Elements el, Coasts.Coast c) {
        if (s == t) {
            return;
        }
        double[] ps = p.at(s);
        double[] pt = p.at(t);
        if (ps == null || pt == null) {
            f.skipped++;
            return;
        }
        Smooth.s2(f, ps, pt, s, t, Smooth.coastDistance(ps, pt, s, t, el), c.body().mu(), 0,
            c.body().minDistance(), c::describe);
    }

    private static List<Coasts.Coast> every(List<Coasts.Coast> in, int step) {
        List<Coasts.Coast> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i += step) {
            out.add(in.get(i));
        }
        return out;
    }

    @Test
    void lowEccentricAndNearParabolic() {
        List<Coasts.Coast> cases = every(Coasts.low(), 2);
        cases.addAll(every(Coasts.eccentric(), 2));
        cases.addAll(every(Coasts.nearParabolic(), 3));
        sweep("earth", cases, 4);
    }

    @Test
    void lunarAndHeliocentric() {
        List<Coasts.Coast> cases = every(Coasts.lunar(), 3);
        cases.addAll(every(Coasts.heliocentric(), 3));
        sweep("lunar-helio", cases, 4);
    }

    @Test
    void farReturnsAndSteepFalls() {
        List<Coasts.Coast> cases = every(Coasts.farReturns(), 2);
        cases.addAll(every(Coasts.steep(), 2));
        sweep("far", cases, 2);
    }

    @Test
    void periapsisAtTheHopBoundary() {
        sweep("arrival", Coasts.hopArrivals(), 2);
    }

    /** Many hops on: low orbits, where each re-anchoring rounds the state. */
    @Test
    void longChains() {
        Smooth.Family f = Smooth.family("hop-long");
        for (Coasts.Coast c : every(Coasts.low(), 5)) {
            Smooth.Path p = Coasts.hopPath(c, 7);
            for (int k : new int[] {24, 120}) {
                long boundary = 7 + k * C.HOP;
                Smooth.scan(f, p, boundary - 100, boundary + 100, c.body().minDistance(), c.describe());
                Smooth.scan(f, p, boundary - C.DAY, boundary - C.DAY + 200, c.body().minDistance(), c.describe());
            }
        }
        f.check(false);
    }
}
