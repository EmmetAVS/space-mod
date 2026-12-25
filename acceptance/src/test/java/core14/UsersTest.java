package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightFailure;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance criterion 4 for {@code core}: R4 and R5 on {@code KeplerCoast} and {@code FlightPath}. */
@Timeout(1200)
class UsersTest {
    private static final long S = 1_000_000L;
    private static final double EARTH = Paths.mu(1);

    /** Every bit of a state. {@code StateVector.equals} compares doubles as {@code Double.equals} does. */
    private static List<Object> bits(AstroState s, boolean guaranteed) {
        return Paths.bits(new CoastResult.Success(s, guaranteed));
    }

    static void assertKepler(CoastResult rule, TrajectoryResult got, boolean lost, String where) {
        if (rule instanceof CoastResult.Failure f) {
            String reason = assertInstanceOf(TrajectoryResult.Failure.class, got, where).reason();
            assertTrue(reason.contains(f.reason().name()), reason + ": " + where);
            return;
        }
        var expected = (CoastResult.Success) rule;
        var s = assertInstanceOf(TrajectoryResult.Success.class, got, where);
        assertEquals(bits(expected.state(), !lost && expected.accuracyGuaranteed()),
            bits(s.state(), s.accuracyGuaranteed()), where);
        assertTrue(s.propellant().isEmpty(), where);
    }

    @ParameterizedTest
    @EnumSource(Paths.Family.class)
    void keplerCoastIsTheCoast(Paths.Family family) {
        long compared = IntStream.range(0, Paths.count(3000)).parallel().mapToLong(i -> {
            Random g = Paths.rng("kepler coast " + family, i);
            int body = i % 3;
            Orbit o = Paths.draw(g, body, family);
            if (o == null) {
                return 0;
            }
            long from = g.nextBoolean() ? 0 : (long) (g.nextDouble() * (1L << 61));
            AstroState anchor = Paths.anchor(Paths.BODIES[body], from, o.s);
            Coast rule = Coast.of(anchor, o.mu);
            boolean lost = i % 7 == 0;
            var coast = new KeplerCoast(Paths.CATALOG, anchor, lost);
            assertEquals(anchor, coast.anchor());
            assertEquals(from, coast.start());
            for (int k = 0; k < 16; k++) {
                long t = switch (k) {
                    case 0 -> from;
                    case 1 -> from + 1;
                    case 2 -> from + Paths.HOP + g.nextInt(3) - 1;
                    case 3 -> Long.MAX_VALUE;
                    default -> from + Math.abs(Paths.elapsed(g, o));
                };
                assertKepler(rule.at(t), coast.at(t), lost, Paths.describe(o) + " from " + from + " at " + t);
            }
            return 16;
        }).sum();
        assertTrue(compared > Paths.count(8000), "suite defect: " + compared);
    }

    /** Coasts that are not supported, or that fail, agree as well. */
    @Test
    void keplerCoastOutsideTheSupportedCoast() {
        double[][] states = {{7e6, 0, 0, 0, 0, 0}, {7e6, 0, 0, -1500, 0, 0}, {7e6, 0, 0, -100, 0.001, 0},
            {7e6, 0, 0, 0, 40_000, 0}, {1000, 0, 0, 0, 6e5, 0}, {1.6e13, 0, 0, 10, 10, 0}, {0, 0, 0, 1, 1, 1},
            {3.844e8, 0, 0, -3, 1e-7, 0}};
        for (double[] s : states) {
            AstroState anchor = Paths.anchor(BodyCatalog.EARTH, 12, s);
            Coast rule = Coast.of(anchor, EARTH);
            var coast = new KeplerCoast(Paths.CATALOG, anchor, false);
            for (long t : new long[] {12, 13, S, 1000 * S, Paths.DAY, Paths.HOP + 13, Paths.YEAR, Paths.LIMIT, Long.MAX_VALUE}) {
                assertKepler(rule.at(t), coast.at(t), false, List.of(s[0], s[3], s[4]) + " at " + t);
            }
        }
    }

