package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.flight.FlightFixtures.*;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.OptionalLong;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R3's propellant rules and R6's exhaustion time. Free space, so no integration cost. */
class PropellantTest {
    private static final StateVector REST = state(0, 0, 0, 0, 0, 0);

    @Test
    void emptyAnchorIsExhaustedAtTheAnchor() {
        for (double zero : new double[] {0.0, -0.0}) {
            FlightPath path = path(0, ENGINE, new FlightState(99, REST, zero));
            assertEquals(OptionalLong.of(99), path.propellantExhaustedAt());
        }
    }

    @Test
    void neverExhaustedWithoutEnoughBurning() {
        assertTrue(path(0, ENGINE, anchor(REST, 15000)).propellantExhaustedAt().isEmpty());
        assertTrue(path(0, ENGINE, anchor(REST, 15000), burn(0, 100_000_000, X))
                .propellantExhaustedAt().isEmpty());
    }

    @Test
    void openEndedBurnExhausts() {
        long t = path(0, ENGINE, anchor(REST, 15000), burn(0, Long.MAX_VALUE, X))
                .propellantExhaustedAt().orElseThrow();
        assertTrue(Math.abs(t - 255_000_000L) <= 1);
    }

    @Test
    void answeredEvenWhereAtFails() {
        // The coast to the burn is radial, so no state can be given after the anchor.
        FlightPath path = path(EARTH, ENGINE, anchor(state(7e6, 0, 0, 0, 0, 0), 15000),
                burn(10_000_000, Long.MAX_VALUE, Y));
        failure(path.at(400_000_000));
        long t = path.propellantExhaustedAt().orElseThrow();
        assertTrue(Math.abs(t - 265_000_000L) <= 1);
    }

    @Test
    void vanishinglySmallTankAndFlow() {
        // The mass flow, 2^-1080 kg/s, is below the smallest double.
        Propulsion trickle = new Propulsion(1, Double.MIN_VALUE, 64);
        FlightPath path = path(0, trickle, anchor(REST, 0x1p-1060),
                burn(0, Long.MAX_VALUE, X));
        long t = path.propellantExhaustedAt().orElseThrow();
        assertTrue(Math.abs(t / 1e6 - 0x1p20) <= 1e-3 * 0x1p20, "exhausted at " + t);
    }

    @Test
    void agreesWithAtAndWithExactArithmetic() {
        Random random = new Random(6);
        for (int n = 0; n < 2000; n++) {
            double thrust = Math.pow(10, -2 + 7 * random.nextDouble());
            double exhaust = Math.pow(10, 2 + 3 * random.nextDouble());
            double throttle = 0.01 + 0.99 * random.nextDouble();
            double seconds = Math.pow(10, -4 + 8 * random.nextDouble());
            double propellant = throttle * thrust / exhaust * seconds;
            long start = random.nextInt(1_000_000);
            Propulsion engine = new Propulsion(1000, thrust, exhaust);
            FlightPath path = new FlightPath(0, engine, new FlightState(start, REST, propellant),
                    java.util.List.of(new Burn(start, Long.MAX_VALUE, throttle, X, Vector3.ZERO)));
            long t = path.propellantExhaustedAt().orElseThrow();
            BigDecimal exact = new BigDecimal(propellant).multiply(new BigDecimal(exhaust))
                    .divide(new BigDecimal(throttle).multiply(new BigDecimal(thrust)),
                            MathContext.DECIMAL128)
                    .movePointRight(6).add(BigDecimal.valueOf(start));
            double error = BigDecimal.valueOf(t).subtract(exact).abs().doubleValue();
            assertTrue(error <= 1 + 1e-12 * (t - start), "off by " + error + " µs at " + t);
            FlightResult at = path.at(t);
            FlightResult before = path.at(t - 1);
            if (at instanceof FlightResult.Success a && before instanceof FlightResult.Success b) {
                assertBits(0.0, a.state().propellant(), "propellant at exhaustion");
                assertTrue(b.state().propellant() > 0);
            }
        }
    }

    @Test
    void neverIncreasesAndIsConstantWithoutBurnTime() {
        FlightPath path = path(0, ENGINE, anchor(REST, 15000),
                burn(10_000_000, 60_000_000, X), burn(90_000_000, 400_000_000, X));
        double previous = Double.POSITIVE_INFINITY;
        for (long t = 0; t < 450_000_000; t += 333_337) {
            FlightResult.Success result = success(path.at(t));
            double p = result.state().propellant();
            assertTrue(p >= 0 && p <= previous);
            boolean covered = t >= 10_000_000 && t < 60_000_000
                    || t >= 90_000_000 && t < 400_000_000;
            assertEquals(covered && p > 0, result.thrusting(), "thrusting at " + t);
            previous = p;
        }
        assertBits(success(path.at(60_000_000)).state().propellant(),
                success(path.at(90_000_000)).state().propellant(), "across the coast");
        assertBits(15000, success(path.at(10_000_000)).state().propellant(), "before ignition");
    }

    /**
     * CR-1 in the ExecPlan. Propellant is rounded to a double at every boundary (R4, R5.3), so
     * after a boundary a very small mass flow turns half an ulp into hundreds of microseconds.
     * The exhaustion time is exact relative to what the last boundary returned.
     */
    @Test
    void exhaustionIsExactRelativeToTheLastBoundary() {
        Propulsion engine = new Propulsion(1000, 1000, 1000);
        long first = 1;
        long second = 14_999_999_900L;
        FlightPath path = path(0, engine, anchor(REST, 15000),
                new Burn(0, first, 0.1, X, Vector3.ZERO),
                new Burn(first, second, 1.0, X, Vector3.ZERO),
                new Burn(second, Long.MAX_VALUE, 1e-9, X, Vector3.ZERO));
        long t = path.propellantExhaustedAt().orElseThrow();

        double left = success(path.at(second)).state().propellant();
        BigDecimal fromBoundary = new BigDecimal(left)
                .divide(new BigDecimal(1e-9), MathContext.DECIMAL128)
                .movePointRight(6).add(BigDecimal.valueOf(second));
        assertTrue(BigDecimal.valueOf(t).subtract(fromBoundary).abs().doubleValue() <= 2);

        BigDecimal micro = new BigDecimal("0.000001");
        BigDecimal remaining = new BigDecimal(15000.0)
                .subtract(new BigDecimal(0.1).multiply(micro))
                .subtract(BigDecimal.valueOf(second - first).multiply(micro));
        BigDecimal fromAnchor = remaining.divide(new BigDecimal(1e-9), MathContext.DECIMAL128)
                .movePointRight(6).add(BigDecimal.valueOf(second));
        double drift = BigDecimal.valueOf(t).subtract(fromAnchor).abs().doubleValue();
        assertTrue(drift > 500 && drift < 1500, "drift from the anchor's exact instant: " + drift);
    }
}
