package core06;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Shared builders and assertions for the CORE-06 suite. */
final class C {
    static final double EARTH = 3.98600435507e14;
    static final double MOON = 4.902800118e12;
    static final long S = 1_000_000L;
    static final long DAY = 86_400L * S;

    private C() {}

    /** A burn as plain data, so that a path description can be printed and fed to the reference. */
    record BurnSpec(long start, long end, double throttle, double[] direction, double[] omega) {
        Burn build() {
            return new Burn(start, end, throttle, vec(direction), vec(omega));
        }

        BurnSpec withEnd(long newEnd) {
            return new BurnSpec(start, newEnd, throttle, direction, omega);
        }

        @Override
        public String toString() {
            return "Burn[" + start + ", " + end + ") throttle=" + throttle + " dir=" + Arrays.toString(direction)
                + " omega=" + Arrays.toString(omega);
        }
    }

    /** A complete description of a path. */
    record Spec(double mu, double dry, double thrust, double ve, long t0, double[] r, double[] v, double p,
                List<BurnSpec> burns) {
        Propulsion propulsion() {
            return new Propulsion(dry, thrust, ve);
        }

        FlightState anchor() {
            return new FlightState(t0, new StateVector(vec(r), vec(v)), p);
        }

        FlightPath path() {
            List<Burn> list = new ArrayList<>();
            for (BurnSpec b : burns) {
                list.add(b.build());
            }
            return new FlightPath(mu, propulsion(), anchor(), list);
        }

        Spec withBurns(List<BurnSpec> other) {
            return new Spec(mu, dry, thrust, ve, t0, r, v, p, other);
        }

        List<Long> boundaries() {
            List<Long> out = new ArrayList<>();
            out.add(t0);
            for (BurnSpec b : burns) {
                if (out.get(out.size() - 1) != b.start) {
                    out.add(b.start);
                }
                if (b.end != Long.MAX_VALUE) {
                    out.add(b.end);
                }
            }
            return out;
        }

        /** The burn covering the interval that starts at boundary b, or null. */
        BurnSpec burnAt(long b) {
            for (BurnSpec s : burns) {
                if (s.start <= b && b < s.end) {
                    return s;
                }
            }
            return null;
        }

        @Override
        public String toString() {
            return "mu=" + mu + " dry=" + dry + " maxThrust=" + thrust + " ve=" + ve + " anchor{t=" + t0
                + " r=" + Arrays.toString(r) + " v=" + Arrays.toString(v) + " p=" + p + "} burns=" + burns;
        }
    }

    static double[] a(double x, double y, double z) {
        return new double[] {x, y, z};
    }

    static final double[] NONE = {0, 0, 0};

    static Vector3 vec(double[] x) {
        return new Vector3(x[0], x[1], x[2]);
    }

    static double[] arr(Vector3 x) {
        return new double[] {x.x(), x.y(), x.z()};
    }

    static BurnSpec burn(long start, long end, double throttle, double[] dir, double[] omega) {
        return new BurnSpec(start, end, throttle, dir, omega);
    }

    static Spec spec(double mu, double dry, double thrust, double ve, long t0, double[] r, double[] v, double p,
                     BurnSpec... burns) {
        return new Spec(mu, dry, thrust, ve, t0, r, v, p, List.of(burns));
    }

    static FlightResult.Success ok(FlightPath path, long t) {
        FlightResult result = path.at(t);
        if (result instanceof FlightResult.Success s) {
            assertEquals(t, s.state().time(), "state.time must equal the requested time");
            assertFinite(s.state());
            return s;
        }
        FlightResult.Failure f = (FlightResult.Failure) result;
        return fail("expected a Success at t=" + t + " but got " + f.reason() + ": " + f.message());
    }

    static FlightResult.Failure failure(FlightPath path, long t) {
        FlightResult result = path.at(t);
        if (result instanceof FlightResult.Failure f) {
            return f;
        }
        return fail("expected a Failure at t=" + t + " but got " + result);
    }