    /** R4: ticks, one step, any order and any number of threads give the same bits. */
    @Test
    void oneStepManyStepsAnyOrderAndThreads() {
        Random g = Paths.rng("steps", 0);
        for (int i = 0; i < 21; i++) {
            Orbit o = null;
            while (o == null) {
                o = Paths.draw(g, i % 3, Paths.Family.values()[i % 7]);
            }
            AstroState anchor = Paths.anchor(Paths.BODIES[i % 3], 7, o.s);
            var ticked = new KeplerCoast(Paths.CATALOG, anchor, false);
            long end = 7 + (i % 2 == 0 ? 1000 * Paths.YEAR : 90 * Paths.DAY);
            long step = (end - 7) / 5000 + 1;
            List<Long> times = new ArrayList<>();
            List<List<Object>> seen = new ArrayList<>();
            for (long t = 7; t <= end; t += step) {
                times.add(t);
                seen.add(result(ticked.at(t)));
            }
            for (int k = 0; k < 200; k++) {
                int at = g.nextInt(times.size());
                assertEquals(seen.get(at), result(new KeplerCoast(Paths.CATALOG, anchor, false).at(times.get(at))));
            }
            List<Integer> order = new ArrayList<>(IntStream.range(0, times.size()).boxed().toList());
            Collections.shuffle(order, g);
            List<List<Object>> parallel = order.parallelStream().map(k -> result(ticked.at(times.get(k)))).toList();
            for (int k = 0; k < order.size(); k++) {
                assertEquals(seen.get(order.get(k)), parallel.get(k));
            }
        }
    }

    private static List<Object> result(TrajectoryResult r) {
        return r instanceof TrajectoryResult.Success s ? bits(s.state(), s.accuracyGuaranteed())
            : List.of(((TrajectoryResult.Failure) r).reason());
    }

    // Powered flight

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static FlightState start(long t, double[] s, double propellant) {
        return new FlightState(t, new StateVector(v(s[0], s[1], s[2]), v(s[3], s[4], s[5])), propellant);
    }

    private record Plan(String name, double mu, Propulsion engine, FlightState anchor, List<Burn> burns) {
        FlightPath path() {
            return new FlightPath(mu, engine, anchor, burns);
        }
    }

    /** Coasts of 40 days to 100,000 years before, between and after burns, all inside CORE-06's range. */
    private static List<Plan> plans() {
        List<Plan> out = new ArrayList<>();
        double[][] low = {{7e6, 1e5, -3e4, 20, 7560, 300}, {-3e6, 4e6, 1.2e7, 2000.5, -1500.25, 750.125}};
        var engine = new Propulsion(1000, 5000, 3000);
        long[] gaps = {40 * Paths.DAY + 1, Paths.YEAR + 12_345, 1000 * Paths.YEAR + 7, 100_000 * Paths.YEAR + 1};
        for (int i = 0; i < 2; i++) {
            for (long gap : gaps) {
                long a = 3 + gap;
                long b = a + 60 * S + 1;
                long c = b + gap / 4 + 40 * Paths.DAY;
                out.add(new Plan("Earth " + i + " gap " + gap, EARTH, engine, start(3, low[i], 500),
                    List.of(new Burn(a, b, 0.6, v(0.6, 0.8, 0), v(0, 0, 0.001)),
                        new Burn(c, c + 30 * S, 1, v(0, 0, 1), v(0, 0, 0)))));
            }
        }
        out.add(new Plan("Sun", Paths.mu(0), engine, start(0, new double[] {1.5e11, 0, 1e9, 100, 29_700, 5}, 300),
            List.of(new Burn(900 * Paths.YEAR, 900 * Paths.YEAR + 40 * S, 1, v(0, 1, 0), v(0, 0, 0)))));
        out.add(new Plan("Moon", Paths.mu(2), engine, start(0, new double[] {2.5e6, 0, 0, 0, 1500, 20}, 300),
            List.of(new Burn(50 * Paths.DAY, 50 * Paths.DAY + 40 * S, 0.5, v(0, 1, 0), v(0, 0, 0)))));
        return out;
    }

