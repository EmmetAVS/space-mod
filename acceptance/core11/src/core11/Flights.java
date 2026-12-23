package core11;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.Vector3;

/** Powered paths: fixed and turning thrust, dry tanks, coasts before, between and after burns. */
final class Flights {
    private Flights() {}

    record Flight(String id, C.Body body, Propulsion propulsion, FlightState anchor, List<Burn> burns,
            List<Long> boundaries, long end) {
        FlightPath path() {
            return new FlightPath(body.mu(), propulsion, anchor, burns);
        }

        String describe() {
            return id + " mu=" + body.mu() + " " + propulsion + " anchor=" + anchor + " burns=" + burns;
        }

        Burn burnAt(long t) {
            for (Burn b : burns) {
                if (b.start() <= t && t < b.end()) {
                    return b;
                }
            }
            return null;
        }
    }

    static final Vector3 NONE = Vector3.ZERO;

    static Vector3 unit(double x, double y, double z) {
        double n = Math.sqrt(x * x + y * y + z * z);
        return new Vector3(x / n, y / n, z / n);
    }

    static Burn burn(long start, long end, double throttle, Vector3 direction, Vector3 turn) {
        return new Burn(start, end, throttle, direction, turn);
    }

    /** Every interval of the returned flight lasts at most 30 days, the last one up to {@code end}. */
    static Flight flight(String id, C.Body body, double dry, double thrust, double ve, long t0, double[] r,
            double[] v, double propellant, long tail, Burn... burns) {
        List<Long> bounds = new ArrayList<>();
        bounds.add(t0);
        long last = t0;
        for (Burn b : burns) {
            if (b.start() > last) {
                add(bounds, b.start());
            }
            long stop = b.end() == Long.MAX_VALUE ? b.start() + C.HOP : b.end();
            add(bounds, stop);
            last = stop;
        }
        long end = tail == 0 ? last : last + tail;
        add(bounds, end);
        return new Flight(id, body, new Propulsion(dry, thrust, ve), new FlightState(t0, C.state(r, v), propellant),
            List.of(burns), bounds, end);
    }

    private static void add(List<Long> bounds, long t) {
        if (bounds.get(bounds.size() - 1) < t) {
            bounds.add(t);
        }
    }

    private static final long D29 = 29 * C.DAY;

    static List<Flight> fixed() {
        List<Flight> out = new ArrayList<>();
        double[] r = C.a(6_771_000, 0, 0);
        double[] v = C.a(0, 6750, 3650);
        out.add(flight("leo-two-burns", C.EARTH_BODY, 5000, 20_000, 3000, 0, r, v, 5000, D29,
            burn(10 * C.S + 1, 130 * C.S + 3, 1, unit(0, 0.88, 0.47), NONE),
            burn(D29, D29 + 90 * C.S + 7, 0.5, unit(0, -1, 0), NONE)));
        out.add(flight("coast-29d-then-burn", C.EARTH_BODY, 5000, 20_000, 3000, 77, r, v, 5000, D29,
            burn(D29 + 123, D29 + 300 * C.S, 1, unit(0.3, 0.9, 0.3), NONE)));
        out.add(flight("retro-fall-from-lunar-distance", C.EARTH_BODY, 5000, 20_000, 3000, 3,
            C.a(3.8e8, 0, 0), C.a(0, 1018, 0), 5000, D29,
            burn(100 * C.S + 1, 488 * C.S + 5, 1, unit(0, -1, 0), NONE)));
        out.add(flight("raise-then-return", C.EARTH_BODY, 5000, 100_000, 3400, 0, r, v, 15_000, D29,
            burn(60 * C.S, 185 * C.S + 1, 1, unit(0, 0.88, 0.47), NONE)));
        out.add(flight("lunar-braking", C.MOON_BODY, 5000, 45_000, 3050, 11, C.a(1_838_000, 0, 0),
            C.a(0, 1633, 0), 8000, D29, burn(200 * C.S + 1, 230 * C.S + 9, 1, unit(0, -1, 0), NONE),
            burn(C.DAY + 7, C.DAY + 20 * C.S + 3, 0.4, unit(0, 1, 0.2), NONE)));
        out.add(flight("lunar-fall-after-burn", C.MOON_BODY, 2000, 5000, 3000, 0, C.a(5e7, 1e6, 0),
            C.a(0, 313, 0), 1000, D29, burn(10 * C.S, 110 * C.S + 1, 1, unit(0, -1, 0), NONE)));
        out.add(flight("heliocentric", C.SUN_BODY, 10_000, 100, 40_000, 0, C.a(1.496e11, 0, 0),
            C.a(0, 29_784, 100), 2000, D29, burn(C.DAY + 1, 3 * C.DAY + 2, 1, unit(0, 1, 0), NONE),
            burn(D29 + 5, D29 + 21_000 * C.S, 1, unit(-1, 0, 0), NONE)));
        out.add(flight("low-thrust-10-days", C.EARTH_BODY, 1000, 0.5, 30_000, 0, r, v, 100, D29,
            burn(1000, 10 * C.DAY + 1, 1, unit(0, 0.88, 0.47), NONE)));
        out.add(flight("low-thrust-29-days", C.EARTH_BODY, 1000, 0.2, 30_000, 5, C.a(2e7, 0, 0),
            C.a(0, 4464, 0), 100, C.DAY, burn(5, D29, 1, unit(0, 1, 0), NONE)));
        out.add(flight("ignition-from-rest", C.EARTH_BODY, 1000, 60_000, 4000, 0, C.a(7e6, 0, 0),
            C.a(0, 0, 0), 2000, D29, burn(0, 150 * C.S + 1, 1, unit(0.05, 1, 0), NONE)));
        return out;
    }

