package spacemod.region;

import java.util.UUID;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.region.Cells.Cell;
import spacemod.universe.StructureRecord;

/**
 * A patch of the space dimension that stands for a moving patch of real space (REGION-04, Terms).
 * It is there while a connected player is, and nothing about it is saved. Who is in it is known to
 * the {@link RegionManager}.
 */
public final class Region {
    private final UUID id = UUID.randomUUID();
    /** Smaller for an older region. */
    private final long age;
    private final Cell cell;
    private Vector3 anchor;
    private CoastingOrbit origin;
    private StructureRecord structure;
    private Recentring recentring;
    /** The server tick of the last recentring. */
    private long recentredAt;
    /** The last frame there was, for what must be placed when the origin has no state any more. */
    private RegionFrame lastFrame;
    private CoastingOrbit lastFrameOf;

    Region(long age, Cell cell, CoastingOrbit origin, Recentring recentring) {
        this.age = age;
        this.cell = cell;
        this.anchor = cell.anchor();
        this.origin = origin;
        this.recentring = recentring;
        this.recentredAt = Long.MIN_VALUE / 2;
    }

    /** The region around a structure, whose cell, anchor and origin are the structure's. */
    Region(long age, StructureRecord structure, Recentring recentring) {
        this(age, Cells.of(structure.anchor()), structure.orbit(), recentring);
        this.structure = structure;
        this.anchor = structure.anchor();
    }

    public UUID id() {
        return id;
    }

    long age() {
        return age;
    }

    public Cell cell() {
        return cell;
    }

    public Vector3 anchor() {
        return anchor;
    }

    public CoastingOrbit origin() {
        return origin;
    }

    /** Null if there is none. */
    public StructureRecord structure() {
        return structure;
    }

    public Recentring recentring() {
        return recentring;
    }

    public void setRecentring(Recentring newRecentring) {
        recentring = newRecentring;
    }

    long recentredAt() {
        return recentredAt;
    }

    /** Before a new region is first used. */
    void anchorAt(Vector3 newAnchor) {
        anchor = newAnchor;
    }

    void recentre(Vector3 newAnchor, CoastingOrbit newOrigin, long tick) {
        anchor = newAnchor;
        origin = newOrigin;
        recentredAt = tick;
    }

    void begin(StructureRecord newStructure) {
        structure = newStructure;
        anchor = newStructure.anchor();
        origin = newStructure.orbit();
    }

    /** Keeps the anchor and origin, which the next recentring replaces. */
    void endStructure() {
        structure = null;
    }

    /** What places in the region stand for at {@code t}, or null if the origin has no state then. */
    public RegionFrame frame(long t) {
        if (lastFrame != null && lastFrameOf == origin && lastFrame.origin().t() == t) {
            return lastFrame;
        }
        if (!(origin.stateAt(t) instanceof CoastingOrbit.At at)) {
            return null;
        }
        AstroState state = at.state();
        lastFrame = new RegionFrame(anchor, state);
        lastFrameOf = origin;
        return lastFrame;
    }

    /** The last frame there was; null if there never was one. */
    RegionFrame lastFrame() {
        return lastFrame;
    }
}
