import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.*;

/**
 * FLY-01 R2 promises 1 m and 0.001 m/s for 30 days for any circular orbit its command accepts:
 * the worst error at 200 instants, against the closed form, across the command's altitudes.
 */
public final class PlacedCircles {
    public static void main(String[] args) {
        BodyCatalog catalog = new BodyCatalog();
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON, BodyCatalog.SUN}) {
            Body body = catalog.body(id);
            double lowest = body.atmosphereLimit() == null ? 1_000 : body.atmosphereLimit() + 1_000;
            for (double altitude : new double[] {lowest, 1e7, 1e9, 2e10, 9e11}) {
                StateVector s = Placement.circular(body, altitude, 51.6);
                if (Placement.refusal(body, s) != null) {
                    continue;
                }
                double r = body.radius() + altitude;
                double speed = Math.sqrt(body.mu() / r);
                double dr = 0, dv = 0;
                int unguaranteed = 0, failed = 0;
                for (int k = 1; k <= 200; k++) {
                    long t = k * (HopCoast.HOP_MICROS / 200) - k;
                    CoastResult result = HopCoast.stateAt(new AstroState(id, 0, s), body.mu(), t);
                    if (!(result instanceof CoastResult.Success success)) {
                        failed++;
                        continue;
                    }
                    unguaranteed += success.accuracyGuaranteed() ? 0 : 1;
                    double a = speed / r * (t / 1e6);
                    double i = Math.toRadians(51.6);
                    Vector3 p = new Vector3(r * Math.cos(a), r * Math.sin(a) * Math.cos(i), r * Math.sin(a) * Math.sin(i));
                    Vector3 v = new Vector3(-speed * Math.sin(a), speed * Math.cos(a) * Math.cos(i),
                            speed * Math.cos(a) * Math.sin(i));
                    dr = Math.max(dr, success.state().state().position().minus(p).norm());
                    dv = Math.max(dv, success.state().state().velocity().minus(v).norm());
                }
                System.out.printf("%-15s altitude %.3g m, speed %.3g m/s: worst dr %.2e m, dv %.2e m/s,"
                        + " not guaranteed %d/200, failed %d%n", id, altitude, speed, dr, dv, unguaranteed, failed);
            }
        }
    }
}
