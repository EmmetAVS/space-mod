package core06;

import static core06.C.NONE;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightResult;

/** Acceptance criterion 1: fixed-direction burns in free space against the closed form. */
class FreeSpaceTest {
    private static Hp.Solution closedForm(C.Spec s, long t) {
        C.BurnSpec b = s.burns().get(0);
        BigDecimal mdot = Hp.bd(b.throttle()).multiply(Hp.bd(s.thrust())).divide(Hp.bd(s.ve()), Hp.MC);
        BigDecimal texh = Hp.bd(s.p()).divide(mdot, Hp.MC);
        BigDecimal total = Hp.seconds(t);
        BigDecimal tau = total.min(texh);
        BigDecimal m0 = Hp.bd(s.dry()).add(Hp.bd(s.p()));
        BigDecimal m = m0.subtract(mdot.multiply(tau, Hp.MC), Hp.MC);
        BigDecimal ln = Hp.ln(m0.divide(m, Hp.MC));
        BigDecimal dv = Hp.bd(s.ve()).multiply(ln, Hp.MC);
        BigDecimal dx = Hp.bd(s.ve()).multiply(tau.subtract(m.divide(mdot, Hp.MC).multiply(ln, Hp.MC), Hp.MC), Hp.MC);
        BigDecimal after = total.subtract(tau, Hp.MC);
        BigDecimal[] u = Hp.bd3(b.direction());
        BigDecimal un = Hp.norm(u);
        BigDecimal[] r = new BigDecimal[3];
        BigDecimal[] v = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            BigDecimal ui = u[i].divide(un, Hp.MC);
            v[i] = Hp.bd(s.v()[i]).add(dv.multiply(ui, Hp.MC), Hp.MC);
            r[i] = Hp.bd(s.r()[i]).add(Hp.bd(s.v()[i]).multiply(tau, Hp.MC), Hp.MC)
                .add(dx.multiply(ui, Hp.MC), Hp.MC).add(v[i].multiply(after, Hp.MC), Hp.MC);
        }
        boolean exhausted = total.compareTo(texh) >= 0;
        BigDecimal p = exhausted ? BigDecimal.ZERO : Hp.bd(s.p()).subtract(mdot.multiply(total, Hp.MC), Hp.MC);
        return new Hp.Solution(r, v, p, exhausted ? texh : null, null);
    }

    @TestFactory
    Stream<DynamicTest> rocketEquation() {
        Random rng = new Random(0xC0DE06L);
        List<DynamicTest> out = new ArrayList<>();
        for (int n = 0; n < 60; n++) {
            double dry = Math.exp(Math.log(5) + rng.nextDouble() * Math.log(1e6));
            double ratio = 1.05 + rng.nextDouble() * rng.nextDouble() * 60;
            double p = dry * (ratio - 1);
            double ve = 300 + rng.nextDouble() * 11000;
            double accel = 0.5 + rng.nextDouble() * 150;
            double thrust = accel * dry;
            double throttle = 0.2 + 0.8 * rng.nextDouble();
            double texh = p * ve / (throttle * thrust);
            double[] d = a(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian());
            double len = C.len(d);
            for (int i = 0; i < 3; i++) {
                d[i] /= len;
            }
            double[] r0 = a(rng.nextGaussian() * 1e6, rng.nextGaussian() * 1e6, rng.nextGaussian() * 1e6);
            double[] v0 = a(rng.nextGaussian() * 3000, rng.nextGaussian() * 3000, rng.nextGaussian() * 3000);
            C.Spec s = spec(0, dry, thrust, ve, 0, r0, v0, p, burn(0, Long.MAX_VALUE, throttle, d, NONE));
            double[] fractions = {0.013, 0.61, 0.997, 1.4};
            for (double f : fractions) {
                long t = Math.max(1, Math.min(21_000L * C.S, (long) (f * texh * 1e6)));
                out.add(DynamicTest.dynamicTest("free-space #" + n + " t=" + t, () -> {
                    FlightResult.Success got = C.ok(s.path(), t);
                    C.assertWithinR6(s, s.anchor(), got.state(), closedForm(s, t), "closed form");
                }));
            }
        }
        return out.stream();
    }
}