    @Test
    void flightPathCoastsAreTheCoast() {
        Random g = Paths.rng("flight path", 0);
        for (Plan p : plans()) {
            FlightPath path = p.path();
            List<Long> starts = new ArrayList<>(List.of(p.anchor.time()));
            List<Long> ends = new ArrayList<>();
            for (Burn b : p.burns) {
                ends.add(b.start());
                starts.add(b.end());
            }
            ends.add(p.anchor.time() + Paths.LIMIT);
            for (int i = 0; i < starts.size(); i++) {
                long from = starts.get(i);
                var at = assertInstanceOf(FlightResult.Success.class, path.at(from), p.name).state();
                Coast rule = Coast.of(new AstroState("spacemod:body", from, at.state()), p.mu);
                double[] s = Paths.six(at.state());
                Orbit orbit = new Orbit(s, p.mu);
                assertEquals(1, orbit.supported(1e-9), "suite defect: " + p.name);
                var bad = new Checks.Failures();
                for (int k = 0; k < 60; k++) {
                    long span = ends.get(i) - from;
                    long t = k == 0 ? ends.get(i) : k == 1 ? from + 1 : k == 2 ? from + Math.min(span, Paths.HOP + 1)
                        : from + 1 + (long) ((span - 1) * g.nextDouble());
                    String where = p.name + ", coast " + i + ", at " + t;
                    var expected = assertInstanceOf(CoastResult.Success.class, rule.at(t), where);
                    var got = assertInstanceOf(FlightResult.Success.class, path.at(t), where);
                    assertEquals(bits(expected.state(), true),
                        bits(new AstroState("spacemod:body", t, got.state().state()), got.accuracyGuaranteed()), where);
                    assertEquals(at.propellant(), got.state().propellant(), where);
                    Checks.supported(orbit, from, t, new CoastResult.Success(
                        new AstroState("spacemod:body", t, got.state().state()), got.accuracyGuaranteed()), bad);
                }
                bad.check("R2 on " + p.name);
            }
        }
    }

    /** CORE-06 R5: history, other instances and threads change no bit, also years apart. */
    @Test
    void flightPathHistoryDoesNotMatter() {
        Random g = Paths.rng("flight history", 0);
        for (Plan p : plans()) {
            FlightPath shared = p.path();
            long last = p.burns.get(p.burns.size() - 1).end();
            long[] times = LongStream.range(0, 300).map(k -> k % 3 == 0 ? last + (long) (g.nextDouble() * (Paths.LIMIT - last))
                : p.anchor.time() + (long) (g.nextDouble() * (last + 40 * S - p.anchor.time()))).toArray();
            List<FlightResult> fresh = LongStream.of(times).mapToObj(t -> p.path().at(t)).toList();
            for (int k = times.length - 1; k >= 0; k--) {
                assertEquals(fresh.get(k), shared.at(times[k]), p.name);
            }
            List<FlightResult> parallel = LongStream.of(times).parallel().mapToObj(shared::at).toList();
            assertEquals(fresh, parallel, p.name);
        }
    }

    /** The reason of a coast that fails years from its start, and the flag of one that is not supported. */
    @Test
    void flightPathFailuresAndFlags() {
        var engine = new Propulsion(1000, 5000, 3000);
        double[] falling = {3.844e8, 0, 0, -3, 1e-7, 0};
        FlightPath fails = new FlightPath(EARTH, engine, start(5, falling, 10), List.of());
        Coast rule = Coast.of(Paths.anchor("spacemod:body", 5, falling), EARTH);
        for (long t : new long[] {5 + S, 5 + 40 * Paths.DAY, Paths.YEAR, Paths.LIMIT}) {
            if (rule.at(t) instanceof CoastResult.Failure f) {
                var got = assertInstanceOf(FlightResult.Failure.class, fails.at(t));
                assertEquals(FlightFailure.COAST_FAILED, got.reason());
                assertTrue(got.message().contains(f.reason().name()), got.message());
            } else {
                assertInstanceOf(FlightResult.Success.class, fails.at(t));
            }
        }
        assertInstanceOf(FlightResult.Failure.class, fails.at(Paths.YEAR), "suite defect");
        // e = 11: not a supported coast, at any length.
        FlightPath fast = new FlightPath(EARTH, engine, start(0, new double[] {7e6, 0, 0, 0, 26_200, 0}, 10), List.of());
        for (long t : new long[] {S, 40 * Paths.DAY, 1000 * Paths.YEAR}) {
            assertEquals(false, ((FlightResult.Success) fast.at(t)).accuracyGuaranteed(), "at " + t);
        }
    }

