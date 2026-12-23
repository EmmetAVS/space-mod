package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.trajectory.PoweredTrajectory;

/** Acceptance item 4: radius crossings during and after burns, against an independent integration. */
@Timeout(900)
final class PoweredCrossingTest {
    /** One burn from the anchor at t = 0, then coast. */
    record Flight(String name, String body, double dry, double thrust, double ve, double propellant,
                  double[] r, double[] v, double throttle, double[] dir, double[] omega, long end, long to,
                  long[] probes) {
        @Override
        public String toString() {
            return name;
        }

        double mu() {
            return K.CATALOG.body(body).mu();
        }

        PoweredTrajectory trajectory() {
            return new PoweredTrajectory(K.CATALOG, body, new Propulsion(dry, thrust, ve),
                new FlightState(0, K.sv(r[0], r[1], r[2], v[0], v[1], v[2]), propellant),
                List.of(new Burn(0, end, throttle, K.v(dir[0], dir[1], dir[2]),
                    K.v(omega[0], omega[1], omega[2]))), false);
        }

        /** The exact state of the contract's model at t, as position and velocity. */
        double[][] reference(long t) {
            Hp.Solution burn = Hp.solve(mu(), dry, thrust, ve, r, v, propellant,
                new Hp.BurnSpec(throttle, dir, omega), Math.min(t, end));
            double[] rr = values(burn.r());
            double[] vv = values(burn.v());
            if (t > end) {
                Hp.Solution coast = Hp.solve(mu(), dry, thrust, ve, rr, vv, 0, null, t - end);
                rr = values(coast.r());
                vv = values(coast.v());
            }
            return new double[][] {rr, vv};
        }

        boolean exhaustedBefore(long t) {
            double burnOut = propellant * ve / (throttle * thrust);
            return burnOut * 1e6 < Math.min(t, end);
        }
    }

    private static double[] values(java.math.BigDecimal[] x) {
        return new double[] {x[0].doubleValue(), x[1].doubleValue(), x[2].doubleValue()};
    }

    static Stream<Flight> flights() {
        double[] none = {0, 0, 0};
        double moonR = 1838000;
        return Stream.of(
            new Flight("case C, during and after", K.EARTH, 5000, 200000, 3400, 15000,
                new double[] {6771000, 0, 0}, new double[] {0, 7672.6, 0}, 1, new double[] {0, 1, 0}, none,
                200 * K.S, 2000 * K.S, new long[] {90 * K.S + 7, 199 * K.S + 999_999, 600 * K.S, 1500 * K.S}),
            new Flight("case D, turning thrust", K.EARTH, 5000, 100000, 3400, 15000,
                new double[] {7000000, 0, 0}, new double[] {0, 7546, 0}, 0.5, new double[] {0.6, 0.8, 0},
                new double[] {0, 0, 0.5}, 1000 * K.S, 2000 * K.S,
                new long[] {200 * K.S + 3, 700 * K.S + 11, 1300 * K.S}),
            new Flight("case E, lunar braking", K.MOON, 5000, 45000, 3050, 10000,
                new double[] {moonR, 0, 0}, new double[] {0, 1633, 0}, 1, new double[] {0, -1, 0}, none,
                500 * K.S, 700 * K.S, new long[] {100 * K.S, 333 * K.S + 333, 499 * K.S, 520 * K.S}),
            new Flight("exhaustion at 40.8 s", K.EARTH, 1000, 50000, 3000, 680,
                new double[] {6771000, 0, 0}, new double[] {0, 7672.6, 0}, 1, new double[] {0.6, 0.8, 0},
                none, 600 * K.S, 1200 * K.S,
                new long[] {40 * K.S, 40 * K.S + 800_000, 41 * K.S, 300 * K.S, 900 * K.S}),
            new Flight("open-ended burn", K.EARTH, 1000, 5000, 3000, 400,
                new double[] {7000000, 0, 0}, new double[] {0, 7546, 0}, 1, new double[] {0, 1, 0}, none,
                Long.MAX_VALUE, 1500 * K.S, new long[] {100 * K.S, 240 * K.S - 1, 900 * K.S}));
    }

    @ParameterizedTest
    @MethodSource("flights")
    void crossingsAgreeWithTheIntegration(Flight f) {
        Subject a = K.object(1, f.trajectory());
        Subject b = K.centre(f.body());
        LongToDoubleFunction d = Ref.d(a, b);
        List<Ref.Point> pieces = Ref.breakpoints(d, 0, f.to(), K.S);
        for (long probe : f.probes()) {
            double[][] state = f.reference(probe);
            double radius = Paths.norm(state[0]);
            double rate = (state[0][0] * state[1][0] + state[0][1] * state[1][1] + state[0][2] * state[1][2])
                / radius;
            assertTrue(Math.abs(rate) > 0.5, "suite setup: radial rate " + rate + " at " + probe);
            EventSearch.Crossings got = K.search().crossings(a, b, radius, 0, f.to());
            List<Long> expected = Ref.pieces(d, radius, pieces);
            Ref.verify(got, d, radius, 0, f.to(), expected, 800);

            // One of the instants is the exact one, within CORE-06's position tolerance over the rate.
            double position = (f.exhaustedBefore(probe) ? 1.0 : 0.01) + 0.01 + 2e-12 * radius;
            double micros = 1 + position / Math.abs(rate) * 1e6;
            long nearest = got.instants().stream()
                .min((x, y) -> Long.compare(Math.abs(x - probe), Math.abs(y - probe))).orElseThrow();
            assertTrue(Math.abs(nearest - probe) <= micros,
                "exact crossing at " + probe + ", reported " + nearest + ", tolerance " + micros + " us");

            // And nothing is split differently.
            List<Long> parts = new ArrayList<>(K.search().crossings(a, b, radius, 0, probe).instants());
            parts.addAll(K.search().crossings(a, b, radius, probe, f.to()).instants());
            assertEquals(got.instants(), parts);
        }
    }
}
