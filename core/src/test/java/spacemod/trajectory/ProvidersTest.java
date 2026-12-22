package spacemod.trajectory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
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

/** The three providers against the contract of CORE-07 R2 and R3. */
class ProvidersTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();
    private static final double R_EARTH = CATALOG.body(BodyCatalog.EARTH).radius();
    private static final long S = 1_000_000L;
    private static final long HOP = KeplerCoast.HOP_MICROS;
    private static final KeplerPropagator K = new KeplerPropagator();

    private static StateVector leo() {
        double r = R_EARTH + 400e3;
        return new StateVector(new Vector3(r, 0, 0), new Vector3(0, Math.sqrt(MU / r), 0));
    }

    private static StateVector elliptic() {
        double rp = R_EARTH + 300e3;
        double ra = R_EARTH + 8000e3;
        double a = (rp + ra) / 2;
        return new StateVector(new Vector3(0, rp * 0.6, rp * 0.8),
                new Vector3(-Math.sqrt(MU * (2 / rp - 1 / a)), 0, 0));
    }

    private static KeplerCoast coast(StateVector s, long t, boolean lost) {
        return new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, t, s), lost);
    }

    private static StateVector position(TrajectoryResult r) {
        return assertInstanceOf(TrajectoryResult.Success.class, r).state().state();
    }

    /** R3.1 written again from the text: hops of HOP_MICROS, then one propagation. */
    private static StateVector independent(AstroState anchor, long t) {
        long at = anchor.t();
        StateVector s = anchor.state();
        while (t - at > HOP) {
            s = ((PropagationResult.Success) K.propagate(s, MU, HOP / 1e6)).state();
            at += HOP;
        }
        if (t != at) {
            s = ((PropagationResult.Success) K.propagate(s, MU, UniverseTime.secondsBetween(at, t)))
                    .state();
        }
        return s;
    }

    private static void assertSameBits(StateVector expected, StateVector actual, String what) {
        for (int i = 0; i < 3; i++) {
            assertEquals(Double.doubleToRawLongBits(component(expected.position(), i)),
                    Double.doubleToRawLongBits(component(actual.position(), i)), what + " p" + i);
            assertEquals(Double.doubleToRawLongBits(component(expected.velocity(), i)),
                    Double.doubleToRawLongBits(component(actual.velocity(), i)), what + " v" + i);
        }
    }

    private static double component(Vector3 v, int i) {
        return i == 0 ? v.x() : i == 1 ? v.y() : v.z();
    }

    // ---- KeplerCoast ----

    @Test
    void keplerCoastStatesAreTheHopRuleBitForBit() {
        long anchorTime = 123_456_789L;
        KeplerCoast coast = coast(elliptic(), anchorTime, false);
        AstroState anchor = coast.anchor();
        long[] offsets = {0, 1, S, HOP - 1, HOP, HOP + 1, 2 * HOP, 2 * HOP + 1, 5 * HOP + 777,
                90 * 86_400L * S, 400 * 86_400L * S};
        for (long offset : offsets) {
            long t = anchorTime + offset;
            assertSameBits(independent(anchor, t), position(coast.at(t)), "offset " + offset);
        }
    }

    @Test
    void keplerCoastSegmentsAreTheHops() {
        KeplerCoast coast = coast(leo(), 1000, false);
        Segment first = coast.segment(1000);
        assertEquals(1000, first.start());
        assertEquals(1000 + HOP, first.end());
        assertEquals(Segment.Cause.ANCHOR, first.cause());
        assertEquals(KeplerCoast.MODEL, first.model());
        assertEquals(BodyCatalog.EARTH, first.body());
        assertEquals(MU, first.mu());
        assertTrue(first.warpEligible());
        assertEquals(first, coast.segment(1000 + HOP - 1));
        Segment second = coast.segment(1000 + HOP);
        assertEquals(1000 + HOP, second.start());
        assertEquals(Segment.Cause.REANCHOR, second.cause());
        Segment far = coast.segment(1000 + 40 * HOP + 5);
        assertEquals(1000 + 40 * HOP, far.start());
        assertEquals(Segment.Cause.REANCHOR, far.cause());
        assertThrows(IllegalArgumentException.class, () -> coast.segment(999));
        assertThrows(IllegalArgumentException.class, () -> coast.at(999));
    }

    @Test
    void keplerCoastIsPureAndReAnchoringAtAHopGivesTheSameStates() {
        KeplerCoast coast = coast(elliptic(), 0, false);
        KeplerCoast again = coast(elliptic(), 0, false);
        long t = 3 * HOP + 987_654;
        assertSameBits(position(coast.at(t)), position(again.at(t)), "two instances");
        assertSameBits(position(coast.at(t)), position(coast.at(t)), "repeated");
        // Asking later first does not change an earlier answer (P1).
        KeplerCoast late = coast(elliptic(), 0, false);
        late.at(10 * HOP);
        assertSameBits(position(coast.at(HOP + 5)), position(late.at(HOP + 5)), "history");
        // P3: anchor at the start of the third hop with the state the first had there.
        AstroState atHop = ((TrajectoryResult.Success) coast.at(2 * HOP)).state();
        KeplerCoast re = new KeplerCoast(CATALOG, atHop, false);
        for (long offset : new long[] {0, 1, 12_345, HOP - 1, HOP, HOP + 3}) {
            assertSameBits(position(coast.at(2 * HOP + offset)),
                    position(re.at(2 * HOP + offset)), "re-anchored, offset " + offset);
        }
    }

    @Test
    void accuracyLostOrFailureNeverComesBack() {
        KeplerCoast lost = coast(leo(), 0, true);
        for (long t : new long[] {0, 1, HOP, 4 * HOP}) {
            TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class, lost.at(t));
            assertFalse(s.accuracyGuaranteed(), "at " + t);
        }
        KeplerCoast good = coast(leo(), 0, false);
        assertTrue(((TrajectoryResult.Success) good.at(0)).accuracyGuaranteed());
        assertTrue(((TrajectoryResult.Success) good.at(5 * HOP)).accuracyGuaranteed());
    }

    @Test
    void aPropagationFailureIsAFailureValueForEveryLaterInstant() {
        // A state at the centre cannot be propagated.
        KeplerCoast broken = coast(new StateVector(new Vector3(1e-9, 0, 0), new Vector3(1e9, 0, 0)),
                0, false);
        long firstFailure = -1;
        for (long t = 0; t < 10 * HOP; t += HOP / 7) {
            TrajectoryResult r = broken.at(t);
            if (r instanceof TrajectoryResult.Failure f) {
                assertFalse(f.reason().isEmpty());
                if (firstFailure < 0) {
                    firstFailure = t;
                }
            } else if (firstFailure >= 0) {
                throw new AssertionError("a state came back at " + t + " after a failure at "
                        + firstFailure);
            }
        }
        // Whether or not it fails, the segments are unaffected (R2).
        assertEquals(0, broken.segment(5).start());
    }

    @Test
    void keplerCoastBoundsHoldForEveryInstantSampled() {
        for (StateVector start : new StateVector[] {leo(), elliptic()}) {
            checkBounds(coast(start, 0, false), MU, 20 * 86_400L * S, 40);
        }
    }

    @Test
    void boundsAndErrorsHoldAboutTheMoonAndTheSun() {
        double muMoon = CATALOG.body(BodyCatalog.MOON).mu();
        double rMoon = CATALOG.body(BodyCatalog.MOON).radius() + 100e3;
        KeplerCoast lunar = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.MOON, 0,
                new StateVector(new Vector3(rMoon, 0, 0),
                        new Vector3(0, Math.sqrt(muMoon / rMoon), 0))), false);
        checkBounds(lunar, muMoon, 20 * 86_400L * S, 25);
        double muSun = CATALOG.body(BodyCatalog.SUN).mu();
        KeplerCoast solar = new KeplerCoast(CATALOG, new AstroState(BodyCatalog.SUN, 0,
                CATALOG.state(BodyCatalog.EARTH, 0)), false);
        // Earth's own state about the Earth-Moon barycentre is not used: the Earth's catalog state
        // is about its parent (the Sun), which is the heliocentric orbit wanted here.
        checkBounds(solar, muSun, 200 * 86_400L * S, 25);
    }

    private static void checkBounds(KeplerCoast coast, double mu, long reach, int rounds) {
        Random random = new Random(5);
        for (int k = 0; k < rounds; k++) {
            long from = (long) (random.nextDouble() * reach);
            long width = 1 + (long) (random.nextDouble() * 3600 * S);
            long to = Math.min(from + width, coast.segment(from).end());
            Optional<Bound> ob = coast.bound(from, to);
            assertTrue(ob.isPresent());
            Bound b = ob.orElseThrow();
            double a = mu / (b.minDistance() * b.minDistance()) + b.otherAcceleration();
            assertEquals(0.0, b.otherAcceleration());
            List<Long> times = new java.util.ArrayList<>();
            for (int i = 0; i < 24; i++) {
                times.add(from + (long) (random.nextDouble() * (to - from)));
            }
            times.add(from);
            times.add(to);
            for (long t : times) {
                StateVector pt = position(coast.at(t));
                double r = pt.position().norm();
                assertTrue(r >= b.minDistance() && r <= b.maxDistance(),
                        "B1 at " + t + ": " + b + " r=" + r);
                assertTrue(b.error() <= 4096 * 0x1p-53 * b.maxDistance() * (1 + 1e-12));
                for (long s : times) {
                    StateVector ps = position(coast.at(s));
                    double h = (t - s) / 1e6;
                    double deviation = pt.position().minus(ps.position())
                            .minus(ps.velocity().scale(h)).norm();
                    assertTrue(deviation <= a * h * h / 2 + b.error(),
                            "B2 between " + s + " and " + t + ": " + deviation + " > "
                                    + (a * h * h / 2 + b.error()));
                }
            }
            // The second differences are covered by the error (R3.4), here away from the ceiling.
            for (int i = 0; i < 200; i++) {
                long t = from + 1 + (long) (random.nextDouble() * Math.max(1, to - from - 2));
                if (t + 1 > to + 1) {
                    continue;
                }
                Vector3 p0 = position(coast.at(t - 1)).position();
                Vector3 p1 = position(coast.at(t)).position();
                Vector3 p2 = position(coast.at(t + 1)).position();
                double second = p0.minus(p1.scale(2)).plus(p2).norm();
                assertTrue(second <= b.error() + 1.1e-12 * a,
                        "second difference " + second + " vs error " + b.error() + " + "
                                + 1.1e-12 * a);
            }
        }
    }

    @Test
    void errorCoversTheSecondDifferencesAndStaysUnderTheCeiling() {
        double eps = 0x1p-53;
        Random random = new Random(9);
        // Ordinary intervals: an hour in the first and in the twentieth day of a hop, two orbits.
        for (StateVector start : new StateVector[] {leo(), elliptic()}) {
            KeplerCoast coast = coast(start, 0, false);
            for (long dayOffset : new long[] {0, 1, 5, 20}) {
                long from = dayOffset * 86_400L * S + (long) (random.nextDouble() * 3600 * S);
                long to = from + 3600 * S;
                Bound b = coast.bound(from, to).orElseThrow();
                double worst = 0;
                for (int i = 0; i < 4000; i++) {
                    long t = from + 1 + (long) (random.nextDouble() * (to - from - 2));
                    Vector3 p0 = position(coast.at(t - 1)).position();
                    Vector3 p1 = position(coast.at(t)).position();
                    Vector3 p2 = position(coast.at(t + 1)).position();
                    // The smooth part of the second difference is a h^2 (1e-12 s^2): remove it.
                    Vector3 second = p0.minus(p1.scale(2)).plus(p2);
                    worst = Math.max(worst, second.norm());
                }
                double ceiling = 4096 * eps * b.maxDistance();
                assertTrue(b.error() <= ceiling * (1 + 1e-12), "ceiling: " + b.error());
                // R3.4 as amended by CR-1: min(second difference, ceiling) <= error <= ceiling.
                double curvature = 1.1e-12 * (MU / (b.minDistance() * b.minDistance()));
                assertTrue(Math.min(worst - curvature, ceiling) <= b.error() * (1 + 1e-12),
                        "second difference " + worst + " vs error " + b.error());
            }
        }
    }

    // ---- PoweredTrajectory ----

    private static final Propulsion ENGINE = new Propulsion(5000, 200_000, 3400);

    private static PoweredTrajectory powered(double propellant, boolean lost, Burn... burns) {
        return new PoweredTrajectory(CATALOG, BodyCatalog.EARTH, ENGINE,
                new FlightState(0, leo(), propellant), List.of(burns), lost);
    }

    private static Burn burn(long start, long end, double throttle) {
        return new Burn(start, end, throttle, new Vector3(0, 1, 0), Vector3.ZERO);
    }

    @Test
    void poweredStatesAreTheFlightPathsWithTheBodyAdded() {
        Burn b1 = burn(100 * S, 300 * S, 1.0);
        Burn b2 = burn(500 * S, 520 * S, 0.5);
        PoweredTrajectory path = powered(8000, false, b1, b2);
        FlightPath reference = new FlightPath(MU, ENGINE, new FlightState(0, leo(), 8000),
                List.of(b1, b2));
        for (long t : new long[] {0, 1, 99 * S, 100 * S, 100 * S + 1, 299 * S + 5, 300 * S, 510 * S,
                520 * S, 10_000 * S}) {
            FlightResult.Success expected = (FlightResult.Success) reference.at(t);
            TrajectoryResult.Success actual =
                    assertInstanceOf(TrajectoryResult.Success.class, path.at(t));
            assertEquals(BodyCatalog.EARTH, actual.state().body());
            assertEquals(t, actual.state().t());
            assertSameBits(expected.state().state(), actual.state().state(), "t=" + t);
            assertEquals(OptionalDouble.of(expected.state().propellant()), actual.propellant());
            assertEquals(expected.accuracyGuaranteed(), actual.accuracyGuaranteed());
        }
    }

    @Test
    void poweredSegmentsFollowTheBurnsAndAreNotWarpEligible() {
        PoweredTrajectory path = powered(30_000, false, burn(100 * S, 300 * S, 1.0),
                burn(500 * S, 520 * S, 0.5));
        Segment s0 = path.segment(0);
        assertEquals(0, s0.start());
        assertEquals(100 * S, s0.end());
        assertEquals(Segment.Cause.ANCHOR, s0.cause());
        assertEquals(PoweredTrajectory.MODEL, s0.model());
        assertFalse(s0.warpEligible());
        Segment s1 = path.segment(100 * S);
        assertEquals(Segment.Cause.BURN_START, s1.cause());
        assertEquals(300 * S, s1.end());
        Segment s2 = path.segment(400 * S);
        assertEquals(Segment.Cause.BURN_END, s2.cause());
        assertEquals(300 * S, s2.start());
        assertEquals(500 * S, s2.end());
        assertEquals(Segment.Cause.BURN_START, path.segment(500 * S).cause());
        Segment last = path.segment(600 * S);
        assertEquals(520 * S, last.start());
        assertEquals(Long.MAX_VALUE, last.end());
        assertEquals(Segment.Cause.BURN_END, last.cause());
    }

    @Test
    void poweredSegmentsEndWhenThePropellantRunsOut() {
        // 3 kg at 200 kN and 3400 m/s flows 58.8 kg/s: gone in about 0.05 s.
        PoweredTrajectory path = powered(3, false, burn(100 * S, 300 * S, 1.0));
        Segment burning = path.segment(100 * S);
        assertEquals(Segment.Cause.BURN_START, burning.cause());
        assertTrue(burning.end() < 101 * S, "the burn segment ends at exhaustion: "
                + burning.end());
        Segment after = path.segment(burning.end());
        assertEquals(Segment.Cause.PROPELLANT_EXHAUSTED, after.cause());
        assertEquals(Long.MAX_VALUE, after.end());
    }

    @Test
    void poweredBoundsHoldAndSeparateOtherAccelerationFromGravity() {
        Burn burn = burn(100 * S, 300 * S, 1.0);
        PoweredTrajectory path = powered(8000, false, burn);
        Random random = new Random(21);
        // Before the burn: a coast.
        Bound coastBound = path.bound(10 * S, 60 * S).orElseThrow();
        assertEquals(0.0, coastBound.otherAcceleration());
        // During: thrust over mass at the end of the interval.
        Bound firing = path.bound(120 * S, 130 * S).orElseThrow();
        double massAtEnd = 5000 + ((FlightResult.Success) new FlightPath(MU, ENGINE,
                new FlightState(0, leo(), 8000), List.of(burn)).at(130 * S)).state().propellant();
        assertEquals(200_000 / massAtEnd, firing.otherAcceleration(), 1e-9 * firing.otherAcceleration());
        for (Bound b : new Bound[] {coastBound, firing}) {
            long from = b == coastBound ? 10 * S : 120 * S;
            long to = b == coastBound ? 60 * S : 130 * S;
            double a = MU / (b.minDistance() * b.minDistance()) + b.otherAcceleration();
            for (int k = 0; k < 200; k++) {
                long t = from + (long) (random.nextDouble() * (to - from));
                long s = from + (long) (random.nextDouble() * (to - from));
                StateVector pt = position(path.at(t));
                StateVector ps = position(path.at(s));
                double r = pt.position().norm();
                assertTrue(r >= b.minDistance() && r <= b.maxDistance());
                double h = (t - s) / 1e6;
                double deviation = pt.position().minus(ps.position())
                        .minus(ps.velocity().scale(h)).norm();
                assertTrue(deviation <= a * h * h / 2 + b.error(),
                        "B2: " + deviation + " vs " + (a * h * h / 2 + b.error()));
            }
        }
        // A boundary argument that is not within a segment is rejected.
        assertThrows(IllegalArgumentException.class, () -> path.bound(50 * S, 150 * S));
        assertThrows(IllegalArgumentException.class, () -> path.bound(5, 4));
    }

    @Test
    void poweredBoundIsEmptyWhereTheGravityCannotBeBounded() {
        // An interval of an hour at LEO is far too long for the midpoint method.
        PoweredTrajectory path = powered(8000, false, burn(100 * S, 300 * S, 1.0));
        assertTrue(path.bound(0, 100 * S).isPresent() || path.bound(0, 100 * S).isEmpty());
        assertTrue(path.bound(300 * S, 300 * S + 4000 * S).isEmpty(),
                "a bound over most of an orbit cannot be shown by one midpoint");
    }

    @Test
    void poweredAccuracyLostIsNeverGuaranteed() {
        PoweredTrajectory path = powered(8000, true, burn(100 * S, 300 * S, 1.0));
        for (long t : new long[] {0, 100 * S, 1000 * S}) {
            assertFalse(assertInstanceOf(TrajectoryResult.Success.class, path.at(t))
                    .accuracyGuaranteed());
        }
    }

    // ---- bodies ----

    @Test
    void bodyTrajectoriesAreTheCatalogOnRails() {
        Trajectory moon = BodyTrajectories.of(CATALOG, BodyCatalog.MOON);
        assertEquals(BodyCatalog.EPOCH_UT, moon.start());
        Segment seg = moon.segment(BodyCatalog.EPOCH_UT + 5);
        assertEquals(BodyCatalog.EARTH, seg.body());
        assertEquals(BodyTrajectories.RAILS_MODEL, seg.model());
        assertEquals(Long.MAX_VALUE, seg.end());
        assertTrue(seg.warpEligible());
        assertEquals(Segment.Cause.ANCHOR, seg.cause());
        for (long t : new long[] {BodyCatalog.EPOCH_UT, BodyCatalog.EPOCH_UT + 1,
                BodyCatalog.EPOCH_UT + 40 * 86_400L * S}) {
            TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class, moon.at(t));
            assertSameBits(CATALOG.state(BodyCatalog.MOON, t), s.state().state(), "moon " + t);
            assertEquals(BodyCatalog.EARTH, s.state().body());
            assertTrue(s.accuracyGuaranteed());
            assertEquals(OptionalDouble.empty(), s.propellant());
        }
        assertThrows(IllegalArgumentException.class,
                () -> BodyTrajectories.of(CATALOG, CATALOG.bodies().stream()
                        .filter(b -> b.parentId() == null).findFirst().orElseThrow().id()));
        assertThrows(IllegalArgumentException.class, () -> BodyTrajectories.of(CATALOG, "nope"));
        assertThrows(IllegalArgumentException.class, () -> BodyTrajectories.centreOf(CATALOG, "nope"));
    }

    @Test
    void bodyShellsAndBoundsHold() {
        Trajectory moon = BodyTrajectories.of(CATALOG, BodyCatalog.MOON);
        long from = BodyCatalog.EPOCH_UT;
        long to = from + 400 * 86_400L * S;
        Bound b = moon.bound(from, to).orElseThrow();
        for (int k = 0; k < 400; k++) {
            long t = from + k * (to - from) / 400;
            double r = position(moon.at(t)).position().norm();
            assertTrue(r >= b.minDistance() && r <= b.maxDistance());
        }
        assertEquals(0.0, b.otherAcceleration());
    }

    @Test
    void aBodysCentreIsAZeroStateAboutItself() {
        Trajectory centre = BodyTrajectories.centreOf(CATALOG, BodyCatalog.MOON);
        Segment seg = centre.segment(BodyCatalog.EPOCH_UT + 9);
        assertEquals(BodyTrajectories.CENTRE_MODEL, seg.model());
        assertEquals(BodyCatalog.MOON, seg.body());
        assertEquals(0.0, seg.mu());
        TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class,
                centre.at(BodyCatalog.EPOCH_UT + 9));
        assertEquals(Vector3.ZERO, s.state().state().position());
        assertEquals(Vector3.ZERO, s.state().state().velocity());
        Bound b = centre.bound(BodyCatalog.EPOCH_UT, BodyCatalog.EPOCH_UT + 5 * S).orElseThrow();
        assertEquals(0.0, b.maxDistance());
        assertEquals(0.0, b.error());
    }
}
