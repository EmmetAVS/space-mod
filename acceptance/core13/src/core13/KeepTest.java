package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** R3's bit equalities and failures, and R2's last paragraph: the candidate against main before this node. */
class KeepTest {
    private static final Engine NOW = Engine.CANDIDATE;
    private static final Engine BEFORE = Engine.EARLIER;

    /** R3 keeps the bits of ellipses up to this eccentricity. */
    static final double MOST = 0.59;

    /** True where R3's first bullet applies; an eccentricity within 1e-15 of the bound is left out. */
    static boolean kept(double[] s, double mu, double dt, double[] end) {
        double least = half(mu) * (1 + 1e-6);
        if (Math.abs(dt) > Orbits.DAYS30 || Orbits.norm(s, 0) < least || Orbits.norm(end, 0) < least) {
            return false;
        }
        Ref.Conic c = Ref.conic(s, mu);
        return c.alpha().hi() > 0 && c.e() <= MOST - 1e-15;
    }

    /** An ellipse that R3 keeps, before its ends are checked: many near 0.59, many to periapsis. */
    static Orbits.Span mild(Random g, int kind) {
        int body = g.nextInt(3);
        double mu = Orbits.MU[body];
        double low = Orbits.R[body] / 2;
        double far = Math.min(1.4e13, low * 1e6);
        double e = switch (g.nextInt(4)) {
            case 0 -> Orbits.log(g, 1e-9, 0.2);
            case 1 -> g.nextDouble() * MOST;
            case 2 -> MOST;
            default -> MOST - Orbits.log(g, 1e-15, 0.1);
        };
        double r0 = Orbits.log(g, low, g.nextBoolean() ? 100 * low : far);
        double nu = (g.nextDouble() - 0.5) * 2 * Math.PI;
        if (kind == 0) {          // from about apoapsis
            nu = Math.PI + (g.nextInt(3) - 1) * Orbits.log(g, 1e-9, 1);
        }
        double[] s = Orbits.state(g, mu, r0, e, nu);
        double period = Ref.conic(s, mu).period().hi();
        double sign = g.nextInt(4) > 0 ? 1 : -1;
        double dt;
        if (kind < 2) {           // to about a periapsis, this one or one of the next
            double first = Rule.toPeriapsis(s, mu, sign);
            double most = (Orbits.DAYS30 - first) / period;
            dt = first + (most > 1 ? Math.rint(g.nextInt(3) == 0 ? most * g.nextDouble() : 0) : 0) * period;
            dt += (g.nextInt(3) - 1) * period * Orbits.log(g, 1e-12, 0.3);
        } else {
            dt = switch (g.nextInt(4)) {
                case 0 -> Orbits.DAYS30;
                case 1 -> 1 + g.nextInt((int) Orbits.DAYS30);
                case 2 -> g.nextDouble() * Orbits.DAYS30;
                default -> Orbits.log(g, 1e-6, Orbits.DAYS30);
            };
        }
        return new Orbits.Span(s, mu, sign * dt);
    }

