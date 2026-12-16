package core06;

import static core06.C.EARTH;
import static core06.C.MOON;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightResult;

/**
 * Acceptance criterion 2: powered flight across the supported range against {@link Hp}. Every query
 * here is inside the range with the 1 % margin, so R7 requires accuracyGuaranteed and R6 applies.
 */
class PoweredFlightTest {
    private static void check(List<DynamicTest> out, String id, C.Spec s, long... offsets) {
        for (long offset : offsets) {
            long t = s.t0() + offset;
            out.add(DynamicTest.dynamicTest(id + " t=t0+" + offset, () -> {
                Hp.Solution ref = Hp.solve(s.mu(), s.dry(), s.thrust(), s.ve(), s.r(), s.v(), s.p(),
                    s.burns().get(0), offset);
                Hp.Extremes e = ref.extremes();
                // Precondition of the case itself, evaluated on the reference trajectory.
                assertTrue(e.minTimeScale >= 101 && e.maxDistance <= 0.99e12 && e.maxSpeed <= 99_000
                    && e.maxAcceleration <= 198, "suite defect: " + id + " is not inside the range with margin");
                FlightResult.Success got = C.ok(s.path(), t);
                assertTrue(got.accuracyGuaranteed(), "R7: inside the range with margin, accuracyGuaranteed must be true: "
                    + id + " " + s + " t=" + t);
                C.assertWithinR6(s, s.anchor(), got.state(), ref, id);
            }));
        }
    }

