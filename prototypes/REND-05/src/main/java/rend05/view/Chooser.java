package rend05.view;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What to draw in a frame: at most one thing per craft ID. */
public final class Chooser {
    public enum Policy {
        /** The entity as the product draws it; the state drawing only while there is no entity. */
        SWITCH,
        /** Every craft once from its state, whether or not its entity exists. */
        SINGLE
    }

    public enum Source { ENTITY, STATE }

    /** @param shown the craft's state at the display time, for {@link Source#STATE}; else null */
    public record Item(UUID id, Source source, CraftHistory.Shown shown) {}

    /**
     * @param entities the craft IDs of the entities the client has
     * @param histories what the server has said, by craft ID
     */
    public static List<Item> choose(Policy policy, Set<UUID> entities, Map<UUID, CraftHistory> histories,
            long displayTime) {
        Set<UUID> ids = new LinkedHashSet<>(entities);
        ids.addAll(histories.keySet());
        List<Item> out = new ArrayList<>();
        for (UUID id : ids) {
            boolean entity = entities.contains(id);
            CraftHistory history = histories.get(id);
            if (history == null) {
                out.add(new Item(id, Source.ENTITY, null));
                continue;
            }
            if (policy == Policy.SWITCH) {
                if (entity) {
                    out.add(new Item(id, Source.ENTITY, null));
                } else {
                    // The history itself stops at an end, so a destroyed craft cannot come back.
                    history.at(displayTime).ifPresent(shown -> out.add(new Item(id, Source.STATE, shown)));
                }
                continue;
            }
            Optional<CraftHistory.Shown> shown = history.at(displayTime);
            if (shown.isPresent()) {
                out.add(new Item(id, Source.STATE, shown.get()));
            } else if (entity && !history.goneAt(displayTime)) {
                // Not in orbit any more, or not yet at the display time: the product's drawing.
                out.add(new Item(id, Source.ENTITY, null));
            }
        }
        return out;
    }

    private Chooser() {}
}
