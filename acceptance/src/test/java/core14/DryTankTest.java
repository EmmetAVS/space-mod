package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.flight.Burn;
import spacemod.flight.FlightFailure;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * R5 and the replaced statements of CORE-06 R4, R6 and R7 (CR-1): after the tank runs dry inside a
 * burn interval, the rest of the interval is a coast interval that starts at {@code T =
 * propellantExhaustedAt()} from the state {@code at(T)} returns, and the burn interval's conditions
 * apply up to exhaustion only.
 *
 * <p>CORE-06 R6 up to 6 h after the start of the interval stays in CORE-06's suite.
 */
@Timeout(1200)
class DryTankTest {
    private static final long S = 1_000_000L;
    private static final long HOUR = 3600 * S;
    private static final long SIX_HOURS = 6 * HOUR;
    private static final double EARTH = Paths.mu(1);
    private static final Vector3 NONE = v(0, 0, 0);
    /** 5/3 kg/s at full throttle. */
    private static final Propulsion ENGINE = new Propulsion(1000, 5000, 3000);
    /** 1/30 g/s at full throttle, so that a tank of grams lasts hours. */
    private static final Propulsion GENTLE = new Propulsion(1000, 1, 30_000);
    private static final double[] LOW = {7e6, 1e5, -3e4, 20, 7560, 300};
    private static final double[] CIRCULAR = {7e6, 0, 0, 0, 7546, 0};

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static FlightState start(long t, double[] s, double propellant) {
        return new FlightState(t, new StateVector(v(s[0], s[1], s[2]), v(s[3], s[4], s[5])), propellant);
    }

    private static Burn burn(long from, long to, Vector3 direction) {
        return new Burn(from, to, 1, direction, NONE);
    }

    private record Plan(String name, double mu, Propulsion engine, FlightState anchor, List<Burn> burns) {
        FlightPath path() {
            return new FlightPath(mu, engine, anchor, burns);
        }

        /** The burn during which the tank runs dry. */
        Burn dryBurn(long dry) {
            return burns.stream().filter(b -> b.start() < dry && dry <= b.end()).findFirst()
                .orElseThrow(() -> new AssertionError("suite defect: not dry inside a burn: " + name));
        }

        /** T, then every later boundary, then the clock limit: the ends of the arcs that follow. */
        List<Long> arcs(long dry) {
            TreeSet<Long> out = new TreeSet<>(List.of(dry, anchor.time() + Paths.LIMIT));
            for (Burn b : burns) {
                for (long x : new long[] {b.start(), b.end()}) {
                    if (x > dry && x < anchor.time() + Paths.LIMIT) {
                        out.add(x);
                    }
                }
            }
            return new ArrayList<>(out);
        }
    }

    private static FlightResult.Success ok(FlightPath path, long t, String where) {
        return assertInstanceOf(FlightResult.Success.class, path.at(t), where + " at " + t);
    }

    private static Coast from(double mu, FlightState s) {
        return Coast.of(new AstroState("spacemod:body", s.time(), s.state()), mu);
    }

    private static List<Object> bits(long t, StateVector s, boolean guaranteed) {
        return Paths.bits(new CoastResult.Success(new AstroState("spacemod:body", t, s), guaranteed));
    }

    /**
     * One instant of an arc with gravity: the state or failure of {@code Coast} from the state at its
     * start, no thrust, no propellant, and the given flag.
     */
    private static void assertArc(Coast rule, FlightResult got, long t, boolean guaranteed, String where) {
        String at = where + " at " + t;
        CoastResult expected = rule.at(t);
        if (expected instanceof CoastResult.Failure f) {
            var failure = assertInstanceOf(FlightResult.Failure.class, got, at);
            assertEquals(FlightFailure.COAST_FAILED, failure.reason(), at);
            assertTrue(failure.message().contains(f.reason().name()), failure.message() + ": " + at);
            return;
        }
        var s = assertInstanceOf(FlightResult.Success.class, got, at);
        assertEquals(bits(t, ((CoastResult.Success) expected).state().state(), guaranteed),
            bits(s.state().time(), s.state().state(), s.accuracyGuaranteed()), "R5 after exhaustion, " + at);
        assertEquals(0.0, s.state().propellant(), at);
        assertFalse(s.thrusting(), at);
    }

