package core07;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance item 9 and R2, R3. */
@Timeout(900)
final class ProviderTest {
    private static final MathContext MC = new MathContext(40);

    record Anchor(String name, String body, long t, StateVector state) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Anchor> anchors() {
        return Stream.of(
            new Anchor("low orbit", K.EARTH, 0, K.elements(K.MU_EARTH, 6.8e6, 0.001, 1, 0.9, 1, 1)),
            new Anchor("eccentric", K.EARTH, 123_456_789, K.elements(K.MU_EARTH, 4e7, 0.8, 0.1, 0.4, 2, 3)),
            new Anchor("lunar distance", K.EARTH, 7, K.elements(K.MU_EARTH, 3.844e8, 0.055, 2, 0.1, 0, 0)),
            new Anchor("lunar orbit", K.MOON, 0, K.elements(K.MU_MOON, 1.9e6, 0.05, 2, 1.6, 0, 0)),
            new Anchor("heliocentric", K.SUN, 5, K.elements(K.MU_SUN, 1.5e11, 0.02, 4, 0.01, 0, 0)),
            new Anchor("hyperbola", K.EARTH, 0, K.elements(K.MU_EARTH, -2e7, 1.5, -2, 0.3, 0, 0)));
    }

    /** R3.1 written out: hop, then one propagation. */
    private static final class Rule {
        final StateVector state;
        final boolean guaranteed;
        final String failure;

        Rule(Anchor a, long t) {
            double mu = K.CATALOG.body(a.body()).mu();
            KeplerPropagator propagator = new KeplerPropagator();
            long time = a.t();
            StateVector s = a.state();
            boolean ok = true;
            while (t - time > K.HOP || t != time) {
                long next = t - time > K.HOP ? time + K.HOP : t;
                PropagationResult r = propagator.propagate(s, mu, UniverseTime.secondsBetween(time, next));
                if (r instanceof PropagationResult.Failure f) {
                    state = null;
                    guaranteed = false;
                    failure = f.reason().name();
                    return;
                }
                PropagationResult.Success success = (PropagationResult.Success) r;
                ok &= success.diagnostics().accuracyGuaranteed();
                s = success.state();
                time = next;
            }
            state = s;
            guaranteed = ok;
            failure = null;
        }
    }

    private static long[] times(long t0) {
        return new long[] {t0, t0 + 1, t0 + 2, t0 + 50_000, t0 + K.DAY + 3, t0 + K.HOP - 1, t0 + K.HOP,
            t0 + K.HOP + 1, t0 + 2 * K.HOP - 1, t0 + 2 * K.HOP, t0 + 2 * K.HOP + 1, t0 + 5 * K.HOP + 98_765};
    }

