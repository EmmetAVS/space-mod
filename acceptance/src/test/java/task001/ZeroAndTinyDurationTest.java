package task001;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;

/**
 * Zero duration (contract, precedence step 3): the returned state equals the input bit for
 * bit, elapsedTime equals the requested +0.0 or -0.0 bit for bit, and both drifts are 0.
 * Tiny durations move the state by no more than the Taylor bound on the displacement plus
 * rounding.
 */
class ZeroAndTinyDurationTest {

    static Stream<Fixture> starts() {
        // every distinct supported initial state in the reference set
        return Fixture.where(f -> f.expectSuccess()).stream()
                .filter(new java.util.function.Predicate<Fixture>() {
                    final java.util.Set<String> seen = new java.util.HashSet<>();

                    @Override
                    public boolean test(Fixture f) {
                        return seen.add(java.util.Arrays.toString(f.r0()) + java.util.Arrays.toString(f.v0()) + f.mu());
                    }
                });
    }

    static long bits(double d) {
        return Double.doubleToRawLongBits(d);
    }

    /** The success returns inputs in[0..5] and elapsed time in[7] bit for bit. */
    static boolean sameBits(spacemod.orbit.PropagationResult.Success s, double[] in) {
        StateVector o = s.state();
        double[] out = {o.position().x(), o.position().y(), o.position().z(), o.velocity().x(), o.velocity().y(), o.velocity().z()};
        for (int i = 0; i < 6; i++) {
            if (bits(out[i]) != bits(in[i])) {
                return false;
            }
        }
        return bits(s.elapsedTime()) == bits(in[7]);
    }

    @TestFactory
    Stream<DynamicTest> zeroDuration() {
        return starts().flatMap(f -> Stream.of(0.0, -0.0).map(dt -> DynamicTest.dynamicTest(f.id() + " dt=" + dt, () -> {
            var s = Checks.success(Engines.standard().propagate(f.initial(), f.mu(), dt), f.id());
            double[] in = {f.r0()[0], f.r0()[1], f.r0()[2], f.v0()[0], f.v0()[1], f.v0()[2], f.mu(), dt};
            assertTrue(sameBits(s, in), f.id() + ": zero duration must return the input and elapsed time bit for bit; got "
                    + s.state() + ", elapsed " + s.elapsedTime() + " from " + f.initial() + ", dt " + dt);
            assertEquals(0.0, s.diagnostics().energyDrift(), 0.0, f.id() + ": energy drift must be 0");
            assertEquals(0.0, s.diagnostics().angularMomentumDrift(), 0.0, f.id() + ": angular-momentum drift must be 0");
            Checks.diagnostics(s, f.initial(), f.mu(), SolverSettings.DEFAULT, f.id());
        })));
    }

    @TestFactory
    Stream<DynamicTest> tinyDurations() {
        return starts().flatMap(f -> Stream.of(Double.MIN_VALUE, -Double.MIN_VALUE, 1e-300, -1e-300, 1e-12, -1e-12)
                .map(dt -> DynamicTest.dynamicTest(f.id() + " dt=" + dt, () -> {
                    var s = Checks.success(Engines.standard().propagate(f.initial(), f.mu(), dt), f.id());
                    Checks.elapsed(s, dt, f.id());
                    Checks.valid(f.r0(), f.v0(), f.mu(), dt, SolverSettings.DEFAULT.minimumDistanceFraction(), s, f.id());
                    double r = Accuracy.norm(f.r0()).doubleValue();
                    double v = Accuracy.norm(f.v0()).doubleValue();
                    double acc = f.mu() / (r * r);
                    double dr = Accuracy.dist(Accuracy.arr(s.state().position()), f.r0());
                    double dv = Accuracy.dist(Accuracy.arr(s.state().velocity()), f.v0());
                    // Taylor bounds: |dr| <= |v||dt| + |a| dt^2, |dv| <= |a||dt| + |jerk| dt^2 (|jerk| <= 4 mu |v| / r^3),
                    // with a factor 2 margin on the second-order terms, plus output rounding.
                    double jerk = 4 * f.mu() * v / (r * r * r);
                    double tolR = v * Math.abs(dt) + acc * dt * dt + 16 * Accuracy.U * r + Double.MIN_NORMAL;
                    double tolV = acc * Math.abs(dt) + jerk * dt * dt + 16 * Accuracy.U * v + Double.MIN_NORMAL;
                    assertTrue(dr <= tolR && dv <= tolV,
                            String.format("%s dt=%s: moved |dr|=%.3e (tol %.3e), |dv|=%.3e (tol %.3e)", f.id(), dt, dr, tolR, dv, tolV));
                })));
    }
}
