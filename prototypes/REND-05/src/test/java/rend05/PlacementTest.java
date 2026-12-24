package rend05;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import rend05.view.CraftHistory;
import rend05.view.CraftRecord;
import rend05.view.Placement;
import rend05.view.TrackTable;
import rend05.view.ViewFrame;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Placement against values computed here, not by the code under test. */
class PlacementTest {
    private static final Body EARTH = Bodies.CATALOG.body(BodyCatalog.EARTH);
    private static final double R = EARTH.radius() + 400_000;
    private static final double SPEED = Math.sqrt(EARTH.mu() / R);
    private static final UUID ID = new UUID(1, 1);

    /** Position and velocity, integrated directly: fourth-order Runge-Kutta in 1 ms steps. */
    private static double[] integrate(double[] s, double mu, double seconds, double[] thrust) {
        double[] y = s.clone();
        int steps = (int) Math.ceil(Math.abs(seconds) / 0.001);
        double h = steps == 0 ? 0 : seconds / steps;
        for (int i = 0; i < steps; i++) {
            double[] k1 = derivative(y, mu, thrust);
            double[] k2 = derivative(step(y, k1, h / 2), mu, thrust);
            double[] k3 = derivative(step(y, k2, h / 2), mu, thrust);
            double[] k4 = derivative(step(y, k3, h), mu, thrust);
            for (int j = 0; j < 6; j++) {
                y[j] += h / 6 * (k1[j] + 2 * k2[j] + 2 * k3[j] + k4[j]);
            }
        }
        return y;
    }

    private static double[] derivative(double[] y, double mu, double[] thrust) {
        double r = Math.sqrt(y[0] * y[0] + y[1] * y[1] + y[2] * y[2]);
        double f = -mu / (r * r * r);
        return new double[] {y[3], y[4], y[5], f * y[0] + thrust[0], f * y[1] + thrust[1], f * y[2] + thrust[2]};
    }

    private static double[] step(double[] y, double[] k, double h) {
        double[] out = new double[6];
        for (int i = 0; i < 6; i++) {
            out[i] = y[i] + h * k[i];
        }
        return out;
    }

    private static AstroState state(long t, double[] y) {
        return new AstroState(EARTH.id(), t,
                new StateVector(new Vector3(y[0], y[1], y[2]), new Vector3(y[3], y[4], y[5])));
    }

    private static CraftRecord record(AstroState anchor, long t) {
        return new CraftRecord(ID, anchor, t, Quat.IDENTITY, Vec.ZERO, 0, false, Vec.ZERO);
    }

    private static CraftHistory history(CraftRecord... records) {
        CraftHistory history = new CraftHistory();
        for (CraftRecord record : records) {
            history.add(record);
        }
        return history;
    }

    @Test
    void positionIsTheTrueRelativePositionFromFiftyMetresToAHundredKilometres() {
        double[] viewer = {R, 0, 0, 0, SPEED, 0};
        Random random = new Random(1);
        double worst = 0;
        for (double distance : new double[] {50, 150, 2_000, 20_000, 100_000}) {
            double[] other = {R + distance * 0.3, -distance * 0.9, distance * 0.3,
                    random.nextDouble() * 100 - 50, SPEED - 300, random.nextDouble() * 100 - 50};
            double seconds = 3.7;
            long t = 3_700_000;
            AstroState viewerState = history(record(state(0, viewer), 0)).at(t).orElseThrow().state();
            AstroState otherState = history(record(state(0, other), 0)).at(t).orElseThrow().state();
            double[] v = integrate(viewer, EARTH.mu(), seconds, new double[3]);
            double[] o = integrate(other, EARTH.mu(), seconds, new double[3]);
            Vec point = new Vec(100_000.5, 128, -7.25);
            Vec drawn = Placement.nativePosition(new ViewFrame(point, viewerState), otherState);
            // M (X, Y, Z) = (X, Z, −Y), written out.
            Vec expected = point.add(new Vec(o[0] - v[0], o[2] - v[2], -(o[1] - v[1])));
            worst = Math.max(worst, drawn.sub(expected).length());
        }
        System.out.printf("placement: worst position error %.2e m%n", worst);
        assertTrue(worst < 1e-3);
    }

