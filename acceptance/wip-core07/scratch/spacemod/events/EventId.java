package spacemod.events;
import java.util.List;
public record EventId(EventKind kind, List<String> subjects, double parameter, List<Long> revisions, long instant) {}
