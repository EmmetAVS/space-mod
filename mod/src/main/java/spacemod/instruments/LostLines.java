package spacemod.instruments;

import java.util.ArrayList;
import java.util.List;

/** The lines for tracked contacts that are gone (UI-06 R2): each stays for 5 s of being seen. */
public final class LostLines {
    private static final int SEEN_TICKS = 100;

    /** @param channel 0 to 7, that the contact was on */
    public record Line(int channel, String name) {}

    private static final class Timed {
        private final Line line;
        private int left = SEEN_TICKS;

        private Timed(Line line) {
            this.line = line;
        }
    }

    private final List<Timed> timed = new ArrayList<>();

    public void add(int channel, String name) {
        timed.add(new Timed(new Line(channel, name)));
    }

    /** Once a tick. Time passes only while the panel is visible. */
    public void tick(boolean visible) {
        if (visible) {
            timed.removeIf(t -> --t.left <= 0);
        }
    }

    /** Oldest first. */
    public List<Line> lines() {
        return timed.stream().map(t -> t.line).toList();
    }

    public void clear() {
        timed.clear();
    }
}
