package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-06 R6 after the tank runs dry, as CORE-14 replaces it (CR-1 and CR-2): measured from
 * ignition, on craft that brake until they fall towards the centre, for 6 h and wherever the time
 * scale is at least 100 s. The reference integrates the burn in steps of its own, several times finer
 * than the engine's, and coasts from there in 100-digit arithmetic, without the rounding at T.
 */
class DryTankDiveTest {
    private static final long S = 1_000_000L;
    private static final long SIX_HOURS = 21_600 * S;
    private static final double SCALE_LIMIT = 100;
    private static final int STEPS = 8192;

    /** One burn command of 6 h from t = 0, whose fuel lasts for a few minutes of it. */
    private record Dive(double mu, Propulsion engine, StateVector start, double propellant, Vector3 direction) {
        FlightPath path() {
            return new FlightPath(mu, engine, new FlightState(0, start, propellant),
                    List.of(new Burn(0, SIX_HOURS, 1, direction, Vector3.ZERO)));
        }

        double secondsOfFuel() {
            return propellant * engine.exhaustVelocity() / engine.maxThrust();
        }

        double timeScale(Vector3 position) {
            double r = position.norm();
            return r * Math.sqrt(r / mu);
        }

        /** The state when the fuel ends: Runge-Kutta in equal steps, with compensated sums. */
        StateVector whenDry(int steps) {
            double h = secondsOfFuel() / steps;
            double[] y = {start.position().x(), start.position().y(), start.position().z(),
                start.velocity().x(), start.velocity().y(), start.velocity().z()};
            double[] low = new double[6];
            for (int n = 0; n < steps; n++) {
                double left = (double) (steps - n) / steps;
                double[] k1 = rates(y, y, 0, left);
                double[] k2 = rates(y, k1, h / 2, left - 0.5 / steps);
                double[] k3 = rates(y, k2, h / 2, left - 0.5 / steps);
                double[] k4 = rates(y, k3, h, left - 1.0 / steps);
                for (int i = 0; i < 6; i++) {
                    double add = h / 6 * (k1[i] + 2 * (k2[i] + k3[i]) + k4[i]) + low[i];
                    double sum = y[i] + add;
                    low[i] = add - (sum - y[i]);
                    y[i] = sum;
                }
            }
            return new StateVector(new Vector3(y[0], y[1], y[2]), new Vector3(y[3], y[4], y[5]));
        }

        /** Rates of change at {@code y + h k}, with the fraction {@code left} of the propellant. */
        private double[] rates(double[] y, double[] k, double h, double left) {
            double[] at = new double[6];
            for (int i = 0; i < 6; i++) {
                at[i] = h == 0 ? y[i] : y[i] + h * k[i];
            }
            double r = Math.sqrt(at[0] * at[0] + at[1] * at[1] + at[2] * at[2]);
            double g = mu / (r * r * r);
            double a = engine.maxThrust() / (engine.dryMass() + left * propellant);
            return new double[] {at[3], at[4], at[5], a * direction.x() - g * at[0],
                a * direction.y() - g * at[1], a * direction.z() - g * at[2]};
        }
    }

    /** The least time scale that a dive reached, and how many instants were compared. */
    private record Seen(double leastScale, int checked) {}

    private static FlightResult.Success flown(FlightPath path, long t) {
        return assertInstanceOf(FlightResult.Success.class, path.at(t), () -> "at " + t);
    }

