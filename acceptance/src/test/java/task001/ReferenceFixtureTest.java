package task001;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.Conic;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.SolverSettings;

/**
 * Every successful reference case from the independent generator: state accuracy,
 * conservation, elapsed time, success diagnostics, result validity and accuracyGuaranteed.
 *
 * <p>Groups: spec / spec3d (task reference cases and their 3-D rotations, both signs),
 * long30 (+-30 days), near1 (e = 0.97, 1 +- 1e-3, 1 +- 1e-6), parabola (exactly zero
 * energy), radial, boundary and nrfuzz (near-radial spans of every conic type that stay at
 * or outside the minimum distance, classified exactly at 80 digits), chained (single calls
 * to the chained-step totals) and envelope (seeded random cases across the supported range).
 *
 * <p>The report lists, per case, the error, the algorithmic budget and the 8 kappa budget
 * separately, and flags passes that use more than half of 8 kappa (contract, accuracy notes).
 */
class ReferenceFixtureTest {

    record Row(String id, String group, double worstRatio, double pos, double posAlg, double posKappa, double vel, double velAlg,
            double velKappa, double dE, double dh) {
        boolean usesKappa() {
            return pos > posAlg + 0.5 * posKappa || vel > velAlg + 0.5 * velKappa;
        }
    }

    static final Map<String, Row> ROWS = new ConcurrentHashMap<>();

    static Stream<Fixture> cases() {
        return Fixture.where(f -> f.expectSuccess() && !f.group().equals("year")).stream();
    }

    @TestFactory
    Stream<DynamicTest> referenceCases() {
        return cases().map(f -> DynamicTest.dynamicTest(f.id(), () -> check(f)));
    }

    static void check(Fixture f) {
        SolverSettings settings = SolverSettings.DEFAULT;
        var result = Engines.standard().propagate(f.initial(), f.mu(), f.dt());
        var s = Checks.success(result, f.id());
        Checks.elapsed(s, f.dt(), f.id());
        Accuracy.Measured m = Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v());
        Accuracy.Limits lim = Accuracy.limits(f);
        ROWS.put(f.id(), new Row(f.id(), f.group(), m.worstRatio(lim), m.pos(), lim.pos() - lim.posKappa(), lim.posKappa(), m.vel(),
                lim.vel() - lim.velKappa(), lim.velKappa(), m.drift().energySpec(), m.drift().h()));
        List<String> v = Accuracy.violations(m, lim);
        assertTrue(v.isEmpty(), f.id() + " (" + f.conic() + ", e=" + f.eccentricity() + ", N=" + f.periods() + "): "
                + String.join("; ", v));
        Checks.diagnostics(s, f.initial(), f.mu(), settings, f.id());
        Checks.valid(f.r0(), f.v0(), f.mu(), f.dt(), settings.minimumDistanceFraction(), s, f.id());
        Diagnostics d = s.diagnostics();
        // Conic type, where it is unambiguous.
        if (Math.abs(f.eccentricity() - 1) > 1e-6) {
            assertEquals(Conic.valueOf(f.conic()), d.conic(), f.id() + ": conic type in diagnostics");
        }
        // Minimum distance reached during the span, read as the exact minimum of |r(t)| over the
        // closed span (suite.md, ambiguity A3), to 1e-6 relative.
        double md = d.minimumDistanceInSpan();
        assertTrue(Math.abs(md - f.minDist()) <= 1e-6 * f.minDist(),
                f.id() + ": reported minimum distance " + md + " vs exact " + f.minDist());
        if (Checks.clearlyInside(f.r0(), f.mu(), f.eccentricity(), f.dt())) {
            assertTrue(Checks.accuracyGuaranteed(d), f.id() + ": accuracyGuaranteed is false for an input inside the supported range");
        }
    }

    @AfterAll
    static void report() {
        write(ROWS, "reference-margins.txt");
    }

    static void write(Map<String, Row> rows0, String file) {
        List<String> out = new ArrayList<>();
        out.add("Reference-case margins: worst of (error / limit) over position, velocity, energy, h. <1 passes.");
        out.add("pos = position error; alg = algorithmic budget 0.01 m x F + 1e-14 R; 8k = 8 kappa_pos (same for velocity).");
        Map<String, List<Row>> byGroup = new TreeMap<>();
        rows0.values().forEach(r -> byGroup.computeIfAbsent(r.group(), k -> new ArrayList<>()).add(r));
        for (var e : byGroup.entrySet()) {
            List<Row> rows = new ArrayList<>(e.getValue());
            rows.sort(Comparator.comparingDouble(Row::worstRatio).reversed());
            out.add(String.format("%n[%s] %d cases; max pos err %.3e m, max vel err %.3e m/s, max dE %.3e, max dh %.3e", e.getKey(),
                    rows.size(), rows.stream().mapToDouble(Row::pos).max().orElse(0),
                    rows.stream().mapToDouble(Row::vel).max().orElse(0),
                    rows.stream().mapToDouble(Row::dE).max().orElse(0),
                    rows.stream().mapToDouble(Row::dh).max().orElse(0)));
            for (Row r : rows.subList(0, Math.min(5, rows.size()))) {
                out.add(line(r));
            }
        }
        List<Row> flagged = rows0.values().stream().filter(Row::usesKappa).sorted(Comparator.comparing(Row::id)).toList();
        out.add(String.format("%nPasses using more than half of 8 kappa (flagged by the contract): %d", flagged.size()));
        flagged.forEach(r -> out.add(line(r)));
        Reports.write(file, out);
    }

    static String line(Row r) {
        return String.format("  %-44s ratio %.3e  pos %.3e (alg %.3e, 8k %.3e)  vel %.3e (alg %.3e, 8k %.3e)  dE %.3e  dh %.3e",
                r.id(), r.worstRatio(), r.pos(), r.posAlg(), r.posKappa(), r.vel(), r.velAlg(), r.velKappa(), r.dE(), r.dh());
    }
}
