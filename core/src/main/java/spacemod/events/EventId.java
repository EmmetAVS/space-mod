package spacemod.events;

import java.util.List;
import java.util.Objects;

/**
 * The identity of an event: two events with equal ids are the same event (CORE-07 R8).
 *
 * @param revisions the revisions of the subjects, in subject order
 */
public record EventId(EventKind kind, List<String> subjects, double parameter,
        List<Long> revisions, long instant) {
    public EventId {
        Objects.requireNonNull(kind, "kind");
        subjects = List.copyOf(subjects);
        revisions = List.copyOf(revisions);
    }
}
