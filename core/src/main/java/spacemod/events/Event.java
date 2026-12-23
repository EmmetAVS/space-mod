package spacemod.events;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Something that happens to one object, or to a pair of subjects, at an instant (CORE-07 R8).
 *
 * @param kind what happened
 * @param instant universe time, µs
 * @param subjects object UUID texts or body ids; an object precedes a body, two objects are in id
 *     order
 * @param parameter the threshold in metres, else 0
 * @param value the distance between the subjects at the instant (from the central body at an
 *     apsis; the extremum for the extremum kinds); 0 for single-subject kinds
 * @param states one entry per subject, in subject order
 * @param initial true only for the notice that a condition already holds when an object or watch is
 *     added (R10.3)
 */
public record Event(EventKind kind, long instant, List<String> subjects, double parameter,
        double value, List<SubjectState> states, boolean initial) {

    /** By instant, then kind (declaration order), then subjects (lexicographically), then parameter. */
    public static final Comparator<Event> ORDER = Comparator
            .comparingLong(Event::instant)
            .thenComparing(Event::kind)
            .thenComparing(Event::subjects, Event::compareSubjects)
            .thenComparingDouble(Event::parameter);

    public Event {
        Objects.requireNonNull(kind, "kind");
        subjects = List.copyOf(subjects);
        states = List.copyOf(states);
    }

    /** (kind, subjects, parameter, revisions of the subjects, instant). */
    public EventId id() {
        return new EventId(kind, subjects, parameter,
                states.stream().map(SubjectState::revision).toList(), instant);
    }

    private static int compareSubjects(List<String> a, List<String> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            int c = a.get(i).compareTo(b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.size(), b.size());
    }
}