    @TestFactory
    Stream<DynamicTest> targetedCases() {
        List<DynamicTest> out = new ArrayList<>();
        long end = Long.MAX_VALUE;

        check(out, "time-scale-near-limit", spec(EARTH, 1000, 0.05, 30000, 0, a(1.598e6, 0, 0), a(0, 15_795, 0), 500,
            burn(0, end, 1, a(0, 1, 0), NONE)), 700 * S, 21_300 * S);
        check(out, "mu-near-lower-limit", spec(1.015e9, 500, 0.05, 3000, 0, a(2.9e4, 0, 0), a(0, 187, 0), 20,
            burn(0, end, 1, a(0, 1, 0), NONE)), 111 * S, 2500 * S);
        check(out, "mu-near-upper-limit", spec(1.97e20, 2000, 5000, 4000, 0, a(1.5e11, 0, 0), a(0, 36_240, 0), 30_000,
            burn(0, end, 1, a(0, 1, 0), NONE)), 20_000 * S);
        check(out, "distance-near-upper-limit", spec(1.327e20, 3000, 6000, 8000, 0, a(9.7e11, 0, 0), a(0, 11_700, 0), 20_000,
            burn(0, end, 1, a(0, 0, 1), NONE)), 21_000 * S);
        check(out, "speed-near-upper-limit", spec(EARTH, 1000, 500, 20_000, 0, a(5e7, 0, 0), a(0, 97_000, 0), 1000,
            burn(0, end, 1, a(0, -1, 0), NONE)), 3000 * S);
        check(out, "mass-ratio-near-limit", spec(EARTH, 1000, 190_000, 4000, 0, a(4e8, 0, 0), a(0, 1000, 0), 97_000,
            burn(0, end, 1, a(0, 1, 0), NONE)), 1000 * S, 2_000 * S, 2_041 * S);
        check(out, "dry-mass-near-lower-limit", spec(EARTH, 1.02, 90, 3000, 0, a(4e8, 0, 0), a(0, 1000, 0), 0.5,
            burn(0, end, 1, a(0.6, 0.8, 0), NONE)), 16 * S);
        check(out, "masses-near-upper-limit", spec(EARTH, 9.8e8, 1.9e11, 98_000, 0, a(9e8, 0, 0), a(0, 660, 0), 9.8e8,
            burn(0, end, 1, a(0, 1, 0), NONE)), 500 * S);
        check(out, "exhaust-velocity-near-lower-limit", spec(EARTH, 100, 500, 102, 0, a(7e6, 0, 0), a(0, 7546, 0), 400,
            burn(0, end, 1, a(0, 1, 0), NONE)), 80 * S);
        check(out, "acceleration-near-upper-limit", spec(EARTH, 1000, 196_000, 3000, 0, a(9e6, 0, 0), a(0, 6655, 0), 1000,
            burn(0, end, 1, a(0, 1, 0), NONE)), 15 * S);
        check(out, "turn-rate-near-limit", spec(EARTH, 2000, 60_000, 4000, 0, a(9e6, 0, 0), a(0, 6655, 0), 5000,
            burn(0, end, 1, a(1, 0, 0), a(0, 0, 9.8))), 100 * S);
        check(out, "turn-angle-near-limit-slow", spec(EARTH, 2000, 200, 20_000, 0, a(2e7, 0, 0), a(0, 4464, 0), 5000,
            burn(0, end, 1, a(1, 0, 0), a(0, 0, 0.046))), 21_300 * S);
        check(out, "cone-rotation", spec(EARTH, 4000, 80_000, 3600, 0, a(7.2e6, 0, 0), a(0, 7440, 0), 12_000,
            burn(0, end, 1, a(0.48, 0.6, 0.64), a(0.3, -0.7, 1.1))), 37 * S, 450 * S);
        check(out, "clockwise-rotation", spec(EARTH, 4000, 40_000, 3600, 0, a(7.2e6, 0, 0), a(0, 7440, 0), 12_000,
            burn(0, end, 0.8, a(0, 1, 0), a(0, 0, -0.02))), 900 * S);
        check(out, "rotation-about-the-thrust-axis", spec(EARTH, 4000, 40_000, 3600, 0, a(7.2e6, 0, 0), a(0, 7440, 0), 12_000,
            burn(0, end, 1, a(0, 0.6, 0.8), a(0, 0.3, 0.4))), 300 * S);
        check(out, "free-space-3d-rotation", spec(0, 800, 12_000, 2900, 0, a(1e5, -2e5, 3e5), a(10, -20, 30), 1600,
            burn(0, end, 1, a(0.36, 0.48, 0.8), a(1, 2, 2))), 300 * S);
        check(out, "oblique-orbit-normal-thrust", spec(EARTH, 3000, 30_000, 3200, 0, a(4.1e6, -3.9e6, 4.4e6),
            a(5200, 5900, 380), 6000, burn(0, end, 0.7, a(0.64, -0.48, -0.6), NONE)), 500 * S);
        check(out, "lunar-orbit-retrograde", spec(MOON, 2500, 9000, 3100, 0, a(1.9e6, 0, 0), a(0, 1606, 0), 2500,
            burn(0, end, 1, a(0, -1, 0), NONE)), 250 * S);
        check(out, "tiny-throttle-long", spec(EARTH, 1000, 10, 25_000, 0, a(8e6, 0, 0), a(0, 7059, 0), 200,
            burn(0, end, 1e-3, a(0, 1, 0), NONE)), 1L, 1234 * S + 567_891, 21_300 * S);
        check(out, "full-duration-leo", spec(EARTH, 900, 0.5, 30_000, 0, a(6_771_000, 0, 0), a(0, 7672.6, 0), 100,
            burn(0, end, 1, a(0, 1, 0), NONE)), 21_384 * S);
        check(out, "large-universe-time", spec(EARTH, 5000, 100_000, 3400, 900_000_000_123_456_789L, a(7e6, 0, 0),
            a(0, 7546, 0), 15_000, burn(900_000_000_123_456_789L, end, 0.5, a(0.6, 0.8, 0), a(0, 0, 0.5))), 613 * S + 7);
        check(out, "start-from-rest", spec(EARTH, 1000, 60_000, 4000, 0, a(7e6, 0, 0), a(0, 0, 0), 2000,
            burn(0, end, 1, a(0, 1, 0), NONE)), 1L, 120 * S);
        check(out, "start-purely-radial", spec(EARTH, 1000, 40_000, 4000, 0, a(9e6, 0, 0), a(2500, 0, 0), 2000,
            burn(0, end, 1, a(0, 0, 1), NONE)), 100 * S);

        // Encounters in the middle of a burn: the orbital time scale at both ends is far longer
        // than the passage itself.
        check(out, "flyby-heavier-body", spec(1e11, 999, 1, 50_000, 0, a(-2e7, 1.1e5, 0), a(80_000, 0, 0), 5,
            burn(0, end, 1, a(0, 0, 1), NONE)), 250 * S, 500 * S);
        check(out, "flyby-oblique", spec(2e9, 500, 2, 50_000, 0, a(-4e6, 2e4, 3e4), a(95_000, 40, -30), 3,
            burn(0, end, 1, a(0, 1, 0), NONE)), 90 * S);
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> exhaustionPartWayThroughABurn() {
        List<DynamicTest> out = new ArrayList<>();
        long end = Long.MAX_VALUE;
        // mdot = 20 kg/s; 2753.08642 kg lasts 137.654321 s.
        check(out, "leo-exhaustion", spec(EARTH, 6000, 60_000, 3000, 0, a(7e6, 0, 0), a(0, 7546, 0), 2753.08642,
            burn(0, end, 1, a(0, 1, 0), NONE)), 137 * S, 137_654_320L, 137_654_322L, 600 * S, 3000 * S);
        check(out, "leo-exhaustion-turning", spec(EARTH, 6000, 60_000, 3000, 0, a(7e6, 0, 0), a(0, 7546, 0), 1234.5,
            burn(0, end, 1, a(0.6, 0.8, 0), a(0.01, -0.02, 0.05))), 61 * S, 2000 * S);
        check(out, "lunar-exhaustion", spec(MOON, 2500, 9150, 3050, 0, a(2.2e6, 0, 0), a(0, 1493, 0), 301.000001,
            burn(0, end, 1, a(0, 1, 0), NONE)), 100 * S, 101 * S, 4000 * S);
        // mdot = 100 kg/s; exhaustion at 10.0000005 s, half way between two microseconds, at about
        // 190 m/s2. Moving it to a whole microsecond changes the velocity by about 1e-4 m/s.
        check(out, "free-space-exhaustion-between-microseconds", spec(0, 1000, 190_000, 1900, 0, a(0, 0, 0), a(0, 0, 0),
            1000.00005, burn(0, end, 1, a(1, 0, 0), NONE)), 10 * S, 10_000_001L, 11 * S, 20_000 * S);
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> randomisedOrbits() {
        Random rng = new Random(0x6C0FFEE5L);
        List<DynamicTest> out = new ArrayList<>();
        for (int n = 0; n < 50; n++) {
            double mu = n % 3 == 0 ? MOON : n % 3 == 1 ? EARTH : 4.282837e13;
            double radius = (n % 3 == 0 ? 2.0e6 : n % 3 == 1 ? 7.5e6 : 4.2e6) * (1 + rng.nextDouble() * 2);
            double[] rh = unit(rng);
            double[] th = perpendicular(rng, rh);
            double speed = Math.sqrt(mu / radius) * (0.98 + 0.18 * rng.nextDouble());
            double[] r = scale(rh, radius);
            double[] v = scale(th, speed);
            double dry = 500 + rng.nextDouble() * 20_000;
            double p = dry * (0.3 + rng.nextDouble() * 3);
            double ve = 1500 + rng.nextDouble() * 6000;
            double duration = 30 + rng.nextDouble() * 500;
            // Bounded delta-v, so the craft stays well clear of the body and never runs dry.
            double burned = p * (0.05 + 0.3 * rng.nextDouble());
            double dvMax = n % 3 == 0 ? 500 : 1500;
            burned = Math.min(burned, (dry + p) * (1 - Math.exp(-dvMax / ve)));
            double throttle = 0.25 + 0.75 * rng.nextDouble();
            double thrust = burned * ve / (duration * throttle);
            double[] omega = n % 2 == 0 ? NONE.clone() : scale(unit(rng), rng.nextDouble() * 0.3);
            C.Spec s = spec(mu, dry, thrust, ve, 0, r, v, p, burn(0, Long.MAX_VALUE, throttle, unit(rng), omega));
            check(out, "random #" + n, s, 1 + (long) (rng.nextDouble() * duration * 3e5), (long) (duration * 1e6));
        }
        return out.stream();
    }

    private static double[] unit(Random rng) {
        double[] x = a(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian());
        return scale(x, 1 / C.len(x));
    }

    private static double[] perpendicular(Random rng, double[] n) {
        double[] x = unit(rng);
        double d = x[0] * n[0] + x[1] * n[1] + x[2] * n[2];
        double[] y = a(x[0] - d * n[0], x[1] - d * n[1], x[2] - d * n[2]);
        return scale(y, 1 / C.len(y));
    }

    private static double[] scale(double[] x, double k) {
        return a(x[0] * k, x[1] * k, x[2] * k);
    }
}
