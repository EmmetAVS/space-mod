package body03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.Bound;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance criteria 3 and 5: R4 and R6. */
class RailsTest {
    private static final String[] BODIES = {B.EARTH, B.MOON};

    private static StateVector at(Trajectory t, long time) {
        return ((TrajectoryResult.Success) t.at(time)).state().state();
    }

    @Test
    void segmentsAndStates() {
        Random g = B.rng("segments");
        for (String id : BODIES) {
            Trajectory rails = BodyTrajectories.of(B.CATALOG, id);
            String parent = B.CATALOG.body(id).parentId();
            Segment want = new Segment(0, Long.MAX_VALUE, parent, B.orbitMu(id), BodyTrajectories.RAILS_MODEL,
                true, Segment.Cause.ANCHOR);
            for (int i = 0; i < 3000; i++) {
                long t = i == 0 ? 0 : i == 1 ? Long.MAX_VALUE - 1 : B.logMicros(g, 1, 9.2e18);
                assertEquals(want, rails.segment(t));
                TrajectoryResult.Success s = (TrajectoryResult.Success) rails.at(t);
                assertEquals(new AstroState(parent, t, B.CATALOG.state(id, t)), s.state());
                assertTrue(s.accuracyGuaranteed());
            }
            Segment centre = BodyTrajectories.centreOf(B.CATALOG, id).segment(0);
            assertEquals(0.0, centre.mu());
            assertEquals(id, centre.body());
        }
    }

    @Test
    void boundsHold() {
        Random g = B.rng("bounds");
        double worstFloor = 0;
        for (String id : BODIES) {
            Trajectory rails = BodyTrajectories.of(B.CATALOG, id);
            double mu = B.orbitMu(id);
            for (int i = 0; i < 1500; i++) {
                long from = i == 0 ? 0 : i % 3 == 0 ? (long) (g.nextDouble() * 9e18)
                    : B.logMicros(g, 1, 300.0 * B.YEAR);
                long width = i % 7 == 0 ? i % 5 : B.logMicros(g, 1, 500.0 * B.DAY);
                long to = from + width;
                Bound b = rails.bound(from, to).orElseThrow();
                assertTrue(b.minDistance() > 0 && b.minDistance() <= b.maxDistance(), b.toString());
                assertTrue(b.error() <= 4096 * B.EPS * b.maxDistance(), "ceiling " + b);
                assertTrue(b.error() >= 0 && b.otherAcceleration() >= 0);
                double acceleration = b.otherAcceleration() + mu / (b.minDistance() * b.minDistance());
                long[] ts = new long[48];
                for (int k = 0; k < ts.length; k++) {
                    ts[k] = k < 16 ? Math.min(to, from + k) : k < 32 ? Math.max(from, to - (k - 16))
                        : from + (long) (g.nextDouble() * width);
                }
                for (long t : ts) {
                    StateVector p = at(rails, t);
                    double r = p.position().norm();
                    assertTrue(r >= b.minDistance() && r <= b.maxDistance(), id + " B1 t=" + t + " " + r + " " + b);
                    if (t > from && t < to) {
                        double second = B.secondDifference(at(rails, t - 1).position(), p.position(),
                            at(rails, t + 1).position());
                        worstFloor = Math.max(worstFloor, second / b.error());
                        assertTrue(second <= b.error(), id + " floor t=" + t + " " + second + " " + b);
                    }
                }
                for (int k = 0; k < 96; k++) {
                    long s = ts[g.nextInt(ts.length)];
                    long t = k % 2 == 0 ? ts[g.nextInt(ts.length)]
                        : Math.max(from, Math.min(to, s + (g.nextBoolean() ? 1 : -1) * B.logMicros(g, 1, 1e10)));
                    double tau = (t - s) / 1e6;
                    double departure = B.departure(at(rails, s), at(rails, t), t - s);
                    assertTrue(departure <= acceleration * tau * tau / 2 + b.error(),
                        id + " B2 s=" + s + " t=" + t + " " + departure + " " + b);
                }
            }
        }
        System.out.println("BODY-03 rails: largest second difference over error " + worstFloor);
    }