    /** An ellipse about a catalog body that starts at least R/2 out. Null if the draw misses. */
    static Orbits.Span ellipse(Random g, int kind) {
        int body = g.nextInt(3);
        double mu = Orbits.MU[body];
        double low = Orbits.R[body] / 2;
        double far = Math.min(1.4e13, low * 1e6);
        double e = switch (g.nextInt(4)) {
            case 0 -> Orbits.log(g, 1e-9, 0.2);
            case 1 -> g.nextDouble();
            case 2 -> 1 - Orbits.log(g, 1e-6, 0.3);
            default -> 1 - Orbits.log(g, 1e-15, 1e-2);
        };
        double[] s;
        if (kind == 0) {          // low orbits
            s = Orbits.state(g, mu, Orbits.log(g, low, 40 * low), e, (g.nextDouble() - 0.5) * 2 * Math.PI);
        } else if (kind == 1) {   // inbound from far out, past a periapsis that may be deep inside
            double r0 = Orbits.log(g, low, far);
            double ratio = Orbits.log(g, 1.0001, 9e5);
            s = Orbits.fromPeriapsis(g, mu, r0 / ratio, e, ratio, g.nextInt(4) > 0);
        } else {                  // any distance
            s = Orbits.state(g, mu, Orbits.log(g, low, far), e, (g.nextDouble() - 0.5) * 2 * Math.PI);
        }
        if (s == null) {
            return null;
        }
        double r0 = Orbits.norm(s, 0);
        double unit = Math.sqrt(r0 * r0 * r0 / mu);
        double dt = switch (g.nextInt(5)) {
            case 0 -> Orbits.DAYS30;
            case 1 -> 1 + g.nextInt((int) Orbits.DAYS30);
            case 2 -> g.nextDouble() * Orbits.DAYS30;
            case 3 -> Math.min(Orbits.DAYS30, unit * Orbits.log(g, 1e-6, 100));
            default -> Orbits.log(g, 1e-6, Orbits.DAYS30);
        };
        return new Orbits.Span(s, mu, g.nextInt(4) > 0 ? dt : -dt);
    }

    static double half(double mu) {
        for (int i = 0; i < 3; i++) {
            if (Orbits.MU[i] == mu) {
                return Orbits.R[i] / 2;
            }
        }
        throw new IllegalArgumentException();
    }

    @Test
    void ellipsesAboutCatalogBodies() {
        var bad = new Cases.Failures();
        var same = new AtomicLong();
        var past = new AtomicLong();
        var accurate = new AtomicLong();
        var inaccurate = new Cases.Failures();
        IntStream.range(0, Work.count(3_000_000)).parallel().forEach(i -> {
            Random g = Orbits.rng("keep", i);
            Orbits.Span p = mild(g, i % 4);
            if (Math.abs(p.dt()) > Orbits.DAYS30) {
                return;
            }
            var old = BEFORE.run(p.s(), p.mu(), p.dt(), Engine.Set.DEFAULT, true);
            if (!old.ok()) {
                var now = NOW.run(p.s(), p.mu(), p.dt());
                if (!old.reason().equals(now.reason())) {
                    bad.add("was " + old.reason() + ", now " + (now.ok() ? "success" : now.reason()) + ": " + p.describe());
                }
                return;
            }
            if (!kept(p.s(), p.mu(), p.dt(), old.state())) {
                return;
            }
            same.incrementAndGet();
            if (Ref.conic(p.s(), p.mu()).e() > MOST - 0.01 && Orbits.norm(old.state(), 0) < 0.35 * Orbits.norm(p.s(), 0)) {
                past.incrementAndGet();
            }
            var now = NOW.run(p.s(), p.mu(), p.dt(), Engine.Set.DEFAULT, true);
            if (!old.text().equals(now.text())) {
                bad.add(p.describe() + "\n    was " + old.text() + "\n    now " + now.text());
            }
            // Both R2 and R3 bind here, so the kept bits must also be accurate.
            if (i % 10 < 3 && Orbits.supported(p.s(), p.mu(), p.dt())) {
                accurate.incrementAndGet();
                double ratio = Limits.worst(p.s(), p.mu(), p.dt(), old.state(), 0.9);
                if (!(ratio <= 1)) {
                    inaccurate.add(ratio + ": " + p.describe());
                }
            }
        });
        Work.report("keep-ellipses.txt", same + " results bound to be identical (" + past
            + " within 0.01 of e = 0.59 and ending below 0.35 |r0|), "
            + bad.count() + " differ; " + accurate + " of the earlier ones checked, " + inaccurate.count()
            + " over CORE-01's limits");
        bad.check("R3 bit-identical ellipses");
        assertTrue(same.get() > Work.count(1_000_000) && past.get() > Work.count(50_000), "suite defect: " + same);
        inaccurate.check("R3 against R2: kept results that miss CORE-01's limits (a conflict in the contract)");
    }

