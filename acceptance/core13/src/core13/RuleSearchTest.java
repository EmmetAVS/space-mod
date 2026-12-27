package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** R1 on many more spans than the 110-digit cases, and the slowest calls. */
class RuleSearchTest {
    private record Case(Orbits.Span span, double fraction) {}

    private final Engine engine = Engine.chosen();

    /** A state moving inward and a duration (positive) next to the instant it falls through f|r0|. */
    private static Case draw(Random g) {
        double small = g.nextDouble();
        double f = small < 0.25 ? Orbits.log(g, 1e-6, 0.5) : small < 0.35 ? 1 - (1 + g.nextInt(4)) * 0x1p-53
            : 1 - Orbits.log(g, 0x1p-53, 0.5);
        double r0 = Orbits.log(g, 10.5, 1.4e13);
        double unit = Orbits.log(g, 1e-7, 1e6);
        double mu = r0 * r0 * r0 / (unit * unit);
        if (!(mu > 1.1e-2 && mu < 1.9e20)) {
            return null;
        }
        double e = Orbits.eccentricity(g);
        double top = e < 1 ? Math.PI : Math.acos(-1 / e);
        double nu = e < 1 && g.nextInt(3) == 0 ? -Math.PI + (g.nextInt(3) - 1) * Orbits.log(g, 1e-9, 0.1)
            : -top * (0.01 + 0.98 * g.nextDouble());
        double[] s;
        if (g.nextInt(3) == 0) {
            // Periapsis at about f|r0|: the span may graze it.
            double off = 1 + (g.nextInt(3) - 1) * Orbits.log(g, 1e-16, 1e-2);
            s = Orbits.fromPeriapsis(g, mu, r0 * f * off, e, 1 / (f * off), true);
        } else {
            s = Orbits.state(g, mu, r0, e, nu);
        }
        if (s == null || !Orbits.supported(s, mu, 1)) {
            return null;
        }
        double tp = Rule.toPeriapsis(s, mu, 1);
        Ref.Conic c = Ref.conic(s, mu);
        double dt;
        if (c.q().sub(Rule.limit(s, f)).hi() >= 0 || !(tp > 0)) {
            dt = Math.min(tp, 1e6) * (g.nextBoolean() ? 1 + 1e-9 : 3 * g.nextDouble());
        } else {
            dt = crossing(s, mu, f, tp);
            dt += (g.nextInt(5) - 2) * Math.ulp(dt);
            if (g.nextInt(4) == 0) {
                dt *= 1 + (g.nextBoolean() ? 1 : -1) * Orbits.log(g, 1e-15, 0.5);
            }
        }
        if (!(dt > 0 && dt <= Orbits.DAYS30)) {
            return null;
        }
        if (g.nextBoolean()) {
            for (int i = 3; i < 6; i++) {
                s[i] = -s[i];
            }
            dt = -dt;
        }
        return Orbits.supported(s, mu, dt) ? new Case(new Orbits.Span(s, mu, dt), f) : null;
    }

    /** The instant in (0, tp) at which the distance is f|r0|: Newton kept inside a bracket. */
    private static double crossing(double[] s, double mu, double f, double tp) {
        DD limit = Rule.limit(s, f);
        double r = Orbits.norm(s, 0);
        double speed = (s[0] * s[3] + s[1] * s[4] + s[2] * s[5]) / r;
        double v = Orbits.norm(s, 3);
        double pull = (v * v - speed * speed) / r - mu / (r * r);
        double gap = (1 - f) * r;
        double root = speed * speed - 2 * pull * gap;
        double t = root > 0 ? 2 * gap / (-speed + Math.sqrt(root)) : tp / 2;
        double lo = 0;
        double hi = tp;
        // The state may still be rising just before apoapsis.
        for (int i = 0; i < 100; i++) {
            if (!(t > lo && t < hi)) {
                t = 0.5 * (lo + hi);
            }
            Ref.State at = Ref.propagate(s, mu, t);
            DD miss = at.radius().sub(limit);
            double rate = at.radial() / at.radius().hi();
            if (miss.hi() > 0) {
                lo = t;
            } else {
                hi = t;
            }
            double next = t - miss.hi() / rate;
            if (Math.abs(next - t) < 0.25 * Math.ulp(t)) {
                break;
            }
            t = next;
        }
        return t;
    }

