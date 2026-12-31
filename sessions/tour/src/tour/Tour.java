package tour;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import session.Act;
import session.Rating;
import session.Recording;
import session.Restart;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import session.Target;
import session.View;
import spacemod.craft.CraftEntity;
import spacetest.CraftSetup;
import spacetest.Space;

/** Shows the windows, the panel, the keys, pointing, pictures and coming back once each, in about five minutes. */
public final class Tour extends Session {
    @Override
    public List<Step> steps() {
        List<Step> out = new ArrayList<>(List.of(new Windows(), new Keys(), new Pointing(), engine(), new Pictures(),
                new Notes()));
        out.addAll(Step.variants(true, new Drift("1 m/s", 1), new Drift("4 m/s", 4)));
        out.addAll(List.of(new Stop(), new Back(), new Leave(), new GoTo(), new NotShown(), new Last()));
        return out;
    }

    @Override
    public void record(Recording r) {
        r.messages(true).picturesBeforeMarks(3, 4);
    }

    /** B's craft is 15 m to one side of A's and 20 m ahead of it, moving across at a speed (m/s). */
    private static Setup beside(double across) {
        return CraftSetup.perPlayer().orbit("PlayerA", "earth state 6771008.8 0 0 0 0 7672.6")
                .orbit("PlayerB", String.format(Locale.ROOT, "earth state %s 20 0 %s 0 7672.6",
                        6771008.8 + (across == 0 ? 15 : -8), across))
                .yaw("PlayerA", 180);
    }

    private abstract static class Beside extends Step {
        Beside(String title, int seconds, String watch) {
            super(title, seconds, watch);
        }

        @Override
        protected Setup setup() {
            return beside(0);
        }
    }

    private static final class Windows extends Beside {
        Windows() {
            super("The windows", 20, "Both windows opened beside each other and fit the screen, and you moved nothing. "
                    + "This panel has the time left, the recording's time t and your player's name.");
        }

        @Override
        protected void tick(Stage s, int t) {
            s.text("This line changes: " + t / 20);
        }
    }

    private static final class Keys extends Beside {
        Keys() {
            super("The keys", 30, "1. {session.pause} pauses, and again goes on. 2. {session.mark} says that you noticed "
                    + "something. 3. Hold {session.zoom} for the zoom. 4. {session.repeat} begins this step again; do "
                    + "that once.");
        }
    }

    private static final class Pointing extends Beside {
        private BlockPos gold;

        Pointing() {
            super("Pointing", 24, "First an arrow at the edge of the screen leads to a gold block with sparks, and the "
                    + "panel has its distance. Then your view turns by itself to the other craft and stays on it.");
        }

        @Override
        protected void begin(Stage s) {
            gold = BlockPos.containing(CraftSetup.craft(s, "PlayerA").position().add(-14, 3, 14));
            s.command("execute in " + Space.ID + " run setblock " + gold.getX() + " " + gold.getY() + " " + gold.getZ()
                    + " minecraft:gold_block");
        }

        @Override
        protected void tick(Stage s, int t) {
            for (String player : s.players()) {
                if (t == 5) {
                    s.point(player, Target.block(gold));
                    s.text("Turn until you see the gold block.");
                } else if (t == 280) {
                    s.point(player, null);
                    s.follow(player, Target.entity(CraftSetup.craft(s, player.equals("PlayerA") ? "PlayerB"
                            : "PlayerA")));
                    s.text("The view follows the other craft; the mouse does nothing.");
                } else if (t == 400) {
                    s.follow(player, null);
                    s.text("The mouse turns the view again.");
                }
            }
        }
    }

    /** A sequence that waits for the player, and names keys by what is bound to them. */
    private static Step engine() {
        return Step.sequence("Named keys", "In PlayerA's window.",
                Act.say("PlayerA: press {spacemod.engine}, then {spacemod.throttle_up} once or twice."),
                Act.until("PlayerA's engine burns", 25, s -> {
                    CraftEntity craft = CraftSetup.craft(s, "PlayerA");
                    return craft != null && craft.flightTelemetry().map(f -> f.thrusting()).orElse(false);
                }).person(s -> {
                    s.hands("PlayerA").key("key.spacemod.engine", 2);
                    s.hands("PlayerA").key("key.spacemod.throttle_up", 10);
                }).otherGoOn(),
                Act.say("That was seen."),
                Act.pause(4)).setup(beside(0));
    }

