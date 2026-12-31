package rend06;

import java.util.List;
import java.util.Locale;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import spacetest.CraftSetup;
import spacetest.Space;
import spacetest.SpaceAddOn;

/** What REND-06's spec asks the requester to look at. Run it with --product until REND-06 is on main. */
public final class Rend06 extends Session {
    @Override
    public List<Step> steps() {
        return List.of(
                new Watch("Pass at 300 m/s", 22, "Stay seated. The other craft comes from above, nearest after 10 s. No "
                        + "jump, flicker or double.", "6771038.8 0 3000 0 7672.5936 -300"),
                new Watch("Pass at 3 km/s", 22, "The same, ten times faster.", "6771038.8 0 30000 0 7672.5936 -3000"),
                new Arrival(), new Burn(),
                new Watch("A point at 20 km", 30, "PlayerA: look ahead. The other craft is a visible point. "
                        + "/spacemodview report lists it.", "6770979.261 -20000 0 22.6632 7672.5601 0"),
                new Merge());
    }

    /** PlayerA's craft is always on the same circular orbit. {@code other} is the state of B's. */
    private static class Watch extends Step {
        private final String other;

        Watch(String title, int seconds, String watch, String other) {
            super(title, seconds, watch);
            this.other = other;
        }

        @Override
        protected Setup setup() {
            return CraftSetup.perPlayer().orbit("PlayerA", "earth circular 400")
                    .orbit("PlayerB", "earth state " + other);
        }

        @Override
        protected void end(Stage s) {
            for (String player : s.players()) {
                s.check(player + " is in their seat", Space.isIn(s, player, CraftSetup.id(s, player)), "");
            }
        }
    }

    private static final class Arrival extends Watch {
        private static final int HOLD = 100 * 20;
        private static final int GO_ON = HOLD + 25 * 20;

        Arrival() {
            super("Arrival at 5 m/s", 170, "PlayerA: get up ({sneak}) and float beside your craft. At 100 s the other is "
                    + "alongside and time stops for 25 s: right-click a free seat on it. Then it leaves. No moment of "
                    + "change should show.", "6771020.8 0 500 0 7672.5936 -5");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == HOLD) {
                s.freeze(true);
            } else if (t == GO_ON) {
                s.freeze(false);
            }
            s.text(t < HOLD ? "Alongside in " + (HOLD - t) / 20 + " s." : t < GO_ON ? "Time stands still for "
                    + (GO_ON - t) / 20 + " s. Click a seat." : "It leaves.");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 20) {
                s.command("spacemod craft unseat PlayerA");
            } else if (t == HOLD + 40) {
                s.command("spacemod craft seat PlayerA " + CraftSetup.id(s, "PlayerB") + " 1");
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("PlayerA boarded the other craft", Space.isIn(s, "PlayerA", CraftSetup.id(s, "PlayerB")), "");
        }
    }

    private static final class Burn extends Watch {
        private boolean burnt;

        Burn() {
            super("Turn and burn at 1.5 km", 90, "PlayerB: turn ({spacemod.yaw_left}, {spacemod.yaw_right}) and burn "
                    + "({spacemod.engine}, then {spacemod.throttle_up}). PlayerA: the craft ahead turns and its exhaust "
                    + "follows.", "6771008.634 -1500 0 1.6998 7672.5935 0");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 100) {
                s.hands("PlayerB").key("key.spacemod.yaw_left", 30);
            } else if (t == 200) {
                s.hands("PlayerB").key("key.spacemod.engine", 1);
                s.hands("PlayerB").key("key.spacemod.throttle_up", 1);
            } else if (t == 300) {
                s.hands("PlayerB").key("key.spacemod.engine", 1);
            }
        }

        @Override
        protected void tick(Stage s, int t) {
            var craft = CraftSetup.craft(s, "PlayerB");
            burnt |= craft != null && craft.flightTelemetry().map(f -> f.thrusting()).orElse(false);
        }

        @Override
        protected void end(Stage s) {
            super.end(s);
            s.check("PlayerB's engine burnt", burnt, "");
        }
    }

    private static final class Merge extends Watch {
        private double nearest = Double.MAX_VALUE;

        Merge() {
            super("Regions merge and split", 100, "PlayerA: get up ({sneak}) now and float beside your craft. Another "
                    + "arrives and leaves. Nothing flashes, jumps or doubles.", "6771020.8 0 400 0 7672.5936 -8");
        }

        @Override
        protected void tick(Stage s, int t) {
            nearest = Math.min(nearest, Space.apart(s, CraftSetup.id(s, "PlayerA"), CraftSetup.id(s, "PlayerB")));
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 20) {
                s.command("spacemod craft unseat PlayerA");
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("the other craft came by", nearest < 50, String.format(Locale.ROOT, "%.0f m", nearest));
            s.check("the regions merged and split", SpaceAddOn.regionCounts().equals(List.of(2, 1, 2)),
                    SpaceAddOn.regionCounts().toString());
        }
    }
}
