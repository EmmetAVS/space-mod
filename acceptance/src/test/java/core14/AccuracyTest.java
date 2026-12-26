package core14;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Timeout;
import spacemod.motion.Coast;

/** Acceptance criterion 1 (R2): sampling and a search from the worst cases, for each body and family. */
@Timeout(3600)
class AccuracyTest {
    /** Upper ends of the ranges of |elapsed| in the report, in microseconds. */
    private static final double[] BINS = {Paths.HOP, Paths.YEAR, 100.0 * Paths.YEAR, 1000.0 * Paths.YEAR,
        10_000.0 * Paths.YEAR, Paths.LIMIT};
    private static final String[] NAMES = {"30 d", "1 y", "100 y", "1000 y", "10000 y", "146000 y"};

    private record Case(Orbit orbit, long from, long elapsed, double ratio) {}

    private static final class Table {
        final Checks.Worst[] bins = new Checks.Worst[BINS.length];
        final Checks.Failures bad = new Checks.Failures();

        Table() {
            for (int i = 0; i < bins.length; i++) {
                bins[i] = new Checks.Worst();
            }
        }

        double measure(Orbit o, long from, long elapsed) {
            Checks.Measure m = Checks.supported(o, from, from + elapsed, Paths.coast(o, from).at(from + elapsed), bad);
            return add(m, elapsed);
        }

        double add(Checks.Measure m, long elapsed) {
            if (m == null) {
                return 0;
            }
            int k = 0;
            while (Math.abs((double) elapsed) > BINS[k]) {
                k++;
            }
            bins[k].add(m);
            return m.worst();
        }

        double worst() {
            double w = 0;
            for (var b : bins) {
                w = Math.max(w, Math.max(b.position, b.velocity));
            }
            return w;
        }

        String line() {
            var out = new StringBuilder();
            for (int i = 0; i < bins.length; i++) {
                out.append(String.format(Locale.ROOT, "  to %-8s %8d instants, position %.3f, velocity %.3f%n",
                    NAMES[i], bins[i].count, bins[i].position, bins[i].velocity));
            }
            return out.toString();
        }
    }

    @TestFactory
    List<DynamicTest> errorsStayWithinTheLimitsAtAnyElapsedTime() {
        List<DynamicTest> out = new ArrayList<>();
        for (int group = 0; group < 4; group++) {
            for (Paths.Family family : Paths.Family.values()) {
                int body = group;
                String name = Paths.GROUPS[group] + ", " + family.text;
                out.add(DynamicTest.dynamicTest(name, () -> family(body, family, name)));
            }
        }
        return out;
    }

    private static void family(int group, Paths.Family family, String name) {
        var random = new Table();
        List<Case> worst = IntStream.range(0, Paths.count(2500)).parallel().mapToObj(i -> {
            Random g = Paths.rng("accuracy " + name, i);
            Orbit o = Paths.draw(g, group, family);
            return o == null ? null : visit(o, g, random);
        }).filter(c -> c != null).sorted(Comparator.comparingDouble(Case::ratio).reversed()).limit(24).toList();
        long states = 0;
        for (var b : random.bins) {
            states += b.count;
        }
        var search = new Table();
        IntStream.range(0, worst.size()).parallel().forEach(i ->
            climb(worst.get(i), Paths.rng("search " + name, i), family, search));
        Checks.report("accuracy-" + name.replaceAll("[^A-Za-z0-9.]+", "-") + ".txt", name
            + ": largest errors as fractions of R2's limits\nsampled\n" + random.line()
            + "after the search\n" + search.line());
        random.bad.check("R2, " + name);
        search.bad.check("R2 after the search, " + name);
        assertTrue(states > Paths.count(4000), "suite defect: only " + states + " states with a limit");
        assertTrue(random.bins[BINS.length - 1].count > Paths.count(100), "suite defect: too few late instants");
    }

    /** Twelve instants of one coast, in both directions, from one anchor instant. */
    private static Case visit(Orbit o, Random g, Table table) {
        Case worst = new Case(o, 0, 0, 0);
        long from = g.nextInt(3) == 0 ? 0 : (long) (g.nextDouble() * (1L << 61));
        Coast coast = Paths.coast(o, from);
        for (int k = 0; k < 12; k++) {
            long elapsed = k < 2 ? Paths.MARKS[g.nextInt(Paths.MARKS.length)] : Paths.elapsed(g, o);
            double ratio = table.add(Checks.supported(o, from, from + elapsed, coast.at(from + elapsed), table.bad), elapsed);
            if (ratio > worst.ratio) {
                worst = new Case(o, from, elapsed, ratio);
            }
        }
        return worst.ratio > 0 ? worst : null;
    }

    /** Changes the instant or the orbit, a little or a lot, and keeps what is worse. */
    private static void climb(Case start, Random g, Paths.Family family, Table table) {
        Case at = start;
        for (int k = 0; k < Paths.count(600); k++) {
            Orbit o = at.orbit;
            long t = at.elapsed;
            switch (g.nextInt(4)) {
                case 0 -> t = Paths.elapsed(g, o);
                case 1 -> t += (long) ((g.nextBoolean() ? 1 : -1)
                    * Paths.log(g, 1, Math.max(2, Math.min(Math.abs((double) t), 1e7 * Orbit.timeScale(o.r0.value(), o.mu)))));
                default -> {
                    double[] s = o.s.clone();
                    double size = Paths.log(g, 1e-16, 0.03) * g.nextGaussian();
                    if (g.nextBoolean()) {
                        int from = 3 * g.nextInt(2);
                        for (int j = 0; j < 3; j++) {
                            s[from + j] *= 1 + size;
                        }
                    } else {
                        s[g.nextInt(6)] *= 1 + size;
                    }
                    o = new Orbit(s, o.mu);
                    if (o.supported(1e-9) != 1 || !family.holds(o)) {
                        continue;
                    }
                }
            }
            if (t > Paths.LIMIT || t < -Paths.LIMIT) {
                continue;
            }
            double ratio = table.measure(o, at.from, t);
            if (ratio >= at.ratio) {
                at = new Case(o, at.from, t, ratio);
            }
        }
    }
}
