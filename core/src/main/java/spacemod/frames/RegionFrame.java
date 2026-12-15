package spacemod.frames;

import static spacemod.frames.NativeAxes.m;
import static spacemod.frames.NativeAxes.mt;

import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * A local region of the space dimension (CORE-02 §6), at one instant.
 *
 * <p>Astronomical coordinates can be of order 1e11 m, where doubles are about 3e-5 m apart. Every
 * conversion here therefore subtracts the two large, nearly equal astronomical quantities first
 * and only then combines the difference with small ones. In particular the ship conversions must
 * not be rewritten as a composition through {@link ShipFrame#toAstro} or {@link ShipFrame#toShip}:
 * that is the same formula in real arithmetic and loses the block-scale detail in doubles.
 *
 * @param anchor the native position (blocks) that stands for the origin
 * @param origin the astronomical state of the point the anchor stands for
 */
public record RegionFrame(Vector3 anchor, AstroState origin) {

    public RegionFrame {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(origin, "origin");
        Checks.finite(anchor, "anchor");
    }

    public NativeState toNative(AstroState state) {
        Checks.sameBodyAndTime(origin, Objects.requireNonNull(state, "state"), "state");
        return nativeState(
                anchor.plus(m(state.state().position().minus(origin.state().position()))),
                m(state.state().velocity().minus(origin.state().velocity())));
    }

    public AstroState toAstro(NativeState state) {
        Objects.requireNonNull(state, "state");
        return Checks.astro(origin.body(), origin.t(),
                origin.state().position().plus(mt(state.position().minus(anchor))),
                origin.state().velocity().plus(mt(state.velocity())));
    }

    /** The same object's native state in {@code target}, which is about the same body and instant. */
    public NativeState toRegion(RegionFrame target, NativeState state) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(state, "state");
        Checks.sameBodyAndTime(origin, target.origin, "target origin");
        Vector3 shift = m(origin.state().position().minus(target.origin.state().position()));
        return nativeState(
                target.anchor.plus(state.position().minus(anchor).plus(shift)),
                state.velocity().plus(m(origin.state().velocity()
                        .minus(target.origin.state().velocity()))));
    }

    /** The native state of a point of a craft. */
    public NativeState toNative(ShipFrame ship, ShipState point) {
        Objects.requireNonNull(ship, "ship");
        Objects.requireNonNull(point, "point");
        AstroState craft = ship.craft();
        Checks.sameBodyAndTime(origin, craft, "craft");
        Rotation q = ship.attitude();
        Vector3 offset = q.rotate(point.position().minus(ship.referencePoint()));
        Vector3 dr = craft.state().position().minus(origin.state().position()).plus(offset);
        Vector3 dv = craft.state().velocity().minus(origin.state().velocity())
                .plus(ship.angularVelocity().cross(offset).plus(q.rotate(point.velocity())));
        return nativeState(anchor.plus(m(dr)), m(dv));
    }

    /** The ship-local state of a point given by its native state in this region. */
    public ShipState toShip(ShipFrame ship, NativeState state) {
        Objects.requireNonNull(ship, "ship");
        Objects.requireNonNull(state, "state");
        AstroState craft = ship.craft();
        Checks.sameBodyAndTime(origin, craft, "craft");
        Rotation q = ship.attitude();
        // The point's position relative to the craft's reference point, in astronomical axes.
        Vector3 dr = mt(state.position().minus(anchor))
                .minus(craft.state().position().minus(origin.state().position()));
        Vector3 dv = mt(state.velocity())
                .minus(craft.state().velocity().minus(origin.state().velocity()))
                .minus(ship.angularVelocity().cross(dr));
        return new ShipState(Checks.result(ship.referencePoint().plus(q.unrotate(dr))),
                Checks.result(q.unrotate(dv)));
    }

    private static NativeState nativeState(Vector3 position, Vector3 velocity) {
        return new NativeState(Checks.result(position), Checks.result(velocity));
    }
}