    /** Instants of (from, to]: the ends, the marks that fall inside, and random ones. */
    private static long[] instants(Random g, long from, long to, long... marks) {
        List<Long> out = new ArrayList<>(List.of(from + 1, to));
        for (long t : new long[] {from + 2, from + S, from + SIX_HOURS, from + Paths.DAY, from + Paths.HOP + 1,
            from + Paths.YEAR, from + 1000 * Paths.YEAR}) {
            out.add(t);
        }
        for (long t : marks) {
            out.add(t);
        }
        for (int k = 0; k < 150; k++) {
            out.add(k % 2 == 0 ? from + 1 + (long) (g.nextDouble() * (to - from - 1))
                : from + (long) Paths.log(g, 1, to - from));
        }
        return out.stream().mapToLong(Long::longValue).filter(t -> t > from && t <= to).toArray();
    }

    /** Coasts after exhaustion with gravity, all of them supported and reached inside the range. */
    private static List<Plan> drained() {
        List<Plan> out = new ArrayList<>();
        double[][] states = {LOW, {-3e6, 4e6, 1.2e7, 2000.5, -1500.25, 750.125}, {4.2e7, 0, 0, 0, 3074, 10},
            {9e6, 0, 0, 0, 9_000, 10}};
        long b = 11 + 7 * S;
        long[] ends = {1000 * Paths.YEAR, Long.MAX_VALUE, b + 20 * HOUR};
        for (int i = 0; i < states.length; i++) {
            // Dry after a minute of a burn that goes on for hours, centuries or for ever.
            for (long end : ends) {
                out.add(new Plan("Earth " + i + " burn to " + end, EARTH, ENGINE, start(11, states[i], 100),
                    List.of(new Burn(b, end, 1, v(0.6, 0.8, 0), v(0, 0, 0.0001)))));
            }
        }
        out.add(new Plan("Sun", Paths.mu(0), ENGINE, start(0, new double[] {1.5e11, 0, 1e9, 100, 29_700, 5}, 100),
            List.of(burn(900 * Paths.YEAR + 3, 1900 * Paths.YEAR, v(0, 1, 0)))));
        out.add(new Plan("Moon", Paths.mu(2), ENGINE, start(0, new double[] {2.5e6, 0, 0, 0, 1500, 20}, 100),
            List.of(burn(50 * Paths.DAY, 90 * Paths.DAY, v(0, 1, 0)))));
        // Dry in the second burn, years from the anchor; a later burn on the empty tank is a coast.
        long first = 40 * Paths.DAY + 1;
        long second = 3 * Paths.YEAR + 7;
        out.add(new Plan("two burns and a dry one", EARTH, ENGINE, start(3, LOW, 200),
            List.of(burn(first, first + 60 * S, v(0, 0, 1)),
                burn(second, second + 2 * Paths.DAY, v(0.6, 0.8, 0)),
                burn(second + Paths.YEAR + 9, second + 2 * Paths.YEAR, v(1, 0, 0)))));
        return out;
    }

    @Test
    void theCoastAfterTheTankRunsDryIsTheCoastFromThatState() {
        var bad = new Checks.Failures();
        var worst = new Checks.Worst();
        Random g = Paths.rng("dry arcs", 0);
        for (Plan p : drained()) {
            FlightPath path = p.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            Burn during = p.dryBurn(dry);
            var atDry = ok(path, dry, p.name);
            assertEquals(0.0, atDry.state().propellant(), p.name);
            assertFalse(atDry.thrusting(), p.name);
            assertTrue(atDry.accuracyGuaranteed(), p.name);
            assertTrue(ok(path, dry - 1, p.name).state().propellant() > 0, p.name);
            List<Long> arcs = p.arcs(dry);
            for (int i = 0; i + 1 < arcs.size(); i++) {
                long from = arcs.get(i);
                long to = arcs.get(i + 1);
                FlightState s = ok(path, from, p.name).state();
                Coast rule = from(p.mu, s);
                Orbit o = new Orbit(Paths.six(s.state()), p.mu);
                assertEquals(1, o.supported(1e-9), "suite defect: not a supported coast: " + p.name);
                for (long t : instants(g, from, to, during.start() + SIX_HOURS - 1,
                        during.start() + SIX_HOURS, during.start() + SIX_HOURS + 1)) {
                    FlightResult got = path.at(t);
                    String where = p.name + ", arc from " + from;
                    assertArc(rule, got, t, true, where);
                    var success = (FlightResult.Success) got;
                    Checks.Measure m = Checks.supported(o, from, t, new CoastResult.Success(
                        new AstroState("spacemod:body", t, success.state().state()), success.accuracyGuaranteed()), bad);
                    if (m != null) {
                        worst.add(m);
                    }
                    if (from == dry && t > dry + 1 && t < to) {     // S1
                        double[] a = Paths.six(ok(path, t - 1, where).state().state());
                        double[] x = Paths.six(success.state().state());
                        double[] c = Paths.six(ok(path, t + 1, where).state().state());
                        double sum = 0;
                        for (int j = 0; j < 3; j++) {
                            double d = (c[j] - x[j]) - (x[j] - a[j]);
                            sum += d * d;
                        }
                        double r = SmoothnessTest.norm(x[0], x[1], x[2]);
                        // R3 asks S1 of coasts about the three catalog bodies at distances of R / 2 or more.
                        double floor = Paths.radius(p.mu == Paths.mu(0) ? 0 : p.mu == EARTH ? 1 : 2) / 2;
                        if (r >= floor && Math.sqrt(sum) > SmoothnessTest.K_EPS * r) {
                            bad.add("S1 " + Math.sqrt(sum) + " m: " + where + " at " + t);
                        }
                    }
                }
            }
        }
        Checks.report("exhaustion.txt", "coast after exhaustion, " + worst.count + " states: position " + worst.position
            + ", velocity " + worst.velocity + " of the limit, from the state at T; " + worst.where);
        bad.check("the coast after exhaustion");
    }

