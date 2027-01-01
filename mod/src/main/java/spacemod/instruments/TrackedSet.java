package spacemod.instruments;

import java.util.Collections;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/** Up to eight tracked contacts, each on a channel, one of them the primary (UI-06 R1). */
public final class TrackedSet<T> {
    public static final int CHANNELS = 8;

    /** By channel, 0 to 7; shown as 1 to 8. */
    private final TreeMap<Integer, T> entries = new TreeMap<>();
    private int primary = -1;

    /** Puts an untracked contact on the lowest free channel. Whether it is tracked now. */
    public boolean mark(T contact) {
        if (channelOf(contact) >= 0) {
            return true;
        }
        for (int channel = 0; channel < CHANNELS; channel++) {
            if (!entries.containsKey(channel)) {
                entries.put(channel, contact);
                if (primary < 0) {
                    primary = channel;
                }
                return true;
            }
        }
        return false;
    }

    public void unmark(T contact) {
        int channel = channelOf(contact);
        if (channel >= 0) {
            entries.remove(channel);
            if (primary == channel) {
                primary = entries.isEmpty() ? -1 : entries.firstKey();
            }
        }
    }

    /** Marks first if need be. Whether it is the primary now. */
    public boolean makePrimary(T contact) {
        if (!mark(contact)) {
            return false;
        }
        primary = channelOf(contact);
        return true;
    }

    public void clear() {
        entries.clear();
        primary = -1;
    }

    /** The contact's channel, or -1. */
    public int channelOf(T contact) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().equals(contact))
                .mapToInt(entry -> entry.getKey()).findFirst().orElse(-1);
    }

    /** -1 while nothing is tracked. */
    public int primaryChannel() {
        return primary;
    }

    public Optional<T> primary() {
        return Optional.ofNullable(entries.get(primary));
    }

    public NavigableMap<Integer, T> entries() {
        return Collections.unmodifiableNavigableMap(entries);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