    @Test
    void randomSpansAtTheBoundary() {
        var bad = new Cases.Failures();
        var watch = new Watch(bad);
        var fails = new AtomicLong();
        var checked = new AtomicLong();
        var close = new AtomicLong();
        IntStream.range(0, Work.count(600_000)).parallel().forEach(i -> {
            Case c = draw(Orbits.rng("rule", i));
            if (c == null || bad.count() > 100) {
                return;
            }
            Orbits.Span p = c.span;
            double margin = Rule.margin(p.s(), p.mu(), p.dt(), c.fraction);
            if (Math.abs(margin) < 10 * Rule.noise(p.s(), p.mu(), p.dt(), c.fraction)) {
                return;
            }
            checked.incrementAndGet();
            if (Math.abs(margin) < 1e-15) {
                close.incrementAndGet();
            }
            if (margin < 0) {
                fails.incrementAndGet();
            }
            var out = watch.call("f=" + c.fraction + " " + p.describe(),
                () -> engine.run(p.s(), p.mu(), p.dt(), Engine.Set.fraction(c.fraction), false));
            if (out == null) {
                return;
            }
            boolean right = margin < 0 ? "UNSUPPORTED_MIN_DISTANCE".equals(out.reason()) : out.ok();
            if (!right) {
                bad.add("f=" + c.fraction + " " + p.describe() + ": d_min/c-1=" + margin + ", got "
                    + (out.ok() ? "success" : out.reason()));
            }
        });
        watch.finish();
        Work.report("rule-random.txt", checked + " spans, " + fails + " must fail, " + close
            + " within 1e-15 of the boundary, " + bad.count() + " wrong");
        assertTrue(bad.count() > 0 || checked.get() > Work.count(100_000), "suite defect: " + checked);
        bad.check("R1");
    }

    /** One thread: the slowest of many calls, then small changes of the slowest. */
    @Test
    void slowestCalls() {
        record Timed(Case c, double seconds) {}
        List<Case> cases = IntStream.range(0, Work.count(40_000)).parallel()
            .mapToObj(i -> draw(Orbits.rng("slow", i))).filter(c -> c != null).toList();
        List<Timed> timed = new ArrayList<>();
        for (int round = 0; round < 2; round++) {
            timed.clear();
            for (Case c : cases) {
                var late = new Cases.Failures();
                Double t = new Watch(late).call("f=" + c.fraction + " " + c.span.describe(), () -> seconds(c, 1));
                late.check("R1 time limit");
                timed.add(new Timed(c, t));
            }
        }
        timed.sort(Comparator.comparingDouble(Timed::seconds).reversed());
        double worst = 0;
        Case slowest = null;
        Random g = Orbits.rng("slower", 0);
        for (Timed start : timed.subList(0, 40)) {
            Case at = start.c;
            double t = seconds(at, 5);
            for (int k = 0; k < 100; k++) {
                double[] s = at.span.s().clone();
                int i = g.nextInt(6);
                s[i] *= 1 + Orbits.log(g, 1e-16, 1e-1) * (g.nextBoolean() ? 1 : -1);
                double f = g.nextInt(3) == 0 ? Math.min(Math.nextDown(1.0), Math.nextUp(at.fraction)) : at.fraction;
                double dt = at.span.dt() + (g.nextInt(5) - 2) * Math.ulp(at.span.dt());
                if (!Orbits.supported(s, at.span.mu(), dt)) {
                    continue;
                }
                Case next = new Case(new Orbits.Span(s, at.span.mu(), dt), f);
                double u = seconds(next, 1);
                if (u > t && (u = seconds(next, 5)) > t) {
                    at = next;
                    t = u;
                }
            }
            if (t > worst) {
                worst = t;
                slowest = at;
            }
        }
        String text = "slowest call " + worst + " s: f=" + slowest.fraction + " " + slowest.span.describe();
        Work.report("rule-slowest.txt", text);
        assertTrue(worst <= 0.5, "R1 time limit: " + text);
    }

    /** The shortest of {@code n} runs. */
    private double seconds(Case c, int n) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            long start = System.nanoTime();
            engine.run(c.span.s(), c.span.mu(), c.span.dt(), Engine.Set.fraction(c.fraction), false);
            best = Math.min(best, (System.nanoTime() - start) * 1e-9);
        }
        return best;
    }
}
