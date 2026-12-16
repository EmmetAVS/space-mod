package spacemod.sky;

import java.util.ArrayList;
import java.util.List;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The sky as seen from a craft's astronomical position (FLY-01 R5). */
public final class CraftSky {
    private static final StateVector CENTRE = new StateVector(Vector3.ZERO, Vector3.ZERO);

    /**
     * The catalog's bodies where they are at the craft state's time, in the frame of its central
     * body, seen from the craft. A body whose surface is within 1 km of the craft is left out of
     * {@link SkyScene#bodies()}; the Sun still lights the others.
     *
     * @throws IllegalStateException if the catalog cannot place a body at that time
     */
    public static SkyScene scene(BodyCatalog catalog, AstroState craft) {
        BodyTree tree = BodyTree.of(catalog);
        SkyVector earth = position(tree, BodyCatalog.EARTH, craft);
        SkyVector sun = position(tree, BodyCatalog.SUN, craft);
        Vector3 at = craft.state().position();
        SkyVector viewer = new SkyVector(at.x(), at.y(), at.z());
        List<SkyBody> drawn = new ArrayList<>();
        for (Body body : catalog.bodies()) {
            SkyVector centre = position(tree, body.id(), craft);
            if (viewer.minus(centre).length() - body.radius() < SkyScene.MIN_ALTITUDE) {
                continue;
            }
            drawn.add(withMap(body, centre, earth));
        }
        return new SkyScene(drawn, viewer, sun);
    }

    private static SkyBody withMap(Body body, SkyVector centre, SkyVector earth) {
        switch (body.id()) {
            case BodyCatalog.EARTH:
                return new SkyBody(body.id(), centre, body.radius(),
                        SkyScene.EARTH.spinAxis(), SkyScene.EARTH.primeMeridian());
            case BodyCatalog.MOON:
                // Turned about ecliptic north so that 0 degrees longitude faces the Earth.
                SkyVector toEarth = earth.minus(centre);
                return new SkyBody(body.id(), centre, body.radius(), new SkyVector(0, 0, 1),
                        new SkyVector(toEarth.x(), toEarth.y(), 0).normalized());
            default:
                return new SkyBody(body.id(), centre, body.radius(), null, null);
        }
    }

    private static SkyVector position(BodyTree tree, String id, AstroState craft) {
        Vector3 p = BodyFrames.convert(tree, new AstroState(id, craft.t(), CENTRE), craft.body())
                .state().position();
        return new SkyVector(p.x(), p.y(), p.z());
    }

    private CraftSky() {}
}
