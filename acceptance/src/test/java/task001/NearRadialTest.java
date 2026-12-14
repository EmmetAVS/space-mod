package task001;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The near-radial rule: a span fails as unsupported only if it, endpoints included,
 * passes closer to the centre than 1e-6 |r0|. Cases come from the generator, which
 * computes the exact minimum distance of each span: spans through a periapsis below
 * the limit, spans whose end point lies inside the limit before periapsis, backward
 * spans through the previous periapsis, and the corresponding successful spans
 * (stopping short, moving away, or passing a periapsis at 1.1e-6 and 2e-6 |r0|), the
 * boundary group (periapsis 1e-17 |r0|, 1e-12 |r0| and within 1e-12 .. 1e-6 relative of
 * the limit, for ellipses, near-parabolic orbits and hyperbolas up to e = 10) and the
 * seeded nrfuzz group, all classified exactly at 80 digits. UNSUPPORTED_MIN_DISTANCE takes
 * precedence over numerical failure reasons. Successful spans are also checked for
 * accuracy in ReferenceFixtureTest.
 */
class NearRadialTest {

    @TestFactory
    Stream<DynamicTest> failingSpans() {
        return Fixture.where(f -> !f.expectSuccess()).stream().map(f -> DynamicTest.dynamicTest(f.id(), () -> {
            var r = Engines.standard().propagate(f.initial(), f.mu(), f.dt());
            Checks.failure(r, FailureReason.UNSUPPORTED_MIN_DISTANCE,
                    f.id() + " (exact minimum distance " + f.minDist() / Accuracy.norm(f.r0()).doubleValue() + " |r0|)");
        }));
    }

    @TestFactory
    Stream<DynamicTest> succeedingSpans() {
        return Fixture.where(f -> f.expectSuccess() && NEAR_RADIAL.contains(f.group())).stream()
                .map(f -> DynamicTest.dynamicTest(f.id(), () -> Checks.success(
                        Engines.standard().propagate(f.initial(), f.mu(), f.dt()),
                        f.id() + " (exact minimum distance " + f.minDist() / Accuracy.norm(f.r0()).doubleValue() + " |r0|)")));
    }

    static final java.util.Set<String> NEAR_RADIAL = java.util.Set.of("radial", "boundary", "nrfuzz");

    static SolverSettings fraction(double fr) {
        SolverSettings d = SolverSettings.DEFAULT;
        return new SolverSettings(d.maxIterations(), d.relativeTolerance(), fr);
    }

