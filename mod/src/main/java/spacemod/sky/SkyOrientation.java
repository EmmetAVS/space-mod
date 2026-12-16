package spacemod.sky;

import spacemod.frames.BodyAxes;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;

/** The draw path's change of basis from body-fixed to Minecraft's native axes. */
public final class SkyOrientation {
    private SkyOrientation() {}

    /** The three native basis directions as columns, in shader uniform order. */
    public static float[] shaderMatrix(BodyAxes basis) {
        Vector3 i = NativeAxes.toNative(basis.primeMeridian());
        Vector3 j = NativeAxes.toNative(basis.east());
        Vector3 k = NativeAxes.toNative(basis.pole());
        return new float[] {
            (float) i.x(), (float) i.y(), (float) i.z(),
            (float) j.x(), (float) j.y(), (float) j.z(),
            (float) k.x(), (float) k.y(), (float) k.z()
        };
    }
}
