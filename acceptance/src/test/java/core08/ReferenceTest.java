package core08;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.flight.Burn;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Checks of the suite's own references. No code of this node runs here. */
class ReferenceTest {
    /** The exact path against CORE-14's coast, which has its own accepted reference. */
    @Test
    void exactPathAgreesWithTheCoast() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(5000), i -> {
            Random g = T.rng("path", i);
            Draw.Case c = Draw.one(g, T.BODIES[i % 3]);
            if (c == null) {
                return;
            }
            Orbit o = c.ideal().arcs.get(0);
            long t0 = c.craft().state().time();
            long t = c.nodes().get(0).time();
            CoastResult.Success s = (CoastResult.Success) Coast.of(T.astro(c.craft().body(), t0, c.craft().state().state()),
                o.mu).at(t);
            Orbit.State x = c.ideal().before.get(0);
            double r = 0.01 + 1e-14 * Math.max(o.r0.value(), x.distance().value());
            double v = 1e-5 + 1e-14 * Math.max(o.v0.value(), Orbit.norm(x.v()).value());
            bad.require(Transfers.apart(x.r(), s.state().state().position()) <= r
                && Transfers.apart(x.v(), s.state().state().velocity()) <= v, c::toString);
            // A path begun from the middle, unrounded, is the same path.
            Big half = Ideal.elapsed(t0, t).shift(-1);
            Orbit.State y = new Orbit(o.after(half), o.mu).after(half);
            bad.require(Transfers.apart(x.r(), y.r()) <= 1e-40 * x.distance().value(), () -> "two halves: " + c);
        });
        bad.check("exact paths");
    }

    /** CORE-06's reference case C, with 1e-6 m and 1e-9 m/s of rounding. */
    @Test
    void burnIntegrator() {
        StateVector s = T.state(6771000, 0, 0, 0, 7672.6, 0);
        Hp.Solution x = Hp.burn(3.98600435507e14, T.LARGE, s, 15000,
            new Burn(0, 200 * T.S, 1, T.v(0, 1, 0), Vector3.ZERO));
        assertTrue(Hp.distance(x.r(), T.v(6598277.178623, 1778151.510843, 0)) < 1e-6, "position");
        assertTrue(Hp.distance(x.v(), T.v(-1713.119716565, 10475.074668180, 0)) < 1e-9, "velocity");
    }

    /** Case D: a turning thrust at half throttle. */
    @Test
    void burnIntegratorWithATurningThrust() {
        Hp.Solution x = Hp.burn(3.98600435507e14, new spacemod.flight.Propulsion(5000, 100000, 3400),
            T.state(7000000, 0, 0, 0, 7546, 0), 15000,
            new Burn(0, 1000 * T.S, 0.5, T.v(0.6, 0.8, 0), T.v(0, 0, 0.5)));
        assertTrue(Hp.distance(x.r(), T.v(3307280.037367, 6169041.955038, 0)) < 1e-5, "position");
        assertTrue(Hp.distance(x.v(), T.v(-6670.666492053, 3572.800294296, 0)) < 1e-8, "velocity");
    }

    /** The two solvers against each other and by exact propagation, and the shortest time by another formula. */
    @Test
    void lambertSolvers() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(5000), i -> {
            Random g = T.rng("solvers", i);
            LambertTest.Problem q = LambertTest.draw(g, LambertTest.Family.ANY);
            if (q == null) {
                return;
            }
            Lam.Pair p = new Lam.Pair(q.mu(), q.from(), q.to(), q.normal());
            if (Math.abs(p.sine) < Math.sin(Search.AWAY)) {
                return;
            }
            double seconds = q.micros() / 1e6;
            int turns = g.nextInt((int) (seconds * p.unit / Math.PI) + 1);
            double[] all = p.all(seconds, turns);
            for (int b = 0; b < all.length; b++) {
                double x = all[b];
                double y = p.fast(seconds, turns, b);
                int branch = b;
                boolean flat = turns > 0 && seconds / p.shortest(turns) < 1 + 1e-6;
                bad.require(flat || Math.abs(x - y) <= 1e-9 * Math.max(1, Math.abs(x)), () -> "branch " + branch + ": " + x
                    + ", fast " + y + ": " + q + " with " + turns + " turns");
                Orbit o = new Orbit(new StateVector(q.from(), p.velocity1(x)), q.mu());
                if (o.supported(1e-6) != 1) {
                    continue;
                }
                Big t = Orbit.seconds(java.math.BigInteger.valueOf(q.micros()));
                double miss = Transfers.apart(o.after(t).r(), q.to()) / Math.max(p.r1, p.r2);
                bad.require(miss < 1e-6, () -> "misses by " + miss + ": " + q + " with " + turns + " turns");
                double least = Ideal.least(o, Big.ZERO, t);
                bad.require(Math.abs(p.least(q.mu(), x, turns) / least - 1) < 1e-6, () -> "least distance "
                    + p.least(q.mu(), x, turns) + ", exactly " + least + ": " + q + " with " + turns + " turns");
            }
            if (turns > 0) {
                double other = shortest(p, q.mu(), turns);
                bad.require(Math.abs(p.shortest(turns) / other - 1) < 1e-9, () -> "shortest time " + p.shortest(turns)
                    + " s, universal variables " + other + " s: " + q + " with " + turns + " turns");
            }
        });
        bad.check("the suite's Lambert solvers");
    }

    /** The least time with whole turns from Bate, Mueller and White's universal variable, by golden section. */
    private static double shortest(Lam.Pair p, double mu, int turns) {
        double lo = 2 * Math.PI * turns;            // the square root of z, between whole turns
        double hi = lo + 2 * Math.PI;
        double k = (Math.sqrt(5) - 1) / 2;
        double a = lo + 1e-9;
        double b = hi - 1e-9;
        for (int i = 0; i < 120; i++) {
            double x = b - k * (b - a);
            double y = a + k * (b - a);
            if (universal(p, mu, x) < universal(p, mu, y)) {
                b = y;
            } else {
                a = x;
            }
        }
        return universal(p, mu, (a + b) / 2);
    }

    private static double universal(Lam.Pair p, double mu, double w) {
        double z = w * w;
        double half = Math.sin(w / 2);
        double c = 2 * half * half / z;
        double s = (w - Math.sin(w)) / (z * w);
        double big = Math.sqrt(p.r1 * p.r2 / (1 - p.cosine)) * p.sine;
        double y = p.r1 + p.r2 + big * (z * s - 1) / Math.sqrt(c);
        if (!(y > 0)) {
            return Double.POSITIVE_INFINITY;
        }
        double chi = Math.sqrt(y / c);
        return (chi * chi * chi * s + big * Math.sqrt(y)) / Math.sqrt(mu);
    }
}
