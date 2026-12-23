package core11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** R2. */
class ExactPropagationTest {
    private static final long TWO53 = 1L << 53;

    private record Input(double[] r, double[] v, double mu) {
        StateVector state() {
            return C.state(r, v);
        }

        @Override
        public String toString() {
            return "mu=" + mu + " state=" + state();
        }
    }

    private static List<Input> inputs() {
        Random g = C.rng("r2-inputs");
        List<Input> out = new ArrayList<>();
        out.add(new Input(C.a(7e6, 0, 0), C.a(0, 7546.053290107542, 0), C.EARTH));
        out.add(new Input(C.a(7e6, -0.0, 0), C.a(-0.0, 9241.990066306838, -0.0), C.EARTH));
        out.add(new Input(C.pos(Coasts.SPEC_A), C.vel(Coasts.SPEC_A), C.EARTH));
        // Failures of every kind CORE-01 can give.
        out.add(new Input(C.a(7e6, 0, 0), C.a(0, 0, 0), C.EARTH));
        out.add(new Input(C.a(7e6, 0, 0), C.a(1000, 0, 0), C.EARTH));
        out.add(new Input(C.a(0, 0, 0), C.a(0, 1, 0), C.EARTH));
        out.add(new Input(C.a(7e6, 0, 0), C.a(0, 7546, 0), -1));
        out.add(new Input(C.a(7e6, 0, 0), C.a(0, 7546, 0), Double.NaN));
        out.add(new Input(C.a(7e6, 0, 0), C.a(Double.POSITIVE_INFINITY, 0, 0), C.EARTH));
        out.add(new Input(C.a(7e6, 0, 0), C.a(-5000, 0.001, 0), C.EARTH));
        out.add(new Input(C.a(1e300, 1e300, 0), C.a(0, 1e200, 0), C.EARTH));
        // Seeded states over the supported range and a little beyond.
        for (int i = 0; i < 300; i++) {
            double mu = i % 3 == 0 ? C.EARTH : C.logUniform(g, 1e-2, 2e20);
            double q = C.logUniform(g, 10, 1e12);
            double e = i % 4 == 0 ? 1 + (g.nextDouble() - 0.5) * 1e-6 : g.nextDouble() * (i % 4 == 1 ? 12 : 1);
            double[] state = C.periapsisState(g, mu, q, e);
            double period = Math.sqrt(q * q * q / mu);
            double[] moved = C.move(state, mu, (g.nextDouble() - 0.5) * Math.min(5 * period, 2e6));
            out.add(new Input(C.pos(moved), C.vel(moved), mu));
        }
        return out;
    }

    @Test
    void exactDurationsAreTheEarlierCall() {
        Random g = C.rng("r2-exact");
        C.Failures bad = new C.Failures();
        for (Input in : inputs()) {
            List<Long> durations = new ArrayList<>(List.of(0L, C.S, -C.S, 15_625L, -15_625L, C.HOP, -C.HOP,
                2 * C.HOP, (TWO53 / C.S) * C.S, -(TWO53 / C.S) * C.S, 15_625L << 39, -(15_625L << 39), 500_000L));
            for (int i = 0; i < 30; i++) {
                durations.add(C.logMicros(g, 1, 9_000_000_000L) * C.S * (g.nextBoolean() ? 1 : -1));
                durations.add((long) (g.nextInt(2_000_000) - 1_000_000) * 15_625L);
            }
            for (long micros : durations) {
                assertTrue(C.exactDuration(micros), "suite defect: " + micros);
                PropagationResult expected = C.kepler(in.state(), in.mu(), micros / 1e6);
                PropagationResult got = ExactPropagation.propagate(in.state(), in.mu(), micros);
                if (!expected.equals(got)) {
                    bad.add(in + " micros=" + micros + " expected " + expected + " got " + got);
                }
            }
        }
        bad.check("R2.1");
    }

    private static List<Long> otherDurations(Random g) {
        List<Long> out = new ArrayList<>(List.of(1L, -1L, 3L, 999_999L, C.HOP - 1, C.HOP + 1, -C.HOP + 1,
            TWO53 - 1, TWO53 + 1, -TWO53 - 1, TWO53 + 3, Long.MAX_VALUE, Long.MIN_VALUE, Long.MIN_VALUE + 1,
            Long.MAX_VALUE - 1, (1L << 62) + 12_345));
        for (int i = 0; i < 20; i++) {
            out.add(C.logMicros(g, 2, C.HOP) * (g.nextBoolean() ? 1 : -1));
            out.add(C.logMicros(g, C.HOP, Long.MAX_VALUE) * (g.nextBoolean() ? 1 : -1));
            out.add((long) (g.nextDouble() * C.HOP) | 1);
        }
        out.removeIf(C::exactDuration);
        return out;
    }