    static List<Flight> turning() {
        List<Flight> out = new ArrayList<>();
        double[] r = C.a(7_000_000, 0, 0);
        double[] v = C.a(0, 7546, 0);
        out.add(flight("orbital-rate", C.EARTH_BODY, 5000, 50_000, 3400, 0, r, v, 15_000, D29,
            burn(30 * C.S + 1, 630 * C.S + 3, 0.5, unit(0, 1, 0), new Vector3(0, 0, 1.08e-3)),
            burn(D29 - 1, D29 + 200 * C.S, 1, unit(0.6, 0.8, 0), new Vector3(0, 0, 1.08e-3))));
        out.add(flight("fast-turn", C.EARTH_BODY, 5000, 100_000, 3400, 9, r, v, 15_000, D29,
            burn(10 * C.S, 130 * C.S + 1, 1, unit(0.6, 0.8, 0), new Vector3(0.3, 0.5, 0.7))));
        out.add(flight("10-rad-per-s", C.EARTH_BODY, 5000, 100_000, 3400, 0, r, v, 15_000, C.DAY,
            burn(C.S, 90 * C.S + 1, 1, unit(1, 0, 0), new Vector3(0, 0, 10))));
        out.add(flight("slow-turn-2-days", C.EARTH_BODY, 1000, 0.5, 30_000, 0, r, v, 100, D29,
            burn(100 * C.S, 2 * C.DAY, 1, unit(0, 1, 0), new Vector3(1e-6, 2e-6, 3e-6))));
        out.add(flight("lunar-turning", C.MOON_BODY, 5000, 45_000, 3050, 0, C.a(1_900_000, 0, 0),
            C.a(0, 1606, 0), 8000, D29,
            burn(50 * C.S, 90 * C.S + 7, 1, unit(0, -1, 0.3), new Vector3(0.01, 0, 0.05))));
        out.add(flight("helio-turning", C.SUN_BODY, 10_000, 200, 40_000, 0, C.a(1.0e11, 0, 2e9),
            C.a(0, 36_000, 0), 2000, D29,
            burn(C.DAY, 5 * C.DAY + 7, 1, unit(0, 1, 0), new Vector3(0, 0, 2e-7))));
        return out;
    }