    @Test
    void depthScalingLeavesThePictureAlone() {
        double focal = 540 / Math.tan(Math.toRadians(35));
        Random random = new Random(2);
        double worst = 0;
        for (double far : new double[] {128, 640, 1024}) {
            for (int i = 0; i < 20_000; i++) {
                double distance = Math.pow(10, 1 + random.nextDouble() * 4);
                // A hull corner: somewhere in front of the eye.
                double x = (random.nextDouble() - 0.5) * distance;
                double y = (random.nextDouble() - 0.5) * distance * 0.5;
                double z = distance;
                double length = Math.sqrt(x * x + y * y + z * z);
                double s = Placement.depthScale(length, far);
                // Narrowed to float after scaling, as the renderer does.
                float fx = (float) (x * s);
                float fy = (float) (y * s);
                float fz = (float) (z * s);
                worst = Math.max(worst, Math.hypot(focal * fx / fz - focal * x / z, focal * fy / fz - focal * y / z));
                assertTrue(length * s <= far - 32 + 1e-9, "inside the far plane");
            }
        }
        System.out.printf("depth scaling: worst move on screen %.2e pixel%n", worst);
        assertTrue(worst < 0.01);
    }

    @Test
    void depthScalingKeepsTheOrder() {
        for (double far : new double[] {128, 640}) {
            double last = 0;
            for (double d = 1; d < 200_000; d *= 1.001) {
                double scaled = d * Placement.depthScale(d, far);
                assertTrue(scaled > last, "farther stays farther at " + d);
                last = scaled;
            }
        }
    }

    @Test
    void theHullBecomesAPointBetweenFourAndTwoPixels() {
        double focal = TrackTable.PIXELS_PER_RADIAN;
        assertEquals(13 * focal / 1000, Placement.hullPixels(1000, focal), 1e-9);
        assertEquals(1, Placement.hullShare(2_000, focal));
        assertEquals(0, Placement.hullShare(6_000, focal));
        assertTrue(Placement.hullShare(3_500, focal) > 0 && Placement.hullShare(3_500, focal) < 1);
        assertTrue(Placement.pointBrightness(20_000) >= 0.6);
    }

    @Test
    void theEarthHidesNothingWithinRangeAtOrbitalHeight() {
        AstroState viewer = state(0, new double[] {R, 0, 0, 0, SPEED, 0});
        for (double angle = 0; angle < 2 * Math.PI; angle += 0.1) {
            AstroState craft = state(0, new double[] {R + 100_000 * Math.cos(angle), 100_000 * Math.sin(angle), 0,
                    0, SPEED, 0});
            assertFalse(Placement.hidden(Bodies.CATALOG, viewer, craft), "at " + angle);
        }
        // The other side of the Earth.
        assertTrue(Placement.hidden(Bodies.CATALOG, viewer, state(0, new double[] {-R, 1, 0, 0, SPEED, 0})));
    }

    @Test
    void theMoonHidesByItsHorizon() {
        Body moon = Bodies.CATALOG.body(BodyCatalog.MOON);
        double radius = moon.radius();
        for (double[] heights : new double[][] {{1_000, 1_000}, {10, 1_000}, {30, 30}}) {
            double a = radius + heights[0];
            double b = radius + heights[1];
            // The line between them touches the sphere when the angles to the horizon add up.
            double limit = Math.acos(radius / a) + Math.acos(radius / b);
            for (double[] each : new double[][] {{0.999, 0}, {1.001, 1}}) {
                double angle = limit * each[0];
                AstroState from = new AstroState(moon.id(), 0,
                        new StateVector(new Vector3(a, 0, 0), Vector3.ZERO));
                AstroState to = new AstroState(moon.id(), 0,
                        new StateVector(new Vector3(b * Math.cos(angle), b * Math.sin(angle), 0), Vector3.ZERO));
                assertEquals(each[1] == 1, Placement.hidden(Bodies.CATALOG, from, to),
                        heights[0] + " and " + heights[1] + " m up, at " + each[0] + " of the horizon");
            }
        }
        System.out.printf("Moon: two craft 1 km up lose each other at %.1f km%n",
                2 * Math.sqrt((radius + 1000) * (radius + 1000) - radius * radius) / 1000);
    }

    @Test
    void aKickIsShownAtItsOwnTimeAndNotEarlier() {
        double[] start = {R, 0, 0, 0, SPEED, 0};
        double[] atKick = integrate(start, EARTH.mu(), 2, new double[3]);
        double[] kicked = atKick.clone();
        kicked[3] += 40;
        CraftHistory history = history(record(state(0, start), 0), record(state(2_000_000, kicked), 2_000_000));
        for (long t : new long[] {500_000, 1_999_999, 2_000_001, 2_400_000}) {
            double[] truth = t < 2_000_000 ? integrate(start, EARTH.mu(), t / 1e6, new double[3])
                    : integrate(kicked, EARTH.mu(), t / 1e6 - 2, new double[3]);
            CraftHistory copy = history(record(state(0, start), 0), record(state(2_000_000, kicked), 2_000_000));
            Vector3 p = copy.at(t).orElseThrow().state().state().position();
            assertTrue(p.minus(new Vector3(truth[0], truth[1], truth[2])).norm() < 1e-3, "at " + t);
        }
        assertEquals(2, history.size());
    }