    /**
     * The minimum-distance fraction is a setting with full guarantees on [1e-6, 1): the rule
     * uses the configured value. Every reference case is reclassified against f |r0| for
     * f = 1e-5, 1e-3 and 0.5 from its exact minimum distance (cases within 1e-12 relative of
     * the new limit are skipped, the minimum distance being known to 25 digits); spans below
     * the limit must fail with UNSUPPORTED_MIN_DISTANCE, the others must succeed and meet the
     * accuracy targets.
     */
    @TestFactory
    Stream<DynamicTest> configuredFraction() {
        return Stream.of(1e-5, 1e-3, 0.5).map(fr -> DynamicTest.dynamicTest("minimumDistanceFraction=" + fr, () -> {
            SolverSettings set = fraction(fr);
            Engine e = Engines.with(set);
            List<String> problems = new ArrayList<>();
            int fails = 0;
            int oks = 0;
            for (Fixture f : Fixture.where(f -> !f.group().equals("year"))) {
                double lim = fr * Accuracy.norm(f.r0()).doubleValue();
                if (Math.abs(f.minDist() - lim) <= 1e-12 * lim) {
                    continue;
                }
                PropagationResult r = e.propagate(f.initial(), f.mu(), f.dt());
                try {
                    if (f.minDist() < lim) {
                        fails++;
                        Checks.failure(r, FailureReason.UNSUPPORTED_MIN_DISTANCE, f.id());
                    } else {
                        oks++;
                        var s = Checks.success(r, f.id());
                        List<String> v = Accuracy.violations(Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v()),
                                Accuracy.limits(f));
                        assertTrue(v.isEmpty(), f.id() + ": " + String.join("; ", v));
                        Checks.diagnostics(s, f.initial(), f.mu(), set, f.id());
                        Checks.valid(f.r0(), f.v0(), f.mu(), f.dt(), fr, s, f.id());
                    }
                } catch (AssertionError ex) {
                    problems.add(ex.getMessage());
                }
            }
            assertTrue(fails > 10 && oks > 10, "too few cases on either side: " + fails + " / " + oks);
            assertTrue(problems.isEmpty(), problems.size() + " problems (first 20):\n"
                    + String.join("\n", problems.subList(0, Math.min(20, problems.size()))));
        }));
    }

    static StateVector sv(double[] r, double[] v) {
        return new StateVector(new Vector3(r[0], r[1], r[2]), new Vector3(v[0], v[1], v[2]));
    }

    /**
     * Radial means exactly zero angular momentum for the represented doubles (P4): states
     * that are parallel only to within rounding, or whose cross product underflows, are not
     * UNSUPPORTED_RADIAL. Inside the range they follow the near-radial rule.
     */
    @Test
    void parallelOnlyToWithinRoundingIsNotRadial() {
        double mu = 3.986004418e14;
        // v_y = 1000 + 2 ulp: r x v = (0, 0, 7e6 (v_y - 1000)) ~ 1.6e-6 exactly, parallel to within rounding.
        double[] r1 = {7e6, 7e6, 0};
        double[] v1 = {1000, 1000 * (1 + 0x1p-52), 0};
        // r x v = (4e6 * MIN_VALUE, -3e6 * MIN_VALUE, 0) exactly: subnormal angular momentum, falling in.
        double[] r2 = {3e6, 4e6, 0};
        double[] v2 = {-3e-3, -4e-3, Double.MIN_VALUE};
        // outbound from 9.9e6 m, apoapsis near 1.01e7 m: a short span stays far out ...
        var s1 = Checks.success(Engines.standard().propagate(sv(r1, v1), mu, 100.0), "parallel to rounding, outbound 100 s");
        Checks.valid(r1, v1, mu, 100.0, 1e-6, s1, "parallel to rounding, outbound 100 s");
        // ... a long one falls back through a periapsis ~1e-27 m from the centre
        Checks.failure(Engines.standard().propagate(sv(r1, v1), mu, 1e5), FailureReason.UNSUPPORTED_MIN_DISTANCE,
                "parallel to rounding, 1e5 s");
        var s2 = Checks.success(Engines.standard().propagate(sv(r2, v2), mu, 10.0), "subnormal h, 10 s");
        Checks.valid(r2, v2, mu, 10.0, 1e-6, s2, "subnormal h, 10 s");
        Checks.failure(Engines.standard().propagate(sv(r2, v2), mu, 1000.0), FailureReason.UNSUPPORTED_MIN_DISTANCE,
                "subnormal h, falls through the centre within 1000 s");
        // cross product underflows to zero in binary64 but is exactly non-zero (outside the range: any
        // explicit outcome but UNSUPPORTED_RADIAL / INVALID_INPUT, and a success must be valid)
        double[] r3 = {1e-170, 0, 0};
        double[] v3 = {0, 1e-170, 0};
        PropagationResult r = Engines.standard().propagate(sv(r3, v3), 1.0, 1.0);
        assertNotNull(r);
        if (r instanceof PropagationResult.Failure f) {
            assertTrue(f.reason() != FailureReason.UNSUPPORTED_RADIAL && f.reason() != FailureReason.INVALID_INPUT,
                    "underflowing but non-zero r x v: " + Accuracy.describe(r));
            Checks.failureDiagnostics(f, "underflowing r x v");
        } else {
            Checks.valid(r3, v3, 1.0, 1.0, 1e-6, (PropagationResult.Success) r, "underflowing r x v");
            assertFalse(Checks.accuracyGuaranteed(r.diagnostics()), "underflowing r x v is outside the range");
        }
    }

    /** Purely radial initial states (r x v = 0, including zero velocity) fail as unsupported. */
    @TestFactory
    Stream<DynamicTest> purelyRadial() {
        double mu = 3.986004418e14;
        double[][][] states = {
            {{7e6, 0, 0}, {0, 0, 0}},
            {{7e6, 0, 0}, {1000, 0, 0}},
            {{7e6, 0, 0}, {-1000, 0, 0}},
            {{-3e6, 4e6, 12e6}, {0, 0, 0}},
            {{-3e6, 4e6, 12e6}, {-3e6 * 0x1p-10, 4e6 * 0x1p-10, 12e6 * 0x1p-10}},   // exactly parallel, outward
            {{-3e6, 4e6, 12e6}, {3e6 * 0x1p-11, -4e6 * 0x1p-11, -12e6 * 0x1p-11}},  // exactly antiparallel, inward
            {{1e11, 2e11, -2e11}, {-1e4 * 0x1p0, -2e4, 2e4}},                         // r x v = 0 exactly, inward
        };
        // zero durations included: a radial state with zero duration is UNSUPPORTED_RADIAL (P8)
        return Stream.of(states).flatMap(st -> Stream.of(1000.0, -1000.0, 86400.0, 0.0, -0.0).map(dt -> DynamicTest.dynamicTest(
                java.util.Arrays.deepToString(st) + " dt=" + dt, () -> {
                    var in = new spacemod.orbit.StateVector(new spacemod.orbit.Vector3(st[0][0], st[0][1], st[0][2]),
                            new spacemod.orbit.Vector3(st[1][0], st[1][1], st[1][2]));
                    PropagationResult r = Engines.standard().propagate(in, mu, dt);
                    Checks.failure(r, FailureReason.UNSUPPORTED_RADIAL, "radial state");
                    // invalid input takes precedence over radial
                    Checks.failure(Engines.standard().propagate(in, Double.NaN, dt), FailureReason.INVALID_INPUT, "radial, mu NaN");
                    Checks.failure(Engines.standard().propagate(in, -mu, dt), FailureReason.INVALID_INPUT, "radial, mu < 0");
                })));
    }
}
