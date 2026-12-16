package spacemod.frames;

import java.util.Objects;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;

record CatalogBodyTree(BodyCatalog catalog) implements BodyTree {
    CatalogBodyTree {
        Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public String parentOf(String body) {
        return catalog.body(body).parentId();
    }

    @Override
    public StateVector stateInParent(String body, long t) {
        return catalog.state(body, t);
    }
}
