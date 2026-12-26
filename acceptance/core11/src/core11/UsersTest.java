package core11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightFailure;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** R5.2 (FlightPath), CORE-06's R5 equalities, and R5.3 (BodyCatalog). */
class UsersTest {
    private static List<Flights.Flight> flights() {
        List<Flights.Flight> out = new ArrayList<>(Flights.fixed());
        out.addAll(Flights.turning());
        out.addAll(Flights.dry());
        out.addAll(Flights.random());
        return out;
    }

    @Test
    void coastIntervalsAreTheCoast() {
        Random g = C.rng("r52");
        C.Failures bad = new C.Failures();
        int checked = 0;
        for (Flights.Flight f : flights()) {
            FlightPath path = f.path();
            List<Long> bounds = f.boundaries();
            for (int i = 0; i + 1 < bounds.size(); i++) {
                long b = bounds.get(i);
                long e = bounds.get(i + 1);
                if (!(path.at(b) instanceof FlightResult.Success from)) {
                    continue;
                }
                if (f.burnAt(b) != null && from.state().propellant() != 0) {
                    continue;
                }
                List<Long> times = new ArrayList<>(List.of(b + 1, b + 3, b + 999_999, b + 50_000, e, e - 1,
                    b + (e - b) / 2));
                for (int k = 0; k < 40; k++) {
                    times.add(b + C.logMicros(g, 1, e - b));
                    times.add(b + 1 + (long) (g.nextDouble() * (e - b - 1)));
                }
                // R5.2 as replaced by CORE-14 R5.
                Coast coast = Coast.of(new AstroState("spacemod:any", b, from.state().state()), f.body().mu());
                for (long t : times) {
                    if (t <= b || t > e) {
                        continue;
                    }
                    checked++;
                    var want = coast.at(t);
                    FlightResult got = path.at(t);
                    if (want instanceof CoastResult.Success w) {
                        if (!(got instanceof FlightResult.Success s) || !s.state().state().equals(w.state().state())
                                || s.state().time() != t || s.state().propellant() != from.state().propellant()) {
                            bad.add(f.describe() + " b=" + b + " t=" + t + " expected " + w.state() + " got " + got);
                        }
                    } else {
                        String reason = ((CoastResult.Failure) want).reason().name();
                        if (!(got instanceof FlightResult.Failure x && x.reason() == FlightFailure.COAST_FAILED
                                && x.message().contains(reason))) {
                            bad.add(f.describe() + " t=" + t + " expected COAST_FAILED " + reason + " got " + got);
                        }
                    }
                }
            }
        }
        assertTrue(checked > 3000, "suite defect: " + checked);
        bad.check("R5.2");
    }

    @Test
    void coastFailuresNameTheReason() {
        var propulsion = new spacemod.flight.Propulsion(1000, 1000, 3000);
        for (double[] v : new double[][] {{0, 0, 0}, {1500, 0, 0}, {-8000, 0.5, 0}}) {
            var path = new FlightPath(C.EARTH, propulsion,
                new FlightState(9, C.state(C.a(7e6, 0, 0), v), 500), List.of());
            for (long dt : new long[] {1, 50_000, 2000 * C.S + 1, 1234567}) {
                var want = Coast.of(new AstroState("spacemod:any", 9, C.state(C.a(7e6, 0, 0), v)), C.EARTH).at(9 + dt);
                FlightResult got = path.at(9 + dt);
                if (want instanceof CoastResult.Failure w) {
                    var x = (FlightResult.Failure) got;
                    assertEquals(FlightFailure.COAST_FAILED, x.reason());
                    assertTrue(x.message().contains(w.reason().name()), x.message());
                } else {
                    assertEquals(((CoastResult.Success) want).state().state(),
                        ((FlightResult.Success) got).state().state());
                }
            }
        }
    }

    private static String bits(FlightResult r) {
        if (r instanceof FlightResult.Failure f) {
            return f.reason().name();
        }
        var s = (FlightResult.Success) r;
        return s.state() + " " + s.thrusting();
    }