    /**
     * A burn seen through the server's send rule: the client, with what it was sent and a display
     * 100 ms behind, against the powered motion integrated directly.
     */
    @Test
    void aBurnSentByTheSendRuleIsDrawnWhereItIs() {
        for (double distance : new double[] {200, 5_000, 60_000}) {
            double[] thrust = {0, 20, 0};
            double[] y = {R, 0, 0, 0, SPEED, 0};
            TrackTable table = new TrackTable();
            rend05.view.ClientTable client = new rend05.view.ClientTable();
            AstroState viewer = state(0, new double[] {R - distance, 0, 0, 0, SPEED, 0});
            double[][] truth = new double[201][];
            int sent = 0;
            double worstPixels = 0;
            double worstNear = 0;
            for (int tick = 0; tick <= 200; tick++) {
                long t = tick * 50_000L;
                boolean burning = tick > 20 && tick <= 140;
                if (tick > 0) {
                    y = integrate(y, EARTH.mu(), 0.05, burning ? thrust : new double[3]);
                }
                truth[tick] = y.clone();
                AstroState anchor = burning || tick == 141 ? state(t, y) : null;
                CraftRecord was = table.current(ID).orElse(null);
                if (anchor == null) {
                    anchor = was == null || burning ? state(t, y) : was.anchor();
                }
                table.observe(new CraftRecord(ID, anchor, t, Quat.IDENTITY, Vec.ZERO, burning ? 1 : 0, burning,
                        Vec.ZERO));
                TrackTable.Update update = table.updateFor(new UUID(9, 9),
                        rend05.view.Coast.at(viewer, t).orElseThrow(), t);
                sent += update.records().size();
                client.apply(update);
                for (long display = t - 120_000; display < t - 60_000; display += 11_000) {
                    if (display < 0) {
                        continue;
                    }
                    int before = (int) (display / 50_000);
                    double[] exact = integrate(truth[before], EARTH.mu(), (display - before * 50_000L) / 1e6,
                            before >= 20 && before < 140 ? thrust : new double[3]);
                    Vector3 p = client.histories().get(ID).at(display).orElseThrow().state().state().position();
                    double error = p.minus(new Vector3(exact[0], exact[1], exact[2])).norm();
                    worstNear = Math.max(worstNear, error);
                    worstPixels = Math.max(worstPixels, error * TrackTable.PIXELS_PER_RADIAN / distance);
                }
            }
            System.out.printf("burn seen from %.0f m: %d records, worst %.4f m, %.3f pixel%n", distance, sent,
                    worstNear, worstPixels);
            assertTrue(worstNear < Math.max(0.1, 0.25 * distance / TrackTable.PIXELS_PER_RADIAN));
        }
    }

    @Test
    void aTurnIsDrawnAtTheSteeringRate() {
        double[] y = {R, 0, 0, 0, SPEED, 0};
        double rate = Math.toRadians(45);
        Vec axis = new Vec(0, 1, 0);
        TrackTable table = new TrackTable();
        rend05.view.ClientTable client = new rend05.view.ClientTable();
        AstroState anchor = state(0, y);
        int sent = 0;
        Quat rotation = Quat.IDENTITY;
        for (int tick = 0; tick <= 100; tick++) {
            long t = tick * 50_000L;
            boolean turning = tick > 10 && tick <= 70;
            if (turning) {
                rotation = rotation.mul(Quat.about(axis, rate * 0.05)).normalized();
            }
            Vec spin = turning ? axis.scale(rate) : Vec.ZERO;
            table.observe(new CraftRecord(ID, anchor, t, rotation, spin, 0, false, spin));
            TrackTable.Update update = table.updateFor(new UUID(9, 9), rend05.view.Coast.at(anchor, t).orElseThrow(), t);
            sent += update.records().size();
            client.apply(update);
            long display = t - 90_000;
            if (display < 0) {
                continue;
            }
            // The server's ticks turn it over (0.5 s, 3.5 s].
            double turned = rate * Math.clamp(display / 1e6 - 0.5, 0, 3);
            Vec nose = client.histories().get(ID).at(display).orElseThrow().rotation().apply(new Vec(0, 0, 1));
            Vec expected = new Vec(Math.sin(turned), 0, Math.cos(turned));
            assertTrue(nose.sub(expected).length() < 1e-6, "tick " + tick + ": " + nose + " for " + expected);
        }
        System.out.println("a 3 s turn: " + sent + " records");
        assertTrue(sent <= 6, "a steady turn costs no more than its start and end: " + sent);
    }
}