    static List<Flight> dry() {
        List<Flight> out = new ArrayList<>();
        double[] r = C.a(6_771_000, 0, 0);
        double[] v = C.a(0, 6750, 3650);
        out.add(flight("dry-in-open-burn", C.EARTH_BODY, 1000, 20_000, 3000, 0, r, v, 10, 0,
            burn(5 * C.S + 1, Long.MAX_VALUE, 1, unit(0, 0.88, 0.47), NONE)));
        out.add(flight("dry-turning-30-days", C.EARTH_BODY, 1000, 30_000, 3000, 13, r, v, 1234.567, C.DAY,
            burn(100 * C.S, 100 * C.S + C.HOP, 0.7, unit(0, 1, 0), new Vector3(0, 0, 1e-4))));
        out.add(flight("dry-late", C.EARTH_BODY, 1000, 20_000, 3000, 0, r, v, 37.1, 0,
            burn(D29 - 17, D29 + C.DAY, 1, unit(0, -0.88, -0.47), NONE)));
        out.add(flight("dry-long-fall", C.EARTH_BODY, 5000, 20_000, 3000, 3, C.a(3.8e8, 0, 0),
            C.a(0, 1018, 0), 1579.37, 0, burn(100 * C.S + 1, 20 * C.DAY, 1, unit(0, -1, 0), NONE)));
        out.add(flight("dry-lunar", C.MOON_BODY, 5000, 45_000, 3050, 0, C.a(1_838_000, 0, 0),
            C.a(0, 1633, 0), 333.33, 0, burn(10 * C.S, D29, 1, unit(0, 1, 0.3), NONE)));
        out.add(flight("dry-then-burn-is-coast", C.EARTH_BODY, 1000, 20_000, 3000, 0, r, v, 7.7, D29,
            burn(C.S, 100 * C.S, 1, unit(0, 1, 0), NONE), burn(200 * C.S, D29, 1, unit(1, 0, 0), NONE)));
        return out;
    }

    /** Random paths about each body, with several burns. */
    static List<Flight> random() {
        Random g = C.rng("flights");
        List<Flight> out = new ArrayList<>();
        C.Body[] bodies = {C.EARTH_BODY, C.MOON_BODY, C.SUN_BODY};
        for (int i = 0; i < 24; i++) {
            C.Body body = bodies[i % 3];
            double q = body.radius() * (body == C.SUN_BODY ? C.logUniform(g, 50, 500) : C.logUniform(g, 1.1, 8));
            double[] state = C.periapsisState(g, body.mu(), q, g.nextDouble() * 0.7);
            double orbit = Math.sqrt(q * q * q / body.mu());
            double speed = Math.sqrt(body.mu() / q);
            long t = i % 5 == 0 ? 0 : (long) (g.nextDouble() * 1e16);
            long at = t;
            List<Burn> burns = new ArrayList<>();
            double thrustAccel = 0;
            for (int k = 0; k < 3; k++) {
                at += C.logMicros(g, 1000, k == 2 ? C.DAY * 25 : C.DAY);
                long length = C.logMicros(g, 100_000, 3600 * C.S);
                thrustAccel = Math.max(thrustAccel, Math.min(20, 0.1 * speed / (length / 1e6)));
                Vector3 turn = g.nextBoolean() ? NONE : new Vector3(g.nextGaussian(), g.nextGaussian(),
                    g.nextGaussian()).scale(Math.min(1, 1 / orbit) * g.nextDouble());
                burns.add(burn(at, at + length, 0.1 + 0.9 * g.nextDouble(),
                    unit(g.nextGaussian(), g.nextGaussian(), g.nextGaussian()), turn));
                at += length;
            }
            out.add(flight("random-" + i, body, 5000, 5000 * thrustAccel, 1e4, t, C.pos(state), C.vel(state),
                4000, D29, burns.toArray(Burn[]::new)));
        }
        return out;
    }

    static Smooth.Path smooth(Flight f, FlightPath path) {
        return t -> {
            if (t < f.anchor().time() || t > f.end()) {
                return null;
            }
            if (path.at(t) instanceof FlightResult.Success s) {
                double[] out = new double[7];
                System.arraycopy(C.six(s.state().state()), 0, out, 0, 6);
                out[6] = s.state().propellant();
                return out;
            }
            return null;
        };
    }
}
