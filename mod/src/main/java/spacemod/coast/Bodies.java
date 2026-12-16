package spacemod.coast;

import spacemod.bodies.BodyCatalog;

/** The catalog both sides of the mod use. It is immutable and thread-safe. */
public final class Bodies {
    public static final BodyCatalog CATALOG = new BodyCatalog();

    private Bodies() {}
}
