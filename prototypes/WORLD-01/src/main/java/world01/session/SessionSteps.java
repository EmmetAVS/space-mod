package world01.session;

import java.util.ArrayList;
import java.util.List;
import world01.Way;
import world01.math.Site;

/**
 * The steps of the session (spec R7), about half an hour, the most important first. The first six compare the ways of
 * hiding the cut; which was which is said after the sixth.
 */
public final class SessionSteps {
    /**
     * @param watch what the panel says
     * @param swapped the players take each other's places
     * @param blind the way is not named until all blind steps have been rated
     * @param view view distance of server and clients; {@code delay} and {@code jitter}: ms each way
     * @param pictures the view at 3 km: the clients take their pictures on both sides
     */
    public record Step(String slug, String title, String watch, String scenario, double speed, Way way, boolean lean,
            boolean swapped, boolean blind, int view, int delay, int jitter, boolean pictures) {
        /** From everyone being seated to the start, in ticks: time to look round, and for the view to load. */
        int holdTicks() {
            return pictures ? 340 : view > 10 ? 500 : 100;
        }

        /** Where on the Earth the surface is. */
        Site.Spot spot() {
            return slug.endsWith("-cape") ? Site.Spot.CAPE_CANAVERAL : Site.Spot.SAHARA;
        }

        /** About how long it flies, s; only for the panel. */
        double seconds() {
            return switch (scenario) {
                case "still" -> 18;
                case "early" -> 12;
                case "loop" -> 82;
                case "ground" -> 86;
                case "together" -> 66;
                case "climb" -> 67;
                case "orbit", "orbit-together" -> 170;
                case "down", "slanted-down" -> 36;
                case "apart-down" -> 39;
                case "apart-up" -> 25;
                default -> 22;
            };
        }

        Step at(int distance) {
            return new Step(slug + "-rd" + distance, title + ", render distance " + distance, watch, scenario, speed,
                    way, lean, swapped, blind, distance, delay, jitter, pictures);
        }

        Step delayed() {
            return new Step(slug + "-delay", title + ", with network delay", "With 100 ms of delay each way, varying. "
                    + watch, scenario, speed, way, lean, swapped, blind, view, 100, 30, pictures);
        }

        Step made(Way other) {
            return new Step(slug + "-" + other.name().toLowerCase(java.util.Locale.ROOT), title, watch, scenario,
                    speed, other, lean, swapped, blind, view, delay, jitter, pictures);
        }

        Step leaner() {
            return new Step(slug + "-lean", title + " (2)", watch, scenario, speed, way, true, swapped, blind, view,
                    delay, jitter, pictures);
        }
    }

    static final int RATING_TICKS = 160;
    /** The comparison is worth waiting for. */
    static final int BLIND_RATING_TICKS = 500;

    private static final String MARK = " Press M at anything that jumps, blinks, freezes or looks wrong.";

    private static Step step(String slug, String title, String watch, String scenario, double speed) {
        return new Step(slug, title, watch + MARK, scenario, speed, Way.HOLD, false, false, false, 10, 0, 0, false);
    }

    private static Step blind(String scenario, String what, int number, Way way) {
        return new Step(scenario + "-50-" + way.name().toLowerCase(java.util.Locale.ROOT),
                what + ", drawing " + number + " of 3", "The same crossing three times, drawn in three ways. Watch the "
                + "moment the world changes, then rate it: 1 unusable, 5 could not be better." + MARK, scenario, 50,
                way, false, false, true, 10, 0, 0, false);
    }

    private static Step orbit(String slug, String title, String watch, String scenario) {
        return new Step(slug, title, watch + MARK, scenario, 550, Way.HOLD, true, false, false, 10, 0, 0, false);
    }

