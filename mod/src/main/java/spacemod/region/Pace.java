package spacemod.region;

import java.util.function.LongFunction;
import spacemod.orbit.Vector3;

/**
 * Keeps a floating player's place beside something that moves in their region (REGION-04 R5). Their
 * velocity is taken apart into the pace of what they float beside and what is their own, and only
 * their own is left to Minecraft, which brakes it and drops what is very small. Braking the whole
 * towards the pace instead would lose slow craft to that cut-off (prototypes/REGION-04).
 *
 * <p>The pace of a step is how far the paced thing goes in it, so that errors do not add up. It is
 * always worked out in the region's present frame, for the step before as well: when the region or
 * the thing beside changes, the player's velocity stays as it is and only its parts change.
 * Vectors are in Minecraft's axes, in blocks and blocks per tick.
 */
public final class Pace {
    private static final long TICK_MICROS = 50_000;

    private boolean started;
    /** Universe times at the start and the end of the player's last step. */
    private long before;
    private long last;
    private Vector3 step = Vector3.ZERO;

    /** The next step has none before it. */
    public void reset() {
        started = false;
        step = Vector3.ZERO;
    }

    /**
     * Starts a step.
     *
     * @param total the player's velocity
     * @param place where the paced thing is at a universe time, or null where that is not known
     * @param to the universe time at the end of the step
     * @param fromSeat whether they have just got up, and so are at rest beside it whatever their velocity
     * @return the player's own velocity
     */
    public Vector3 begin(Vector3 total, LongFunction<Vector3> place, long to, boolean fromSeat) {
        if (!started) {
            started = true;
            last = to - TICK_MICROS;
            before = last - TICK_MICROS;
        }
        Vector3 own = fromSeat ? Vector3.ZERO : total.minus(way(place, before, last));
        step = way(place, last, to);
        before = last;
        last = to;
        return own;
    }

    /**
     * What to add to the player's velocity when a transfer changes what velocities are measured from.
     * Theirs holds the way of their last step, and that covers less time than a tick, or more, while
     * the client's clock is catching up with the server's.
     *
     * @param faster the change, in blocks per whole tick
     */
    public Vector3 change(Vector3 faster) {
        return started ? faster.scale((last - before) / (double) TICK_MICROS) : faster;
    }

    /** What moves the player in this step besides their own velocity. */
    public Vector3 step() {
        return step;
    }

    private static Vector3 way(LongFunction<Vector3> place, long from, long to) {
        if (from == to) {
            return Vector3.ZERO;
        }
        Vector3 start = place.apply(from);
        Vector3 end = place.apply(to);
        return start == null || end == null ? Vector3.ZERO : end.minus(start);
    }
}
