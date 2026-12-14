package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The task document's analytical reference cases, typed here as literals so they are independent
 * of the reference generator. Each runs at +t and −t; for −t the expected state is the mirror
 * (x, −y, 0) / (−vx, vy, 0) of the +t state, because every case starts at periapsis.
 */
class SpecReferenceCasesTest {

    private static final double MU = 3.986004418e14;
    private static final Vector3 R0 = new Vector3(7_000_000.0, 0.0, 0.0);

    private static final double CIRC_V = 7546.053290107542;
    private static final double CIRC_P = 5828.516637686015;
    private static final double ELL_V = 9241.990066306838;
    private static final double ELL_P = 16485.534555065587;
    private static final double HYP_V = 11931.35787087359;
    private static final double PAR_V = 10671.730905260201;

    record Case(String name, double v0, double t, Vector3 r, Vector3 v, double period) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Case> cases() {
        List<Case> c = new ArrayList<>();
        Vector3 circR0 = R0;
        Vector3 circV0 = new Vector3(0, CIRC_V, 0);
        c.add(new Case("circular P/4", CIRC_V, CIRC_P / 4, new Vector3(0, 7_000_000.0, 0),
                new Vector3(-CIRC_V, 0, 0), CIRC_P));
        c.add(new Case("circular P", CIRC_V, CIRC_P, circR0, circV0, CIRC_P));
        c.add(new Case("circular 100P", CIRC_V, 100 * CIRC_P, circR0, circV0, CIRC_P));
        c.add(new Case("elliptic t1", ELL_V, 2809.5064817909283,
                new Vector3(-7_000_000.0, 12124355.65298214, 0),
                new Vector3(-5335.865452630101, 0, 0), ELL_P));
        c.add(new Case("elliptic half period", ELL_V, 8242.767277532794,
                new Vector3(-21_000_000.0, 0, 0), new Vector3(0, -3080.6633554356126, 0), ELL_P));
        c.add(new Case("elliptic P", ELL_V, ELL_P, R0, new Vector3(0, ELL_V, 0), ELL_P));
        c.add(new Case("elliptic 100P", ELL_V, 100 * ELL_P, R0, new Vector3(0, ELL_V, 0), ELL_P));
        c.add(new Case("hyperbolic t1", HYP_V, 2001.4044884238851,
                new Vector3(-603128.887413412, 18394808.293585036, 0),
                new Vector3(-4769.979847385357, 7002.4166458265445, 0), Double.NaN));
        c.add(new Case("parabolic t1", PAR_V, 1749.1695426339586,
                new Vector3(0, 14_000_000.0, 0),
                new Vector3(-5335.865452630101, 5335.865452630101, 0), Double.NaN));
        List<Case> all = new ArrayList<>();
        for (Case k : c) {
            all.add(k);
            all.add(new Case(k.name + " (negative)", k.v0, -k.t,
                    new Vector3(k.r.x(), -k.r.y(), 0), new Vector3(-k.v.x(), k.v.y(), 0),
                    k.period));
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void matchesTaskDocument(Case c) {
        StateVector initial = new StateVector(R0, new Vector3(0, c.v0, 0));
        StateVector expected = new StateVector(c.r, c.v);
        PropagationResult result = new KeplerPropagator().propagate(initial, MU, c.t);
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class, result);
        AccuracyLimits limits = AccuracyLimits.of(initial, expected, MU, c.t, c.period);
        AccuracyLimits.Errors e = AccuracyLimits.errors(initial, ok.state(), expected, MU);
        assertNull(limits.violation(e), () -> c.name + ": " + limits.violation(e));
    }
}