    /** CORE-11 R5.5 as replaced: the states of a hop coast at whole hops. */
    @Test
    void hopCoastsAtWholeHops() {
        var bad = new Cases.Failures();
        var checked = new AtomicLong();
        String[] names = {"spacemod:sun", "spacemod:earth", "spacemod:moon"};
        IntStream.range(0, Work.count(60_000)).parallel().forEach(i -> {
            Orbits.Span p = mild(Orbits.rng("hops", i), i % 4);
            int body = p.mu() == Orbits.MU[0] ? 0 : p.mu() == Orbits.MU[1] ? 1 : 2;
            var anchor = new spacemod.frames.AstroState(names[body], i, new spacemod.orbit.StateVector(
                new spacemod.orbit.Vector3(p.s()[0], p.s()[1], p.s()[2]),
                new spacemod.orbit.Vector3(p.s()[3], p.s()[4], p.s()[5])));
            double[] at = p.s();
            for (int k = 1; k <= 6; k++) {
                var old = BEFORE.run(at, p.mu(), Orbits.DAYS30);
                if (!old.ok() || !kept(at, p.mu(), Orbits.DAYS30, old.state())) {
                    return;
                }
                at = old.state();
                checked.incrementAndGet();
                long t = i + k * spacemod.motion.HopCoast.HOP_MICROS;
                var got = spacemod.motion.HopCoast.stateAt(anchor, p.mu(), t);
                if (!(got instanceof spacemod.motion.CoastResult.Success s) || s.state().t() != t
                        || !java.util.Arrays.equals(at, six(s.state().state()))) {
                    bad.add("hop " + k + " of " + p.describe() + ": was " + java.util.Arrays.toString(at) + ", now " + got);
                    return;
                }
            }
        });
        Work.report("keep-hops.txt", checked + " whole hops compared, " + bad.count() + " differ");
        bad.check("CORE-11 R5.5");
        assertTrue(checked.get() > Work.count(100_000), "suite defect: " + checked);
    }

    /** The catalog's Earth and Moon at instants over the whole clock: BODY-03 R2. */
    @Test
    void catalogStates() {
        var bad = new Cases.Failures();
        var checked = new AtomicLong();
        var now = new spacemod.bodies.BodyCatalog();
        long hop = spacemod.motion.HopCoast.HOP_MICROS;
        for (String id : new String[] {spacemod.bodies.BodyCatalog.EARTH, spacemod.bodies.BodyCatalog.MOON}) {
            double[] s = six(now.state(id, 0));
            double mu = now.orbitMu(id);
            var epoch = now.state(id, spacemod.bodies.BodyCatalog.EPOCH_UT);
            double period = Ref.conic(s, mu).period().hi() * 1e6;
            double first = Rule.toPeriapsis(s, mu, 1) * 1e6;
            IntStream.range(0, Work.count(3_000_000)).parallel().forEach(i -> {
                Random g = Orbits.rng("bodies" + id, i);
                long t = switch (i % 6) {
                    case 0 -> g.nextLong() & Long.MAX_VALUE;
                    case 1 -> (long) Orbits.log(g, 1, 9.2e18);
                    case 2 -> (g.nextLong() & Long.MAX_VALUE) / hop * hop;
                    case 3 -> (long) (g.nextDouble() * 3.2e15);      // the first century
                    case 4 -> (long) (first + period * (g.nextInt(3000) / 2.0)
                        + g.nextGaussian() * Orbits.log(g, 1, period));
                    default -> i < 600 ? i / 6 : Long.MAX_VALUE - (long) Orbits.log(g, 1, 1e15);
                };
                if (i % 50 == 49) {
                    t = -t;
                }
                String was;
                if (spacemod.motion.ExactPropagation.propagate(epoch, mu, t - spacemod.bodies.BodyCatalog.EPOCH_UT)
                        instanceof spacemod.orbit.PropagationResult.Success want) {
                    was = want.state().toString();
                } else {
                    return;     // R2 names no state here
                }
                checked.incrementAndGet();
                String is;
                try {
                    is = now.state(id, t).toString();
                } catch (RuntimeException e) {
                    is = e.toString();
                }
                if (!was.equals(is)) {
                    bad.add(id + " t=" + t + ": R2 gives " + was + ", catalog " + is);
                }
            });
        }
        Work.report("keep-bodies.txt", checked + " catalog states compared, " + bad.count() + " differ");
        bad.check("R3 catalog states");
        assertTrue(checked.get() > Work.count(5_000_000), "suite defect: " + checked);
    }

