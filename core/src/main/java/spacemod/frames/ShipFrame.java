package spacemod.frames;

import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * The frame fixed to an assembled craft (CORE-02 §7).
 *
 * @param craft the astronomical state of the reference point
 * @param attitude the rotation from ship-local to astronomical axes
 * @param angularVelocity rad/s, in astronomical axes
 * @param referencePoint the ship-local position (m) that {@code craft} is the state of
 */
public record ShipFrame(AstroState craft, Rotation attitude,
                        Vector3 angularVelocity, Vector3 referencePoint) {

    public ShipFrame {
        Objects.requireNonNull(craft, "craft");
        Objects.requireNonNull(attitude, "attitude");
        Objects.requireNonNull(angularVelocity, "angularVelocity");
        Objects.requireNonNull(referencePoint, "referencePoint");
        Checks.finite(angularVelocity, "angularVelocity");
        Checks.finite(referencePoint, "referencePoint");
    }

    /** The astronomical state of a point given in ship-local coordinates. */
    public AstroState toAstro(ShipState point) {
        Objects.requireNonNull(point, "point");
        Vector3 offset = attitude.rotate(point.position().minus(referencePoint));
        Vector3 r = craft.state().position().plus(offset);
        Vector3 v = craft.state().velocity()
                .plus(angularVelocity.cross(offset).plus(attitude.rotate(point.velocity())));
        return Checks.astro(craft.body(), craft.t(), r, v);
    }

    /**
     * The ship-local state of a point given in astronomical coordinates, about the craft's body
     * and at the craft's instant.
     */
    public ShipState toShip(AstroState point) {
        Checks.sameBodyAndTime(craft, Objects.requireNonNull(point, "point"), "point");
        Vector3 dr = point.state().position().minus(craft.state().position());
        Vector3 dv = point.state().velocity().minus(craft.state().velocity())
                .minus(angularVelocity.cross(dr));
        return new ShipState(Checks.result(referencePoint.plus(attitude.unrotate(dr))),
                Checks.result(attitude.unrotate(dv)));
    }

    /** The same craft in the same motion, described by the state of another of its points. */
    public ShipFrame withReferencePoint(Vector3 newReferencePoint) {
        Checks.finite(newReferencePoint, "newReferencePoint");
        Vector3 offset = attitude.rotate(newReferencePoint.minus(referencePoint));
        AstroState moved = Checks.astro(craft.body(), craft.t(),
                craft.state().position().plus(offset),
                craft.state().velocity().plus(angularVelocity.cross(offset)));
        return new ShipFrame(moved, attitude, angularVelocity, newReferencePoint);
    }
}