    static void assertFinite(FlightState s) {
        double[] r = arr(s.state().position());
        double[] v = arr(s.state().velocity());
        for (int i = 0; i < 3; i++) {
            assertTrue(Double.isFinite(r[i]) && Double.isFinite(v[i]), "non-finite value in a Success: " + s);
        }
        assertTrue(Double.isFinite(s.propellant()), "non-finite propellant in a Success: " + s);
    }

    static long bits(double x) {
        return Double.doubleToRawLongBits(x);
    }

    static void assertSameVector(Vector3 expected, Vector3 actual, String what) {
        assertTrue(bits(expected.x()) == bits(actual.x()) && bits(expected.y()) == bits(actual.y())
            && bits(expected.z()) == bits(actual.z()), what + ": expected " + expected + " bit for bit, got " + actual);
    }

    static void assertSameState(FlightState expected, FlightState actual, String what) {
        assertSameVector(expected.state().position(), actual.state().position(), what + " position");
        assertSameVector(expected.state().velocity(), actual.state().velocity(), what + " velocity");
        assertTrue(bits(expected.propellant()) == bits(actual.propellant()),
            what + " propellant: expected " + expected.propellant() + " bit for bit, got " + actual.propellant());
    }

    /**
     * R6 for one query: the exact solution from {@code from} (what at(b) returned) evolved to t,
     * compared with {@code got}, within the contract's limits.
     */
    static void assertWithinR6(Spec s, FlightState from, FlightState got, String what) {
        long b = from.time();
        double[] rb = arr(from.state().position());
        double[] vb = arr(from.state().velocity());
        Hp.Solution ref = Hp.solve(s.mu, s.dry, s.thrust, s.ve, rb, vb, from.propellant(), s.burnAt(b),
            got.time() - b);
        assertWithinR6(s, from, got, ref, what);
    }

    static void assertWithinR6(Spec s, FlightState from, FlightState got, Hp.Solution ref, String what) {
        double[] rb = arr(from.state().position());
        double[] vb = arr(from.state().velocity());
        boolean loose = s.mu > 0 && ref.exhaustedAfter() != null
            && ref.exhaustedAfter().compareTo(Hp.seconds(got.time() - from.time())) < 0;
        double rScale = Math.max(len(rb), Hp.norm(ref.r()).doubleValue());
        double vScale = Math.max(len(vb), Hp.norm(ref.v()).doubleValue());
        double rLimit = (loose ? 1.0 : 0.01) + 1e-12 * rScale;
        double vLimit = (loose ? 1e-3 : 1e-5) + 1e-12 * vScale;
        double pLimit = 1e-9 + 1e-12 * (s.dry + from.propellant());
        double rErr = Hp.distance(ref.r(), arr(got.state().position()));
        double vErr = Hp.distance(ref.v(), arr(got.state().velocity()));
        double pErr = ref.propellant().subtract(new BigDecimal(got.propellant())).abs().doubleValue();
        String detail = what + "\n  path: " + s + "\n  from: " + from + "\n  observed: " + got
            + "\n  expected r=" + show(ref.r()) + " v=" + show(ref.v()) + " p=" + ref.propellant().doubleValue();
        assertTrue(rErr <= rLimit, "R6 position error " + rErr + " m > limit " + rLimit + " m: " + detail);
        assertTrue(vErr <= vLimit, "R6 velocity error " + vErr + " m/s > limit " + vLimit + " m/s: " + detail);
        assertTrue(pErr <= pLimit, "R6 propellant error " + pErr + " kg > limit " + pLimit + " kg: " + detail);
    }

    static String show(BigDecimal[] x) {
        return "(" + x[0].doubleValue() + ", " + x[1].doubleValue() + ", " + x[2].doubleValue() + ")";
    }

    static double len(double[] x) {
        return Math.sqrt(x[0] * x[0] + x[1] * x[1] + x[2] * x[2]);
    }
}