    @Test
    void otherDurationsReportElapsedTimeAndCoreOneOutcome() {
        Random g = C.rng("r2-other");
        C.Failures bad = new C.Failures();
        int beyond = 0;
        for (Input in : inputs()) {
            for (long micros : otherDurations(g)) {
                PropagationResult got = ExactPropagation.propagate(in.state(), in.mu(), micros);
                double elapsed;
                if (got instanceof PropagationResult.Success s) {
                    elapsed = s.elapsedTime();
                } else {
                    elapsed = micros / 1e6;
                }
                boolean small = micros >= -TWO53 && micros <= TWO53;
                if (small) {
                    if (Double.doubleToLongBits(elapsed) != Double.doubleToLongBits(micros / 1e6)) {
                        bad.add("elapsedTime " + elapsed + " for micros=" + micros);
                    }
                } else {
                    beyond++;
                    BigDecimal exact = BigDecimal.valueOf(micros).movePointLeft(6);
                    BigDecimal off = new BigDecimal(elapsed).subtract(exact).abs();
                    if (off.compareTo(new BigDecimal(Math.ulp(exact.doubleValue()))) > 0) {
                        bad.add("elapsedTime " + elapsed + " is not within 1 ulp of " + exact);
                    }
                }
                PropagationResult kepler = C.kepler(in.state(), in.mu(), elapsed);
                boolean same = got.getClass() == kepler.getClass() && got.diagnostics().equals(kepler.diagnostics());
                if (got instanceof PropagationResult.Failure f && kepler instanceof PropagationResult.Failure k) {
                    same &= f.reason() == k.reason();
                }
                if (!same) {
                    bad.add(in + " micros=" + micros + " expected as " + kepler + " got " + got);
                }
            }
        }
        assertTrue(beyond > 1000, "suite defect");
        bad.check("R2.2");
    }

    /** R2.3: CORE-01's position and velocity limits against the exact motion over the exact duration. */
    @Test
    void accuracyOverTheExactDuration() {
        Random g = C.rng("r2-accuracy");
        C.Failures bad = new C.Failures();
        int checked = 0;
        double worst = 0;
        List<Input> inputs = inputs();
        for (Input in : inputs) {
            for (long micros : otherDurations(g)) {
                if (!(ExactPropagation.propagate(in.state(), in.mu(), micros) instanceof PropagationResult.Success s)
                        || !s.diagnostics().accuracyGuaranteed()) {
                    continue;
                }
                checked++;
                double ratio = Limits.worst(in.r(), in.v(), in.mu(), Ref.seconds(micros), s.state(), false);
                worst = Math.max(worst, ratio);
                if (!(ratio <= 1)) {
                    bad.add(in + " micros=" + micros + " error/limit=" + ratio);
                }
            }
        }
        C.report("accuracy-r2.txt", "R2.3: " + checked + " results, worst error/limit " + worst + "\n");
        assertTrue(checked > 3000, "suite defect: " + checked);
        bad.check("R2.3");
    }

    /** Beyond 2^53 µs no accuracy is promised. What the results do there is reported only. */
    @Test
    void reportBeyondTwoToTheFiftyThree() {
        double mu = C.EARTH;
        double[] r = C.a(7e6, 0, 0);
        double[] v = C.a(0, 7546.053290107542, 100);
        StringBuilder out = new StringBuilder("micros, error of result, error of CORE-01 at elapsedTime (m)\n");
        for (long micros : new long[] {TWO53 + 1, (1L << 56) + 7, (1L << 60) + 123_456, Long.MAX_VALUE}) {
            PropagationResult got = ExactPropagation.propagate(C.state(r, v), mu, micros);
            if (got instanceof PropagationResult.Success s) {
                Ref.State exact = Ref.at(r, v, mu, micros);
                Ref.State atElapsed = Ref.at(r, v, mu, s.elapsedTime());
                var k = (PropagationResult.Success) C.kepler(C.state(r, v), mu, s.elapsedTime());
                out.append(micros).append(", ").append(Limits.distance(s.state().position(), exact.r()))
                    .append(", ").append(Limits.distance(k.state().position(), atElapsed.r())).append('\n');
            } else {
                out.append(micros).append(", ").append(got).append('\n');
            }
        }
        C.report("beyond-2p53.txt", out.toString());
        System.out.print(out);
    }

    @Test
    void deterministicAndThreadSafe() throws Exception {
        List<Input> in = inputs().subList(0, 60);
        long[] micros = {1, C.HOP - 1, TWO53 + 1, -77_777_777L, Long.MAX_VALUE};
        List<PropagationResult> first = new ArrayList<>();
        for (Input i : in) {
            for (long m : micros) {
                first.add(ExactPropagation.propagate(i.state(), i.mu(), m));
            }
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<?>> work = new ArrayList<>();
            for (int n = 0; n < 32; n++) {
                work.add(pool.submit(() -> {
                    int k = 0;
                    for (Input i : in) {
                        for (long m : micros) {
                            assertEquals(first.get(k++), ExactPropagation.propagate(i.state(), i.mu(), m));
                        }
                    }
                }));
            }
            for (var w : work) {
                w.get();
            }
        }
    }
}
