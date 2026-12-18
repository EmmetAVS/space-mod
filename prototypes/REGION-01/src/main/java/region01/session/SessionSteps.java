package region01.session;

import java.util.ArrayList;
import java.util.List;

/**
 * The requester's session (spec R5) as data. No Minecraft here, so that the list can be checked by
 * unit tests. Every step sets up its own scenario, so any step can be repeated, skipped or started
 * from. Players A and B are PlayerA and PlayerB; "craft A" is the one A sits in.
 */
public final class SessionSteps {
    public sealed interface Action {}

    /** An instantaneous change of velocity, m/s along native x, y, z. {@code who}: "A", "B" or "AB". */
    public record Kick(String who, double x, double y, double z) implements Action {}

    /** The player leaves their seat and floats beside that craft. */
    public record Float(String player, String beside) implements Action {}

    /** The player sits down again in their own craft. */
    public record Sit(String player) implements Action {}

    /** Everything in the region moves by this many blocks: a jump, or a coordinated jump. */
    public record Shift(boolean coordinated, double x, double y, double z) implements Action {}

    /** The members drift back to the anchor at this speed. */
    public record DriftBack(double speed) implements Action {}

    /** Automatic recentring: "jump", "drift" or "coordinated". */
    public record Auto(String method) implements Action {}

    /** The origin becomes that craft's own state. */
    public record Follow(String craft) implements Action {}

    public record Sprint(int ticks) implements Action {}

    /** The proxy's delay and jitter each way, ms. */
    public record Delay(int delay, int jitter) implements Action {}

    /** {@code at}: seconds after the step's scenario is set up. */
    public record Timed(double at, Action action) {}

    /** Where a step's region is: the ordinary height, high (cross) or near the world border (far). */
    public enum Place { NORMAL, HIGH, FAR }

    public record Step(String slug, String title, String watch, String scenario, Place place, double seconds,
            List<Timed> actions) {}

    /** The jump sizes of spec R3, blocks. */
    public static final int[] SIZES = {16, 64, 256, 1024};

    public static List<Step> all() {
        List<Step> steps = new ArrayList<>();
        steps.add(step("pair", "Same orbit, 50 m apart",
                "The other craft should stay 50 m away and barely move: it circles you once in 92 minutes. The Earth"
                        + " slides past underneath.",
                "pair", 75));
        steps.add(step("drift", "Slow overtake (time sped up after 30 s)",
                "B is 60 m higher and 120 m ahead. A catches up at 0.1 m/s and passes 60 m away. Is the motion"
                        + " smooth?",
                "drift", 110, at(30, new Sprint(24_000))));
        steps.add(new Step("cross", "Out of plane and back (sped up)",
                "B leaves the orbit's plane, 100 m up and down once per orbit. Here it goes above the build height"
                        + " (y 319).",
                "cross", Place.HIGH, 150, List.of(at(20, new Sprint(27_700)), at(80, new Sprint(55_400)))));
        steps.add(step("tilted", "Steep orbit (sped up after 30 s)",
                "Both on one orbit inclined 75 degrees: the 50 m line between you turns through nearly vertical.",
                "tilted", 100, at(30, new Sprint(27_700))));
        for (int speed : new int[] {1, 10, 40, 100, 300}) {
            steps.add(step("kick" + speed, "Kick B at " + speed + " m/s",
                    "After 5 s craft B is pushed east at " + speed + " m/s, with B seated. Watch how the other craft"
                            + " moves away: smooth, jerky, or does it vanish?",
                    "kick", speed < 10 ? 35 : 25, at(5, new Kick("B", speed, 0, 0))));
        }
        steps.add(step("kick-empty", "B gets up, then its craft flies off empty",
                "B floats beside A's craft. Then B's empty craft is pushed away at 40 m/s, beyond what the server"
                        + " simulates.",
                "kick", 35, at(4, new Float("B", "A")), at(10, new Kick("B", 40, 0, 0))));
        steps.add(step("follow", "Origin follows craft A",
                "As the first step, but the region now follows craft A: it should look the same.",
                "pair", 30, at(1, new Follow("A"))));
        steps.add(step("follow-kick1", "Origin follows A; kick B at 1 m/s",
                "B drifts away from a craft A that does not move in Minecraft. Compare with the earlier 1 m/s kick.",
                "kick", 30, at(1, new Follow("A")), at(5, new Kick("B", 1, 0, 0))));
        steps.add(step("follow-kick10", "Origin follows A; kick B at 10 m/s",
                "Compare with the earlier 10 m/s kick.",
                "kick", 25, at(1, new Follow("A")), at(5, new Kick("B", 10, 0, 0))));
        steps.add(step("float", "Getting up and sitting down",
                "B gets up and floats beside craft A, then sits down again. A: watch B. B: watch both craft.",
                "pair", 45, at(5, new Float("B", "A")), at(30, new Sit("B"))));
        steps.add(shifts("jump-seated", "Jumps, both seated",
                "The whole region jumps 16, 64, 256 and 1024 blocks and back. Press M if you see anything at all.",
                false, false));
        steps.add(shifts("jump-floating", "Jumps, B floating",
                "The same jumps with B floating beside craft A. Press M if you see anything.",
                false, true));
        steps.add(shifts("coordinated-seated", "Coordinated jumps, both seated",
                "The same jumps, but each game shifts everything at once. Press M if you see anything.",
                true, false));
        steps.add(shifts("coordinated-floating", "Coordinated jumps, B floating",
                "The same, with B floating. Press M if you see anything.",
                true, true));
        steps.add(spaced("spaced-seated", "Small jumps in a row, both seated", false));
        steps.add(spaced("spaced-floating", "Small jumps in a row, B floating", true));
        steps.add(drift("drift-seated", "Recentring by drifting, both seated", false));
        steps.add(drift("drift-floating", "Recentring by drifting, B floating", true));
        steps.add(step("auto-jump", "Automatic recentring by jumping",
                "Both craft are pushed to 4 m/s, later back again. When they are 64 blocks out, the region jumps"
                        + " back and then moves with them. Press M if you see it.",
                "pair", 55, at(2, new Auto("jump")), at(5, new Kick("AB", 4, 0, 0)),
                at(30, new Kick("AB", -4, 0, 0))));
        steps.add(step("auto-coordinated", "Automatic recentring, coordinated",
                "The same with coordinated jumps. Press M if you see anything.",
                "pair", 55, at(2, new Auto("coordinated")), at(5, new Kick("AB", 4, 0, 0)),
                at(30, new Kick("AB", -4, 0, 0))));
        steps.add(step("auto-drift", "Automatic recentring by drifting",
                "The same pushes; past 64 blocks the region drifts the craft back and holds them. Nothing should"
                        + " jump.",
                "pair", 95, at(2, new Auto("drift")), at(5, new Kick("AB", 4, 0, 0)),
                at(50, new Kick("AB", -4, 0, 0))));
        steps.add(step("auto-sprint", "Automatic recentring with time sped up",
                "A slow common drift, five minutes of it sped up: the region recentres itself on the way.",
                "pair", 60, at(2, new Auto("coordinated")), at(3, new Kick("AB", 0.5, 0, 0)),
                at(8, new Sprint(6_000))));
        steps.add(new Step("far", "Near the world border",
                "As the first step, 29,000,000 blocks from the origin, with a small jump, a coordinated one, then a 1"
                        + " m/s kick. Anything shakier than before?",
                "far", Place.FAR, 60, List.of(at(20, new Shift(false, 16, 0, 0)), at(28, new Shift(true, -16, 0, 0)),
                        at(36, new Kick("B", 1, 0, 0)))));
        steps.add(step("delay", "Through a slow connection (100 ms, varying)",
                "Both games now have 100 ms of delay each way. Jumps of both kinds, then automatic recentring.",
                "pair", 75, at(0, new Delay(100, 30)), at(10, new Shift(false, 64, 0, 0)),
                at(17, new Shift(false, -64, 0, 0)), at(24, new Shift(true, 64, 0, 0)),
                at(31, new Shift(true, -64, 0, 0)), at(36, new Auto("coordinated")),
                at(38, new Kick("AB", 4, 0, 0))));
        return List.copyOf(steps);
    }

