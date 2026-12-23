package rend05.view;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** What a client has been told of the craft. */
public final class ClientTable {
    /** An ended craft is kept this long, so that nothing late brings it back. */
    private static final long KEEP_ENDED = 5_000_000;

    private final Map<UUID, CraftHistory> histories = new LinkedHashMap<>();

    public void apply(TrackTable.Update update) {
        for (TrackTable.End end : update.ends()) {
            CraftHistory history = histories.get(end.id());
            if (history != null) {
                history.end(end.t(), end.destroyed());
            }
        }
        for (TrackTable.Entry entry : update.records()) {
            UUID id = entry.record().id();
            CraftHistory history = histories.get(id);
            if (history == null || entry.fresh()) {
                history = new CraftHistory();
                histories.put(id, history);
            }
            history.add(entry.record());
        }
    }

    public Map<UUID, CraftHistory> histories() {
        return histories;
    }

    public void prune(long displayTime) {
        histories.values().removeIf(h -> h.endAnnounced() && displayTime > h.endT() + KEEP_ENDED);
    }

    public void clear() {
        histories.clear();
    }
}
