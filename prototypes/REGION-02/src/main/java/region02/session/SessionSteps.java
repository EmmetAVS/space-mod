package region02.session;

import java.util.ArrayList;
import java.util.List;

/**
 * The session's steps (spec R7), about an hour. Times in a step are seconds of universe time since its
 * scenario started; long coasts are sprinted through.
 */
public final class SessionSteps {
    /** Universe time from {@code from} to {@code to} runs as fast as the server can. */
    public record Sprint(double from, double to) {}

    public enum Kind { SCENARIO, RESTART }

    /**
     * @param seats which of the scenario's craft PlayerA and PlayerB start in
     * @param floating the craft PlayerB floats beside instead of sitting in, or -1
     * @param delay one-way delay added by the proxy in milliseconds, with {@code jitter}
     * @param halt for a restart step, the halt point ({@code procedure:kind:step:mode})
     */
    public record Step(Kind kind, String slug, String title, String watch, String scenario, String procedure,
            boolean mitigation, boolean projected, int[] seats, int floating, int delay, int jitter, double seconds,
            List<Sprint> sprints, String halt) {}

    private static final class Builder {
        private String scenario = "approach";
        private String procedure = "distant";
        private boolean mitigation = true;
        private boolean projected;
        private int[] seats = {0, 1};
        private int floating = -1;
        private int delay;
        private int jitter;
        private double seconds;
        private final List<Sprint> sprints = new ArrayList<>();
    }

    private interface Change {
        void apply(Builder builder);
    }

    private static Change approach(double seconds) {
        return b -> {
            b.scenario = "approach";
            b.seconds = seconds;
            // Merge at about 203 s, split at about 448 s.
            b.sprints.add(new Sprint(8, 190));
            if (seconds > 300) {
                b.sprints.add(new Sprint(220, 435));
            }
        };
    }

    /**
     * The quiet stretches of a scenario, in the script's seconds. The other craft is beyond about 150 m,
     * where the game stops showing a craft, from about 8 s on, and the merge (192 m) and split (320 m) are
     * further, so a person sees nothing in them (found in the session of 22 December: every rejoin step
     * showed no other craft after 19 s). Kept clear of the transfers, so each is at normal speed.
     */
    private static Change sprints(double... bounds) {
        return b -> {
            for (int i = 0; i + 1 < bounds.length; i += 2) {
                b.sprints.add(new Sprint(bounds[i], bounds[i + 1]));
            }
        };
    }

    private static Change scenario(String name, double seconds) {
        return b -> {
            b.scenario = name;
            b.seconds = seconds;
        };
    }

    private static Change near() {
        return b -> b.procedure = "near";
    }

    private static Change seatsSwapped() {
        return b -> b.seats = new int[] {1, 0};
    }

    private static Change floatingB(int craft) {
        return b -> b.floating = craft;
    }

    private static Change delayed() {
        return b -> {
            b.delay = 100;
            b.jitter = 30;
        };
    }

    private static Step step(String slug, String title, String watch, Change... changes) {
        Builder b = new Builder();
        for (Change change : changes) {
            change.apply(b);
        }
        return new Step(Kind.SCENARIO, slug, title, watch, b.scenario, b.procedure, b.mitigation, b.projected,
                b.seats, b.floating, b.delay, b.jitter, b.seconds, List.copyOf(b.sprints), "");
    }

    private static Step restart(String slug, String title, String halt) {
        String[] parts = halt.split(":");
        return new Step(Kind.RESTART, slug, title, "The server " + (parts[3].equals("orderly") ? "stops" : "dies")
                + " in the middle of a merge and starts again. Stay where you are: your game rejoins by itself. "
                + "Then check that you are in the same seat, beside the same craft, moving as before.",
                "approach", parts[0], true, false, new int[] {0, 1}, -1, 0, 0, 30, List.of(), halt);
    }

    private static final String JOIN = "Watch the other craft. A merge moves one of you to the other's region, and "
            + "later a split moves you apart. Mark (M) any jump, flicker, stutter or change in your view.";

