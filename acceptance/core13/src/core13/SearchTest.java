package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * R2: random sampling, then a search from the worst inputs found for worse ones. Each climber
 * keeps the worse of its input and a small change of it.
 */
class SearchTest {
    private static final String[] FAMILIES = {"range", "corner", "flyby", "revolutions", "bound", "catalog", "kept"};
    private static final int CLIMBERS = 60;

    private record Found(Orbits.Span span, double ratio, double[] out) {}

    private final Engine engine = Engine.chosen();

    @TestFactory
    List<DynamicTest> worstInputs() {
        List<DynamicTest> out = new ArrayList<>();
        for (String family : FAMILIES) {
            out.add(DynamicTest.dynamicTest(family, () -> search(family)));
        }
        out.add(DynamicTest.dynamicTest("from the spec's cases", this::fromSpecCases));
        return out;
    }

    /**
     * The families about the catalog bodies: "kept" is R3's, the ellipses that keep the earlier
     * bits, where a violation would mean that R2 and R3 cannot both be met; "catalog" is every ellipse.
     */
    private static boolean belongs(String family, Orbits.Span span, double[] out) {
        return !family.equals("kept") || KeepTest.kept(span.s(), span.mu(), span.dt(), out);
    }

    /** Null if the engine refuses the span, which is a violation unless the rule requires it. */
    private Found measure(Orbits.Span span, double enough, Cases.Failures refused) {
        var out = engine.run(span.s(), span.mu(), span.dt());
        if (!out.ok()) {
            if (!(out.reason().equals("UNSUPPORTED_MIN_DISTANCE")
                    && Rule.margin(span.s(), span.mu(), span.dt(), 1e-6) < Rule.noise(span.s(), span.mu(), span.dt(), 1e-6))) {
                refused.add(out.reason() + ": " + span.describe());
            }
            return null;
        }
        return new Found(span, Limits.worst(span.s(), span.mu(), span.dt(), out.state(), enough), out.state());
    }

    private void search(String family) {
        var refused = new Cases.Failures();
        var evaluated = new AtomicLong();
        int samples = Work.count(400_000);
        List<Found> found = IntStream.range(0, samples).parallel().mapToObj(i -> {
            Random g = Orbits.rng("search-" + family, i);
            Orbits.Span span = switch (family) {
                case "kept" -> KeepTest.mild(g, i % 4);
                case "catalog" -> KeepTest.ellipse(g, i % 3);
                default -> Orbits.draw(g, family);
            };
            if (span == null || !Orbits.supported(span.s(), span.mu(), span.dt())) {
                return null;
            }
            evaluated.incrementAndGet();
            return measure(span, 0.2, refused);
        }).filter(f -> f != null && belongs(family, f.span, f.out) && f.ratio > 0.001).toList();
        long over = found.stream().filter(f -> f.ratio > 1).count();
        var start = new ArrayList<>(found);
        start.sort(Comparator.comparingDouble(Found::ratio).reversed());
        double random = start.isEmpty() ? 0 : start.get(0).ratio;
        climb(family, start.subList(0, Math.min(CLIMBERS, start.size())), refused, evaluated.get(), random, over);
    }

    private void fromSpecCases() {
        var refused = new Cases.Failures();
        List<Found> start = new ArrayList<>();
        for (Cases.Case c : Cases.load("accuracy.csv")) {
            if (c.group().equals("spec")) {
                double[] s = {c.r0()[0], c.r0()[1], c.r0()[2], c.v0()[0], c.v0()[1], c.v0()[2]};
                for (int i = 0; i < 15; i++) {
                    start.add(measure(new Orbits.Span(s, c.mu(), c.dt()), 0, refused));
                }
            }
        }
        double before = start.stream().mapToDouble(Found::ratio).max().orElseThrow();
        climb("spec", start, refused, 4, before, 0);
    }

