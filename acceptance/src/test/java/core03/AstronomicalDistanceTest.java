package core03;

import org.junit.jupiter.api.Test;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.frames.ShipFrame;
import spacemod.frames.ShipState;
import spacemod.orbit.Vector3;

/**
 * Acceptance criterion 3: ship-to-native and native-to-ship with the region origin about 1.5e11 m
 * from the central body and the craft within 1 km of it, held to the local accuracy of R9.
 * (The sibling conversion of the same criterion is in {@link BodyFramesTest}.)
 */
class AstronomicalDistanceTest {
    private static final int N = 4000;

    private record Setup(RegionFrame region, ShipFrame ship) {}

    private static Setup setup(Gen g) {
        Vector3 ro = g.ofNorm(g.uniform(1.45e11, 1.55e11));
        Vector3 vo = g.ofNorm(g.uniform(2.9e4, 3.1e4));
        long t = g.instant();
        RegionFrame region = new RegionFrame(g.within(2e4), Gen.astro(Gen.BODY, t, ro, vo));
        ShipFrame ship = new ShipFrame(Gen.astro(Gen.BODY, t, ro.plus(g.within(999)), vo.plus(g.within(10))),
                g.rotation(), g.omega(), g.within(100));
        return new Setup(region, ship);
    }

    @Test
    void shipToNativeAt1au() {
        Tally tally = new Tally("AC3.ship-to-native-at-1au");
        Gen g = new Gen(0xC0330L);
        for (int c = 0; c < N; c++) {
            Setup s = setup(g);
            ShipState p = new ShipState(s.ship.referencePoint().plus(g.within(100)), g.within(10));
            AccuracyTest.checkShipToNative(tally, c, s.region, s.ship, p);
        }
        tally.finish();
    }

    @Test
    void nativeToShipAt1au() {
        Tally tally = new Tally("AC3.native-to-ship-at-1au");
        Gen g = new Gen(0xC0331L);
        for (int c = 0; c < N; c++) {
            Setup s = setup(g);
            NativeState n = new NativeState(s.region.anchor().plus(g.within(1100)), g.within(20));
            AccuracyTest.checkNativeToShip(tally, c, s.region, s.ship, n);
        }
        tally.finish();
    }
}