    private static final class Pictures extends Beside {
        Pictures() {
            super("Pictures", 14, "After 2 s a picture is taken as you see it. After 5 s three are taken from other "
                    + "places without the panel: for a moment the view jumps, and then it is your own again.");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 40) {
                s.picture("as-seen");
            } else if (t == 100) {
                Vec3 a = CraftSetup.craft(s, "PlayerA").position();
                s.pictures("round", List.of(new View("from-above", a.add(0, 25, 0), 180, 80),
                        new View("from-the-side", a.add(-25, 3, -10), -90, 0), new View("own-eyes-south", null, 0, 0)));
            }
        }
    }

    private static final class Notes extends Beside {
        Notes() {
            super("A note", 25, "Press {chat}, wait a moment, type a note and send it. The game answers with the step. "
                    + "After this step comes a question of its own, with more time than usual.");
        }

        @Override
        protected Rating rating() {
            return new Rating("How easy is this panel to read? 1 (hard) to 5 (easy). You have 20 s.", 20);
        }
    }

    private static final class Drift extends Step {
        private final double speed;

        Drift(String title, double speed) {
            super("The other craft passes at " + title, 9, "The other craft passes by. The panel names neither variant "
                    + "until you have rated both; then the chat says which was which.");
            this.speed = speed;
        }

        @Override
        protected Setup setup() {
            return beside(speed);
        }

        @Override
        protected Rating rating() {
            return new Rating("How calm did that look? 1 to 5.", 12);
        }
    }

    private static final class Stop extends Beside {
        private BlockPos block;

        Stop() {
            super("The server stops", 8, "The server stops at the end and starts again. Do not click: both games come "
                    + "back by themselves, within about half a minute.");
        }

        @Override
        protected void begin(Stage s) {
            block = BlockPos.containing(CraftSetup.craft(s, "PlayerA").position().add(-8, 0, -8));
            s.command("execute in " + Space.ID + " run setblock " + block.getX() + " " + block.getY() + " "
                    + block.getZ() + " minecraft:gold_block");
            s.keep("block", Long.toString(block.asLong()));
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 150) {
                s.restart(Restart.STOP);
            }
        }
    }

    private static final class Back extends Step {
        Back() {
            super("Both are back", 10, "Everybody is in their seat again, and the gold block is where it was.");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void begin(Stage s) {
            for (String player : s.players()) {
                s.point(player, Target.block(BlockPos.of(Long.parseLong(s.kept("block")))));
            }
        }

        @Override
        protected void end(Stage s) {
            BlockPos block = BlockPos.of(Long.parseLong(s.kept("block")));
            s.check("the block is there", s.level(Space.ID).getBlockState(block).is(Blocks.GOLD_BLOCK), "");
            for (String player : s.players()) {
                s.check(player + " is in their seat", Space.isIn(s, player, CraftSetup.id(s, player)), "");
            }
        }
    }

    private static final class Leave extends Beside {
        Leave() {
            super("A player leaves", 14, "PlayerB is sent away and comes back by themselves after a few seconds. "
                    + "PlayerA's window says for whom it waits.");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 40) {
                s.leave("PlayerB", 60);
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("PlayerB is back", s.player("PlayerB") != null, "");
        }
    }

    private static final class GoTo extends Beside {
        GoTo() {
            super("Go to a step", 40, "Type /session goto 14 in the chat. The next panel must have the number 14.");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 20) {
                s.finish();
            }
        }

        @Override
        protected Rating rating() {
            return Rating.NONE;
        }
    }

    private static final class NotShown extends Beside {
        NotShown() {
            super("Skip this one", 30, "You see this only if you did not go to step 14. Skip it with {session.skip}.");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 20) {
                s.finish();
            }
        }

        @Override
        protected Rating rating() {
            return Rating.NONE;
        }
    }

    /** What a person does, done in both games if nobody is there: stand up, place a block, look, move. */
    private static final class Last extends Beside {
        private BlockPos ground;

        Last() {
            super("By hand, or by itself", 25, "PlayerA stands on a stone floor. Place the stone in your hand on it "
                    + "({use}). Move or resize a window too: it stays where you put it.");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                s.command("spacemod craft unseat PlayerA");
            } else if (t == 10) {
                ground = BlockPos.containing(CraftSetup.craft(s, "PlayerA").position().add(-14, -3, 0));
                s.command("execute in " + Space.ID + " run fill " + (ground.getX() - 3) + " " + ground.getY() + " "
                        + (ground.getZ() - 3) + " " + (ground.getX() + 3) + " " + ground.getY() + " "
                        + (ground.getZ() + 3) + " minecraft:smooth_stone");
                Space.put(s, "PlayerA", Vec3.atBottomCenterOf(ground.above()), 0);
                s.command("item replace entity PlayerA weapon.mainhand with minecraft:stone 8");
            }
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 80) {
                s.hands("PlayerA").use(ground.offset(0, 0, 2), Direction.UP);
            } else if (t == 160) {
                s.hands("PlayerA").move(Target.place(Vec3.atBottomCenterOf(ground.offset(-2, 1, 0))));
            } else if (t == 260) {
                s.hands("PlayerA").look(Target.entity(CraftSetup.craft(s, "PlayerB")));
                s.picture("after-the-hands");
            }
        }

        @Override
        protected void end(Stage s) {
            int placed = 0;
            for (BlockPos at : BlockPos.betweenClosed(ground.offset(-3, 1, -3), ground.offset(3, 3, 3))) {
                placed += s.level(Space.ID).getBlockState(at).is(Blocks.STONE) ? 1 : 0;
            }
            s.check("a stone was placed on the floor", placed > 0, placed + " placed");
        }
    }
}
