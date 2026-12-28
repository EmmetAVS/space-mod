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
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The three providers against the contract of CORE-07 R2 and R3. */
class ProvidersTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();
    private static final double R_EARTH = CATALOG.body(BodyCatalog.EARTH).radius();
    private static final long S = 1_000_000L;
    private static final long MONTH = 30L * 86_400_000_000L;
    private static final long YEAR = 31_557_600_000_000L;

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
    void keplerCoastStatesAreThoseOfCoastBitForBit() {
        long anchorTime = 123_456_789L;
        KeplerCoast coast = coast(elliptic(), anchorTime, false);
        Coast one = Coast.of(coast.anchor(), MU);
        long[] offsets = {0, 1, S, MONTH - 1, MONTH, MONTH + 1, 2 * MONTH + 1, 5 * MONTH + 777, 1000 * YEAR,
            (1L << 62) - anchorTime, Long.MAX_VALUE - anchorTime};
        for (long offset : offsets) {
            long t = anchorTime + offset;
            assertSameBits(assertInstanceOf(CoastResult.Success.class, one.at(t)).state().state(),
                    position(coast.at(t)), "offset " + offset);
        }
    }

    @Test
    void aKeplerCoastIsOneSegmentWithoutEnd() {
        KeplerCoast coast = coast(leo(), 1000, false);
        Segment only = coast.segment(1000);
        assertEquals(new Segment(1000, Long.MAX_VALUE, BodyCatalog.EARTH, MU, KeplerCoast.MODEL, true,
                Segment.Cause.ANCHOR), only);
        for (long t : new long[] {1001, 1000 + MONTH - 1, 1000 + MONTH, 1L << 62, Long.MAX_VALUE}) {
            assertEquals(only, coast.segment(t));
        }
        assertThrows(IllegalArgumentException.class, () -> coast.segment(999));
        assertThrows(IllegalArgumentException.class, () -> coast.at(999));
        assertThrows(IllegalArgumentException.class, () -> coast.bound(999, 2000));
        assertThrows(IllegalArgumentException.class, () -> coast.bound(2001, 2000));
    }

    @Test
    void keplerCoastIsPure() {
        KeplerCoast coast = coast(elliptic(), 0, false);
        KeplerCoast again = coast(elliptic(), 0, false);
        long t = 3 * MONTH + 987_654;
        assertSameBits(position(coast.at(t)), position(again.at(t)), "two instances");
        assertSameBits(position(coast.at(t)), position(coast.at(t)), "repeated");
        // Asking later first does not change an earlier answer (P1).
        KeplerCoast late = coast(elliptic(), 0, false);
        late.at(1000 * YEAR);
        assertSameBits(position(coast.at(MONTH + 5)), position(late.at(MONTH + 5)), "history");
    }

    /** CORE-14 R6: B1, B2 and the tightness of both ends, for intervals of any length anywhere. */
    @Test
    void boundsHoldOverIntervalsOfAnyLength() {
        Random random = new Random(14);
        for (int n = 0; n < 1500; n++) {
            double e = switch (n % 5) {
                case 0 -> 1e-12 * random.nextDouble();
                case 1 -> 0.7 * random.nextDouble();
                case 2 -> 0.7 + 0.299 * random.nextDouble();
                case 3 -> 1 - Math.pow(10, -3 - 9 * random.nextDouble());
                default -> 1 + 9 * random.nextDouble();
            };
            double rp = R_EARTH * (0.6 + 5 * random.nextDouble());
            double nu = (e < 1 ? 3.1 : 0.9 * Math.acos(-1 / e)) * (2 * random.nextDouble() - 1);
            double p = rp * (1 + e);
            double w = Math.sqrt(MU / p);
            double d = p / (1 + e * Math.cos(nu));
            StateVector start = new StateVector(new Vector3(d * Math.cos(nu), d * Math.sin(nu), 0),
                    new Vector3(-w * Math.sin(nu), w * (e + Math.cos(nu)), 0));
            KeplerCoast coast = coast(start, 77, false);
            long from = 77 + (n % 3 == 0 ? 0 : (long) Math.pow(10, 18.6 * random.nextDouble()));
            long to = from + (long) Math.pow(10, 18.5 * random.nextDouble());
            Bound b = coast.bound(from, to).orElseThrow();
            PreparedCoast conic = new PreparedCoast(start, MU);
            List<Long> times = new java.util.ArrayList<>(List.of(from, to));
            for (int i = 0; i < 12; i++) {
                times.add(from + (long) (random.nextDouble() * (to - from)));
            }
            // The passages in the interval, where the least distance is.
            long index = conic.elliptic() ? conic.apsisBefore(77, from) : 0;
            for (int i = 0; i < (conic.elliptic() ? 6 : 1); i++) {
                long at = conic.apsis(77, index + i);
                if (at >= from && at <= to) {
                    times.add(at);
                }
            }
            double least = Double.POSITIVE_INFINITY;
            double accel = MU / (b.minDistance() * b.minDistance());
            for (long t : times) {
                StateVector q = position(coast.at(t));
                double r = q.position().norm();
                least = Math.min(least, r);
                assertTrue(r >= b.minDistance() && r <= b.maxDistance(), "B1 at " + t + " " + b + " r=" + r);
                for (long s : times) {
                    StateVector o = position(coast.at(s));
                    double h = (t - s) / 1e6;
                    assertTrue(q.position().minus(o.position()).minus(o.velocity().scale(h)).norm()
                            <= accel * h * h / 2 + b.error(), "B2 between " + s + " and " + t + " e=" + e);
                }
            }
            assertTrue(b.minDistance() >= (1 - 1e-8) * least, "loose: " + b + " least " + least + " e=" + e);
            double far = conic.elliptic() ? rp * (1 + e) / (1 - e)
                    : Math.max(position(coast.at(from)).position().norm(), position(coast.at(to)).position().norm());
            // rp and e are not quite the state's: 1 - e moves by a few roundings over itself.
            assertTrue(b.maxDistance() <= (1 + 1e-8 + 1e-14 / Math.abs(1 - e)) * far, "loose: " + b + " far " + far);
        }
    }

    @Test
    void thereIsNoBoundWithoutAState() {
        // Falls past the centre at far less than 10⁻⁶ of its distance after about 9 minutes.
        KeplerCoast fall = coast(new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 1e-3, 0)), 0, false);
        assertTrue(fall.bound(0, 100 * S).isPresent());
        assertEquals(Optional.empty(), fall.bound(0, YEAR));
        assertEquals(Optional.empty(), fall.bound(YEAR, 2 * YEAR));
        assertInstanceOf(TrajectoryResult.Failure.class, fall.at(YEAR));
        assertTrue(((TrajectoryResult.Failure) fall.at(YEAR)).reason().contains("UNSUPPORTED_MIN_DISTANCE"));
    }

    @Test
    void accuracyLostOrFailureNeverComesBack() {
        KeplerCoast lost = coast(leo(), 0, true);
        for (long t : new long[] {0, 1, MONTH, 4 * MONTH}) {
            TrajectoryResult.Success s = assertInstanceOf(TrajectoryResult.Success.class, lost.at(t));
            assertFalse(s.accuracyGuaranteed(), "at " + t);
        }
        KeplerCoast good = coast(leo(), 0, false);
        assertTrue(((TrajectoryResult.Success) good.at(0)).accuracyGuaranteed());
        assertTrue(((TrajectoryResult.Success) good.at(5 * MONTH)).accuracyGuaranteed());
    }

    @Test
    void aPropagationFailureIsAFailureValueForEveryLaterInstant() {
        // A state at the centre cannot be propagated.
        KeplerCoast broken = coast(new StateVector(new Vector3(1e-9, 0, 0), new Vector3(1e9, 0, 0)),
                0, false);
        long firstFailure = -1;
        for (long t = 0; t < 10 * MONTH; t += MONTH / 7) {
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

    /**
     * DR-003 finding 3: near a circle {@code sqrt(1 - h²/(μa))} is rounding noise, so the farthest
     * distance fell short of the apoapsis of an interval that contains it.
     */
    @Test
    void boundsOfNearlyCircularOrbitsReachTheApoapsis() {
        Random random = new Random(3);
        for (double e : new double[] {1e-9, 3e-9, 3e-8, 1e-7, 1e-6}) {
            for (int n = 0; n < 300; n++) {
                double a = R_EARTH + 200e3 + random.nextDouble() * 2_000e3;
                Vector3 x = unit(new Vector3(random.nextGaussian(), random.nextGaussian(),
                        random.nextGaussian()));
                Vector3 y = new Vector3(random.nextGaussian(), random.nextGaussian(),
                        random.nextGaussian());
                y = unit(y.minus(x.scale(x.dot(y))));
                // Starts at periapsis, so the apoapsis is half a period later.
                double rp = a * (1 - e);
                double vp = Math.sqrt(MU * (1 + e) / rp);
                KeplerCoast coast = coast(new StateVector(x.scale(rp), y.scale(vp)), 0, false);
                long half = Math.round(Math.PI * Math.sqrt(a * a * a / MU) * 1e6);
                long from = half - 200 * S;
                long to = half + 200 * S;
                Bound b = coast.bound(from, to).orElseThrow();
                for (long t = from; t <= to; t += 4 * S) {
                    double r = position(coast.at(t)).position().norm();
                    assertTrue(r >= b.minDistance() && r <= b.maxDistance(),
                            "B1 at e=" + e + ", t=" + t + ": r=" + r + " outside " + b);
                }
            }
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
                // R3.4 in the smooth range: second difference <= error <= ceiling.
                double curvature = 1.1e-12 * (MU / (b.minDistance() * b.minDistance()));
                assertTrue(worst - curvature <= b.error(),
                        "second difference " + worst + " vs error " + b.error());
            }
        }
    }

    /** R3.4 at one instant inside the interval of {@code b}, with no allowance for the floor. */
    private static void assertErrorCovers(Trajectory trajectory, Bound b, long t) {
        Vector3 p0 = position(trajectory.at(t - 1)).position();
        Vector3 p1 = position(trajectory.at(t)).position();
        Vector3 p2 = position(trajectory.at(t + 1)).position();
        double second = p0.minus(p1.scale(2)).plus(p2).norm();
        double ceiling = 0x1p-41 * b.maxDistance();
        assertTrue(b.error() <= ceiling * (1 + 1e-12), "ceiling: " + b.error());
        assertTrue(b.error() >= second,
                "second difference " + second + " at " + t + " vs error " + b.error()
                        + ", ceiling " + ceiling);
    }

    /**
     * Report R001, F1: far out on a hyperbola the computed positions jitter by about 140 ε r, far
     * more than the rounding of the elapsed time explains.
     */
    @Test
    void errorCoversTheJitterOfAFarOutHyperbola() {
        KeplerCoast coast = coast(new StateVector(
                new Vector3(-2.7685555294405017E7, -5.7792165654121436E7, -1.7877211780264E7),
                new Vector3(3630.8210296009033, 4134.525697723322, 1278.958673248343)), 0, false);
        long from = 1_929_512_163_012L;
        long to = 1_949_535_632_258L;
        Bound b = coast.bound(from, to).orElseThrow();
        assertErrorCovers(coast, b, 1_942_648_861_298L);
        for (long t = from + 1; t < to; t += (to - from) / 5000) {
            assertErrorCovers(coast, b, t);
        }
    }

    /**
     * R3.4 over random orbits of every shape, not only the few an error estimate was tuned on:
     * eccentricity up to 10, any anomaly, about the Earth, the Moon and the Sun.
     */
    @Test
    void errorCoversTheJitterOfRandomOrbits() {
        Random random = new Random(11);
        String[] bodies = {BodyCatalog.EARTH, "spacemod:moon", "spacemod:sun"};
        for (int n = 0; n < 3000; n++) {
            String body = bodies[n % bodies.length];
            double mu = CATALOG.body(body).mu();
            double rp = CATALOG.body(body).radius() * 1.02 * Math.pow(10, 2.5 * random.nextDouble());
            double e = random.nextDouble() * new double[] {0.1, 0.9, 1.1, 10}[random.nextInt(4)];
            double nu = (2 * random.nextDouble() - 1) * (e < 1 ? Math.PI : 0.9 * Math.acos(-1 / e));
            double p = rp * (1 + e);
            double r = p / (1 + e * Math.cos(nu));
            if (!(r > 0 && r < 1.4e13)) {
                continue;
            }
            Vector3 x = unit(new Vector3(random.nextGaussian(), random.nextGaussian(),
                    random.nextGaussian()));
            Vector3 y = new Vector3(random.nextGaussian(), random.nextGaussian(),
                    random.nextGaussian());
            y = unit(y.minus(x.scale(x.dot(y))));
            double k = Math.sqrt(mu / p);
            KeplerCoast coast = new KeplerCoast(CATALOG, new AstroState(body, 0, new StateVector(
                    x.scale(r * Math.cos(nu)).plus(y.scale(r * Math.sin(nu))),
                    x.scale(-k * Math.sin(nu)).plus(y.scale(k * (e + Math.cos(nu)))))), false);
            long from = 1 + (long) (random.nextDouble() * (MONTH - 3_600 * S));
            long to = from + (long) Math.pow(10, 2 + 7 * random.nextDouble());
            Optional<Bound> bound = coast.bound(from, to);
            // R3.4 promises the floor only for an interval in the smooth range.
            if (bound.isEmpty()
                    || bound.get().minDistance() < CATALOG.body(body).radius() / 2) {
                continue;
            }
            for (int i = 0; i < 20; i++) {
                long t = from + 1 + (long) (random.nextDouble() * (to - from - 2));
                assertErrorCovers(coast, bound.get(), t);
            }
        }
    }

    /**
     * Report R001's example of B2 failing on the Moon's rails, about 160 years from the epoch, when
     * the time was one double of seconds.
     */
    @Test
    void theMoonsRailsFarFromTheEpochStayOnTheirPath() {
        Trajectory moon = BodyTrajectories.of(CATALOG, BodyCatalog.MOON);
        long from = 5_045_846_399_999_993L;
        long to = 5_045_846_400_000_000L;
        Bound b = moon.bound(from, to).orElseThrow();
        double a = MU / (b.minDistance() * b.minDistance());
        for (long s = from; s <= to; s++) {
            StateVector ps = position(moon.at(s));
            for (long t = from; t <= to; t++) {
                double h = (t - s) / 1e6;
                double deviation = position(moon.at(t)).position().minus(ps.position())
                        .minus(ps.velocity().scale(h)).norm();
                assertTrue(deviation <= a * h * h / 2 + b.error(),
                        "B2 between " + s + " and " + t + ": " + deviation);
            }
            if (s > from && s < to) {
                assertErrorCovers(moon, b, s);
            }
        }
    }

    private static Vector3 unit(Vector3 v) {
        return v.scale(1 / v.norm());
    }

    /**
     * Report R001, F2: powered flight late after a burn, where the computed positions jittered to
     * within rounding of the ceiling. With exact time they are far below the error.
     */
    @Test
    void errorCoversTheJitterOfALongPoweredCoast() {
        StateVector s = new StateVector(
                new Vector3(3761414.9179280372, 5395627.479881196, 2281234.7093310473),
                new Vector3(-6350.102356371128, 3824.998803083286, 1617.1835556251988));
        PoweredTrajectory path = new PoweredTrajectory(CATALOG, BodyCatalog.EARTH,
                new Propulsion(1000, 3000, 3000), new FlightState(1000, s, 1000),
                List.of(new Burn(1000, 100_000_000L, 1, new Vector3(0, 1, 0), Vector3.ZERO)),
                false);
        Bound b = path.bound(5_562_322_044_403L, 5_562_322_045_637L).orElseThrow();
        assertErrorCovers(path, b, 5_562_322_045_468L);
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

    /**
     * A {@code PoweredTrajectory} segment can hold several of {@code FlightPath}'s intervals:
     * back-to-back burns, and burns after the tank is empty. CORE-11 R3 claims smoothness of one
     * interval only, so B2 and the floor on {@code error} are sampled across the boundaries.
     */
    @Test
    void poweredBoundsHoldAcrossBurnBoundariesInsideASegment() {
        Random random = new Random(17);
        double worst = 0;
        int checked = 0;
        for (int n = 0; n < 1500; n++) {
            double r = R_EARTH + 200e3 * Math.pow(10, 2.3 * random.nextDouble());
            Vector3 x = unit(new Vector3(random.nextGaussian(), random.nextGaussian(),
                    random.nextGaussian()));
            Vector3 y = new Vector3(random.nextGaussian(), random.nextGaussian(),
                    random.nextGaussian());
            y = unit(y.minus(x.scale(x.dot(y))));
            double speed = Math.sqrt(MU / r) * (0.7 + 0.6 * random.nextDouble());
            boolean runsDry = n % 3 == 0;
            // Back-to-back burns a few microseconds to tens of seconds long, then one more.
            long[] edges = new long[6];
            edges[0] = 1 + (long) (random.nextDouble() * 20 * S);
            for (int i = 1; i < edges.length; i++) {
                edges[i] = edges[i - 1] + 2 + (long) Math.pow(10, 7.3 * random.nextDouble());
            }
            List<Burn> burns = new java.util.ArrayList<>();
            for (int i = 0; i + 1 < edges.length; i++) {
                burns.add(new Burn(edges[i], edges[i + 1], 0.05 + 0.95 * random.nextDouble(),
                        unit(new Vector3(random.nextGaussian(), random.nextGaussian(),
                                random.nextGaussian())), Vector3.ZERO));
            }
            PoweredTrajectory path = new PoweredTrajectory(CATALOG, BodyCatalog.EARTH, ENGINE,
                    new FlightState(0, new StateVector(x.scale(r), y.scale(speed)),
                            runsDry ? 1 + 100 * random.nextDouble() : 40_000),
                    burns, false);
            // Intervals centred on a boundary of FlightPath, inside whatever segment holds it.
            for (int i = 0; i < edges.length; i++) {
                long edge = edges[i];
                long reach = (long) Math.pow(10, 0.5 + 8 * random.nextDouble());
                Segment segment = path.segment(Math.max(0, edge - 1));
                long from = Math.max(segment.start(), edge - reach);
                long to = Math.min(segment.end(), edge + reach);
                Optional<Bound> ob = path.bound(from, to);
                if (ob.isEmpty() || ob.get().minDistance() < R_EARTH / 2) {
                    continue;
                }
                Bound b = ob.get();
                double a = MU / (b.minDistance() * b.minDistance()) + b.otherAcceleration();
                List<Long> times = new java.util.ArrayList<>(List.of(from, to));
                for (long edgeInside : edges) {
                    for (long d = -1; d <= 1; d++) {
                        if (edgeInside + d >= from && edgeInside + d <= to) {
                            times.add(edgeInside + d);
                        }
                    }
                }
                for (int k = 0; k < 8; k++) {
                    times.add(from + (long) (random.nextDouble() * (to - from)));
                }
                for (long s : times) {
                    StateVector ps = position(path.at(s));
                    for (long t : times) {
                        double h = (t - s) / 1e6;
                        double deviation = position(path.at(t)).position().minus(ps.position())
                                .minus(ps.velocity().scale(h)).norm();
                        assertTrue(deviation <= a * h * h / 2 + b.error(),
                                "B2 between " + s + " and " + t + " across boundaries: "
                                        + (deviation - a * h * h / 2) + " > " + b.error());
                        worst = Math.max(worst, (deviation - a * h * h / 2) / b.error());
                    }
                    if (s > from && s < to) {
                        assertErrorCovers(path, b, s);
                    }
                }
                checked++;
            }
        }
        assertTrue(checked > 3000, "too few intervals checked: " + checked);
        System.out.println("B2 across burn boundaries: " + checked
                + " bounds, worst departure beyond A h^2/2 = " + worst + " of the error");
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

    /** BODY-03 R4: rails report the orbit parameter, and their bounds hold with it. */
    @Test
    void railsSegmentsAndBoundsUseTheOrbitParameter() {
        Random random = new Random(3);
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
            Trajectory rails = BodyTrajectories.of(CATALOG, id);
            double mu = rails.segment(BodyCatalog.EPOCH_UT).mu();
            assertEquals(CATALOG.orbitMu(id), mu);
            Bound b = rails.bound(BodyCatalog.EPOCH_UT, Long.MAX_VALUE).orElseThrow();
            double a = mu / (b.minDistance() * b.minDistance()) + b.otherAcceleration();
            for (int i = 0; i < 20_000; i++) {
                long t = 1 + random.nextLong(i % 2 == 0 ? 100 * YEAR : Long.MAX_VALUE / 2);
                assertErrorCovers(rails, b, t);
                // Up to a day either side, where B2's quadratic term dominates.
                long tau = random.nextLong(-86_400 * S, 86_400 * S);
                if (t + tau < BodyCatalog.EPOCH_UT) {
                    continue;
                }
                double s = tau / 1e6;
                StateVector p = position(rails.at(t));
                double off = position(rails.at(t + tau)).position()
                        .minus(p.position().plus(p.velocity().scale(s))).norm();
                assertTrue(off <= a * s * s / 2 + b.error(), id + " at " + t + " + " + tau);
            }
        }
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