    private static void assertFollowsRule(KeplerCoast c, Anchor a, long t, boolean lost) {
        Rule rule = new Rule(a, t);
        TrajectoryResult r = c.at(t);
        if (rule.failure != null) {
            TrajectoryResult.Failure f = assertInstanceOf(TrajectoryResult.Failure.class, r);
            assertTrue(f.reason().contains(rule.failure), f.reason());
            return;
        }
        TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class, r, "at " + t);
        assertEquals(new AstroState(a.body(), t, rule.state), s.state(), "at " + t);
        assertEquals(!lost && rule.guaranteed, s.accuracyGuaranteed(), "accuracy at " + t);
        assertEquals(OptionalDouble.empty(), s.propellant());
    }

    @ParameterizedTest
    @MethodSource("anchors")
    void coastStatesFollowTheHopRule(Anchor a) {
        KeplerCoast c = new KeplerCoast(K.CATALOG, new AstroState(a.body(), a.t(), a.state()), false);
        assertEquals(new AstroState(a.body(), a.t(), a.state()), c.anchor());
        assertEquals(a.t(), c.start());
        for (long t : times(a.t())) {
            assertFollowsRule(c, a, t, false);
        }
        Random random = new Random(3);
        for (int i = 0; i < 200; i++) {
            assertFollowsRule(c, a, a.t() + (long) (random.nextDouble() * 6 * K.HOP), false);
        }
        KeplerCoast lost = new KeplerCoast(K.CATALOG, new AstroState(a.body(), a.t(), a.state()), true);
        for (long t : times(a.t())) {
            assertFollowsRule(lost, a, t, true);
        }
    }

    @ParameterizedTest
    @MethodSource("anchors")
    void coastHistoryIndependenceAndThreads(Anchor a) {
        KeplerCoast used = K.coast(a.body(), a.t(), a.state());
        long[] ts = times(a.t());
        for (int i = ts.length - 1; i >= 0; i--) {
            used.at(ts[i]);
        }
        for (long t : ts) {
            assertEquals(K.coast(a.body(), a.t(), a.state()).at(t), used.at(t));
        }
        KeplerCoast shared = K.coast(a.body(), a.t(), a.state());
        List<TrajectoryResult> parallel = IntStream.range(0, 600).parallel()
            .mapToObj(i -> shared.at(ts[i % ts.length] + i)).toList();
        for (int i = 0; i < 600; i++) {
            assertEquals(K.coast(a.body(), a.t(), a.state()).at(ts[i % ts.length] + i), parallel.get(i));
        }
    }

    @ParameterizedTest
    @MethodSource("anchors")
    void coastSegments(Anchor a) {
        KeplerCoast c = K.coast(a.body(), a.t(), a.state());
        double mu = K.CATALOG.body(a.body()).mu();
        for (int k = 0; k < 5; k++) {
            long start = a.t() + k * K.HOP;
            Segment expected = new Segment(start, start + K.HOP, a.body(), mu, KeplerCoast.MODEL, true,
                k == 0 ? Segment.Cause.ANCHOR : Segment.Cause.REANCHOR);
            assertEquals(expected, c.segment(start));
            assertEquals(expected, c.segment(start + 1));
            assertEquals(expected, c.segment(start + K.HOP - 1));
        }
        Segment last = c.segment(Long.MAX_VALUE - 1);
        assertEquals(Long.MAX_VALUE, last.end());
        assertTrue(last.start() <= Long.MAX_VALUE - 1 && last.start() > Long.MAX_VALUE - 2 * K.HOP);
        assertEquals(last.start(), c.segment(last.start() - 1).end());
    }

    @ParameterizedTest
    @MethodSource("anchors")
    void coastReanchoringAtAHopIsBitIdentical(Anchor a) {
        KeplerCoast c = K.coast(a.body(), a.t(), a.state());
        for (int k = 1; k <= 3; k++) {
            long hop = a.t() + k * K.HOP;
            KeplerCoast again = new KeplerCoast(K.CATALOG, K.ok(c, hop).state(), false);
            for (long dt : new long[] {0, 1, K.DAY, K.HOP - 1, K.HOP, K.HOP + 1, 2 * K.HOP + 5}) {
                assertEquals(K.ok(c, hop + dt).state(), K.ok(again, hop + dt).state(), "hop " + k + " +" + dt);
            }
        }
    }

    @Test
    void accuracyLostPartWayStaysLost() {
        StateVector outward = K.sv(1.495e13, 0, 0, 30_000, 2000, 0);
        Anchor a = new Anchor("leaving", K.SUN, 0, outward);
        KeplerCoast c = K.coast(K.SUN, 0, outward);
        assertTrue(new Rule(a, K.HOP).guaranteed && !new Rule(a, K.HOP + 1).guaranteed, "suite setup");
        for (long t : new long[] {1, K.DAY, K.HOP, K.HOP + 1, K.HOP + K.S, 2 * K.HOP, 4 * K.HOP + 3}) {
            assertFollowsRule(c, a, t, false);
        }
    }

    @Test
    void coastFailuresArePermanent() {
        KeplerCoast c = FailureLimitTest.falling();
        long failAt = K.firstFailure(c, 0, 3000 * K.S);
        assertFalse(K.fails(c, failAt - 1));
        Random random = new Random(5);
        for (int i = 0; i < 300; i++) {
            long t = failAt + (long) (random.nextDouble() * (i % 2 == 0 ? 10_000 : 4 * K.HOP));
            TrajectoryResult.Failure f = assertInstanceOf(TrajectoryResult.Failure.class, c.at(t), "at " + t);
            assertTrue(f.reason().contains("UNSUPPORTED_MIN_DISTANCE"), f.reason());
        }
        assertEquals(c.segment(0), c.segment(failAt), "segments do not depend on failure");
    }

    // Powered flight

    private static final Propulsion ENGINE = new Propulsion(1000, 30_000, 3000);

    private static FlightState anchorState(double propellant) {
        return new FlightState(1000, K.elements(K.MU_EARTH, 7e6, 0.01, 1, 0.4, 0, 0), propellant);
    }

    /**
     * Burns: one; two touching; one that exhausts 100 kg (10 s of full thrust is 100 kg); one after
     * exhaustion.
     */
    private static List<Burn> burns() {
        Vector3 zero = K.v(0, 0, 0);
        return List.of(
            new Burn(1000, 2 * K.S + 1, 1, K.v(0, 1, 0), zero),
            new Burn(10 * K.S, 12 * K.S, 0.5, K.v(1, 0, 0), K.v(0, 0, 0.1)),
            new Burn(12 * K.S, 13 * K.S, 1, K.v(0, 1, 0), zero),
            new Burn(20 * K.S, 100 * K.S, 1, K.v(0, 0, 1), zero),
            new Burn(200 * K.S, Long.MAX_VALUE, 1, K.v(0, 1, 0), zero));
    }

    private static PoweredTrajectory powered(boolean lost) {
        return new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, anchorState(100), burns(), lost);
    }

    private static FlightPath path() {
        return new FlightPath(K.MU_EARTH, ENGINE, anchorState(100), burns());
    }

    @Test
    void poweredStatesAreTheFlightPaths() {
        PoweredTrajectory t = powered(false);
        PoweredTrajectory lost = powered(true);
        FlightPath p = path();
        assertEquals(1000, t.start());
        Random random = new Random(11);
        List<Long> ts = new ArrayList<>(List.of(1000L, 1001L, 2 * K.S, 2 * K.S + 1, 11 * K.S, 12 * K.S,
            20 * K.S, 25 * K.S, 100 * K.S, 250 * K.S, 2000 * K.S));
        for (int i = 0; i < 100; i++) {
            ts.add(1000 + (long) (random.nextDouble() * 300 * K.S));
        }
        for (long time : ts) {
            FlightResult.Success expected = (FlightResult.Success) p.at(time);
            TrajectoryResult.Success got = K.ok(t, time);
            assertEquals(new AstroState(K.EARTH, time, expected.state().state()), got.state());
            assertEquals(OptionalDouble.of(expected.state().propellant()), got.propellant());
            assertEquals(expected.accuracyGuaranteed(), got.accuracyGuaranteed());
            assertFalse(K.ok(lost, time).accuracyGuaranteed());
            assertEquals(got.state(), K.ok(lost, time).state());
        }
    }

    @Test
    void poweredSegmentsFollowTheThrust() {
        PoweredTrajectory t = powered(false);
        long out = path().propellantExhaustedAt().orElseThrow();
        assertTrue(out > 20 * K.S && out < 100 * K.S, "suite setup: exhaustion at " + out);
        long[] starts = {1000, 2 * K.S + 1, 10 * K.S, 13 * K.S, 20 * K.S, out};
        Segment.Cause[] causes = {Segment.Cause.ANCHOR, Segment.Cause.BURN_END, Segment.Cause.BURN_START,
            Segment.Cause.BURN_END, Segment.Cause.BURN_START, Segment.Cause.PROPELLANT_EXHAUSTED};
        for (int i = 0; i < starts.length; i++) {
            long end = i + 1 < starts.length ? starts[i + 1] : Long.MAX_VALUE;
            Segment expected = new Segment(starts[i], end, K.EARTH, K.MU_EARTH, PoweredTrajectory.MODEL, false,
                causes[i]);
            assertEquals(expected, t.segment(starts[i]), "segment " + i);
            assertEquals(expected, t.segment(end - 1), "segment " + i);
        }
    }

    @Test
    void poweredInputsChangeNothingBeforeTheyTakeEffect() {
        List<Burn> all = burns();
        PoweredTrajectory few = new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, anchorState(100),
            all.subList(0, 1), false);
        PoweredTrajectory many = powered(false);
        for (long time : new long[] {1000, 5000, 2 * K.S, 3 * K.S, 10 * K.S - 1, 10 * K.S}) {
            assertEquals(few.at(time), many.at(time), "at " + time);
        }
    }

    @Test
    void poweredReanchoringAtABurnBoundaryIsBitIdentical() {
        PoweredTrajectory t = powered(false);
        List<Burn> all = burns();
        for (long b : new long[] {2 * K.S + 1, 10 * K.S, 12 * K.S, 13 * K.S, 20 * K.S}) {
            TrajectoryResult.Success at = K.ok(t, b);
            PoweredTrajectory again = new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE,
                new FlightState(b, at.state().state(), at.propellant().orElseThrow()),
                all.stream().filter(x -> x.start() >= b).toList(), false);
            for (long dt : new long[] {0, 1, 500_000, 5 * K.S, 40 * K.S, 300 * K.S}) {
                assertEquals(K.ok(t, b + dt).state(), K.ok(again, b + dt).state(), "from " + b + " +" + dt);
            }
        }
    }

    @Test
    void poweredFailuresAreValuesAndPermanent() {
        PoweredTrajectory t = new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE,
            new FlightState(0, K.sv(7e6, 0, 0, -100, 0.001, 0), 0), List.of(), false);
        long failAt = K.firstFailure(t, 0, 3000 * K.S);
        for (long time : new long[] {failAt, failAt + 1, failAt + K.DAY, failAt + 40 * K.DAY}) {
            TrajectoryResult.Failure f = assertInstanceOf(TrajectoryResult.Failure.class, t.at(time));
            assertFalse(f.reason().isEmpty());
        }
        assertDoesNotThrow(() -> t.segment(failAt + 5));
    }

    @Test
    void poweredAccelerationBound() {
        PoweredTrajectory t = powered(false);
        FlightPath p = path();
        // In burn 2 only (throttle 0.5), across the throttle change, in a coast, and after exhaustion.
        long[][] intervals = {{10 * K.S, 10 * K.S + 1000}, {11 * K.S, 12 * K.S - 1},
            {12 * K.S - 500, 12 * K.S + 500}, {5 * K.S, 6 * K.S}, {20 * K.S, 21 * K.S}, {150 * K.S, 151 * K.S}};
        double[] throttle = {0.5, 0.5, 1, 0, 1, 0};
        for (int i = 0; i < intervals.length; i++) {
            Optional<Bound> bound = t.bound(intervals[i][0], intervals[i][1]);
            assertTrue(bound.isPresent(), "no bound for interval " + i);
            double propellant = ((FlightResult.Success) p.at(intervals[i][1])).state().propellant();
            double expected = throttle[i] * ENGINE.maxThrust() / (ENGINE.dryMass() + propellant);
            assertEquals(expected, bound.get().otherAcceleration(), expected * 1e-12, "interval " + i);
        }
    }

    // Bounds and errors of all providers

    record Sample(String name, Trajectory t, long span, boolean boundsAlways) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Sample> samples() {
        List<Sample> out = new ArrayList<>();
        anchors().forEach(a -> out.add(new Sample("coast " + a.name(), K.coast(a.body(), a.t(), a.state()),
            3 * K.HOP, true)));
        out.add(new Sample("coast near-circular far", K.coast(K.SUN, 0,
            K.elements(K.MU_SUN, 7.7e11, 0, 1, 0.3, 0, 0)), 3 * K.HOP, true));
        out.add(new Sample("powered", powered(false), 400 * K.S, false));
        out.add(new Sample("powered long burn", new PoweredTrajectory(K.CATALOG, K.EARTH,
            new Propulsion(1000, 3000, 3000), anchorState(1000), List.of(new Burn(1000, 2000 * K.S, 1,
                K.v(0, 1, 0), K.v(0, 0, 0.001))), false), 3000 * K.S, false));
        out.add(new Sample("rails moon", BodyTrajectories.of(K.CATALOG, K.MOON), 3650 * K.DAY, true));
        out.add(new Sample("rails earth", BodyTrajectories.of(K.CATALOG, K.EARTH), 3650 * K.DAY, true));
        out.add(new Sample("centre of moon", BodyTrajectories.centreOf(K.CATALOG, K.MOON), 3650 * K.DAY, true));
        // R3.4 names these as known instances of the ceiling case.
        out.add(new Sample("powered long coast", new PoweredTrajectory(K.CATALOG, K.EARTH,
            new Propulsion(1000, 3000, 3000), anchorState(1000), List.of(new Burn(1000, 100 * K.S, 1,
                K.v(0, 1, 0), K.v(0, 0, 0))), false), 90 * K.DAY, false));
        out.add(new Sample("rails moon after 150 years",
            new Offset(BodyTrajectories.of(K.CATALOG, K.MOON), 150 * 365 * K.DAY), 3650 * K.DAY, true));
        return out.stream();
    }

    /** The same trajectory, sampled from a later start. Only the sampler looks at {@code start()}. */
    record Offset(Trajectory of, long start) implements Trajectory {
        @Override
        public Segment segment(long t) {
            return of.segment(t);
        }

        @Override
        public TrajectoryResult at(long t) {
            return of.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            return of.bound(from, to);
        }
    }

    private static BigDecimal[] vec(Vector3 v) {
        return Kep.vec(v);
    }

    /** The largest second difference within 500 us of the interval (CR-2's proposed reading of J). */
    private static double widerJitter(Trajectory t, long first, long from, long to) {
        double largest = 0;
        for (long i = Math.max(first + 1, from - 500); i <= to + 500; i++) {
            if (t.at(i + 1) instanceof TrajectoryResult.Success) {
                largest = Math.max(largest, secondDifference(t, i));
            }
        }
        return largest;
    }

    /** Returns the number of state pairs on which B2 as written cannot be met by any error (CR-2). */
    private static int checkBound(Sample s, long from, long to, Bound b, long[] ts, double jitter) {
        int unsatisfiable = 0;
        double wider = -1;
        Segment segment = s.t().segment(from);
        assertTrue(Double.isFinite(b.minDistance()) && Double.isFinite(b.maxDistance())
            && Double.isFinite(b.otherAcceleration()) && Double.isFinite(b.error()), b.toString());
        assertTrue(b.minDistance() >= 0 && b.minDistance() <= b.maxDistance() && b.otherAcceleration() >= 0
            && b.error() >= 0, b.toString());
        assertTrue(b.error() <= 4096 * K.EPS * b.maxDistance(), "error above the ceiling " + b);
        double acceleration = b.otherAcceleration()
            + (segment.mu() > 0 ? segment.mu() / (b.minDistance() * b.minDistance()) : 0);
        assertFalse(segment.mu() > 0 && b.minDistance() == 0, "zero minimum distance with gravity");
        List<TrajectoryResult.Success> states = new ArrayList<>();
        for (long t : ts) {
            if (s.t().at(t) instanceof TrajectoryResult.Success ok) {
                states.add(ok);
                double r = ok.state().state().position().norm();
                assertTrue(r >= b.minDistance() && r <= b.maxDistance(),
                    "B1 at " + t + " in [" + from + ", " + to + "]: " + r + " " + b);
            }
        }
        for (TrajectoryResult.Success at : states) {
            for (TrajectoryResult.Success base : List.of(states.get(0), states.get(states.size() / 2),
                states.get(states.size() - 1))) {
                BigDecimal tau = BigDecimal.valueOf(at.state().t() - base.state().t()).movePointLeft(6);
                BigDecimal[] p = vec(at.state().state().position());
                BigDecimal[] p0 = vec(base.state().state().position());
                BigDecimal[] v = vec(base.state().state().velocity());
                BigDecimal sum = BigDecimal.ZERO;
                for (int i = 0; i < 3; i++) {
                    BigDecimal d = p[i].subtract(p0[i]).subtract(v[i].multiply(tau));
                    sum = sum.add(d.multiply(d));
                }
                double departure = sum.sqrt(MC).doubleValue();
                double seconds = tau.doubleValue();
                double limit = acceleration * seconds * seconds / 2 + b.error() + jitter;
                // CR-2: on a very short interval the second differences do not show the jitter, and then
                // even the ceiling on error is too small. Only that case is excused, and only when the
                // jitter just outside the interval accounts for the whole departure.
                double most = acceleration * seconds * seconds / 2 + 0x1p-41 * b.maxDistance() + jitter;
                if (departure > most * (1 + 1e-12) && to - from < 1000) {
                    if (wider < 0) {
                        wider = widerJitter(s.t(), s.t().start(), from, to);
                    }
                    if (departure <= limit - jitter + wider) {
                        unsatisfiable++;
                        continue;
                    }
                }
                assertTrue(departure <= limit * (1 + 1e-12), "B2 from " + base.state().t() + " to "
                    + at.state().t() + " in [" + from + ", " + to + "]: " + departure + " > " + limit);
            }
        }
        return unsatisfiable;
    }

    private static double secondDifference(Trajectory t, long at) {
        Vector3 a = K.state(t, at - 1).position();
        Vector3 b = K.state(t, at).position();
        Vector3 c = K.state(t, at + 1).position();
        return c.minus(b).minus(b.minus(a)).norm();
    }

    @ParameterizedTest
    @MethodSource("samples")
    void boundsHoldAndErrorsCoverTheJitter(Sample s) {
        Random random = new Random(17);
        long start = s.t().start();
        int present = 0;
        int excused = 0;
        int intervals = 250;
        for (int i = 0; i < intervals; i++) {
            // Widths from 1 us to a whole segment, some touching segment ends.
            long anywhere = start + (long) (random.nextDouble() * s.span());
            Segment segment = s.t().segment(anywhere);
            long first = Math.max(segment.start(), start);
            long reach = Math.min(segment.end(), start + s.span() + K.DAY);
            long width = Math.max(1, (long) Math.pow(10, random.nextDouble() * Math.log10(reach - first)));
            width = Math.min(width, reach - first);
            long from;
            if (i % 5 == 0) {
                from = first;
            } else if (i % 5 == 1) {
                from = reach - width;
            } else {
                from = first + (long) (random.nextDouble() * (reach - first - width));
            }
            long to = from + width;
            Optional<Bound> bound = s.t().bound(from, to);
            if (bound.isEmpty()) {
                assertFalse(s.boundsAlways(), "no bound for [" + from + ", " + to + "]");
                continue;
            }
            present++;
            long[] ts = new long[24];
            ts[0] = from;
            ts[1] = to;
            ts[2] = Math.min(to, from + 1);
            ts[3] = Math.max(from, to - 1);
            ts[4] = from + width / 2;
            for (int k = 5; k < ts.length; k++) {
                ts[k] = from + (long) (random.nextDouble() * (width + 1));
                ts[k] = Math.min(to, ts[k]);
            }

            // Second differences at consecutive microseconds inside the interval, ends included.
            double largest = 0;
            boolean ceilingCase = false;
            List<Long> centres = new ArrayList<>(List.of(from + 1, to - 1));
            for (long t : ts) {
                centres.add(t);
            }
            for (int k = 0; k < 40; k++) {
                centres.add(from + (long) (random.nextDouble() * width));
            }
            for (long centre : centres) {
                for (long t = Math.max(from + 1, centre - 6); t <= Math.min(to - 1, centre + 6); t++) {
                    if (s.t().at(t + 1) instanceof TrajectoryResult.Success) {
                        double second = secondDifference(s.t(), t);
                        largest = Math.max(largest, second);
                        ceilingCase |= second > 0x1p-41 * K.state(s.t(), t).position().norm();
                    }
                }
            }
            // R3.4: the floor is the second difference or the ceiling, whichever is less. In the
            // ceiling case B2 allows the jitter as well.
            Bound b = bound.get();
            double floor = Math.min(largest, 0x1p-41 * b.maxDistance());
            assertTrue(floor <= b.error(), "R3.4 on [" + from + ", " + to + "]: " + floor + " > " + b.error());
            excused += checkBound(s, from, to, b, ts, ceilingCase ? largest : 0);
        }
        if (excused > 0) {
            System.out.println("CR-2: " + s.name() + ": B2 as written is unsatisfiable on " + excused
                + " state pairs, not asserted");
        }
        assertTrue(present > intervals / 4, "bounds for only " + present + " intervals");
    }

    @ParameterizedTest
    @MethodSource("samples")
    void statesAreContinuousAcrossSegments(Sample s) {
        long at = s.t().start();
        for (int i = 0; i < 6; i++) {
            long end = s.t().segment(at).end();
            if (end == Long.MAX_VALUE) {
                return;
            }
            StateVector before = K.state(s.t(), end - 1);
            StateVector after = K.state(s.t(), end);
            double scale = after.position().norm();
            assertTrue(after.position().minus(before.position()).minus(before.velocity().scale(1e-6)).norm()
                <= 1e-12 * scale + 1e-9, "position jumps at " + end);
            assertTrue(after.velocity().minus(before.velocity()).norm()
                <= 1e-12 * after.velocity().norm() + 1e-3, "velocity jumps at " + end);
            at = end;
        }
    }

    @ParameterizedTest
    @MethodSource("samples")
    void statesAreAboutTheSegmentsBody(Sample s) {
        for (long t : new long[] {s.t().start(), s.t().start() + 1, s.t().start() + s.span() / 3}) {
            TrajectoryResult.Success ok = K.ok(s.t(), t);
            assertEquals(s.t().segment(t).body(), ok.state().body());
            assertEquals(t, ok.state().t());
            assertEquals(ok, s.t().at(t));
        }
    }

    // Bodies

    @Test
    void coastBoundsAreTheConics() {
        for (Anchor a : anchors().toList()) {
            KeplerCoast c = K.coast(a.body(), a.t(), a.state());
            Kep k = new Kep(a.state(), K.CATALOG.body(a.body()).mu());
            Bound b = c.bound(a.t(), a.t() + 20 * K.DAY).orElseThrow();
            assertEquals(0.0, b.otherAcceleration());
            assertTrue(b.minDistance() >= k.periapsisDistance() * (1 - 3e-9), a.name() + " " + b);
            if (k.closed) {
                assertTrue(b.maxDistance() <= k.apoapsisDistance() * (1 + 3e-9), a.name() + " " + b);
            }
        }
    }

    @Test
    void bodiesOnRails() {
        for (String body : new String[] {K.EARTH, K.MOON}) {
            Trajectory t = BodyTrajectories.of(K.CATALOG, body);
            String parent = K.CATALOG.body(body).parentId();
            Segment expected = new Segment(0, Long.MAX_VALUE, parent, K.CATALOG.body(parent).mu(),
                BodyTrajectories.RAILS_MODEL, true, Segment.Cause.ANCHOR);
            assertEquals(0, t.start());
            assertEquals(expected, t.segment(0));
            assertEquals(expected, t.segment(400 * K.DAY));
            for (long time : new long[] {0, 1, 29 * K.DAY, 31 * K.DAY, 3000 * K.DAY + 7}) {
                TrajectoryResult.Success s = K.ok(t, time);
                assertEquals(new AstroState(parent, time, K.CATALOG.state(body, time)), s.state());
                assertTrue(s.accuracyGuaranteed());
                assertEquals(OptionalDouble.empty(), s.propellant());
            }
            double a = K.CATALOG.body(body).orbit().semiMajorAxis();
            double e = K.CATALOG.body(body).orbit().eccentricity();
            Bound b = t.bound(5, 100 * K.DAY).orElseThrow();
            assertEquals(a * (1 - e) * (1 - 1e-9), b.minDistance(), a * 1e-11);
            assertEquals(a * (1 + e) * (1 + 1e-9), b.maxDistance(), a * 1e-11);
            assertEquals(0.0, b.otherAcceleration());
        }
    }

    @Test
    void bodyCentres() {
        for (String body : new String[] {K.SUN, K.EARTH, K.MOON}) {
            Trajectory t = BodyTrajectories.centreOf(K.CATALOG, body);
            assertEquals(0, t.start());
            Segment s = t.segment(12_345);
            assertEquals(0, s.start());
            assertEquals(Long.MAX_VALUE, s.end());
            assertEquals(body, s.body());
            assertEquals(0.0, s.mu());
            assertEquals(BodyTrajectories.CENTRE_MODEL, s.model());
            assertEquals(Segment.Cause.ANCHOR, s.cause());
            for (long time : new long[] {0, 1, 900 * K.DAY}) {
                TrajectoryResult.Success ok = K.ok(t, time);
                assertEquals(new AstroState(body, time, K.sv(0, 0, 0, 0, 0, 0)), ok.state());
                assertTrue(ok.accuracyGuaranteed());
            }
            Bound b = t.bound(0, K.DAY).orElseThrow();
            assertEquals(0.0, b.minDistance());
            assertEquals(0.0, b.maxDistance());
            assertEquals(0.0, b.otherAcceleration());
        }
    }

    @Test
    void bodySubjects() {
        for (String body : new String[] {K.SUN, K.EARTH, K.MOON}) {
            var subject = K.centre(body);
            assertEquals(body, subject.id());
            assertEquals(0, subject.revision());
            assertEquals(BodyTrajectories.CENTRE_MODEL, subject.trajectory().segment(0).model());
        }
    }
}
