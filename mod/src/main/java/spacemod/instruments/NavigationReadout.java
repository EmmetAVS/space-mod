package spacemod.instruments;

import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/** Unrounded instrument readings in SI units, in the orbit's body-centred frame. */
public record NavigationReadout(
        String body, long t, double altitudeMetres, double speedMetresPerSecond,
        double periapsisAltitudeMetres, double apoapsisAltitudeMetres,
        double periodSeconds, Vector3 position) {

    public static NavigationReadout of(BodyCatalog catalog, AstroState craft) {
        Body body = catalog.body(craft.body());
        double radius = body.radius();
        Vector3 position = craft.state().position();
        Placement.Shape shape = Placement.shape(body.mu(), craft.state());
        return new NavigationReadout(body.id(), craft.t(), position.norm() - radius,
                craft.state().velocity().norm(), shape.periapsis() - radius,
                shape.apoapsis() - radius, shape.periodSeconds(), position);
    }
}
