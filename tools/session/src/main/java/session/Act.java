package session;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** One part of a step that is written as a sequence ({@link Step#sequence}). */
public final class Act {
    enum Kind { SAY, PAUSE, RUN, UNTIL }

    final Kind kind;
    final String text;
    final int ticks;
    final Consumer<Stage> work;
    final Predicate<Stage> condition;
    /** What happens when the player has not done it in time. */
    Consumer<Stage> otherwise;
    boolean goOn;
    /** What a person would do; done when nobody is there. */
    Consumer<Stage> person;

    private Act(Kind kind, String text, int ticks, Consumer<Stage> work, Predicate<Stage> condition) {
        this.kind = kind;
        this.text = text;
        this.ticks = ticks;
        this.work = work;
        this.condition = condition;
    }

    /** Shows a text until the next one. */
    public static Act say(String text) {
        return new Act(Kind.SAY, text, 0, null, null);
    }

    public static Act pause(double seconds) {
        return new Act(Kind.PAUSE, "", (int) Math.round(seconds * 20), null, null);
    }

    public static Act run(Consumer<Stage> work) {
        return new Act(Kind.RUN, "", 0, work, null);
    }

    /**
     * Waits until something is so, for at most some seconds. {@code what} says it in a few words for the recording.
     * Then the step fails that check, unless {@link #otherGoOn} or {@link #otherwise} says otherwise.
     */
    public static Act until(String what, double seconds, Predicate<Stage> condition) {
        return new Act(Kind.UNTIL, what, (int) Math.round(seconds * 20), null, condition);
    }

    /** If it does not happen in time, the step goes on without it. It is recorded as not done. */
    public Act otherGoOn() {
        goOn = true;
        return this;
    }

    /** If it does not happen in time, does it in the player's place and waits five seconds more. */
    public Act otherwise(Consumer<Stage> instead) {
        otherwise = instead;
        return this;
    }

    /** What a person would do here, for headless and unattended runs; done a second after the wait begins. */
    public Act person(Consumer<Stage> act) {
        person = act;
        return this;
    }
}
