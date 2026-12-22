package spacemod.events;
import java.util.*;
public record Event(EventKind kind, long instant, List<String> subjects, double parameter, double value, List<SubjectState> states, boolean initial) {
    public Event { subjects = List.copyOf(subjects); states = List.copyOf(states); }
    public static final Comparator<Event> ORDER = Comparator.<Event>comparingLong(Event::instant).thenComparing(Event::kind)
        .thenComparing((a, b) -> { int n = Math.min(a.subjects.size(), b.subjects.size());
            for (int i = 0; i < n; i++) { int c = a.subjects.get(i).compareTo(b.subjects.get(i)); if (c != 0) return c; }
            return a.subjects.size() - b.subjects.size(); })
        .thenComparingDouble(Event::parameter);
    public EventId id() { return new EventId(kind, subjects, parameter, states.stream().map(SubjectState::revision).toList(), instant); }
}
