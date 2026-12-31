package session;

import java.util.List;

/** One step of a session. Between {@link #begin} and {@link #end} its time runs; see the guide for the order of calls. */
public abstract class Step {
    /** Several steps that show the same thing in different ways. */
    static final class Group {
        final boolean blind;
        final int size;

        Group(boolean blind, int size) {
            this.blind = blind;
            this.size = size;
        }
    }

    final String title;
    final int seconds;
    final String watch;
    Group group;
    /** From 1, within the group as it is played. */
    int place;

    protected Step(String title, int seconds, String watch) {
        this.title = title;
        this.seconds = seconds;
        this.watch = watch;
    }

    /** First of all: delay, view distance. Both are back at the run's own at the start of every step. */
    protected void prepare(Stage s) {}

    /** What must be there before it begins, or null. */
    protected Setup setup() {
        return null;
    }

    /** Whether it goes on where the step before it left off. It is then played only together with that one. */
    protected boolean continues() {
        return false;
    }

    /** Time still stands and is let go right afterwards. */
    protected void begin(Stage s) {}

    /** Every tick that passes, from 0. */
    protected void tick(Stage s, int t) {}

    /** The same, only in headless and unattended runs: what a person would do. */
    protected void act(Stage s, int t) {}

    /** Ticks until the end. A step that waits for the players can be over sooner. */
    protected int ticksLeft(int t) {
        return seconds * 20 - t;
    }

    /** The checks. */
    protected void end(Stage s) {}

    protected Rating rating() {
        return Rating.OPTIONAL;
    }

    /** A step written as a sequence of acts. */
    public static Sequence sequence(String title, String watch, Act... acts) {
        return new Sequence(title, watch, List.of(acts));
    }

    /**
     * The same step in variants. A blind group is played in an order chosen by lot, under the names "variant A",
     * "variant B" and so on, until all have been played; then the players are told which was which.
     */
    public static List<Step> variants(boolean blind, Step... steps) {
        Group group = new Group(blind, steps.length);
        for (Step step : steps) {
            step.group = group;
        }
        return List.of(steps);
    }
}