    private static final String REJOIN = "Your own craft is what you can watch: the other one is out of sight "
            + "after about 15 s (the game stops showing a craft beyond roughly 150 m, and the merge and split "
            + "happen at 192 and 320 m). Mark (M) any jump, flicker, stutter or change in your view at the "
            + "recentring, the split and the merge. Time is sped up through the quiet stretches.";

    public static List<Step> all() {
        List<Step> out = new ArrayList<>();
        out.add(step("approach-distant-b", "Approach, distant transfer (B moved)", JOIN, approach(470)));
        out.add(step("approach-distant-a", "Approach, distant transfer (A moved)", JOIN, approach(470),
                seatsSwapped()));
        out.add(step("approach-unmitigated", "Approach, distant, without the mitigation",
                "As before, to compare: chunks are not sent ahead of the jump. " + JOIN, approach(235),
                b -> b.mitigation = false));
        out.add(step("approach-near-b", "Approach, near procedure (B moved)", JOIN, approach(470), near()));
        out.add(step("approach-near-a", "Approach, near procedure (A moved)", JOIN, approach(470), near(),
                seatsSwapped()));
        out.add(step("rejoin-near-b", "Drift apart and back, near (B moved)", REJOIN, scenario("rejoin", 92),
                near(), sprints(14, 38, 58, 75)));
        out.add(step("rejoin-near-a", "Drift apart and back, near (A moved)", REJOIN, scenario("rejoin", 92),
                near(), seatsSwapped(), sprints(14, 38, 58, 75)));
        out.add(step("rejoin-through", "Come back from far ahead: a merge made in stages", REJOIN,
                scenario("rejoin-through", 175), near(), sprints(14, 38, 84, 140)));
        out.add(step("rejoin-distant", "Drift apart and back, distant", REJOIN, scenario("rejoin", 92),
                sprints(14, 38, 58, 75)));
        out.add(step("floating-distant", "One of you floats, distant",
                "B floats beside the second craft, A sits in the first. Watch both, through a merge and a split. "
                        + "B: do not steer; see whether you stay beside your craft.", approach(470),
                floatingB(1)));
        out.add(step("floating-near", "One of you floats, near",
                "B floats beside the second craft while it drifts away and comes back.", scenario("rejoin", 100),
                near(), floatingB(1)));
        out.add(step("oscillate", "Back and forth across the merge distance",
                "The craft cross the merge distance again and again: expect one merge and nothing after it.",
                scenario("oscillate", 170), near()));
        out.add(step("oscillate-wide", "Back and forth across both distances",
                "Now far enough to split as well: three merges and three splits.", scenario("oscillate-wide", 310),
                near()));
        out.add(step("swarm", "Four craft at once", "Four craft close in together; two merges fall due at the "
                + "same moment.", scenario("swarm", 100), near()));
        out.add(step("chain-near", "A chain of three, near", "Three craft: the outer two join through the middle "
                + "one, then the middle one leaves and they split.", scenario("chain", 200), near()));
        out.add(step("chain-distant", "A chain of three, distant", "The same by distant transfer.",
                scenario("chain", 200)));
        out.add(step("flyby", "Fast fly-by", "A 50 m/s pass, 50 m away: a merge and a split in ten seconds.",
                scenario("flyby", 30), near()));
        out.add(step("flyby-projected", "Fast fly-by, projected motion on",
                "The same pass with the projected-motion criterion: no merge should happen.",
                scenario("flyby", 30), near(), b -> b.projected = true));
        out.add(step("depart-piloted", "Fly away and back yourself", "depart", scenario("depart", 300), near()));
        out.add(step("delay-approach", "Approach, distant, 100 ms delay", "With network delay and jitter. "
                + JOIN, approach(470), delayed()));
        out.add(step("delay-rejoin", "Drift apart and back, near, 100 ms delay", "With network delay and jitter. "
                + REJOIN, scenario("rejoin", 92), near(), delayed(), sprints(14, 38, 58, 75)));
        out.add(restart("restart-orderly", "Server stopped during a merge", "near:merge:MOVE:orderly"));
        out.add(restart("restart-abrupt", "Server killed during a merge", "distant:merge:MOVE:abrupt"));
        return out;
    }

    private SessionSteps() {}
}
