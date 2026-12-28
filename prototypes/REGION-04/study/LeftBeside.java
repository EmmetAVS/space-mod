import java.util.Locale;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Something at rest beside a station when it was last seen, then left to coast on an orbit of its
 * own: how far it is from its place beside the station later. 400 km circular Earth orbit.
 */
public final class LeftBeside {
    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        Body earth = new BodyCatalog().body(BodyCatalog.EARTH);
        double r = earth.radius() + 400_000;
        double v = Math.sqrt(earth.mu() / r);
        Vector3 p = new Vector3(r, 0, 0);
        Vector3 u = new Vector3(0, v, 0);
        System.out.println("offset at rest       10 min     1 h      8 h      24 h   (m from its place)");
        Object[][] cases = {{"2 m up", new Vector3(2, 0, 0)}, {"5 m up", new Vector3(5, 0, 0)},
                {"5 m ahead", new Vector3(0, 5, 0)}, {"10 m up", new Vector3(10, 0, 0)},
                {"10 m ahead", new Vector3(0, 10, 0)}, {"10 m sideways", new Vector3(0, 0, 10)},
                {"32 m up", new Vector3(32, 0, 0)}, {"32 m ahead", new Vector3(0, 32, 0)},
                {"100 m up", new Vector3(100, 0, 0)}};
        for (Object[] c : cases) {
            Vector3 d = (Vector3) c[1];
            StringBuilder line = new StringBuilder(String.format("%-16s", c[0]));
            for (long s : new long[] {600, 3600, 28_800, 86_400}) {
                Vector3 a = at(earth, p, u, s);
                Vector3 b = at(earth, p.plus(d), u, s);
                line.append(String.format(" %8.0f", b.minus(a).minus(d).norm()));
            }
            System.out.println(line);
        }
    }

    private static Vector3 at(Body body, Vector3 p, Vector3 v, long seconds) {
        return ((CoastResult.Success) HopCoast.stateAt(new AstroState(body.id(), 0, new StateVector(p, v)),
                body.mu(), seconds * 1_000_000)).state().state().position();
    }
}
