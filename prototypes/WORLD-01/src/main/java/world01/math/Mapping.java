package world01.math;

import java.util.ArrayList;
import java.util.List;
import spacemod.bodies.BodyCatalog;
import spacemod.craft.math.Quat;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The crossing's arithmetic. Linked craft are mapped as one rigid group about their mean position, so that their
 * distances stay what they were although the Earth is round and blocks are not.
 */
public final class Mapping {
    /** A group in the surface dimension, and the block over which it really is. */
    public record Down(List<SurfaceState> craft, Vector3 below) {}

    /** The group's states in space at universe time {@code t}. */
    public static List<SpaceState> up(List<SurfaceState> group, long t) {
        Vector3 mean = mean(group.stream().map(SurfaceState::position).toList());
        Site.Local local = Site.at(mean.x(), mean.z(), t);
        Vector3 centre = local.up().scale(Site.RADIUS + mean.y() - Site.SEA_LEVEL);
        Quat turn = turn(local);
        List<SpaceState> out = new ArrayList<>();
        for (SurfaceState craft : group) {
            Vector3 r = centre.plus(local.toAstro(craft.position().minus(mean)));
            Vector3 v = local.toAstro(craft.velocity()).plus(Site.groundVelocity(r, t));
            out.add(new SpaceState(new AstroState(BodyCatalog.EARTH, t, new StateVector(r, v)),
                    turn.mul(craft.rotation()).normalized()));
        }
        return out;
    }

    /** The group's states on the surface at {@code t}, with its mean over block (targetX, targetZ). */
    public static Down down(List<SpaceState> group, long t, double targetX, double targetZ) {
        Vector3 centre = mean(group.stream().map(c -> c.state().state().position()).toList());
        Vector3 below = Site.below(centre, t);
        Site.Local local = Site.at(below.x(), below.z(), t);
        Vector3 mean = new Vector3(targetX, below.y() + Site.SEA_LEVEL, targetZ);
        Quat back = turn(local).conjugate();
        List<SurfaceState> out = new ArrayList<>();
        for (SpaceState craft : group) {
            if (craft.state().t() != t || !craft.state().body().equals(BodyCatalog.EARTH)) {
                throw new IllegalArgumentException("not at this time about the Earth: " + craft.state());
            }
            Vector3 r = craft.state().state().position();
            Vector3 v = craft.state().state().velocity().minus(Site.groundVelocity(r, t));
            out.add(new SurfaceState(mean.plus(local.fromAstro(r.minus(centre))), local.fromAstro(v),
                    back.mul(craft.rotation()).normalized()));
        }
        return new Down(out, below);
    }

    /** What a state in space is relative to the ground under it: height as position.y, no place. */
    public static SurfaceState relative(SpaceState craft) {
        return down(List.of(craft), craft.state().t(), 0, 0).craft().getFirst();
    }

    static Vector3 mean(List<Vector3> all) {
        // From the first one, which keeps the rounding small although the values are of order 1e7.
        Vector3 first = all.getFirst();
        Vector3 sum = Vector3.ZERO;
        for (Vector3 v : all) {
            sum = sum.plus(v.minus(first));
        }
        return first.plus(sum.scale(1.0 / all.size()));
    }

    /** From Minecraft's axes at a place on the surface to the space dimension's axes. */
    static Quat turn(Site.Local local) {
        Vector3 x = NativeAxes.toNative(local.east());
        Vector3 y = NativeAxes.toNative(local.up());
        Vector3 z = NativeAxes.toNative(local.south());
        // The matrix with these columns, as a quaternion, by its largest component.
        double trace = x.x() + y.y() + z.z();
        double[] q;
        if (trace > 0) {
            q = new double[] {y.z() - z.y(), z.x() - x.z(), x.y() - y.x(), 1 + trace};
        } else if (x.x() >= y.y() && x.x() >= z.z()) {
            q = new double[] {1 + x.x() - y.y() - z.z(), x.y() + y.x(), z.x() + x.z(), y.z() - z.y()};
        } else if (y.y() >= z.z()) {
            q = new double[] {x.y() + y.x(), 1 + y.y() - x.x() - z.z(), y.z() + z.y(), z.x() - x.z()};
        } else {
            q = new double[] {z.x() + x.z(), y.z() + z.y(), 1 + z.z() - x.x() - y.y(), x.y() - y.x()};
        }
        return new Quat(q[0], q[1], q[2], q[3]).normalized();
    }

    private Mapping() {}
}