    // The flag

    private record Flagged(String name, Propulsion engine, double[] s, double propellant, Vector3 direction,
            Vector3 omega, boolean after) {}

    /** The burn starts at {@code B} and lasts 1,000 years; the flag from T on is {@code after}. */
    private static final long B = 5 + 7 * S;

    private static Plan plan(Flagged f) {
        return new Plan(f.name, EARTH, f.engine, start(5, f.s, f.propellant),
            List.of(new Burn(B, 1000 * Paths.YEAR, 1, f.direction, f.omega)));
    }

    @Test
    void theFlagOfABurnIntervalCountsUpToExhaustion() {
        Vector3 up = v(0, 0, 1);
        List<Flagged> cases = List.of(
            new Flagged("dry after a minute", ENGINE, CIRCULAR, 100, up, NONE, true),
            new Flagged("dry after 0.986 of 6 h", GENTLE, CIRCULAR, 21_300.0 / 30_000, up, NONE, true),
            new Flagged("dry 10 s after 6 h", GENTLE, CIRCULAR, 21_610.0 / 30_000, up, NONE, false),
            new Flagged("dry after 7 h", GENTLE, CIRCULAR, 25_200.0 / 30_000, up, NONE, false),
            // |omega| (t - b) <= 1000 rad is a condition of the burn: it ends with the thrust.
            new Flagged("turning, dry after 900 rad", ENGINE, CIRCULAR, 1500, up, v(1, 0, 0), true),
            new Flagged("turning, dry after 1100 rad", ENGINE, CIRCULAR, 1100 * 5.0 / 3, up, v(1, 0, 0), false),
            // Eccentricity about 15 at T: the coast from there is not supported.
            new Flagged("eccentricity above 10 at T", new Propulsion(1000, 100_000, 3000),
                new double[] {7e6, 0, 0, 0, 24_000, 0}, 6389, v(0, 1, 0), NONE, false));
        Random g = Paths.rng("dry flags", 0);
        for (Flagged f : cases) {
            Plan p = plan(f);
            FlightPath path = p.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            assertTrue(dry > B && dry < 1000 * Paths.YEAR, "suite defect: " + f.name);
            long limit = B + SIX_HOURS;
            // Before T the conditions of the burn interval hold as they did.
            for (long t : new long[] {B + 1, B + 30 * S, Math.min(dry - 1, B + SIX_HOURS / 100 * 99)}) {
                // A turning burn leaves its range 1,000 s after it starts.
                if (f.omega.equals(NONE) || t - B <= 900 * S) {
                    assertTrue(ok(path, t, f.name).accuracyGuaranteed(), f.name + " before T at " + t);
                }
            }
            if (dry - 1 > limit) {
                assertFalse(ok(path, limit + 1, f.name).accuracyGuaranteed(), f.name + " after 6 h of thrust");
                assertFalse(ok(path, dry - 1, f.name).accuracyGuaranteed(), f.name + " before T, after 6 h");
            }
            // At T itself an unsupported state may count either way: the coast from it has not begun.
            if (!f.name.startsWith("eccentricity")) {
                assertEquals(f.after, ok(path, dry, f.name).accuracyGuaranteed(), f.name + " at T");
            }
            Coast rule = from(EARTH, ok(path, dry, f.name).state());
            for (long t : instants(g, dry, 1000 * Paths.YEAR, limit - 1, limit, limit + 1)) {
                assertArc(rule, path.at(t), t, f.after, f.name);
            }
            long end = 1000 * Paths.YEAR;
            Coast later = from(EARTH, ok(path, end, f.name).state());
            for (long t : instants(g, end, 5 + Paths.LIMIT)) {
                assertArc(later, path.at(t), t, f.after, f.name + ", after the burn");
            }
        }
    }