    private void climb(String name, List<Found> start, Cases.Failures refused, long samples, double random, long over) {
        int steps = Work.count(12_000);
        var evaluated = new AtomicLong();
        List<Found> worst = IntStream.range(0, start.size()).parallel().mapToObj(i -> {
            Random g = Orbits.rng("climb-" + name, i);
            Found at = start.get(i);
            for (int k = 0; k < steps; k++) {
                Orbits.Span next = change(g, at.span, !name.equals("kept") && !name.equals("catalog"));
                if (!Orbits.supported(next.s(), next.mu(), next.dt())) {
                    continue;
                }
                evaluated.incrementAndGet();
                Found f = measure(next, at.ratio, refused);
                if (f != null && f.ratio >= at.ratio && belongs(name, next, f.out)) {
                    at = f;
                }
            }
            return at;
        }).sorted(Comparator.comparingDouble(Found::ratio).reversed()).toList();
        assertTrue(!worst.isEmpty(), "suite defect: no starting input for " + name);
        var text = new StringBuilder(String.format(
            "%s: %d samples, worst %.4f, %d over the limit; search of %d more, worst %.4f, %d of %d climbers over", name,
            samples, random, over, evaluated.get(), worst.get(0).ratio,
            worst.stream().filter(f -> f.ratio > 1).count(), worst.size()));
        var lines = new StringBuilder();
        for (Found f : worst.subList(0, Math.min(5, worst.size()))) {
            text.append(String.format("%n  %.4f  %s", f.ratio, f.span.describe()));
            lines.append(f.span.line(f.out)).append('\n');
        }
        Work.report("search-" + name + ".txt", text.toString());
        Work.report("confirm-" + name + ".txt", lines.toString().strip());
        refused.check("R2: spans inside the supported range that must succeed");
        assertTrue(worst.get(0).ratio <= 1, "R2 accuracy, error/limit above 1: " + text);
    }

    /** A change between one unit in the last place and a different orbit of the same kind. */
    private static Orbits.Span change(Random g, Orbits.Span at, boolean anyBody) {
        double[] s = at.s().clone();
        double mu = at.mu();
        double dt = at.dt();
        double size = Orbits.log(g, 1e-16, 0.5);
        int what = g.nextInt(8);
        if (what == 0) {
            int i = g.nextInt(8);
            double ulps = g.nextInt(9) - 4;
            if (i < 6) {
                s[i] += ulps * Math.ulp(s[i]);
            } else if (i == 6) {
                mu += ulps * Math.ulp(mu);
            } else {
                dt += ulps * Math.ulp(dt);
            }
        }
        if (what == 1 || what == 7) {
            dt *= Math.exp(size * g.nextGaussian());
        }
        if (what == 2 || what == 7) {
            mu *= Math.exp(size * g.nextGaussian());
        }
        if (what == 3 || what == 7) {
            double k = Math.exp(size * g.nextGaussian());
            for (int i = 3; i < 6; i++) {
                s[i] *= k;
            }
        }
        if (what == 4) {
            // Another size of the same orbit, keeping the anomaly reached.
            double k = Math.exp(size * 4 * g.nextGaussian());
            for (int i = 0; i < 3; i++) {
                s[i] *= k;
                s[i + 3] /= Math.sqrt(k);
            }
            dt *= k * Math.sqrt(k);
        }
        if (what == 5) {
            double r = Orbits.norm(s, 0);
            double v = Orbits.norm(s, 3);
            for (int i = 0; i < 3; i++) {
                s[i] += size * r * g.nextGaussian();
                s[i + 3] += size * v * g.nextGaussian();
            }
        }
        if (what == 6) {
            // The same motion faster or slower: mu and the speed together.
            double k = Math.exp(size * 4 * g.nextGaussian());
            mu *= k * k;
            dt /= k;
            for (int i = 3; i < 6; i++) {
                s[i] *= k;
            }
        }
        dt = Math.max(-Orbits.DAYS30, Math.min(Orbits.DAYS30, dt));
        return new Orbits.Span(s, anyBody ? mu : at.mu(), dt);
    }
}
