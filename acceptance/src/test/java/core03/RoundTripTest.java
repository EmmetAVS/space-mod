package core03;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFixedFrame;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.frames.ShipFrame;
import spacemod.frames.ShipState;
import spacemod.orbit.Vector3;

/** Acceptance criterion 4: each round trip of the task spec's table, in its stated setting. */
class RoundTripTest {
    private static final int N = 5000;

    @Test
    void shipNativeShip() {
        Tally tally = new Tally("AC4.ship-native-ship");
        Gen g = new Gen(0xC0340L);
        for (int c = 0; c < N; c++) {
            Vector3 ro = g.ofNorm(1.496e11);
            Vector3 vo = g.within(3.1e4);
            long t = g.instant();
            RegionFrame region = new RegionFrame(g.within(2e4), Gen.astro(Gen.BODY, t, ro, vo));
            ShipFrame ship = new ShipFrame(Gen.astro(Gen.BODY, t, ro.plus(g.within(999)), vo.plus(g.within(9.99))),
                    g.rotation(), g.within(1), g.within(100));
            ShipState start = new ShipState(ship.referencePoint().plus(g.within(99.9)), g.within(10));
            List<Object> in = List.of(region, ship, start);
            try {
                ShipState end = region.toShip(ship, region.toNative(ship, start));
                tally.within(c, "position", in, start.position(), end.position(), 1e-9);
                tally.within(c, "velocity", in, start.velocity(), end.velocity(), 1e-9);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    private static void nativeAstroNative(String id, long seed, double originDistance, double positionTolerance) {
        Tally tally = new Tally(id);
        Gen g = new Gen(seed);
        for (int c = 0; c < N; c++) {
            RegionFrame region = new RegionFrame(g.within(2e4),
                    Gen.astro(Gen.BODY, g.instant(), g.ofNorm(originDistance), g.within(3.1e4)));
            NativeState start = new NativeState(region.anchor().plus(g.within(999.9)), g.within(100));
            List<Object> in = List.of(region, start);
            try {
                NativeState end = region.toNative(region.toAstro(start));
                tally.within(c, "position", in, start.position(), end.position(), positionTolerance);
                tally.within(c, "velocity", in, start.velocity(), end.velocity(), 1e-9);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void nativeAstroNativeNearEarth() {
        nativeAstroNative("AC4.native-astro-native-7e6", 0xC0341L, 7e6, 2e-8);
    }

    @Test
    void nativeAstroNativeAt1au() {
        nativeAstroNative("AC4.native-astro-native-1au", 0xC0342L, 1.496e11, 1e-4);
    }

    @Test
    void shipAstroShip() {
        Tally tally = new Tally("AC4.ship-astro-ship");
        Gen g = new Gen(0xC0343L);
        for (int c = 0; c < N; c++) {
            ShipFrame ship = new ShipFrame(Gen.astro(Gen.BODY, g.instant(), g.ofNorm(1.496e11), g.within(3.1e4)),
                    g.rotation(), g.within(1), g.within(100));
            ShipState start = new ShipState(ship.referencePoint().plus(g.within(99.9)), g.within(10));
            List<Object> in = List.of(ship, start);
            try {
                ShipState end = ship.toShip(ship.toAstro(start));
                tally.within(c, "position", in, start.position(), end.position(), 1e-4);
                tally.within(c, "velocity", in, start.velocity(), end.velocity(), 2e-4);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void inertialFixedInertial() {
        Tally tally = new Tally("AC4.inertial-fixed-inertial");
        Gen g = new Gen(0xC0344L);
        long century = 3_155_760_000_000_000L;
        for (int c = 0; c < N; c++) {
            Vector3 k = g.unit();
            Vector3 other;
            do {
                other = g.unit();
            } while (k.cross(other).norm() < 0.1);
            Vector3 ref = k.cross(other);
            ref = ref.scale(1 / ref.norm());
            double rate = 7.2921150e-5 * g.uniform(0.99, 1.01);
            BodyFixedFrame frame = new BodyFixedFrame(Gen.BODY, k, ref, rate, g.uniform(-Math.PI, Math.PI));
            long t = c % 50 == 0 ? (c % 100 == 0 ? century : -century) : (long) g.uniform(-century, century);
            AstroState start = Gen.astro(Gen.BODY, t, g.ofNorm(6.4e6), g.within(1e4));
            List<Object> in = List.of("k", k, "ref", ref, "rate", rate, start);
            try {
                AstroState end = frame.toInertial(frame.toFixed(start), t);
                tally.within(c, "position", in, start.state().position(), end.state().position(), 1e-6);
                tally.within(c, "velocity", in, start.state().velocity(), end.state().velocity(), 1e-8);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void earthSunEarth() {
        Tally tally = new Tally("AC4.earth-sun-earth");
        Gen g = new Gen(0xC0345L);
        BodyTree tree = BodyTree.of(new BodyCatalog());
        for (int c = 0; c < N; c++) {
            long t = (long) g.uniform(-2_592_000_000_000L, 2_592_000_000_000L);
            AstroState start = Gen.astro(BodyCatalog.EARTH, t, g.ofNorm(7e6), g.within(1e4));
            try {
                AstroState end = BodyFrames.convert(tree, BodyFrames.convert(tree, start, BodyCatalog.SUN),
                        BodyCatalog.EARTH);
                tally.within(c, "position", start, start.state().position(), end.state().position(), 1e-4);
                tally.within(c, "velocity", start, start.state().velocity(), end.state().velocity(), 1e-9);
            } catch (RuntimeException e) {
                tally.error(c, start, e);
            }
        }
        tally.finish();
    }
}
