package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every row of the generated reference fixtures (task cases, 3-D rotations, eccentricities near
 * 1, 30-day spans, eccentric ellipses from apoapsis to periapsis) must meet the D7/D16 limits and the D6/D15 drift limits.
 */
class GeneratedReferenceTest {

    private static final KeplerPropagator PROPAGATOR = new KeplerPropagator();

    static Stream<ReferenceFixtures.Case> cases() {
        List<ReferenceFixtures.Case> all = new ArrayList<>();
        all.addAll(ReferenceFixtures.load("spec_cases.csv"));
        all.addAll(ReferenceFixtures.load("rotated_cases.csv"));
        all.addAll(ReferenceFixtures.load("near_one.csv"));
        all.addAll(ReferenceFixtures.load("apse_arrivals.csv"));
        for (ReferenceFixtures.Case c : ReferenceFixtures.load("long.csv")) {
            if (c.id().contains("_30d_")) {
                all.add(c);
            }
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void meetsAccuracyLimits(ReferenceFixtures.Case c) {
        PropagationResult result = PROPAGATOR.propagate(c.initial(), c.mu(), c.dt());
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class, result,
                () -> "expected success: " + result);
        AccuracyLimits limits = c.limits();
        AccuracyLimits.Errors errors =
                AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
        assertNull(limits.violation(errors), () -> c.id() + ": " + limits.violation(errors));
        assertTrue(ok.diagnostics().energyDrift() <= AccuracyLimits.ENERGY_DRIFT,
                () -> "diagnostic energy drift " + ok.diagnostics().energyDrift());
        assertTrue(ok.diagnostics().angularMomentumDrift() <= limits.angularMomentumDrift(),
                () -> "diagnostic h drift " + ok.diagnostics().angularMomentumDrift());
        if (c.note().startsWith("planar:")) {
            checkAgainstRotatedPlanar(c, ok.state());
        }
    }

    /**
     * Three dimensions: the rotated case's result must equal the planar expected value under the
     * same rotation (3-1-3 Euler angles Ω = 0.7, i = 1.1, ω = −0.4 rad). The rotated inputs were
     * rounded to doubles, so the limits get 1e-8 m (1e-11 m/s) for the rotation's own rounding,
     * on top of κ, which covers the input rounding (D22).
     */
    private static void checkAgainstRotatedPlanar(ReferenceFixtures.Case c, StateVector actual) {
        String planarId = c.note().substring("planar:".length());
        ReferenceFixtures.Case planar = ReferenceFixtures.load("spec_cases.csv").stream()
                .filter(k -> k.id().equals(planarId)).findFirst().orElseThrow();
        double cO = StrictMath.cos(0.7);
        double sO = StrictMath.sin(0.7);
        double ci = StrictMath.cos(1.1);
        double si = StrictMath.sin(1.1);
        double co = StrictMath.cos(-0.4);
        double so = StrictMath.sin(-0.4);
        double[][] m = {
            {cO * co - sO * so * ci, -cO * so - sO * co * ci, sO * si},
            {sO * co + cO * so * ci, -sO * so + cO * co * ci, -cO * si},
            {so * si, co * si, ci}};
        StateVector expected = new StateVector(rotate(m, planar.expected().position()),
                rotate(m, planar.expected().velocity()));
        AccuracyLimits base = c.limits();
        AccuracyLimits limits = new AccuracyLimits(base.position() + 1e-8,
                base.velocity() + 1e-11, base.energyDrift(), base.angularMomentumDrift());
        AccuracyLimits.Errors e = AccuracyLimits.errors(c.initial(), actual, expected, c.mu());
        assertNull(limits.violation(e), () -> c.id() + " vs rotated planar: "
                + limits.violation(e));
    }

    private static Vector3 rotate(double[][] m, Vector3 v) {
        return new Vector3(m[0][0] * v.x() + m[0][1] * v.y() + m[0][2] * v.z(),
                m[1][0] * v.x() + m[1][1] * v.y() + m[1][2] * v.z(),
                m[2][0] * v.x() + m[2][1] * v.y() + m[2][2] * v.z());
    }
}
