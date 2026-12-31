package session;

import java.util.List;

/** Carries out acts one after another, and is over after the last. */
public final class Sequence extends Step {
    private static final int GRACE = 100;
    private final List<Act> acts;
    private Setup setup;
    private Rating rating = Rating.OPTIONAL;
    private int index;
    private int waited;
    private boolean helped;

    Sequence(String title, String watch, List<Act> acts) {
        super(title, Math.max(1, acts.stream().mapToInt(a -> a.ticks).sum() / 20), watch);
        this.acts = acts;
    }

    public Sequence setup(Setup newSetup) {
        setup = newSetup;
        return this;
    }

    public Sequence rating(Rating newRating) {
        rating = newRating;
        return this;
    }

    @Override
    protected Setup setup() {
        return setup;
    }

    @Override
    protected Rating rating() {
        return rating;
    }

    @Override
    protected int ticksLeft(int t) {
        if (index >= acts.size()) {
            return 0;
        }
        int left = Math.max(1, acts.get(index).ticks - waited);
        for (Act act : acts.subList(index + 1, acts.size())) {
            left += act.ticks;
        }
        return left;
    }

    @Override
    protected void tick(Stage s, int t) {
        while (index < acts.size() && finished(s, acts.get(index))) {
            index++;
            waited = 0;
            helped = false;
        }
        waited++;
    }

    private boolean finished(Stage s, Act act) {
        switch (act.kind) {
            case SAY -> {
                s.text(act.text);
                return true;
            }
            case RUN -> {
                act.work.accept(s);
                return true;
            }
            case PAUSE -> {
                return waited >= act.ticks;
            }
            default -> {
                if (act.condition.test(s)) {
                    s.check(act.text, true, helped ? "done by the session in the player's place" : "");
                    return true;
                }
                if (act.person != null && s.nobodyThere() && waited == 20) {
                    act.person.accept(s);
                }
                if (waited < act.ticks) {
                    return false;
                }
                if (act.otherwise != null && !helped) {
                    helped = true;
                    act.otherwise.accept(s);
                }
                if (helped && waited < act.ticks + GRACE) {
                    return false;
                }
                if (act.goOn) {
                    s.notDone(act.text, "not within " + act.ticks / 20 + " s; the step went on");
                } else {
                    s.check(act.text, false, "not within " + act.ticks / 20 + " s");
                }
                return true;
            }
        }
    }
}
