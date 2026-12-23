package region02.math;

import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Coordinates that turn with a reference orbit, for writing scenarios: x radially outwards, y along
 * the track, z across it. For the equatorial reference used here these are native x, −z and y.
 */
public final class Lvlh {
    public record Relative(Vector3 offset, Vector3 velocity) {}

    public static AstroState state(AstroState reference, Vector3 offset, Vector3 velocity) {
        Vector3 x = unit(reference.state().position());
        Vector3 z = unit(reference.state().position().cross(reference.state().velocity()));
        Vector3 y = z.cross(x);
        Vector3 rel = x.scale(offset.x()).plus(y.scale(offset.y())).plus(z.scale(offset.z()));
        Vector3 rate = z.scale(rate(reference));
        return new AstroState(reference.body(), reference.t(), new StateVector(
                reference.state().position().plus(rel),
                reference.state().velocity().plus(rate.cross(rel))
                        .plus(x.scale(velocity.x())).plus(y.scale(velocity.y())).plus(z.scale(velocity.z()))));
    }

    public static Relative of(AstroState reference, AstroState object) {
        Vector3 x = unit(reference.state().position());
        Vector3 z = unit(reference.state().position().cross(reference.state().velocity()));
        Vector3 y = z.cross(x);
        Vector3 rel = object.state().position().minus(reference.state().position());
        Vector3 v = object.state().velocity().minus(reference.state().velocity())
                .minus(z.scale(rate(reference)).cross(rel));
        return new Relative(new Vector3(rel.dot(x), rel.dot(y), rel.dot(z)),
                new Vector3(v.dot(x), v.dot(y), v.dot(z)));
    }

    /** The reference orbit's angular rate, rad/s. */
    public static double rate(AstroState reference) {
        Vector3 r = reference.state().position();
        return r.cross(reference.state().velocity()).norm() / (r.norm() * r.norm());
    }

    private static Vector3 unit(Vector3 v) {
        return v.scale(1 / v.norm());
    }

    private Lvlh() {}
}