    private static Seen check(Dive dive, SplittableRandom g) {
        FlightPath path = dive.path();
        long dry = path.propellantExhaustedAt().orElseThrow();
        assertEquals(dive.secondsOfFuel() * 1e6, dry, 1.001);

        // Instants all along the coast, and the two next to each crossing of the time scale's limit.
        List<Long> instants = new ArrayList<>(List.of(dry, dry + 1, SIX_HOURS));
        double least = Double.POSITIVE_INFINITY;
        long before = dry;
        while (before < SIX_HOURS) {
            long t = Math.min(SIX_HOURS, before + 20 * S + g.nextLong(20 * S));
            double scale = dive.timeScale(flown(path, t).state().state().position());
            least = Math.min(least, scale);
            boolean deep = scale < SCALE_LIMIT;
            if (deep != dive.timeScale(flown(path, before).state().state().position()) < SCALE_LIMIT) {
                long lo = before;
                long hi = t;
                while (hi - lo > 1) {
                    long middle = lo + (hi - lo) / 2;
                    if (dive.timeScale(flown(path, middle).state().state().position()) < SCALE_LIMIT == deep) {
                        hi = middle;
                    } else {
                        lo = middle;
                    }
                }
                instants.add(lo);
                instants.add(hi);
            } else if (g.nextInt(16) == 0) {
                instants.add(t);
            }
            before = t;
        }

        StateVector burnt = dive.whenDry(STEPS);
        CoastReference exact = new CoastReference(burnt, dive.mu);
        BigDecimal fuel = new BigDecimal(dive.secondsOfFuel());
        double r0 = dive.start.position().norm();
        double v0 = dive.start.velocity().norm();
        int checked = 0;
        double worst = 0;
        for (long t : instants) {
            FlightResult.Success out = flown(path, t);
            assertTrue(out.accuracyGuaranteed(), () -> dive + " at " + t);
            assertEquals(0.0, out.state().propellant());
            StateVector state = out.state().state();
            if (dive.timeScale(state.position()) < SCALE_LIMIT) {
                continue; // CR-2
            }
            exact.after(BigDecimal.valueOf(t, 6).subtract(fuel));
            worst = Math.max(worst, exact.positionError(state.position())
                    / (0.01 + 1e-12 * Math.max(r0, exact.distance())));
            worst = Math.max(worst, exact.velocityError(state.velocity())
                    / (1e-5 + 1e-12 * Math.max(v0, exact.speed())));
            checked++;
        }
        assertTrue(worst <= 1, worst + " of R6's limits on " + dive);
        return new Seen(least, checked);
    }

    /** The case that CR-2 records. It comes within 7 km of the centre, where R6 does not apply. */
    @Test
    void theDiveThatChangeRequestTwoRecords() {
        double mu = 3.98600435507e14;
        Dive dive = new Dive(mu, new Propulsion(1000, 117_640, 3000), new StateVector(new Vector3(7e6, 0, 0),
                new Vector3(0, Math.sqrt(mu / 7e6), 0)), 10_764, new Vector3(0, -1, 0));
        FlightPath path = dive.path();
        assertEquals(274_498_470L, path.propellantExhaustedAt().orElseThrow());
        FlightResult.Success deep = flown(path, 1_062_042_860L);
        assertTrue(deep.accuracyGuaranteed());
        assertEquals(6.6e3, deep.state().state().position().norm(), 100);
        Seen seen = check(dive, new SplittableRandom(1));
        assertTrue(seen.leastScale < SCALE_LIMIT && seen.checked > 20, seen.toString());
    }

    @Test
    void brakingUntilTheCraftFallsKeepsTheLimitsFromIgnition() {
        BodyCatalog catalog = new BodyCatalog();
        SplittableRandom g = new SplittableRandom(14);
        int dives = 0;
        for (int i = 0; i < 60; i++) {
            boolean earth = i % 3 != 0;
            var body = catalog.body(earth ? BodyCatalog.EARTH : BodyCatalog.MOON);
            double mu = body.mu();
            double r = body.radius() * (1.05 + g.nextDouble());
            double circular = Math.sqrt(mu / r);
            double kept = 0.002 * Math.pow(150, g.nextDouble());
            double exhaust = earth ? 2800 + 1700 * g.nextDouble() : 2000 + 2000 * g.nextDouble();
            double ratio = Math.exp(circular * (1 - kept) / exhaust);
            // Between the most thrust that is supported and a third of it.
            double thrust = 190 * 1000 / (1 + 2 * g.nextDouble());
            Vector3 up = unit(g);
            Vector3 along = up.cross(unit(g));
            along = along.scale(1 / along.norm());
            Dive dive = new Dive(mu, new Propulsion(1000, thrust, exhaust),
                    new StateVector(up.scale(r), along.scale(circular)), 1000 * (ratio - 1), along.scale(-1));

            StateVector burnt = dive.whenDry(STEPS);
            StateVector coarser = dive.whenDry(STEPS / 2);
            assertTrue(burnt.position().minus(coarser.position()).norm() < 1e-6
                    && burnt.velocity().minus(coarser.velocity()).norm() < 1e-9, "the reference has converged");
            double h = burnt.position().cross(burnt.velocity()).norm();
            if (h * h / (2 * mu) < 3e-6 * burnt.position().norm()) {
                continue; // too nearly radial for a coast past the centre (R1)
            }
            if (check(dive, g).leastScale < SCALE_LIMIT) {
                dives++;
            }
        }
        assertTrue(dives >= 40, "dives " + dives);
    }

    private static Vector3 unit(SplittableRandom g) {
        while (true) {
            Vector3 v = new Vector3(2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1, 2 * g.nextDouble() - 1);
            double n = v.norm();
            if (n > 0.1 && n < 1) {
                return v.scale(1 / n);
            }
        }
    }
}
