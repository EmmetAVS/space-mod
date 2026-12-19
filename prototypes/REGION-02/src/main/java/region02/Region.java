package region02;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/** One shared patch of the space dimension (CORE-02 §6) with an identity of its own (H7). */
public final class Region {
    private final UUID id;
    private final long createdT;
    private Vector3 anchor;
    /** The coasting reference trajectory the region's origin follows. */
    private CoastingOrbit origin;
    /** Craft IDs. */
    final Set<UUID> members = new LinkedHashSet<>();
    private boolean distantSlot;
    /** Universe time of the last jump of this region, so that jumps can be spaced. */
    long lastHopT = Long.MIN_VALUE / 2;

    Region(UUID id, long createdT, Vector3 anchor, AstroState origin, boolean distantSlot) {
        this.id = id;
        this.createdT = createdT;
        this.distantSlot = distantSlot;
        frame(anchor, origin);
    }

    public UUID id() {
        return id;
    }

    public String shortId() {
        return id.toString().substring(0, 8);
    }

    public long createdT() {
        return createdT;
    }

    public Vector3 anchor() {
        return anchor;
    }

    public CoastingOrbit origin() {
        return origin;
    }

    public Set<UUID> members() {
        return Collections.unmodifiableSet(members);
    }

    /** Whether the region was allocated at a distant anchor slot. */
    public boolean distantSlot() {
        return distantSlot;
    }

    public Optional<AstroState> originAt(long t) {
        return origin.stateAt(t) instanceof CoastingOrbit.At at ? Optional.of(at.state()) : Optional.empty();
    }

    /** Replaces the mapping: the anchor, and the reference through {@code state}. */
    void frame(Vector3 newAnchor, AstroState state) {
        anchor = newAnchor;
        origin = new CoastingOrbit(state, Bodies.CATALOG);
    }
}