    /** Each jump size there and back, eight seconds apart. */
    private static Step shifts(String slug, String title, String watch, boolean coordinated, boolean floating) {
        List<Timed> actions = new ArrayList<>();
        if (floating) {
            actions.add(at(2, new Float("B", "A")));
        }
        double when = 8;
        for (int size : SIZES) {
            actions.add(at(when, new Shift(coordinated, size, 0, 0)));
            actions.add(at(when + 7, new Shift(coordinated, -size, 0, 0)));
            when += 14;
        }
        return new Step(slug, title, watch, "pair", Place.NORMAL, when + 2, actions);
    }

    /** 128 blocks in eight jumps of 16, two seconds apart, and back. */
    private static Step spaced(String slug, String title, boolean floating) {
        List<Timed> actions = new ArrayList<>();
        if (floating) {
            actions.add(at(2, new Float("B", "A")));
        }
        for (int i = 0; i < 16; i++) {
            actions.add(at(6 + 2 * i, new Shift(false, i < 8 ? 16 : -16, 0, 0)));
        }
        return new Step(slug, title, "Eight plain jumps of 16 blocks, one every two seconds, then eight back. Press M"
                + " if you see anything.", "pair", Place.NORMAL, 42, actions);
    }

    /** Away by a coordinated jump, then drifted back: 32 blocks at 2 m/s, 128 blocks at 8 m/s. */
    private static Step drift(String slug, String title, boolean floating) {
        List<Timed> actions = new ArrayList<>();
        if (floating) {
            actions.add(at(2, new Float("B", "A")));
        }
        actions.add(at(6, new Shift(true, 32, 0, 0)));
        actions.add(at(10, new DriftBack(2)));
        actions.add(at(32, new Shift(true, 128, 0, 0)));
        actions.add(at(36, new DriftBack(8)));
        return new Step(slug, title, "The craft are moved away from the middle, then drift back at 2 m/s, and again"
                + " from further at 8 m/s. Nothing should jump. Watch the craft around you.", "pair", Place.NORMAL,
                56, actions);
    }

    private static Step step(String slug, String title, String watch, String scenario, double seconds,
            Timed... actions) {
        return new Step(slug, title, watch, scenario, Place.NORMAL, seconds, List.of(actions));
    }

    private static Timed at(double seconds, Action action) {
        return new Timed(seconds, action);
    }

    private SessionSteps() {}
}