    /** CORE-06 R5: query history, the future, and re-anchoring at a boundary do not matter. */
    @Test
    void coreSixEqualities() {
        Random g = C.rng("r5-equalities");
        C.Failures bad = new C.Failures();
        for (Flights.Flight f : flights()) {
            FlightPath path = f.path();
            List<Long> bounds = f.boundaries();
            long t0 = f.anchor().time();
            List<Long> times = new ArrayList<>(bounds);
            for (int k = 0; k < 40; k++) {
                times.add(t0 + (long) (g.nextDouble() * (f.end() - t0)));
                times.add(bounds.get(g.nextInt(bounds.size())) + C.logMicros(g, 1, 100 * C.S));
            }
            times.removeIf(t -> t > f.end());
            java.util.Collections.shuffle(times, g);
            FlightPath fresh = f.path();
            for (long t : times) {
                String a = bits(path.at(t));
                if (!a.equals(bits(f.path().at(t))) || !a.equals(bits(fresh.at(t)))) {
                    bad.add("history: " + f.describe() + " t=" + t);
                }
                // The future does not matter.
                List<Burn> cut = new ArrayList<>();
                for (Burn b : f.burns()) {
                    if (b.start() < t) {
                        cut.add(new Burn(b.start(), Math.min(b.end(), t), b.throttle(), b.direction(),
                            b.angularVelocity()));
                    }
                }
                var truncated = new FlightPath(f.body().mu(), f.propulsion(), f.anchor(), cut);
                String c = bits(truncated.at(t));
                if (!a.substring(0, a.lastIndexOf(' ') + 1).equals(c.substring(0, c.lastIndexOf(' ') + 1))) {
                    bad.add("future: " + f.describe() + " t=" + t + " " + a + " vs " + c);
                }
            }
            for (long b : bounds) {
                if (b >= f.end() || !(path.at(b) instanceof FlightResult.Success s)) {
                    continue;
                }
                List<Burn> rest = f.burns().stream().filter(x -> x.start() >= b).toList();
                var again = new FlightPath(f.body().mu(), f.propulsion(), s.state(), rest);
                for (long t : times) {
                    if (t >= b && !bits(path.at(t)).equals(bits(again.at(t)))) {
                        bad.add("re-anchor at " + b + ": " + f.describe() + " t=" + t);
                    }
                }
            }
        }
        bad.check("CORE-06 R5");
    }

    @Test
    void bodiesAreExactPropagationFromTheEpoch() {
        var catalog = new BodyCatalog();
        Random g = C.rng("r53");
        C.Failures bad = new C.Failures();
        for (String id : new String[] {BodyCatalog.MOON, BodyCatalog.EARTH}) {
            Body body = catalog.body(id);
            double mu = catalog.body(body.parentId()).mu();
            StateVector anchor = catalog.state(id, BodyCatalog.EPOCH_UT);
            List<Long> times = new ArrayList<>(List.of(0L, 1L, -1L, C.HOP, C.HOP + 1, (1L << 53) - 1, (1L << 53) + 1,
                1L << 62, Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE - 1));
            for (int i = 0; i < 20_000; i++) {
                times.add(C.logMicros(g, 1, Long.MAX_VALUE) * (i % 5 == 0 ? -1 : 1));
                times.add((long) (g.nextDouble() * 9.2e18));
            }
            for (long t : times) {
                var want = ExactPropagation.propagate(anchor, mu, t - BodyCatalog.EPOCH_UT);
                if (!(want instanceof PropagationResult.Success w)) {
                    bad.add(id + " t=" + t + " propagation failed: " + want);
                    continue;
                }
                StateVector got = catalog.state(id, t);
                if (!got.equals(w.state()) || !new BodyCatalog().state(id, t).equals(got)) {
                    bad.add(id + " t=" + t + " expected " + w.state() + " got " + got);
                }
            }
        }
        bad.check("R5.3");
    }

    /** The bodies' states at whole hops from the epoch are what they were (R2.1 with R4). */
    @Test
    void bodiesAtExactDurationsAreUnchanged() {
        var catalog = new BodyCatalog();
        var earlier = new core11.earlier.KeplerPropagator();
        C.Failures bad = new C.Failures();
        for (String id : new String[] {BodyCatalog.MOON, BodyCatalog.EARTH}) {
            double mu = catalog.body(catalog.body(id).parentId()).mu();
            double[] a = C.six(catalog.state(id, 0));
            var anchor = new core11.earlier.StateVector(new core11.earlier.Vector3(a[0], a[1], a[2]),
                new core11.earlier.Vector3(a[3], a[4], a[5]));
            for (long k = 1; k <= 2000; k++) {
                long t = k * C.HOP;
                var w = (core11.earlier.PropagationResult.Success) earlier.propagate(anchor, mu, t / 1e6);
                if (!catalog.state(id, t).toString().equals(w.state().toString())) {
                    bad.add(id + " t=" + t);
                }
            }
        }
        bad.check("bodies at whole hops");
    }
}
