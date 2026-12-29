package spacemod.region;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongFunction;
import spacemod.coast.Bodies;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;

/**
 * What the rule for sharing a region (REGION-04 R2) knows of a craft, floating player, structure or
 * left group: where it is now, where it would coast to, and how far it reaches. Made afresh each
 * tick; states are computed when first asked for.
 */
public final class Member {
    public enum Kind {
        CRAFT, PLAYER, STRUCTURE, LEFT
    }

    /** VEH-02's craft, 7 by 5 by 13 blocks, about its centre. */
    public static final double CRAFT_RADIUS = Math.sqrt(7 * 7 + 5 * 5 + 13 * 13) / 2;
    public static final double PLAYER_RADIUS = 1;
    private static final BodyTree TREE = BodyTree.of(Bodies.CATALOG);

    private final Kind kind;
    private final UUID id;
    private final LongFunction<AstroState> coast;
    private final double radius;
    private final Vector3 min;
    private final Vector3 max;
    private final int connected;
    private final Map<Long, AstroState> states = new HashMap<>();

    private Member(Kind kind, UUID id, LongFunction<AstroState> coast, double radius, Vector3 min, Vector3 max,
            int connected) {
        this.kind = kind;
        this.id = Objects.requireNonNull(id);
        this.coast = coast;
        this.radius = radius;
        this.min = min;
        this.max = max;
        this.connected = connected;
    }

    /**
     * @param coast the state at a time from now on, or null where there is none
     * @param connected how many connected players are aboard
     */
    public static Member craft(UUID id, LongFunction<AstroState> coast, int connected) {
        return new Member(Kind.CRAFT, id, coast, CRAFT_RADIUS, Vector3.ZERO, Vector3.ZERO, connected);
    }

    public static Member player(UUID id, LongFunction<AstroState> coast) {
        return new Member(Kind.PLAYER, id, coast, PLAYER_RADIUS, Vector3.ZERO, Vector3.ZERO, 1);
    }

    /** @param min least corner of the blocks' box from the anchor, in Minecraft's axes; {@code max} the greatest */
    public static Member structure(UUID id, LongFunction<AstroState> coast, Vector3 min, Vector3 max) {
        return new Member(Kind.STRUCTURE, id, coast, 0, min, max, 0);
    }

    /** @param min least corner of the box around the things from the group's point; {@code max} the greatest */
    public static Member left(UUID id, LongFunction<AstroState> coast, Vector3 min, Vector3 max) {
        return new Member(Kind.LEFT, id, coast, 0, min, max, 0);
    }

    public Kind kind() {
        return kind;
    }

    public UUID id() {
        return id;
    }

    public int connected() {
        return connected;
    }

    /** The state at {@code t}, or null if there is none. */
    public AstroState at(long t) {
        return states.computeIfAbsent(t, coast::apply);
    }

    /**
     * The distance (m) at {@code t} between the two centres or boxes, less both radii; negative when
     * they overlap, NaN when either has no state.
     */
    public double gap(Member other, long t) {
        AstroState a = at(t);
        AstroState b = other.at(t);
        if (a == null || b == null) {
            return Double.NaN;
        }
        Vector3 apart = NativeAxes.toNative(
                in(a.body(), b).state().position().minus(a.state().position()));
        double x = between(min.x(), max.x(), apart.x() + other.min.x(), apart.x() + other.max.x());
        double y = between(min.y(), max.y(), apart.y() + other.min.y(), apart.y() + other.max.y());
        double z = between(min.z(), max.z(), apart.z() + other.min.z(), apart.z() + other.max.z());
        return Math.sqrt(x * x + y * y + z * z) - radius - other.radius;
    }

    /** {@code state} about {@code body}, at the same instant. */
    public static AstroState in(String body, AstroState state) {
        return state.body().equals(body) ? state : BodyFrames.convert(TREE, state, body);
    }

    // The distance between two intervals of a line, 0 when they overlap.
    private static double between(double aMin, double aMax, double bMin, double bMax) {
        return Math.max(0, Math.max(bMin - aMax, aMin - bMax));
    }
}
