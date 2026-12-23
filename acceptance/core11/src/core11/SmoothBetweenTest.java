package core11;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;

/** R3 "Between bodies": relative positions through the nearest common ancestor. */
class SmoothBetweenTest {
    private static final BodyTree TREE = BodyTree.of(new BodyCatalog());

    /** An object on one of R3's paths, about {@code body}, keyed by universe time. */
    private record Thing(String name, String body, Smooth.Path path, double floor) {}

    private static Thing craft(Coasts.Coast c, long epoch) {
        Smooth.Path hop = Coasts.hopPath(c, epoch);
        return new Thing(c.id(), c.body().id(), hop, c.body().minDistance());
    }

    private static Thing planet(String id, C.Body parent) {
        return new Thing(id, parent.id(), SmoothBodiesTest.body(id), parent.minDistance());
    }

    private static List<String> chain(String body) {
        List<String> out = new ArrayList<>();
        for (String b = body; b != null; b = TREE.parentOf(b)) {
            out.add(b);
        }
        return out;
    }

    private static String ancestor(String a, String b) {
        for (String x : chain(a)) {
            if (chain(b).contains(x)) {
                return x;
            }
        }
        throw new AssertionError("no common ancestor");
    }

    /** Suite validation only: the frame conversion with the rounded reference for each body. */
    private static double[] idealUp(double[] own, String body, String top, long t) {
        double[] p = C.pos(own);
        for (String b = body; !b.equals(top); b = TREE.parentOf(b)) {
            double[] state = SmoothBodiesTest.body(b).at(t);
            for (int i = 0; i < 3; i++) {
                p[i] += state[i];
            }
        }
        return p;
    }

    /** {relative x, y, z, sum of the magnitudes added or subtracted}, or null. */
    private static double[] relative(Thing a, Thing b, long t) {
        String top = ancestor(a.body(), b.body());
        double[] out = new double[4];
        int sign = 1;
        for (Thing x : new Thing[] {a, b}) {
            double[] own = x.path().at(t);
            if (own == null || C.radius(own) < x.floor()) {
                return null;
            }
            out[3] += C.radius(own);
            for (String body = x.body(); !body.equals(top); body = TREE.parentOf(body)) {
                out[3] += Coasts.IDEAL ? C.radius(SmoothBodiesTest.body(body).at(t))
                    : TREE.stateInParent(body, t).position().norm();
            }
            double[] p = Coasts.IDEAL ? idealUp(own, x.body(), top, t)
                : C.arr(BodyFrames.convert(TREE,
                    new AstroState(x.body(), t, C.state(C.pos(own), C.vel(own))), top).state().position());
            for (int i = 0; i < 3; i++) {
                out[i] += sign * p[i];
            }
            sign = -1;
        }
        return out;
    }

    private static void sample(Smooth.Family f, Thing a, Thing b, long t) {
        double[] before = relative(a, b, t - 1);
        double[] at = relative(a, b, t);
        double[] after = relative(a, b, t + 1);
        if (before == null || at == null || after == null) {
            f.skipped++;
            return;
        }
        // The distance condition was applied to each object, so none applies to the difference.
        Smooth.s1(f, before, at, after, 0, at[3], t, () -> a.name() + " relative to " + b.name());
    }

    @Test
    void relativeDistances() {
        Smooth.Family f = Smooth.family("between-bodies");
        Random g = C.rng("between");
        List<Coasts.Coast> earth = Coasts.low();
        List<Coasts.Coast> moon = Coasts.lunar();
        List<Coasts.Coast> sun = Coasts.heliocentric();
        Thing earthBody = planet(BodyCatalog.EARTH, C.SUN_BODY);
        Thing moonBody = planet(BodyCatalog.MOON, C.EARTH_BODY);
        long[] epochs = {0, 2_505_600_000_123L, 3_000_000_000_000_007L, 1L << 53, 1L << 60, 9_000_000_000_000_000_001L};
        for (int i = 0; i < 24; i++) {
            long epoch = epochs[i % epochs.length];
            Thing e = craft(earth.get(g.nextInt(earth.size())), epoch);
            Thing m = craft(moon.get(g.nextInt(moon.size())), epoch);
            Thing s = craft(sun.get(g.nextInt(sun.size())), epoch);
            Thing[][] pairs = {{e, m}, {e, s}, {m, s}, {m, earthBody}, {e, earthBody}, {s, moonBody}, {m, moonBody},
                {e, moonBody}, {s, earthBody}};
            for (Thing[] pair : pairs) {
                for (int k = 0; k < 120; k++) {
                    long within = k % 2 == 0 ? (long) (g.nextDouble() * (C.HOP - 10)) + 2
                        : C.HOP - C.logMicros(g, 2, 3 * C.DAY);
                    sample(f, pair[0], pair[1], epoch + within);
                }
                long centre = epoch + C.HOP - (long) (g.nextDouble() * 2 * C.DAY);
                for (long t = centre; t < centre + 200; t++) {
                    sample(f, pair[0], pair[1], t);
                }
            }
        }
        f.check(false);
    }

    /** The same between craft on powered paths, through their burns and the coasts around them. */
    @Test
    void relativeDistancesOfPoweredCraft() {
        Smooth.Family f = Smooth.family("between-bodies-flight");
        Random g = C.rng("between-flight");
        List<Flights.Flight> all = new ArrayList<>(Flights.fixed());
        all.addAll(Flights.turning());
        all.addAll(Flights.dry());
        List<Thing> things = new ArrayList<>();
        List<Flights.Flight> kept = new ArrayList<>();
        for (Flights.Flight x : all) {
            if (x.anchor().time() < C.S) {
                things.add(new Thing(x.id(), x.body().id(), Flights.smooth(x, x.path()), x.body().minDistance()));
                kept.add(x);
            }
        }
        things.add(planet(BodyCatalog.EARTH, C.SUN_BODY));
        things.add(planet(BodyCatalog.MOON, C.EARTH_BODY));
        for (int i = 0; i < kept.size(); i++) {
            for (int j = i + 1; j < things.size(); j++) {
                Thing a = things.get(i);
                Thing b = things.get(j);
                if (a.body().equals(b.body())) {
                    continue;
                }
                long end = Math.min(kept.get(i).end(), j < kept.size() ? kept.get(j).end() : C.HOP);
                for (long boundary : kept.get(i).boundaries()) {
                    for (long t = boundary - 20; t <= boundary + 20; t++) {
                        if (t > C.S && t < end - 1) {
                            sample(f, a, b, t);
                        }
                    }
                }
                for (int k = 0; k < 150; k++) {
                    long t = C.S + (long) (g.nextDouble() * (end - C.S - 2));
                    sample(f, a, b, t);
                }
            }
        }
        f.check(false);
    }
}