    /**
     * CORE-06 R7's limits on distance and time scale "throughout [b, t]" end with the thrust: the coast
     * from T has the conditions of one, which are those of its state at T.
     */
    @Test
    void conditionsAlongTheCoastAreThoseOfItsStartOnly() {
        // Retrograde until dry: a periapsis at about 1.2e6 m, where the time scale is below 100 s.
        Plan deep = new Plan("deep periapsis", EARTH, new Propulsion(1000, 100_000, 3000),
            start(5, CIRCULAR, 2200), List.of(burn(B, 1000 * Paths.YEAR, v(0, -1, 0))));
        // Prograde until dry: an escape that is beyond 1e12 m after some years.
        Plan away = new Plan("escape", EARTH, new Propulsion(1000, 100_000, 3000),
            start(5, CIRCULAR, 9000), List.of(burn(B, 1000 * Paths.YEAR, v(0, 1, 0))));
        Random g = Paths.rng("dry conditions", 0);
        for (Plan p : List.of(deep, away)) {
            FlightPath path = p.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            Coast rule = from(EARTH, ok(path, dry, p.name).state());
            double nearest = Double.MAX_VALUE;
            long when = 0;
            for (long t = dry + S; t < dry + 3 * HOUR; t += S) {
                double[] x = Paths.six(((CoastResult.Success) rule.at(t)).state().state());
                double r = SmoothnessTest.norm(x[0], x[1], x[2]);
                if (r < nearest) {
                    nearest = r;
                    when = t;
                }
            }
            if (p == deep) {
                assertTrue(Math.sqrt(nearest * nearest * nearest / EARTH) < 99, "suite defect: " + nearest);
            }
            double[] far = Paths.six(((CoastResult.Success) rule.at(dry + 100 * Paths.YEAR)).state().state());
            if (p == away) {
                assertTrue(SmoothnessTest.norm(far[0], far[1], far[2]) > 1.1e12, "suite defect: not far");
            }
            for (long t : instants(g, dry, 1000 * Paths.YEAR, when, when + 1, B + SIX_HOURS + 1,
                    dry + 100 * Paths.YEAR)) {
                assertArc(rule, path.at(t), t, true, p.name);
            }
        }
    }

    /** The new arc starts with what is known of the earlier ones. */
    @Test
    void anEarlierIntervalOutsideTheRangeStays() {
        long second = 2 * Paths.DAY;
        // 7 h of thrust without running dry, then 1 g more in a second burn.
        FlightPath path = new Plan("earlier burn too long", EARTH, GENTLE, start(0, CIRCULAR, (25_200.0 + 30) / 30_000),
            List.of(burn(S, S + 25_200 * S, v(0, 0, 1)), burn(second, 3 * Paths.DAY, v(0, 0, 1)))).path();
        long dry = path.propellantExhaustedAt().orElseThrow();
        assertTrue(dry > second && dry < second + 60 * S, "suite defect: " + dry);
        Coast rule = from(EARTH, ok(path, dry, "earlier").state());
        assertFalse(ok(path, dry, "earlier").accuracyGuaranteed());
        for (long t : new long[] {dry + 1, second + HOUR, 3 * Paths.DAY}) {
            assertArc(rule, path.at(t), t, false, "earlier");
        }
        assertFalse(ok(path, 3 * Paths.DAY + Paths.YEAR, "earlier").accuracyGuaranteed());
    }