    /**
     * The coast after the tank runs dry inside a burn. The state at exhaustion is not visible, only
     * its value rounded at the next microsecond; the difference changes the period by a few parts in
     * 1e16, which grows with time. So one time scale factor within 1e-13 of 1 is fitted at the
     * clock limit, and every other instant must then meet R2.
     */
    @Test
    void coastAfterTheTankRunsDry() {
        var bad = new Checks.Failures();
        var worst = new Checks.Worst();
        double[][] states = {{7e6, 1e5, -3e4, 20, 7560, 300}, {-3e6, 4e6, 1.2e7, 2000.5, -1500.25, 750.125},
            {4.2e7, 0, 0, 0, 3074, 10}, {9e6, 0, 0, 0, 9_000, 10}};
        for (int i = 0; i < states.length; i++) {
            // 100 kg at 5/3 kg/s: dry after a minute of a burn that goes on for a thousand years.
            FlightPath path = new FlightPath(EARTH, new Propulsion(1000, 5000, 3000), start(11, states[i], 100),
                List.of(new Burn(11 + 7 * S, 1000 * Paths.YEAR, 1, v(0.6, 0.8, 0), v(0, 0, 0.0001))));
            long dry = path.propellantExhaustedAt().orElseThrow();
            double[] s = Paths.six(((FlightResult.Success) path.at(dry)).state().state());
            Orbit o = new Orbit(s, EARTH);
            assertTrue(o.period != null, "suite defect: not closed");
            // The coast ends with the burn, which here is where the last instants are.
            long span = 1000 * Paths.YEAR - dry;
            Big factor = Big.ONE;
            for (int k = 0; k < 4; k++) {
                Big elapsed = Orbit.seconds(BigInteger.valueOf(span));
                Orbit.State exact = o.after(elapsed.mul(factor));
                double[] x = Paths.six(((FlightResult.Success) path.at(dry + span)).state().state());
                Big along = Big.ZERO;
                for (int j = 0; j < 3; j++) {
                    along = along.add(Big.of(x[j]).sub(exact.r()[j]).mul(exact.v()[j]));
                }
                factor = factor.add(along.div(Orbit.dot(exact.v(), exact.v())).div(elapsed));
            }
            double off = factor.sub(Big.ONE).abs().value();
            assertTrue(off < 1e-13, "R2 after exhaustion: the period is off by a relative " + off);
            Random g = Paths.rng("dry", i);
            double[] a = null;
            double[] b = null;
            for (int k = 0; k < 2000; k++) {
                long elapsed = 1 + (long) (k % 2 == 0 ? g.nextDouble() * (span - 1) : Paths.log(g, 1, span - 1));
                var got = assertInstanceOf(FlightResult.Success.class, path.at(dry + elapsed));
                // CORE-06 R7 limits a burn interval to 6 h. Whether that still counts once the tank is dry
                // is ambiguous (R5 against "Other intervals keep their limits"), so beyond it either will do.
                if (dry + elapsed - (11 + 7 * S) < 21_600 * S * 0.99) {
                    assertTrue(got.accuracyGuaranteed(), "R3 after exhaustion, at " + elapsed);
                }
                assertEquals(0.0, got.state().propellant());
                double[] x = Paths.six(got.state().state());
                Orbit.State exact = o.after(Orbit.seconds(BigInteger.valueOf(elapsed)).mul(factor));
                // 1e-13 of the distance for the elements that differ without growing.
                double limit = o.positionLimit(exact) + 1e-13 * exact.distance().value();
                double limitV = o.velocityLimit(exact) + 1e-13 * Orbit.norm(exact.v()).value();
                var m = new Checks.Measure(Orbit.error(exact.r(), x, 0) / limit, Orbit.error(exact.v(), x, 3) / limitV,
                    "orbit " + i + ", " + elapsed + " us after exhaustion");
                worst.add(m);
                if (!(m.worst() <= 1)) {
                    bad.add("R2 " + m.worst() + " of the limit: " + m.text());
                }
                if (k % 10 == 0 && elapsed > 1) {       // S1
                    a = Paths.six(((FlightResult.Success) path.at(dry + elapsed - 1)).state().state());
                    b = Paths.six(((FlightResult.Success) path.at(dry + elapsed + 1)).state().state());
                    double sum = 0;
                    for (int j = 0; j < 3; j++) {
                        double d = (b[j] - x[j]) - (x[j] - a[j]);
                        sum += d * d;
                    }
                    if (Math.sqrt(sum) > SmoothnessTest.K_EPS * SmoothnessTest.norm(x[0], x[1], x[2])) {
                        bad.add("S1 " + Math.sqrt(sum) + " m: " + m.text());
                    }
                }
            }
        }
        Checks.report("exhaustion.txt", "coast after exhaustion, " + worst.count + " states: position " + worst.position
            + ", velocity " + worst.velocity + " of the limit; " + worst.where);
        bad.check("the coast after exhaustion");
    }

