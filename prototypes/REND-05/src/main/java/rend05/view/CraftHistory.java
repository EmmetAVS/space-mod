package rend05.view;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The records of one craft that a client still needs: every one after the display time, and the newest
 * at or before it, however old, since a coasting craft may have sent nothing for hours.
 */
public final class CraftHistory {
    /** Records this close in time are adjacent observations, between which rotation is interpolated. */
    private static final long ADJACENT = 100_000;

    /** A craft's state at a time, and what its engine is doing then. */
    public record Shown(AstroState state, Quat rotation, double throttle, boolean thrusting, Vec steering) {}

    private final TreeMap<Long, CraftRecord> records = new TreeMap<>();
    private long end = Long.MAX_VALUE;
    private boolean destroyed;
    private boolean endAnnounced;

    public void add(CraftRecord record) {
        records.put(record.t(), record);
    }

    /** The craft ceases to exist, or is no longer told about, from {@code t} on. */
    public void end(long t, boolean wasDestroyed) {
        end = t;
        destroyed = wasDestroyed;
        endAnnounced = true;
    }

    public boolean endAnnounced() {
        return endAnnounced;
    }

    public long endT() {
        return end;
    }

    /** Destroyed, and the display has passed that moment: it is not to be drawn in any way. */
    public boolean goneAt(long t) {
        return destroyed && t > end;
    }

    /** Forgets what no time from {@code earliest} on needs: the records before the one in force then. */
    public void prune(long earliest) {
        Long inForce = records.floorKey(earliest);
        if (inForce != null) {
            records.headMap(inForce).clear();
        }
    }

    public int size() {
        return records.size();
    }

    /**
     * The craft at {@code t}, or nothing to draw: before the first record, or after the end. A change made in
     * the tick at time {@code s} is certain to have arrived only once the display has passed {@code s}: the
     * clock value {@code s} leaves the server before that tick runs.
     */
    public Optional<Shown> at(long t) {
        if (t > end) {
            return Optional.empty();
        }
        Map.Entry<Long, CraftRecord> floor = records.floorEntry(t);
        if (floor == null) {
            return Optional.empty();
        }
        CraftRecord a = floor.getValue();
        Map.Entry<Long, CraftRecord> higher = records.higherEntry(floor.getKey());
        CraftRecord b = higher == null ? null : higher.getValue();
        Optional<AstroState> state = b != null && b.thrusting() ? curve(a, b, t) : Coast.at(a.anchor(), t);
        if (state.isEmpty()) {
            return Optional.empty();
        }
        Quat rotation = b != null && b.t() - a.t() <= ADJACENT
                ? a.rotation().slerp(b.rotation(), (double) (t - a.t()) / (b.t() - a.t()))
                : a.rotationAt(t);
        // While between two adjacent records, the later one says what the engine did in that interval.
        CraftRecord engine = b != null && b.t() - a.t() <= ADJACENT && t > a.t() ? b : a;
        return Optional.of(new Shown(state.get(), rotation, engine.throttle(), engine.thrusting(), engine.steering()));
    }

    /**
     * Under thrust: the curve {@code r0 + v0 h + c h²} through the next record's position, which is
     * exact for constant acceleration.
     */
    private static Optional<AstroState> curve(CraftRecord a, CraftRecord b, long t) {
        Optional<AstroState> from = Coast.at(a.anchor(), a.t());
        Optional<AstroState> to = Coast.at(b.anchor(), b.t());
        if (from.isEmpty() || to.isEmpty() || !from.get().body().equals(to.get().body())) {
            return Coast.at(a.anchor(), t);
        }
        double whole = (b.t() - a.t()) / 1e6;
        double h = (t - a.t()) / 1e6;
        Vector3 r0 = from.get().state().position();
        Vector3 v0 = from.get().state().velocity();
        // The small difference first, so that the large positions cancel.
        Vector3 c = to.get().state().position().minus(r0).minus(v0.scale(whole)).scale(1 / (whole * whole));
        return Optional.of(new AstroState(from.get().body(), t, new StateVector(
                r0.plus(v0.scale(h).plus(c.scale(h * h))), v0.plus(c.scale(2 * h)))));
    }
}