    @Test
    void theCoastAfterTheTankRunsDryCanFail() {
        // Dropped from rest and pushed inwards, exactly or nearly: no periapsis to speak of.
        for (Vector3 direction : new Vector3[] {v(-1, 0, 0), v(-1, 1e-7, 0)}) {
            Plan p = new Plan("falling " + direction, EARTH, new Propulsion(1000, 30_000, 3000),
                start(0, new double[] {7e6, 0, 0, 0, 0, 0}, 1000), List.of(burn(0, 20_000 * S, direction)));
            FlightPath path = p.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            Coast rule = from(EARTH, ok(path, dry, p.name).state());
            assertTrue(rule.at(20_000 * S) instanceof CoastResult.Failure, "suite defect: " + p.name);
            long good = dry;
            long failed = 20_000 * S;
            while (failed - good > 1) {
                long mid = (good + failed) >>> 1;
                if (rule.at(mid) instanceof CoastResult.Success) {
                    good = mid;
                } else {
                    failed = mid;
                }
            }
            for (long t : new long[] {dry + 1, dry + S, good, failed, failed + 1, 20_000 * S}) {
                if (t > dry && t <= 20_000 * S) {
                    assertArc(rule, path.at(t), t, true, p.name);
                }
            }
            // The boundary at the burn's end has no state, so nothing after it has one.
            var last = assertInstanceOf(FlightResult.Failure.class, path.at(20_000 * S), p.name);
            for (long t : new long[] {20_000 * S + 1, Paths.YEAR, Paths.LIMIT}) {
                assertEquals(last.reason(), assertInstanceOf(FlightResult.Failure.class, path.at(t)).reason());
            }
        }
    }

    // Without gravity

    private static void assertLine(FlightState from, FlightResult got, long t, boolean within, boolean past,
            String where) {
        String at = where + " at " + t;
        var s = assertInstanceOf(FlightResult.Success.class, got, at);
        assertEquals(t, s.state().time(), at);
        assertEquals(0.0, s.state().propellant(), at);
        assertFalse(s.thrusting(), at);
        if (within) {
            assertTrue(s.accuracyGuaranteed(), at);
        }
        if (past) {
            assertFalse(s.accuracyGuaranteed(), "more than 30 days of coast without gravity, " + at);
        }
        double[] a = Paths.six(from.state());
        double[] x = Paths.six(s.state().state());
        BigDecimal dt = BigDecimal.valueOf(t - from.time()).movePointLeft(6);
        double error = 0;
        double end = 0;
        double begin = 0;
        for (int i = 0; i < 3; i++) {
            assertEquals(Double.doubleToLongBits(a[3 + i]), Double.doubleToLongBits(x[3 + i]), "velocity, " + at);
            BigDecimal expected = new BigDecimal(a[i]).add(new BigDecimal(a[3 + i]).multiply(dt), MathContext.DECIMAL128);
            double d = new BigDecimal(x[i]).subtract(expected).doubleValue();
            error += d * d;
            end += expected.doubleValue() * expected.doubleValue();
            begin += a[i] * a[i];
        }
        double limit = 1e-6 + 1e-14 * Math.sqrt(Math.max(begin, end));
        assertTrue(Math.sqrt(error) <= limit, "position off by " + Math.sqrt(error) + " m, limit " + limit + ": " + at);
    }

    private static final long THIRTY = 30 * Paths.DAY;

    /** One arc without gravity, from {@code x} to {@code y}; {@code lost} if the flag is already false. */
    private static void line(Random g, FlightPath path, long x, long y, boolean lost, String where) {
        FlightState from = ok(path, x, where).state();
        for (long t : instants(g, x, y, x + THIRTY / 100 * 99, x + THIRTY + 1, x + THIRTY / 2)) {
            boolean within = !lost && t - x <= THIRTY / 100 * 99;
            boolean past = lost || t - x > THIRTY;
            assertLine(from, path.at(t), t, within, past, where + ", arc from " + x);
        }
    }

