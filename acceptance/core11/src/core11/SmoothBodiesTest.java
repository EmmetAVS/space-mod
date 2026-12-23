package core11;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;

/** R3, the {@code BodyCatalog.state} row: Earth and Moon from the epoch to the last instant. */
class SmoothBodiesTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final long LAST = Long.MAX_VALUE;

    static Smooth.Path body(String id) {
        if (Coasts.IDEAL) {
            double mu = id.equals(BodyCatalog.MOON) ? C.EARTH : C.SUN;
            double[] a = C.six(CATALOG.state(id, 0));
            return t -> t < 0 ? null : Ref.at(C.pos(a), C.vel(a), mu, t).doubles();
        }
        return t -> t < BodyCatalog.EPOCH_UT ? null : C.six(CATALOG.state(id, t));
    }

    /** Instants across the whole range, the places where a double changes spacing, and the orbit's own. */
    static List<Long> centres(String id, Random g) {
        double mu = id.equals(BodyCatalog.MOON) ? C.EARTH : C.SUN;
        double[] a = C.six(CATALOG.state(id, 0));
        C.Elements el = C.elements(C.pos(a), C.vel(a), mu);
        double half = el.period() / 2 * 1e6;
        Set<Long> out = new LinkedHashSet<>();
        out.add(2000L);
        out.add(50_000L);
        out.add(C.DAY);
        out.add(29 * C.DAY);
        out.add(C.HOP);
        out.add(365 * C.DAY);
        out.add(100 * 365 * C.DAY);
        out.add(3000 * 365 * C.DAY);
        out.add(150_000 * 365 * C.DAY);
        for (int p = 40; p <= 62; p++) {
            out.add(1L << p);
        }
        out.add(LAST - 2000);
        // Periapsis, apoapsis and half-period multiples, from the orbit's state at the epoch.
        long periapsis = firstPeriapsis(a, mu, el.period());
        long[] counts = {0, 1, 2, 3, 100, 1300, 39_000, 200_000, 2_000_000, (long) ((LAST - periapsis) / (2 * half))};
        for (long k : counts) {
            for (int side = 0; side < 2; side++) {
                double t = periapsis + (2 * k + side) * half;
                if (t > 2000 && t < 9.2e18) {
                    out.add((long) t);
                }
            }
            double plain = k * half;
            if (plain > 2000 && plain < 9.2e18) {
                out.add((long) plain);
            }
        }
        for (int i = 0; i < 40; i++) {
            out.add(C.logMicros(g, 2000, LAST - 2000));
            out.add(2000 + (long) (g.nextDouble() * 9.2e18));
        }
        return new ArrayList<>(out);
    }

    private static long firstPeriapsis(double[] a, double mu, double period) {
        long best = 0;
        double r = Double.MAX_VALUE;
        long lo = 0;
        long hi = (long) (period * 1e6);
        for (int i = 0; i <= 200; i++) {
            long t = hi / 200 * i;
            double here = Ref.at(C.pos(a), C.vel(a), mu, t).radius();
            if (here < r) {
                r = here;
                best = t;
            }
        }
        lo = Math.max(0, best - hi / 200);
        long up = best + hi / 200;
        while (up - lo > 3) {
            long third = (up - lo) / 3;
            if (Ref.at(C.pos(a), C.vel(a), mu, lo + third).radius()
                    < Ref.at(C.pos(a), C.vel(a), mu, up - third).radius()) {
                up -= third;
            } else {
                lo += third;
            }
        }
        return lo;
    }

    private static void sweep(String id, C.Body parent) {
        Smooth.Family f = Smooth.family("body-" + id.substring(id.indexOf(':') + 1));
        Random g = C.rng("body-" + id);
        Smooth.Path p = body(id);
        double[] a = C.six(CATALOG.state(id, 0));
        C.Elements el = C.elements(C.pos(a), C.vel(a), parent.mu());
        double floor = parent.minDistance();
        List<Long> centres = centres(id, g);
        for (long centre : centres) {
            Smooth.scan(f, p, centre - 1000, centre + 1000, floor, id);
            for (long reach : new long[] {1, 3, 100, 1000, C.S, 3600 * C.S, 10 * C.DAY}) {
                long t = centre > LAST - reach ? centre - reach : centre + reach;
                pair(f, p, centre, t, el, parent);
                pair(f, p, t, centre, el, parent);
            }
        }
        for (int i = 0; i < 40_000; i++) {
            long t = i % 2 == 0 ? C.logMicros(g, 2000, LAST - 2000) : 2000 + (long) (g.nextDouble() * 9.2e18);
            Smooth.s1(f, p, t, floor, id);
            long reach = C.logMicros(g, 1, i % 10 == 0 ? 400 * C.DAY : 100 * C.S);
            long s = t > LAST - reach || g.nextBoolean() && t >= reach ? t - reach : t + reach;
            pair(f, p, s, t, el, parent);
        }
        // The two ends of the range: the last instants usable for S1.
        Smooth.scan(f, p, 1, 3000, floor, id);
        Smooth.scan(f, p, LAST - 3000, LAST - 2, floor, id);
        Smooth.s1(f, p, LAST - 1, floor, id);
        if (f.skipped != 0) {
            throw new AssertionError("every instant from the epoch must give a usable state: " + f.summary());
        }
        f.check(true);
    }

    private static void pair(Smooth.Family f, Smooth.Path p, long s, long t, C.Elements el, C.Body parent) {
        if (s < 0 || t < 0 || s == t) {
            return;
        }
        double[] ps = p.at(s);
        double[] pt = p.at(t);
        double m = Math.abs(t - s) < 100 * C.S ? Smooth.shortDistance(ps, pt, s, t) : el.periapsis();
        Smooth.s2(f, ps, pt, s, t, m, parent.mu(), 0, parent.minDistance(), () -> "body about " + parent.id());
    }

    @Test
    void earth() {
        sweep(BodyCatalog.EARTH, C.SUN_BODY);
    }

    @Test
    void moon() {
        sweep(BodyCatalog.MOON, C.EARTH_BODY);
    }
}