    /**
     * R4, third bullet: an arc that starts in one body's frame from a state converted from another's
     * is measured from its own saved state, at whatever universe time it starts.
     */
    @Test
    void arcsThatStartAtAChangeOfBody() {
        BodyTree tree = BodyTree.of(Paths.CATALOG);
        var bad = new Checks.Failures();
        int arcs = 0;
        Random g = Paths.rng("change of body", 0);
        for (int i = 0; i < 400; i++) {
            long when = i % 5 == 0 ? Paths.LIMIT / 2 : (long) (g.nextDouble() * 1000 * Paths.YEAR);
            boolean toMoon = i % 2 == 0;
            String to = toMoon ? BodyCatalog.MOON : BodyCatalog.SUN;
            AstroState converted;
            if (toMoon) {
                // Passing the Moon at 2 to 60 Moon radii, on a path about the Earth.
                StateVector moon = Paths.CATALOG.state(BodyCatalog.MOON, when);
                double[] u = Paths.unit(g);
                double[] w = Paths.unit(g);
                double r = Paths.radius(2) * Paths.log(g, 2, 60);
                double speed = Math.sqrt(2 * Paths.mu(2) / r) * (0.3 + g.nextDouble());
                Vector3 p = moon.position().plus(v(u[0] * r, u[1] * r, u[2] * r));
                Vector3 q = moon.velocity().plus(v(w[0] * speed, w[1] * speed, w[2] * speed));
                converted = BodyFrames.convert(tree, new AstroState(BodyCatalog.EARTH, when, new StateVector(p, q)), to);
            } else {
                double[] s = Paths.state(g, EARTH, 9e8, 8e6, -0.1 * g.nextDouble() - 0.01, 1);
                converted = BodyFrames.convert(tree, Paths.anchor(BodyCatalog.EARTH, when, s), to);
            }
            double mu = Paths.mu(toMoon ? 2 : 0);
            double[] s = Paths.six(converted.state());
            Orbit o = new Orbit(s, mu);
            if (o.supported(1e-9) != 1) {
                continue;
            }
            arcs++;
            var coast = new KeplerCoast(Paths.CATALOG, converted, false);
            Coast rule = Coast.of(converted, mu);
            for (int k = 0; k < 10; k++) {
                long t = when + Math.min(Long.MAX_VALUE - when, Math.abs(Paths.elapsed(g, o)));
                assertKepler(rule.at(t), coast.at(t), false, "arc about " + to);
                Checks.supported(o, when, t, rule.at(t), bad);
            }
        }
        bad.check("arcs that start at a change of body");
        assertTrue(arcs > 200, "suite defect: " + arcs);
    }
}
