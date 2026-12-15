package spacemod.craft.math;

import spacemod.craft.CraftDesign;

/**
 * Where a craft is: the world position of its centre and the rotation from craft-local to world
 * directions. A local point {@code p} is at {@code position + rotation(p - centre)}.
 */
public record CraftPose(Vec position, Quat rotation) {
    public Vec toWorld(Vec local) {
        return position.add(rotation.apply(local.sub(CraftDesign.CENTRE)));
    }

    public Vec toLocal(Vec world) {
        return rotation.conjugate().apply(world.sub(position)).add(CraftDesign.CENTRE);
    }
}