    public static List<Step> all() {
        List<Step> out = new ArrayList<>(List.of(
                blind("up", "Up at 50 m/s", 1, Way.CLEAR),
                blind("up", "Up at 50 m/s", 2, Way.VANILLA),
                blind("up", "Up at 50 m/s", 3, Way.HOLD),
                blind("down", "Down at 50 m/s", 1, Way.HOLD),
                blind("down", "Down at 50 m/s", 2, Way.CLEAR),
                blind("down", "Down at 50 m/s", 3, Way.VANILLA),
                step("up-250", "Up at 250 m/s", "You and the other craft climb fast and cross at 3 km.", "up", 250),
                step("down-250", "Down at 250 m/s", "You come from space, cross at 2.5 km, brake hard and stop 100 m "
                        + "above the ground.", "down", 250)));
        Step loop = step("loop", "Up, over the top, and down", "You cross up at 200 m/s, coast over the top and cross "
                + "down again.", "loop", 200);
        out.addAll(List.of(loop,
                step("slanted-up", "Up at a slant", "250 m/s, 150 of it along the ground.", "slanted-up", 250),
                step("slanted-down", "Down at a slant", "250 m/s, 150 of it along the ground, then braking.",
                        "slanted-down", 250),
                step("early", "Level and faster", "You fly level at 450 m and get faster. Past 150 m/s you cross.",
                        "early", 200),
                step("apart-up", "One 3 s before the other, up", "A crosses first. Watch the other craft from both "
                        + "windows: when does it vanish, when is it back?", "apart-up", 50),
                step("apart-down", "One 3 s before the other, down", "A crosses first. Watch the other craft from both "
                        + "windows: when does it vanish, when is it back?", "apart-down", 50)));
        Step ground = step("ground", "Watching from the ground", "In B's window you stand on the ground: follow A's "
                + "craft with the mouse, up and until it is back. When do you lose it?", "ground", 200);
        out.add(ground);
        out.add(step("climb", "Up to 18 km", "You climb fast, cross at 3 km and coast on. The sky should stay as it was "
                + "at the crossing, and space and the planet come through between 3 and 12 km.", "climb", 550));
        out.add(new Step("ground-swapped", "Watching from the ground, the other one", ground.watch()
                .replace("B's window", "A's window").replace("follow A's", "follow B's"), "ground", 200, Way.HOLD,
                false, true, false, 10, 0, 0, false));
        out.add(step("together", "Both in one craft", "Turn to the other player before the crossing and keep looking "
                + "at them, up and down.", "together", 100));
        out.add(new Step("keys", "Keys and mouse across the crossing", "In A's window. Going up, hold W and keep moving "
                + "the mouse in circles until after the crossing: does the view follow without a break? Before coming "
                + "down, press T and leave the chat open: is it still open afterwards?" + MARK, "loop", 200, Way.HOLD,
                false, false, false, 10, 0, 0, false));
        out.add(loop.at(32));
        out.add(loop.at(32).leaner());
        out.add(loop.at(32).made(Way.CLEAR));
        // From here on with graphics buffers made only when needed, which the steps before showed to matter most.
        out.add(loop.leaner());
        out.add(loop.leaner().delayed());
        for (int view : new int[] {10, 32}) {
            out.add(new Step("view-rd" + view, "The view at 3 km, render distance " + view, "The game turns the view "
                    + "and takes pictures by itself, on both sides: leave the mouse alone. The panel is hidden "
                    + "meanwhile.", "still", 5, Way.HOLD, true, false, false, view, 0, 0, true));
        }
        // Asked for by the requester, beyond spec R5: the whole way, from two places.
        String way = " to a circular orbit at 20,000 km, in under three minutes. Space comes through between 3 and "
                + "12 km. Press F5 for the view from outside, and look down; K stops the flight to look around.";
        for (String place : new String[] {"sahara", "cape"}) {
            String from = place.equals("cape") ? "Cape Canaveral" : "the Sahara";
            out.add(orbit("orbit-" + place, "To high orbit from " + from + ", two craft",
                    "You fly side by side from " + from + way, "orbit"));
            out.add(orbit("orbit-together-" + place, "To high orbit from " + from + ", one craft",
                    "You sit in the same craft, from " + from + way, "orbit-together"));
        }
        return List.copyOf(out);
    }

    private SessionSteps() {}
}