    private static double[] six(spacemod.orbit.StateVector s) {
        return new double[] {s.position().x(), s.position().y(), s.position().z(), s.velocity().x(), s.velocity().y(),
            s.velocity().z()};
    }

    /** Failures about a catalog body with the default settings keep their reason. */
    @Test
    void failuresAboutCatalogBodies() {
        var bad = new Cases.Failures();
        var counts = new java.util.concurrent.ConcurrentHashMap<String, Long>();
        IntStream.range(0, Work.count(600_000)).parallel().forEach(i -> {
            Random g = Orbits.rng("keep-failures", i);
            double mu = Orbits.MU[g.nextInt(3)];
            double[] s;
            double dt = (g.nextInt(4) > 0 ? 1 : -1) * Orbits.log(g, 1, Orbits.DAYS30);
            if (i % 10 == 0) {           // radial, or an input that is not a number
                s = new double[] {g.nextInt(2000) - 1000, g.nextInt(2000) - 1000, 1 + g.nextInt(1000), 0, 0, 0};
                int k = g.nextInt(9) - 4;
                for (int j = 0; j < 3; j++) {
                    s[j + 3] = k * s[j];
                }
                if (i % 20 == 0) {
                    s[g.nextInt(6)] = g.nextBoolean() ? Double.NaN : Double.NEGATIVE_INFINITY;
                }
            } else {                     // a periapsis around and far below 1e-6 |r0|
                double r0 = Orbits.log(g, 1e3, 1e13);
                double ratio = g.nextInt(3) == 0 ? 1e6 * (1 + (g.nextDouble() - 0.5) * Orbits.log(g, 1e-14, 0.5))
                    : Orbits.log(g, 1e5, 1e12);
                double e = g.nextBoolean() ? 1 - Orbits.log(g, 1e-9, 1e-2) : 1 + Orbits.log(g, 1e-9, 9);
                s = Orbits.fromPeriapsis(g, mu, r0 / ratio, e, ratio, true);
                if (s == null) {
                    return;
                }
                double unit = Math.sqrt(r0 * r0 * r0 / mu);
                dt = Math.min(Orbits.DAYS30, unit * Orbits.log(g, 0.1, 5));
                if (g.nextBoolean()) {   // the same passage backwards
                    for (int j = 3; j < 6; j++) {
                        s[j] = -s[j];
                    }
                    dt = -dt;
                }
            }
            var old = BEFORE.run(s, mu, dt);
            if (old.ok()) {
                return;
            }
            counts.merge(old.reason(), 1L, Long::sum);
            var now = NOW.run(s, mu, dt);
            if (!old.reason().equals(now.reason())) {
                bad.add("was " + old.reason() + ", now " + (now.ok() ? "success" : now.reason()) + ": "
                    + new Orbits.Span(s, mu, dt).describe());
            }
        });
        Work.report("keep-failures.txt", "failures kept: " + counts + ", " + bad.count() + " changed");
        assertTrue(counts.getOrDefault("UNSUPPORTED_MIN_DISTANCE", 0L) > Work.count(100_000)
            && counts.containsKey("UNSUPPORTED_RADIAL") && counts.containsKey("INVALID_INPUT"), "suite defect: " + counts);
        bad.check("R3 failures");
    }

