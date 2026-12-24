package rend05.session;

import java.util.ArrayList;
import java.util.List;
import rend05.view.Chooser;
import rend05.view.Scenarios;

/**
 * The session's steps (spec R6), about 25 minutes. Where the two hand-over policies are compared, a
 * scenario is run twice in a row as "drawing 1" and "drawing 2", in alternating order, and which was
 * which is said afterwards.
 */
public final class SessionSteps {
    /** Seconds before a scenario's script starts, while the viewer is brought to the craft. */
    static final double WAIT = 4;
    /** How long a rating is waited for. */
    static final int RATING_TICKS = 160;

    /**
     * @param watch what the panel says
     * @param projected REGION-02's projected-motion criterion: on, a brief pass makes no shared region
     * @param floating the viewer floats beside their craft instead of sitting in it
     * @param delay one-way delay added by the proxy, ms, with {@code jitter}
     * @param picture the picture check: the other craft tinted, each frame read back
     * @param follow the view turns to the craft to watch by itself
     * @param pair 1 or 2 for the first or second of a comparison, 0 otherwise
     */
    public record Step(String slug, String title, String watch, String scenario, Chooser.Policy policy,
            boolean projected, boolean floating, int delay, int jitter, boolean picture, boolean follow,
            boolean rate, int pair) {
        public double seconds() {
            return Scenarios.of(scenario).seconds();
        }
    }

    /** What a step is made of, before the policy. */
    private record Base(String slug, String title, String watch, String scenario, boolean projected,
            boolean floating, boolean delayed, boolean picture) {
        Base(String slug, String title, String watch, String scenario) {
            this(slug, title, watch, scenario, false, false, false, false);
        }

        Base on() {
            return new Base(slug + "-on", title, watch, scenario, true, floating, delayed, picture);
        }

        Base floatingViewer() {
            return new Base(slug + "-floating", title + ", you floating", "You float beside your craft; do not "
                    + "steer. " + watch, scenario, projected, true, delayed, picture);
        }

        Base withDelay() {
            return new Base(slug + "-delay", title + ", with delay", "With 100 ms of network delay and jitter. "
                    + watch, scenario, projected, floating, true, picture);
        }

        Base withPicture() {
            return new Base(slug + "-picture", title + ", picture check", "Picture check: the other craft is "
                    + "tinted magenta and your own hull is not drawn. Just watch; it may run slowly.", scenario,
                    projected, floating, delayed, true);
        }

        Step with(Chooser.Policy policy, int pair) {
            boolean follow = picture || !(scenario.equals("slow") || scenario.equals("edge")
                    || scenario.equals("burn"));
            String name = pair == 0 ? title : title + " (drawing " + pair + " of 2)";
            return new Step(slug, name, watch, scenario, policy, projected, floating, delayed ? 100 : 0,
                    delayed ? 30 : 0, picture, follow, !picture, pair);
        }
    }

    private static final String MARK = " Mark (M) any jump, flicker, doubling or gap.";

    private static final Base SLOW = new Base("slow", "Slow approach",
            "A craft ahead closes at 5 m/s, stops near 65 m and backs off. At about 150 m the game starts and "
                    + "stops having it as an object you could click: can you tell when?" + MARK, "slow");
    private static final Base EDGE = new Base("edge", "Back and forth at 150 m",
            "A craft ahead moves back and forth across the 150 m line several times." + MARK, "edge");
    private static final Base PASS_50 = new Base("pass-50", "Pass at 50 m/s",
            "A craft comes from far ahead and passes about 50 m away. The view follows it." + MARK, "pass-50");
    private static final Base PASS_300 = new Base("pass-300", "Pass at 300 m/s",
            "A craft passes about 100 m away, fast. The view follows it." + MARK, "pass-300");

    private static void pair(List<Step> out, List<Base> bases) {
        for (Base base : bases) {
            boolean switchFirst = out.stream().filter(s -> s.pair() == 1).count() % 2 == 0;
            out.add(base.with(switchFirst ? Chooser.Policy.SWITCH : Chooser.Policy.SINGLE, 1));
            out.add(base.with(switchFirst ? Chooser.Policy.SINGLE : Chooser.Policy.SWITCH, 2));
        }
    }

    public static List<Step> all() {
        List<Step> out = new ArrayList<>();
        pair(out, List.of(SLOW, EDGE, PASS_50, PASS_50.on(), PASS_300, PASS_300.on()));
        for (Base base : List.of(
                new Base("pass-3000", "Pass at 3 km/s", "A craft passes 500 m away at 3 km/s. It is quick." + MARK,
                        "pass-3000").on(),
                new Base("pass-15000", "Pass at 15 km/s", "A craft coming the other way passes 1 km away at "
                        + "15 km/s: a moment's point of light." + MARK, "pass-15000").on(),
                new Base("burn", "Turns and burns at 1.5 km", "A craft 1.5 km ahead turns and fires its engine, "
                        + "twice. Its turn and flame should be smooth." + MARK, "burn").on(),
                new Base("crowd", "A crowd", "20 craft lie 1 to 50 km ahead, and one passes close by. One of the "
                        + "distant ones is destroyed at 20 s." + MARK, "crowd").on(),
                new Base("unloaded", "A craft the game has not loaded", "A pass like the 300 m/s one, by a craft "
                        + "the server holds only as a record." + MARK, "unloaded").on())) {
            out.add(base.with(Chooser.Policy.SINGLE, 0));
        }
        pair(out, List.of(PASS_50.floatingViewer(), PASS_50.withDelay(), EDGE.withDelay(),
                EDGE.withPicture(), PASS_300.withPicture()));
        return List.copyOf(out);
    }

    /** One scenario by itself, as the command sets it up. */
    public static Step single(String scenario, Chooser.Policy policy, boolean projected) {
        Base base = new Base(scenario, scenario, "Set up by command." + MARK, scenario);
        Step step = (projected ? base.on() : base).with(policy, 0);
        return new Step(scenario, scenario, step.watch(), scenario, policy, projected, false, 0, 0, false,
                step.follow(), false, 0);
    }

    private SessionSteps() {}
}
