package core06;

import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * Checks of the suite's own reference solution, independent of any candidate: the contract's
 * published values for cases A to F, and the closed form of the rocket equation.
 */
class ReferenceIntegratorTest {
    static Hp.Solution solve(C.Spec s, long t) {
        return Hp.solve(s.mu(), s.dry(), s.thrust(), s.ve(), s.r(), s.v(), s.p(), s.burns().get(0), t);
    }

    @Test
    void reproducesEveryPublishedReferenceValue() {
        for (ReferenceCasesTest.Case c : ReferenceCasesTest.cases()) {
            Hp.Solution sol = solve(c.spec(), c.t());
            for (int i = 0; i < 3; i++) {
                double dr = sol.r()[i].subtract(new BigDecimal(c.r()[i])).abs().doubleValue();
                double dv = sol.v()[i].subtract(new BigDecimal(c.v()[i])).abs().doubleValue();
                // Published values are rounded to 1e-6 m and 1e-9 m/s.
                assertTrue(dr <= 0.51e-6, c.id() + " r[" + i + "] differs by " + dr + ": " + sol.r()[i]);
                assertTrue(dv <= 0.51e-9, c.id() + " v[" + i + "] differs by " + dv + ": " + sol.v()[i]);
            }
        }
    }

    @Test
    void agreesWithTheRocketEquation() {
        double[][] cases = {{1000, 4000, 50000, 3000, 120}, {10, 980, 1500, 10000, 6000}, {500, 100, 2000, 450, 20}};
        for (double[] k : cases) {
            C.Spec s = spec(0, k[0], k[2], k[3], 0, a(0, 0, 0), a(0, 0, 0), k[1],
                burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), C.NONE));
            long t = (long) k[4] * C.S;
            Hp.Solution sol = solve(s, t);
            BigDecimal mdot = Hp.bd(k[2]).divide(Hp.bd(k[3]), Hp.MC);
            BigDecimal tau = Hp.seconds(t);
            BigDecimal m0 = Hp.bd(k[0] + k[1]);
            BigDecimal m = m0.subtract(mdot.multiply(tau, Hp.MC), Hp.MC);
            BigDecimal ln = Hp.ln(m0.divide(m, Hp.MC));
            BigDecimal dv = Hp.bd(k[3]).multiply(ln, Hp.MC);
            BigDecimal dx = Hp.bd(k[3]).multiply(tau.subtract(m.divide(mdot, Hp.MC).multiply(ln, Hp.MC), Hp.MC), Hp.MC);
            assertTrue(sol.v()[0].subtract(dv).abs().doubleValue() < 1e-20, "velocity vs closed form");
            assertTrue(sol.r()[0].subtract(dx).abs().doubleValue() < 1e-17, "position vs closed form");
        }
    }
}