    /** accuracyGuaranteed is reported for the same inputs and settings; what succeeded still does. */
    @Test
    void flagsAndSuccesses() {
        Engine.Set[] sets = {Engine.Set.DEFAULT, Engine.Set.DEFAULT, new Engine.Set(64, 0x1p-52, 1e-6),
            new Engine.Set(64, 0x1p-50, 1e-6), new Engine.Set(64, 1e-8, 1e-6), new Engine.Set(200, 0x1p-51, 1e-3),
            new Engine.Set(12, 0x1p-51, 1e-6), new Engine.Set(64, 0x1p-51, 0.3)};
        var flags = new Cases.Failures();
        var lost = new Cases.Failures();
        var wrong = new Cases.Failures();
        var compared = new AtomicLong();
        var guaranteed = new AtomicLong();
        IntStream.range(0, Work.count(1_000_000)).parallel().forEach(i -> {
            Random g = Orbits.rng("flags", i);
            Engine.Set set = sets[i % sets.length];
            Orbits.Span p = Orbits.draw(g, new String[] {"range", "range", "corner", "flyby", "bound"}[i % 5]);
            if (p == null) {
                return;
            }
            if (g.nextInt(3) == 0) {     // around and beyond the edges of the range
                double[] s = p.s();
                double mu = p.mu();
                double dt = p.dt();
                double edge = 1 + (g.nextDouble() - 0.5) * Orbits.log(g, 1e-15, 1);
                switch (g.nextInt(4)) {
                    case 0 -> mu = (g.nextBoolean() ? 1e-2 : 2e20) * edge;
                    case 1 -> dt = Math.signum(dt) * Orbits.DAYS30 * edge;
                    case 2 -> {
                        double k = (g.nextBoolean() ? 10 : 1.5e13) * edge / Orbits.norm(s, 0);
                        for (int j = 0; j < 3; j++) {
                            s[j] *= k;
                            s[j + 3] /= Math.sqrt(k);
                        }
                    }
                    default -> {
                        double[] t = Orbits.fromPeriapsis(g, mu, Orbits.log(g, 100, 1e10), 10 * edge, 2, true);
                        s = t == null ? s : t;
                    }
                }
                p = new Orbits.Span(s, mu, dt);
            }
            var old = BEFORE.run(p.s(), p.mu(), p.dt(), set, false);
            var now = NOW.run(p.s(), p.mu(), p.dt(), set, false);
            if (!old.ok()) {
                return;
            }
            compared.incrementAndGet();
            if (!now.ok()) {
                boolean rule = now.reason().equals("UNSUPPORTED_MIN_DISTANCE")
                    && Rule.margin(p.s(), p.mu(), p.dt(), set.fraction()) < Rule.noise(p.s(), p.mu(), p.dt(), set.fraction());
                if (!rule && set.iterations() >= 64 && Orbits.supported(p.s(), p.mu(), p.dt())) {
                    lost.add(now.reason() + ", " + set + ": " + p.describe());
                }
                return;
            }
            if (old.guaranteed() != now.guaranteed()) {
                flags.add("was " + old.guaranteed() + ", " + set + ": " + p.describe());
            }
            if (now.guaranteed()) {
                guaranteed.incrementAndGet();
                double ratio = Limits.worst(p.s(), p.mu(), p.dt(), now.state(), 0.9);
                if (!(ratio <= 1)) {
                    wrong.add(ratio + ", " + set + ": " + p.describe());
                }
            }
        });
        Work.report("keep-flags.txt", compared + " earlier successes compared, " + guaranteed + " guaranteed; "
            + flags.count() + " flags changed, " + lost.count() + " successes lost, " + wrong.count() + " over the limits");
        assertTrue(compared.get() > Work.count(400_000), "suite defect: " + compared);
        flags.check("R2 accuracyGuaranteed as before");
        lost.check("R2 inputs that must still succeed");
        wrong.check("R2 accuracy of guaranteed successes under these settings");
    }
}
