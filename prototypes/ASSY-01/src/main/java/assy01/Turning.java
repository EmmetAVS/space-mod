package assy01;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.AABB;

/**
 * What a block state becomes in a turned craft. About the vertical the game's own rotation; onto the
 * side, the matching state if the block has one and otherwise the nearest it can have there.
 */
public final class Turning {
    public static BlockState turn(BlockState state, Turn turn) {
        if (turn.equals(Turn.NONE)) {
            return state;
        }
        if (turn.upright()) {
            BlockState rotated = state.rotate(turn.rotation());
            // A mod's block may have a facing and no rotation of its own, as Immersive Engineering's
            // multi-blocks: left alone, its parts would move round each other and keep facing as before.
            boolean ignored = rotated == state
                    && !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft");
            return ignored ? properties(state, turn) : rotated;
        }
        BlockState turned = properties(state, turn);
        List<List<Integer>> wanted = shape(state, turn);
        if (wanted == null || wanted.equals(shape(turned, Turn.NONE))) {
            return turned;
        }
        // Stairs, buttons, levers: another choice of the properties that only say which way round may
        // have the turned shape.
        BlockState best = turned;
        int most = -1;
        for (BlockState other : state.getBlock().getStateDefinition().getPossibleStates()) {
            if (!differsOnlyInAttitude(state, other) || !wanted.equals(shape(other, Turn.NONE))) {
                continue;
            }
            int same = (int) other.getValues().entrySet().stream()
                    .filter(e -> turned.getValue(e.getKey()).equals(e.getValue())).count();
            if (same > most) {
                most = same;
                best = other;
            }
        }
        return best;
    }

    /** Whether the block this becomes has the shape the turn gives it. */
    public static boolean keeps(BlockState state, Turn turn) {
        List<List<Integer>> wanted = shape(state, turn);
        return wanted == null || wanted.equals(shape(turn(state, turn), Turn.NONE));
    }

    private static boolean differsOnlyInAttitude(BlockState state, BlockState other) {
        return state.getProperties().stream().allMatch(property -> {
            Object value = state.getValue(property);
            return value.equals(other.getValue(property)) || value instanceof Direction || value instanceof Direction.Axis
                    || value instanceof AttachFace || value instanceof Half || value instanceof StairsShape;
        });
    }

    private static BlockState properties(BlockState state, Turn turn) {
        BlockState out = state;
        Map<String, Property<?>> byName = state.getProperties().stream()
                .collect(Collectors.toMap(Property::getName, p -> p));
        for (Property<?> property : state.getProperties()) {
            Object value = state.getValue(property);
            if (value instanceof Direction direction) {
                out = set(out, property, turn.apply(direction));
            } else if (value instanceof Direction.Axis axis) {
                out = set(out, property, turn.apply(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE))
                        .getAxis());
            } else if (value instanceof FrontAndTop way) {
                FrontAndTop turned = FrontAndTop.fromFrontAndTop(turn.apply(way.front()), turn.apply(way.top()));
                out = turned == null ? out : set(out, property, turned);
            }
        }
        // Connections to the sides: each value goes where its side goes, if the block has that side.
        for (Direction from : Direction.values()) {
            Property<?> source = byName.get(from.getName());
            Property<?> target = byName.get(turn.apply(from).getName());
            if (source != null && target != null) {
                out = set(out, target, state.getValue(source));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> property, Object value) {
        return property.getValueClass().isInstance(value) && property.getPossibleValues().contains(value)
                ? state.setValue(property, (T) value) : state;
    }

    /** The outline of the state, turned, as boxes in sixteenths; null if it cannot be had without a world. */
    private static List<List<Integer>> shape(BlockState state, Turn turn) {
        try {
            List<List<Integer>> out = new ArrayList<>();
            for (AABB box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
                double[] a = turned(turn, box.minX - 0.5, box.minY - 0.5, box.minZ - 0.5);
                double[] b = turned(turn, box.maxX - 0.5, box.maxY - 0.5, box.maxZ - 0.5);
                List<Integer> one = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    one.add((int) Math.round((Math.min(a[i], b[i]) + 0.5) * 16));
                    one.add((int) Math.round((Math.max(a[i], b[i]) + 0.5) * 16));
                }
                out.add(one);
            }
            out.sort((x, y) -> x.toString().compareTo(y.toString()));
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static double[] turned(Turn turn, double x, double y, double z) {
        return new double[] {
                x * turn.east().getStepX() + y * turn.up().getStepX() + z * turn.south().getStepX(),
                x * turn.east().getStepY() + y * turn.up().getStepY() + z * turn.south().getStepY(),
                x * turn.east().getStepZ() + y * turn.up().getStepZ() + z * turn.south().getStepZ()};
    }

    private Turning() {}
}
