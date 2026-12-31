package example;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import session.Rating;
import session.Recording;
import session.Restart;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import spacetest.CraftSetup;
import spacetest.Space;

/** Four short steps: two craft approach, a block is placed, the server is killed, and a note is taken. */
public final class Example extends Session {
    @Override
    public List<Step> steps() {
        return List.of(new Approach(), new Build(), new Back(), new Look());
    }

    @Override
    public void record(Recording r) {
        // A value of this session's own, four times a second.
        r.value("distance", 5, List.of("apart m"), (s, row) ->
                row.write(Space.apart(s, CraftSetup.id(s, "PlayerA"), CraftSetup.id(s, "PlayerB"))));
    }

    private static Setup beside(double metres, double speed) {
        return CraftSetup.perPlayer().orbit("PlayerA", "earth state 6771008.8 0 0 0 0 7672.6")
                .orbit("PlayerB", "earth state 6771023.8 " + metres + " 0 0 " + speed + " 7672.6")
                .yaw("PlayerA", 180); // B is along astronomical +Y, which is -Z in the game
    }

    private static final class Approach extends Step {
        Approach() {
            super("Two craft approach", 6, "The other craft comes closer at 2 m/s. It moves smoothly.");
        }

        @Override
        protected Setup setup() {
            return beside(40, -2);
        }

        @Override
        protected void tick(Stage s, int t) {
            s.text(String.format(Locale.ROOT, "Now %.0f m apart.", apart(s)));
        }

        @Override
        protected void end(Stage s) {
            double apart = apart(s);
            s.check("the craft came closer", apart < 35, String.format(Locale.ROOT, "%.1f m apart", apart));
        }

        private static double apart(Stage s) {
            return Space.apart(s, CraftSetup.id(s, "PlayerA"), CraftSetup.id(s, "PlayerB"));
        }
    }

    private static final class Build extends Step {
        private BlockPos block;

        Build() {
            super("Place a block, then the server is killed", 6, "PlayerA gets up and places a stone. Then the server "
                    + "is killed; both games come back by themselves.");
        }

        @Override
        protected Setup setup() {
            return beside(20, 0);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                s.command("spacemod craft unseat PlayerA");
            } else if (t == 10) {
                block = BlockPos.containing(CraftSetup.craft(s, "PlayerA").position().add(-10, 0, 0));
                Space.put(s, "PlayerA", Vec3.atBottomCenterOf(block.above(2)), 0);
                s.command("execute in " + Space.ID + " run setblock " + block.getX() + " " + block.getY() + " "
                        + block.getZ() + " minecraft:gold_block");
                s.command("item replace entity PlayerA weapon.mainhand with minecraft:stone");
            } else if (t == 60) {
                s.hands("PlayerA").use(block, Direction.UP);
            } else if (t == 100) {
                s.keep("block", Long.toString(block.above().asLong()));
                s.command("save-all flush");
                s.restart(Restart.KILL);
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("the stone was placed", s.level(Space.ID).getBlockState(block.above()).is(Blocks.STONE), "");
        }
    }

    private static final class Back extends Step {
        Back() {
            super("After the kill", 4, "Everything is as it was.");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void end(Stage s) {
            BlockPos block = BlockPos.of(Long.parseLong(s.kept("block")));
            s.check("the stone is still there", s.level(Space.ID).getBlockState(block).is(Blocks.STONE), "");
            s.check("PlayerB is in their seat", Space.isIn(s, "PlayerB", CraftSetup.id(s, "PlayerB")), "");
        }
    }

    private static final class Look extends Step {
        Look() {
            super("Look around", 8, "Press {session.mark} once, and type a note in the chat ({chat}).");
        }

        @Override
        protected Setup setup() {
            return beside(25, 0);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 40) {
                s.picture("the-other-craft");
            }
        }

        @Override
        protected Rating rating() {
            return new Rating("How does the other craft look? 1 (bad) to 5 (good).", 12);
        }
    }
}
