package assy01;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** One of the 24 right-angled turns of a cube, as where east, up and south go. */
public record Turn(Direction east, Direction up, Direction south) {
    public static final Turn NONE = new Turn(Direction.EAST, Direction.UP, Direction.SOUTH);
    public static final List<Turn> ALL = all();

    private static List<Turn> all() {
        List<Turn> out = new ArrayList<>();
        for (Direction up : Direction.values()) {
            for (Direction east : Direction.values()) {
                if (east.getAxis() != up.getAxis()) {
                    Vector3d south = vector(east).cross(vector(up));
                    out.add(new Turn(east, up, Direction.getNearest(south.x, south.y, south.z)));
                }
            }
        }
        return List.copyOf(out);
    }

    private static Vector3d vector(Direction d) {
        return new Vector3d(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    /** Turns about the vertical keep the craft upright. */
    public boolean upright() {
        return up == Direction.UP;
    }

    public boolean lying() {
        return up.getAxis().isHorizontal();
    }

    public Direction apply(Direction d) {
        Direction base = switch (d.getAxis()) {
            case X -> east;
            case Y -> up;
            case Z -> south;
        };
        return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? base : base.getOpposite();
    }

    /** Turns a position relative to the origin. */
    public BlockPos apply(BlockPos p) {
        return new BlockPos(
                p.getX() * east.getStepX() + p.getY() * up.getStepX() + p.getZ() * south.getStepX(),
                p.getX() * east.getStepY() + p.getY() * up.getStepY() + p.getZ() * south.getStepY(),
                p.getX() * east.getStepZ() + p.getY() * up.getStepZ() + p.getZ() * south.getStepZ());
    }

    /** The game's name for this turn, for the four about the vertical; otherwise null. */
    public Rotation rotation() {
        if (!upright()) {
            return null;
        }
        return switch (east) {
            case EAST -> Rotation.NONE;
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            case NORTH -> Rotation.COUNTERCLOCKWISE_90;
            default -> throw new IllegalStateException();
        };
    }

    public Quaterniond quaternion() {
        org.joml.Matrix3d matrix = new org.joml.Matrix3d(vector(east), vector(up), vector(south));
        return new Quaterniond().setFromNormalized(matrix);
    }

    /**
     * The way of putting back that the craft's attitude asks for. Upright when its own up is nearer to
     * vertical than to horizontal, lying otherwise; among the turns of that kind, the nearest.
     *
     * @param asked null to choose by the attitude, or what the command forces
     */
    public static Turn nearest(Quaterniond attitude, Boolean asked) {
        boolean stand = asked != null ? asked : attitude.transform(new Vector3d(0, 1, 0)).y > Math.sqrt(0.5);
        Turn best = null;
        double nearest = -1;
        for (Turn turn : ALL) {
            if (stand ? !turn.upright() : !turn.lying()) {
                continue;
            }
            double likeness = Math.abs(attitude.dot(turn.quaternion()));
            if (likeness > nearest + 1e-9) {
                nearest = likeness;
                best = turn;
            }
        }
        return best;
    }
}
