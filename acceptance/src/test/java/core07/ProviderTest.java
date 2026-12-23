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
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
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

    /** Anchors whose paths leave the smooth range: through the Earth, a drop, and beyond CORE-01's range. */
    static Stream<Anchor> deep() {
        return Stream.of(
            new Anchor("through the body", K.EARTH, 0, K.sv(K.R_EARTH + 200_000, 0, 0, 0, 4000, 0)),
            new Anchor("near-radial drop", K.EARTH, 3, K.sv(K.R_EARTH + 200_000, 0, 0, 0, 100, 0)),
            new Anchor("leaving the range", K.SUN, 0, K.sv(1.495e13, 0, 0, 30_000, 2000, 0)));
    }

    static Stream<Anchor> allAnchors() {
        return Stream.concat(anchors(), deep());
    }

    private static long[] times(long t0) {
        return new long[] {t0, t0 + 1, t0 + 2, t0 + 50_000, t0 + K.DAY + 3, t0 + K.HOP - 1, t0 + K.HOP,
            t0 + K.HOP + 1, t0 + 2 * K.HOP - 1, t0 + 2 * K.HOP, t0 + 2 * K.HOP + 1, t0 + 5 * K.HOP + 98_765};
    }

    private static CoastResult rule(Anchor a, long t) {
        return HopCoast.stateAt(new AstroState(a.body(), a.t(), a.state()), K.CATALOG.body(a.body()).mu(), t);
    }

    private static boolean guaranteed(Anchor a, long t) {
        return rule(a, t) instanceof CoastResult.Success s && s.accuracyGuaranteed();
    }

    /** R3.1: the state of {@code HopCoast.stateAt}, bit for bit. */
    private static void assertFollowsRule(KeplerCoast c, Anchor a, long t, boolean lost) {
        CoastResult rule = rule(a, t);
        TrajectoryResult r = c.at(t);
        if (rule instanceof CoastResult.Failure failure) {
            TrajectoryResult.Failure f = assertInstanceOf(TrajectoryResult.Failure.class, r);
            assertTrue(f.reason().contains(failure.reason().name()), f.reason());
            return;
        }
        CoastResult.Success expected = (CoastResult.Success) rule;
        TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class, r, "at " + t);
        assertEquals(expected.state(), s.state(), "at " + t);
        assertEquals(!lost && expected.accuracyGuaranteed(), s.accuracyGuaranteed(), "accuracy at " + t);
        assertEquals(OptionalDouble.empty(), s.propellant());
    }

    @ParameterizedTest
    @MethodSource("allAnchors")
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
    @MethodSource("allAnchors")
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
        assertTrue(guaranteed(a, K.HOP) && !guaranteed(a, K.HOP + 1), "suite setup");
        for (long t : new long[] {1, K.DAY, K.HOP, K.HOP + 1, K.HOP + K.S, 2 * K.HOP, 4 * K.HOP + 3}) {
            assertFollowsRule(c, a, t, false);
        }
    }

    /** R3.1: states to 2^20 hops; beyond that a failure is allowed, an exception never. */
    @Test
    void coastFarFromTheAnchor() {
        Anchor a = anchors().findFirst().orElseThrow();
        KeplerCoast c = K.coast(a.body(), a.t(), a.state());
        long limit = a.t() + (1L << 20) * K.HOP;
        assertFollowsRule(c, a, limit, false);
        assertFollowsRule(c, a, limit - 12_345, false);
        for (long t : new long[] {limit + 1, limit + 5 * K.HOP, Long.MAX_VALUE / 2, Long.MAX_VALUE}) {
            assertDoesNotThrow(() -> c.at(t), "at " + t);
            if (c.at(t) instanceof TrajectoryResult.Success s) {
                assertEquals(((CoastResult.Success) rule(a, t)).state(), s.state(), "at " + t);
            } else {
                assertFalse(((TrajectoryResult.Failure) c.at(t)).reason().isEmpty());
            }
        }
        KeplerCoast early = K.coast(a.body(), -10, a.state());
        assertDoesNotThrow(() -> early.at(Long.MAX_VALUE));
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

    @ParameterizedTest
    @MethodSource("deep")
    void deepPathsIntroduceNoFailureOrNewSegments(Anchor a) {
        KeplerCoast c = K.coast(a.body(), a.t(), a.state());
        double mu = K.CATALOG.body(a.body()).mu();
        boolean lost = false;
        for (long t = a.t(); t < a.t() + 3 * K.HOP; t += K.HOP / 997) {
            assertFollowsRule(c, a, t, false);
            TrajectoryResult.Success s = K.ok(c, t);
            assertTrue(!lost || !s.accuracyGuaranteed(), "accuracy came back at " + t);
            lost |= !s.accuracyGuaranteed();
        }
        assertEquals(new Segment(a.t(), a.t() + K.HOP, a.body(), mu, KeplerCoast.MODEL, true, Segment.Cause.ANCHOR),
            c.segment(a.t() + 1));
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

    /**
     * {@code outside} lists the stretches closer than R / 2; {@code unguaranteed} is the first instant
     * without the accuracy guarantee, from a record with accuracy not lost.
     */
    record Sample(String name, Trajectory t, long span, boolean boundsAlways, List<long[]> outside,
                  long unguaranteed) {
        Sample(String name, Trajectory t, long span, boolean boundsAlways) {
            this(name, t, span, boundsAlways, List.of(), firstUnguaranteed(t));
        }

        /** Whether [from, to] lies in the smooth range of R3.4. */
        boolean smooth(long from, long to) {
            return to < unguaranteed && outside.stream().noneMatch(w -> from <= w[1] && to >= w[0]);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** The flag never comes back (P4), so the instant it goes can be bisected. */
    private static long firstUnguaranteed(Trajectory t) {
        long lo = t.start();
        long hi = 1L << 60;
        if (guaranteedAt(t, hi)) {
            return Long.MAX_VALUE;
        }
        if (!guaranteedAt(t, lo)) {
            return lo;
        }
        while (hi - lo > 1) {
            long m = lo + (hi - lo) / 2;
            if (guaranteedAt(t, m)) {
                lo = m;
            } else {
                hi = m;
            }
        }
        return hi;
    }

    private static boolean guaranteedAt(Trajectory t, long i) {
        return !(t.at(i) instanceof TrajectoryResult.Success s) || s.accuracyGuaranteed();
    }

    /** A record with accuracy lost: the smooth range is that of its twin without. */
    private static Sample lost(String name, Trajectory lost, Trajectory twin, long span, boolean boundsAlways) {
        return new Sample(name, lost, span, boundsAlways, List.of(), firstUnguaranteed(twin));
    }

    private static boolean deepAt(Trajectory t, long i) {
        return t.at(i) instanceof TrajectoryResult.Success s
            && s.state().state().position().norm() < K.CATALOG.body(t.segment(i).body()).radius() / 2;
    }

    /**
     * A sample that leaves the smooth range. The stretches closer than R / 2 are found from {@code at}
     * by sampling every {@code step} and widened by a step at each end.
     */
    private static Sample leaving(String name, Trajectory t, long span, boolean boundsAlways, long step) {
        List<long[]> out = new ArrayList<>();
        long open = -1;
        for (long i = t.start(); i <= t.start() + span + K.DAY; i += step) {
            boolean deep = deepAt(t, i);
            if (deep && open < 0) {
                open = i - step;
            } else if (!deep && open >= 0) {
                out.add(new long[] {open, i});
                open = -1;
            }
        }
        if (open >= 0) {
            out.add(new long[] {open, Long.MAX_VALUE});
        }
        long unguaranteed = firstUnguaranteed(t);
        assertTrue(!out.isEmpty() || unguaranteed < t.start() + span,
            "suite setup: " + name + " never leaves the smooth range");
        return new Sample(name, t, span, boundsAlways, out, unguaranteed);
    }

    /** Back-to-back burns that turn and change throttle: one thrusting segment across many of them. */
    private static List<Burn> touching() {
        List<Burn> out = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            double angle = 0.7 * i;
            out.add(new Burn(K.S + i * 250_000L + (i == 0 ? 0 : 1), K.S + (i + 1) * 250_000L + 1,
                i % 2 == 0 ? 1 : 0.3, K.v(Math.cos(angle), Math.sin(angle), 0), K.v(0, 0, 0.05)));
        }
        return out;
    }

    private static PoweredTrajectory manyBurns() {
        return new PoweredTrajectory(K.CATALOG, K.EARTH, ENGINE, anchorState(1000), touching(), false);
    }

    static Stream<Sample> samples() {
        List<Sample> out = new ArrayList<>();
        anchors().forEach(a -> out.add(new Sample("coast " + a.name(), K.coast(a.body(), a.t(), a.state()),
            3 * K.HOP, true)));
        out.add(new Sample("coast near-circular far", K.coast(K.SUN, 0,
            K.elements(K.MU_SUN, 7.7e11, 0, 1, 0.3, 0, 0)), 3 * K.HOP, true));
        Anchor first = anchors().findFirst().orElseThrow();
        out.add(lost("coast accuracy lost", new KeplerCoast(K.CATALOG,
            new AstroState(first.body(), first.t(), first.state()), true),
            K.coast(first.body(), first.t(), first.state()), 3 * K.HOP, true));
        out.add(new Sample("powered", powered(false), 400 * K.S, false));
        out.add(lost("powered accuracy lost", powered(true), powered(false), 400 * K.S, false));
        out.add(new Sample("powered many burns", manyBurns(), 20 * K.S, false));
        out.add(new Sample("powered long burn", new PoweredTrajectory(K.CATALOG, K.EARTH,
            new Propulsion(1000, 3000, 3000), anchorState(1000), List.of(new Burn(1000, 2000 * K.S, 1,
                K.v(0, 1, 0), K.v(0, 0, 0.001))), false), 3000 * K.S, false));
        out.add(new Sample("powered long coast", new PoweredTrajectory(K.CATALOG, K.EARTH,
            new Propulsion(1000, 3000, 3000), anchorState(1000), List.of(new Burn(1000, 100 * K.S, 1,
                K.v(0, 1, 0), K.v(0, 0, 0))), false), 29 * K.DAY, false));
        out.add(new Sample("rails moon", BodyTrajectories.of(K.CATALOG, K.MOON), 3650 * K.DAY, true));
        out.add(new Sample("rails earth", BodyTrajectories.of(K.CATALOG, K.EARTH), 3650 * K.DAY, true));
        out.add(new Sample("centre of moon", BodyTrajectories.centreOf(K.CATALOG, K.MOON), 3650 * K.DAY, true));
        out.add(new Sample("rails moon after 150 years",
            new Offset(BodyTrajectories.of(K.CATALOG, K.MOON), 150 * 365 * K.DAY), 3650 * K.DAY, true));
        out.add(new Sample("rails moon after 10000 years",
            new Offset(BodyTrajectories.of(K.CATALOG, K.MOON), 10_000 * 365 * K.DAY), 3650 * K.DAY, true));
        out.add(new Sample("rails earth after 10000 years",
            new Offset(BodyTrajectories.of(K.CATALOG, K.EARTH), 10_000 * 365 * K.DAY), 3650 * K.DAY, true));
        deep().limit(2).forEach(a -> out.add(leaving("coast " + a.name(), K.coast(a.body(), a.t(), a.state()),
            8000 * K.S, true, 100_000)));
        out.add(leaving("powered through the body", DeepPathTest.poweredThrough(), 8000 * K.S, false, 100_000));
        Anchor gone = deep().skip(2).findFirst().orElseThrow();
        out.add(leaving("coast " + gone.name(), K.coast(gone.body(), gone.t(), gone.state()), 3 * K.HOP, true,
            K.HOP / 2000));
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

    /** B1 and the ceiling of R3.4 always; B2 too when the interval lies in the smooth range. */
    private static void checkBound(Trajectory trajectory, long from, long to, Bound b, long[] ts, boolean smooth) {
        Segment segment = trajectory.segment(from);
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
            if (trajectory.at(t) instanceof TrajectoryResult.Success ok) {
                states.add(ok);
                double r = ok.state().state().position().norm();
                assertTrue(r >= b.minDistance() && r <= b.maxDistance(),
                    "B1 at " + t + " in [" + from + ", " + to + "]: " + r + " " + b);
            }
        }
        if (!smooth) {
            return;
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
                double limit = acceleration * seconds * seconds / 2 + b.error();
                assertTrue(departure <= limit * (1 + 1e-12), "B2 from " + base.state().t() + " to "
                    + at.state().t() + " in [" + from + ", " + to + "]: " + departure + " > " + limit);
            }
        }
    }

    /** R3.4's floor on {@code error} around {@code centre}. */
    private static void assertFloor(Trajectory trajectory, long from, long to, long centre, Bound b) {
        for (long t = Math.max(from + 1, centre - 6); t <= Math.min(to - 1, centre + 6); t++) {
            if (trajectory.at(t + 1) instanceof TrajectoryResult.Success) {
                double second = secondDifference(trajectory, t);
                assertTrue(second <= b.error(),
                    "R3.4 on [" + from + ", " + to + "] at " + t + ": " + second + " > " + b.error());
            }
        }
    }

    /** B1, B2 and R3.4 on intervals that start and end on and around burn boundaries of one segment. */
    @Test
    void poweredIntervalsSpanningSeveralBurns() {
        PoweredTrajectory t = manyBurns();
        Segment segment = t.segment(K.S);
        assertEquals(K.S, segment.start(), "suite setup");
        assertEquals(K.S + 40 * 250_000L + 1, segment.end(), "the thrust never stops between touching burns");
        List<Long> edges = touching().stream().map(Burn::start).toList();
        Random random = new Random(23);
        for (int i = 0; i < 300; i++) {
            long from = edges.get(random.nextInt(30)) + random.nextInt(3) - 1;
            long to = i % 7 == 0 ? segment.end() : edges.get(random.nextInt(30) + 10) + random.nextInt(3) - 1;
            from = Math.max(segment.start(), Math.min(from, to));
            to = Math.max(from, to);
            Bound b = t.bound(from, to).orElse(null);
            if (b == null) {
                continue;
            }
            List<Long> ts = new ArrayList<>(List.of(from, to));
            for (long edge : edges) {
                for (long d = -2; d <= 2; d++) {
                    if (edge + d >= from && edge + d <= to) {
                        ts.add(edge + d);
                        assertFloor(t, from, to, edge + d, b);
                    }
                }
            }
            for (int k = 0; k < 20; k++) {
                ts.add(from + (long) (random.nextDouble() * (to - from)));
            }
            checkBound(t, from, to, b, ts.stream().mapToLong(Long::longValue).toArray(), true);
        }
        assertTrue(t.bound(segment.start(), segment.end()).isPresent(), "no bound across the whole segment");
    }

    /** B1 where the apoapsis of a nearly circular orbit is inside the interval. */
    @ParameterizedTest
    @ValueSource(doubles = {1e-9, 1e-8, 1e-7, 1e-6})
    void nearlyCircularApoapsis(double e) {
        record Case(String body, double a) {}
        Random random = new Random(41);
        for (Case c : new Case[] {new Case(K.EARTH, 7e6), new Case(K.EARTH, 4e8), new Case(K.MOON, 1.9e6),
            new Case(K.SUN, 1.5e11)}) {
            double mu = K.CATALOG.body(c.body()).mu();
            double period = 2 * Math.PI * Math.sqrt(c.a() * c.a() * c.a() / mu);
            // Anchored at periapsis, so the apoapsis is half a period on.
            KeplerCoast coast = K.coast(c.body(), 0, K.elements(mu, c.a(), e, 0, 0.4, 0.7, 1.1));
            long apoapsis = Math.round(period / 2 * 1e6);
            for (long half : new long[] {1, K.S, Math.round(period / 8 * 1e6), Math.round(period / 2 * 1e6)}) {
                Segment hop = coast.segment(apoapsis);
                long from = Math.max(hop.start(), apoapsis - half);
                long to = Math.min(hop.end(), apoapsis + half);
                assertTrue(from < apoapsis && apoapsis < to, "suite setup: apoapsis outside the interval");
                Bound b = coast.bound(from, to).orElseThrow();
                long[] ts = new long[6000];
                for (int i = 0; i < ts.length; i++) {
                    ts[i] = i < 4001 ? apoapsis - 2000 + i
                        : from + (long) (random.nextDouble() * (to - from));
                    ts[i] = Math.max(from, Math.min(to, ts[i]));
                }
                checkBound(coast, from, to, b, ts, false);
                long[] some = new long[24];
                some[0] = from;
                some[1] = to;
                for (int i = 2; i < some.length; i++) {
                    some[i] = ts[random.nextInt(ts.length)];
                }
                checkBound(coast, from, to, b, some, true);
                assertFloor(coast, from, to, Math.max(from + 7, Math.min(to - 7, apoapsis)), b);
            }
        }
    }

    private static double secondDifference(Trajectory t, long at) {
        Vector3 a = K.state(t, at - 1).position();
        Vector3 b = K.state(t, at).position();
        Vector3 c = K.state(t, at + 1).position();
        return c.minus(b).minus(b.minus(a)).norm();
    }

    @ParameterizedTest
    @MethodSource("samples")
    void boundsHoldAndErrorsCoverTheSecondDifferences(Sample s) {
        Random random = new Random(17);
        long start = s.t().start();
        int present = 0;
        int smoothOnes = 0;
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
            Bound b = bound.get();
            boolean smooth = s.smooth(from, to);
            checkBound(s.t(), from, to, b, ts, smooth);
            if (!smooth) {
                continue;
            }
            smoothOnes++;
            List<Long> centres = new ArrayList<>(List.of(from + 1, to - 1));
            for (long t : ts) {
                centres.add(t);
            }
            for (int k = 0; k < 40; k++) {
                centres.add(from + (long) (random.nextDouble() * width));
            }
            for (long centre : centres) {
                assertFloor(s.t(), from, to, centre, b);
            }
        }
        assertTrue(smoothOnes > 20, "only " + smoothOnes + " intervals in the smooth range");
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
            if (!s.smooth(end - 1, end)) {
                // Outside the smooth range the computed positions may jitter by any amount here.
                at = end;
                continue;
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
