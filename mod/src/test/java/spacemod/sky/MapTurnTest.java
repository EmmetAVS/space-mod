package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MapTurnTest {
    private static SkyVector apply(float[] m, SkyVector v) {
        return new SkyVector(m[0] * v.x() + m[3] * v.y() + m[6] * v.z(),
                m[1] * v.x() + m[4] * v.y() + m[7] * v.z(),
                m[2] * v.x() + m[5] * v.y() + m[8] * v.z());
    }

    @Test
    void takesTheBakedMeridianToTheWantedOne() {
        SkyVector baked = SkyScene.MOON.primeMeridian();
        for (int degrees = -180; degrees < 180; degrees += 15) {
            double a = Math.toRadians(degrees);
            SkyVector wanted = new SkyVector(Math.cos(a), Math.sin(a), 0);
            float[] m = MapTurn.between(baked, wanted);
            SkyVector turned = apply(m, baked.toNative());
            assertEquals(Math.cos(a), turned.x(), 1e-6);
            assertEquals(0, turned.y(), 1e-6);
            assertEquals(-Math.sin(a), turned.z(), 1e-6);
            SkyVector north = apply(m, new SkyVector(0, 0, 1).toNative());
            assertEquals(1, north.y(), 1e-6);
        }
    }

    @Test
    void noTurnIsTheIdentity() {
        float[] m = MapTurn.between(SkyScene.MOON.primeMeridian(), SkyScene.MOON.primeMeridian());
        float[] identity = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        for (int i = 0; i < 9; i++) {
            assertEquals(identity[i], m[i], 1e-7);
        }
    }
}
