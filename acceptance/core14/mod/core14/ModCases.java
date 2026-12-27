package core14;

import java.util.Random;
import spacemod.frames.AstroState;

/** Anchors about the catalog bodies for {@code core14mod}, radial and failing ones included. */
public final class ModCases {
    private ModCases() {}

    public static AstroState anchor(Random g, int i) {
        int body = i % 3;
        long t = g.nextBoolean() ? 0 : (long) (g.nextDouble() * 1e18);
        if (i % 50 == 0) {
            return Paths.anchor(Paths.BODIES[body], t, new double[] {Paths.radius(body) * 2, 0, 0, i % 100 == 0 ? 0 : 50, 0, 0});
        }
        if (i % 50 == 1) {
            return Paths.anchor(Paths.BODIES[body], t, new double[] {Paths.radius(body) * 20, 0, 0, -10, 1e-6, 0});
        }
        Orbit o = Paths.draw(g, body, Paths.Family.values()[i % 7]);
        return o == null ? null : Paths.anchor(Paths.BODIES[body], t, o.s);
    }
}