    @Test
    void theCoastAfterTheTankRunsDryInFreeSpace() {
        double[] s = {1000, -2000, 3000, 5, -7, 11};
        Random g = Paths.rng("dry free", 0);
        long b = 5 * S;
        // The burn goes on long after the tank is dry, for ever, or ends within the 30 days.
        for (long end : new long[] {Long.MAX_VALUE, b + 40 * Paths.DAY, b + 20 * Paths.DAY}) {
            FlightPath path = new FlightPath(0, ENGINE, start(1, s, 100), List.of(burn(b, end, v(0, 1, 0))));
            long dry = path.propellantExhaustedAt().orElseThrow();
            assertTrue(ok(path, dry, "free").accuracyGuaranteed());
            long arc = Math.min(end, 1 + Paths.LIMIT);
            line(g, path, dry, arc, false, "free, burn to " + end);
            if (end != Long.MAX_VALUE) {
                // A second arc, with 30 days of its own unless the first had already gone past them.
                line(g, path, end, 1 + Paths.LIMIT, end - dry > THIRTY, "free, after the burn to " + end);
            }
        }
        // Dry after 7 h of thrust: the burn interval was outside the range before its tank was.
        FlightPath late = new FlightPath(0, GENTLE, start(1, s, 25_200.0 / 30_000), List.of(burn(b, 3 * Paths.DAY, v(0, 1, 0))));
        long dry = late.propellantExhaustedAt().orElseThrow();
        line(g, late, dry, 3 * Paths.DAY, true, "free, dry after 7 h");
        line(g, late, 3 * Paths.DAY, 100 * Paths.DAY, true, "free, dry after 7 h, after the burn");
    }

    // CORE-06 R5 across the new arc

    @Test
    void historyAndTheFutureDoNotMatterOnceDry() {
        Random g = Paths.rng("dry history", 0);
        List<Plan> plans = new ArrayList<>(drained());
        plans.add(new Plan("free", 0, ENGINE, start(1, new double[] {1, 2, 3, 4, 5, 6}, 100),
            List.of(burn(5 * S, Long.MAX_VALUE, v(1, 0, 0)))));
        for (Plan p : plans) {
            FlightPath shared = p.path();
            long dry = shared.propellantExhaustedAt().orElseThrow();
            Burn during = p.dryBurn(dry);
            long[] times = LongStream.range(0, 200).map(k -> k % 2 == 0 ? dry - 30 * S + (long) (g.nextDouble() * HOUR)
                : dry + (long) Paths.log(g, 1, Paths.LIMIT / 2)).filter(t -> t >= p.anchor.time()).toArray();
            List<FlightResult> fresh = LongStream.of(times).mapToObj(t -> p.path().at(t)).toList();
            for (int k = times.length - 1; k >= 0; k--) {
                assertEquals(fresh.get(k), shared.at(times[k]), p.name);
            }
            assertEquals(fresh, LongStream.of(times).parallel().mapToObj(shared::at).toList(), p.name);

            // R5.2: the burn cut short at any later time changes nothing up to there.
            for (long cut : new long[] {dry + 1, dry + HOUR, during.start() + 7 * HOUR, dry + Paths.YEAR}) {
                if (cut <= dry || cut >= during.end()) {
                    continue;
                }
                List<Burn> short_ = new ArrayList<>(p.burns.stream().filter(x -> x.start() < during.start()).toList());
                short_.add(new Burn(during.start(), cut, during.throttle(), during.direction(), during.angularVelocity()));
                FlightPath other = new FlightPath(p.mu, p.engine, p.anchor, short_);
                for (long t : new long[] {dry, dry + 1, (dry + cut) >>> 1, cut - 1, cut}) {
                    var a = ok(shared, t, p.name);
                    var c = ok(other, t, p.name);
                    assertEquals(bits(t, a.state().state(), true), bits(t, c.state().state(), true), "R5.2 " + p.name);
                    assertEquals(a.state().propellant(), c.state().propellant());
                    if (t < cut) {
                        assertEquals(a.accuracyGuaranteed(), c.accuracyGuaranteed(), "R5.2 flag " + p.name);
                        assertEquals(a.thrusting(), c.thrusting(), "R5.2 " + p.name);
                    }
                }
            }

            // A path anchored at the state at T, with the burns still to come, is the same path up to the
            // boundary at the end of this burn, which it does not have.
            List<Burn> rest = p.burns.stream().filter(x -> x.start() >= dry).toList();
            FlightPath again = new FlightPath(p.mu, p.engine, ok(shared, dry, p.name).state(), rest);
            for (int k = 0; k < 100; k++) {
                long span = Math.min(during.end() - dry, Paths.LIMIT / 2);
                long t = k == 0 ? dry : k == 1 ? dry + span : dry + (long) Paths.log(g, 1, span);
                var a = ok(shared, t, p.name);
                var c = ok(again, t, p.name);
                assertEquals(bits(t, a.state().state(), true), bits(t, c.state().state(), true),
                    "from T, " + p.name + " at " + t);
                assertEquals(a.thrusting(), c.thrusting());
            }
        }
    }
}
