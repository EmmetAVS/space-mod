package spacemod.frames;

import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;

/** The parent relation and motion of a set of bodies, as {@link BodyFrames} needs them. */
public interface BodyTree {

    /** The id of the parent of {@code body}, or null for a root. */
    String parentOf(String body);

    /**
     * The state of {@code body} in its parent's frame at universe time {@code t}. Called only for
     * bodies that have a parent.
     */
    StateVector stateInParent(String body, long t);

    /** The tree of a catalog's bodies. */
    static BodyTree of(BodyCatalog catalog) {
        return new CatalogBodyTree(catalog);
    }
}