    /** B3 with the segment's mu: the measured acceleration is that of the orbit parameter. */
    @Test
    void theMotionHasTheSegmentsParameter() {
        Random g = B.rng("b3");
        long h = 1000 * B.S;
        for (String id : BODIES) {
            Trajectory rails = BodyTrajectories.of(B.CATALOG, id);
            double mu = rails.segment(0).mu();
            for (int i = 0; i < 2000; i++) {
                long t = h + B.logMicros(g, 1, 100.0 * B.YEAR);
                Vector3 p = at(rails, t).position();
                Vector3 second = at(rails, t + h).position().minus(p)
                    .minus(p.minus(at(rails, t - h).position())).scale(1 / Math.pow(h / 1e6, 2));
                double r = p.norm();
                Vector3 residual = second.plus(p.scale(mu / (r * r * r)));
                assertTrue(residual.norm() <= 1e-5 * mu / (r * r), id + " t=" + t + " " + residual.norm() * r * r / mu);
            }
        }
    }

    /** R6: CORE-11 R3's S1 and S2 with K = 2048, mu the orbit parameter. */
    @Test
    void positionsAreSmooth() {
        Random g = B.rng("smooth");
        double k = 2048 * B.EPS;
        for (String id : BODIES) {
            double mu = B.orbitMu(id);
            double a = id.equals(B.EARTH) ? B.A_EARTH : B.A_MOON;
            double periapsis = a * (1 - (id.equals(B.EARTH) ? B.E_EARTH : B.E_MOON)) * (1 - 1e-8);
            double worst1 = 0;
            double worst2 = 0;
            for (int i = 0; i < 600; i++) {
                long c = i == 0 ? 600 : i == 1 ? Long.MAX_VALUE - 600 : i < 66 ? (1L << (i - 2 > 61 ? 61 : i - 2)) + 600
                    : i % 2 == 0 ? 600 + B.logMicros(g, 1, 9.2e18) : 600 + (long) (g.nextDouble() * 9.2e18);
                Vector3 before = B.CATALOG.state(id, c - 501).position();
                Vector3 now = B.CATALOG.state(id, c - 500).position();
                for (long t = c - 500; t < c + 500 && t < Long.MAX_VALUE; t++) {
                    Vector3 after = B.CATALOG.state(id, t + 1).position();
                    double ratio = B.secondDifference(before, now, after) / (k * now.norm());
                    worst1 = Math.max(worst1, ratio);
                    assertTrue(ratio <= 1, id + " S1 t=" + t + " " + ratio);
                    before = now;
                    now = after;
                }
                for (int j = 0; j < 60; j++) {
                    long s = c + (long) ((g.nextDouble() - 0.5) * 1000);
                    long reach = B.logMicros(g, 1, j % 6 == 0 ? 400.0 * B.DAY : 1000.0 * B.S);
                    long t = s > Long.MAX_VALUE - reach || g.nextBoolean() && s >= reach ? s - reach : s + reach;
                    if (t < 0) {
                        continue;
                    }
                    StateVector ps = B.CATALOG.state(id, s);
                    StateVector pt = B.CATALOG.state(id, t);
                    double tau = (t - s) / 1e6;
                    double m = reach < 1000 * B.S
                        ? Math.min(ps.position().norm(), pt.position().norm()) * (1 - 1e-6) : periapsis;
                    double excess = B.departure(ps, pt, t - s) - mu / (m * m) * tau * tau / 2;
                    double ratio = excess / (k * Math.max(ps.position().norm(), pt.position().norm()));
                    worst2 = Math.max(worst2, ratio);
                    assertTrue(ratio <= 1, id + " S2 s=" + s + " t=" + t + " " + ratio);
                }
            }
            System.out.println("BODY-03 smooth " + id + ": S1 " + 2048 * worst1 + " eps, S2 " + 2048 * worst2 + " eps");
        }
    }
}
