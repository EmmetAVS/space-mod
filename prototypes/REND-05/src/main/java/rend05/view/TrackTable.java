package rend05.view;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import spacemod.frames.AstroState;

/**
 * The server's records of every craft, and what each viewer is to be sent. A coasting craft costs one
 * message; a craft under thrust is sent again when coasting from what the viewer has would put it more
 * than a quarter of a pixel off.
 */
public final class TrackTable {
    public static final long TICK = 50_000;
    /** A craft is sent once it is this near, and dropped beyond the second, so that the edge is steady. */
    public static final double RANGE = 100_000;
    public static final double DROP = 110_000;
    /** 1080 pixels high, 70 degrees of vertical field of view. */
    public static final double PIXELS_PER_RADIAN = 540 / Math.tan(Math.toRadians(35));
    private static final double LEAST_ALLOWED = 0.02;
    /** A change within this long is one the display may not have reached: send what came before it. */
    private static final long RECENT = 10 * TICK;

    /** @param fresh the record replaces whatever the client has of the craft */
    public record Entry(CraftRecord record, boolean fresh) {}

    public record End(UUID id, long t, boolean destroyed) {}

    public record Update(List<Entry> records, List<End> ends) {
        public boolean isEmpty() {
            return records.isEmpty() && ends.isEmpty();
        }
    }

    private static final class Track {
        CraftRecord current;
        /** The state one tick before the last change, or before this tick of thrust. */
        CraftRecord before;
        int changes;
    }

    private record Sent(CraftRecord record, int changes) {}

    private static final class Viewer {
        final Map<UUID, Sent> sent = new HashMap<>();
        final List<End> ends = new ArrayList<>();
    }

    private final Map<UUID, Track> tracks = new LinkedHashMap<>();
    private final Map<UUID, Viewer> viewers = new HashMap<>();

    /** What a craft is doing at {@code observed.t()}, the clock's value now. */
    public void observe(CraftRecord observed) {
        Track track = tracks.get(observed.id());
        if (track == null) {
            track = new Track();
            track.current = observed;
            tracks.put(observed.id(), track);
            return;
        }
        CraftRecord current = track.current;
        long t = observed.t();
        if (t < current.t()) {
            return;
        }
        if (changed(current, observed)) {
            long earlier = t - TICK;
            track.before = current.t() >= earlier ? current
                    : current.at(earlier, current.anchor(), current.rotationAt(earlier));
            track.current = observed;
            track.changes++;
        } else if (observed.thrusting()) {
            track.before = current;
            track.current = observed;
        }
        // Otherwise it coasts as before: the record stands, with the time it has held since.
    }

    private static boolean changed(CraftRecord was, CraftRecord now) {
        if (was.thrusting() != now.thrusting() || was.throttle() != now.throttle()
                || !was.steering().equals(now.steering()) || was.spin().sub(now.spin()).length() > 1e-9) {
            return true;
        }
        // An attitude set from outside.
        if (was.rotationAt(now.t()).angleTo(now.rotation()) > 1e-5) {
            return true;
        }
        if (now.thrusting() || was.anchor() == now.anchor()) {
            return false;
        }
        // A kick, or a new orbit: the coast from before no longer leads here.
        Optional<AstroState> expected = Coast.at(was.anchor(), now.t());
        Optional<AstroState> actual = Coast.at(now.anchor(), now.t());
        return expected.isEmpty() || actual.isEmpty() || !expected.get().body().equals(actual.get().body())
                || expected.get().state().position().minus(actual.get().state().position()).norm() > 1e-3
                || expected.get().state().velocity().minus(actual.get().state().velocity()).norm() > 1e-6;
    }

    /** The craft ceases to exist, or stops being a craft in orbit, at {@code t}. */
    public void remove(UUID id, long t, boolean destroyed) {
        if (tracks.remove(id) == null) {
            return;
        }
        for (Viewer viewer : viewers.values()) {
            if (viewer.sent.remove(id) != null) {
                viewer.ends.add(new End(id, t, destroyed));
            }
        }
    }

    public Optional<CraftRecord> current(UUID id) {
        Track track = tracks.get(id);
        return track == null ? Optional.empty() : Optional.of(track.current);
    }

    public java.util.Set<UUID> ids() {
        return java.util.Collections.unmodifiableSet(tracks.keySet());
    }

    public void clear() {
        tracks.clear();
        viewers.clear();
    }

    public void forget(UUID viewer) {
        viewers.remove(viewer);
    }

    /** What to send one viewer, who is at {@code from} at the time {@code now}. */
    public Update updateFor(UUID id, AstroState from, long now) {
        Viewer viewer = viewers.computeIfAbsent(id, unused -> new Viewer());
        List<Entry> records = new ArrayList<>();
        List<End> ends = new ArrayList<>(viewer.ends);
        viewer.ends.clear();
        for (Map.Entry<UUID, Track> each : tracks.entrySet()) {
            UUID craft = each.getKey();
            Track track = each.getValue();
            Optional<AstroState> state = Coast.at(track.current.anchor(), now);
            if (state.isEmpty()) {
                continue;
            }
            double distance = state.get().body().equals(from.body())
                    ? state.get().state().position().minus(from.state().position()).norm() : Double.POSITIVE_INFINITY;
            Sent sent = viewer.sent.get(craft);
            if (sent == null) {
                if (distance > RANGE) {
                    continue;
                }
                boolean recent = track.before != null && track.current.t() > now - RECENT;
                if (recent) {
                    records.add(new Entry(track.before, true));
                }
                records.add(new Entry(track.current, !recent));
            } else if (distance > DROP) {
                viewer.sent.remove(craft);
                ends.add(new End(craft, now, false));
                continue;
            } else if (track.changes != sent.changes) {
                if (track.before != null && track.before.t() > sent.record.t()) {
                    records.add(new Entry(track.before, false));
                }
                records.add(new Entry(track.current, false));
            } else if (track.current.thrusting() && track.current.t() > sent.record.t()
                    && error(sent.record, state.get(), track.current, now) > allowed(distance)) {
                records.add(new Entry(track.current, false));
            } else {
                continue;
            }
            viewer.sent.put(craft, new Sent(track.current, track.changes));
        }
        return new Update(records, ends);
    }

    public static double allowed(double distance) {
        return Math.max(LEAST_ALLOWED, 0.25 * distance / PIXELS_PER_RADIAN);
    }

    /** How far off the client would be, coasting from what it has: at the centre or at a hull's end. */
    private static double error(CraftRecord sent, AstroState actual, CraftRecord current, long now) {
        Optional<AstroState> predicted = Coast.at(sent.anchor(), now);
        if (predicted.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        double position = predicted.get().state().position().minus(actual.state().position()).norm();
        double turn = Placement.HULL_LENGTH / 2 * sent.rotationAt(now).angleTo(current.rotationAt(now));
        return Math.max(position, turn);
    }
}
