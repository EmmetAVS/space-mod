package region04;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import session.Recording;
import session.Restart;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import session.Target;
import spacemod.craft.CraftEntity;
import spacetest.CraftSetup;
import spacetest.Space;
import spacetest.SpaceAddOn;

/** The six checks that REGION-04's spec asks of the requester, as ten steps. */
public final class Region04 extends Session {
    @Override
    public List<Step> steps() {
        return List.of(new Approach(), new Board(), new Away(), new Float(), new Throw(), new ThrowOverJump(),
                new Platform(), new Back(), new Frames(12, 45), new Frames(32, 90));
    }

    @Override
    public void record(Recording r) {
        // Before regions there was no such value; the add-on's channel "regions" has everything else about them.
        r.value("apart", 1, List.of("m m", "regions"), (s, row) -> row.write(
                Space.exists(s, a(s)) && Space.exists(s, b(s)) ? apart(s) : null, SpaceAddOn.regionCounts().isEmpty() ? null : SpaceAddOn.regionCounts().getLast()));
    }

    private static String a(Stage s) {
        return CraftSetup.id(s, "PlayerA");
    }

    private static String b(Stage s) {
        return CraftSetup.id(s, "PlayerB");
    }

    private static double apart(Stage s) {
        return Space.apart(s, a(s), b(s));
    }

    private static void checkSeats(Stage s) {
        s.check("both are still in their seats", Space.isIn(s, "PlayerA", a(s)) && Space.isIn(s, "PlayerB", b(s)), "");
    }

    private static void checkRegions(Stage s, String what, Integer... counts) {
        s.check(what, SpaceAddOn.regionCounts().equals(List.of(counts)), SpaceAddOn.regionCounts().toString());
    }

    private static void getUp(Stage s, String... players) {
        for (String player : players) {
            s.command("spacemod craft unseat " + player);
        }
    }

    private static String format(String text, Object... values) {
        return String.format(Locale.ROOT, text, values);
    }

    private abstract static class Regions extends Step {
        Regions(String title, int seconds, String watch) {
            super(title, seconds, watch);
        }

        @Override
        protected Setup setup() {
            return CraftSetup.pair(15, 20, 0);
        }
    }

    /** Check 1: closing at 2 m/s from 150 m, and to a stop. */
    private static final class Approach extends Regions {
        private double before;

        Approach() {
            super("Approach", 75, "The craft close at 2 m/s from 150 m and stop 25 m apart after 65 s. The other one "
                    + "comes into view after about half a minute. Watch it: smooth all the way, and no moment at "
                    + "which something jumps, in either window.");
        }

        @Override
        protected Setup setup() {
            return CraftSetup.pair(15, 150, -2);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 65 * 20) {
                before = apart(s);
                double[] p = Space.state(s, b(s));
                double[] v = Space.state(s, a(s));
                Space.orbit(s, b(s), p[0], p[1], p[2], v[3], v[4], v[5]);
            }
        }

        @Override
        protected void end(Stage s) {
            checkRegions(s, "two regions became one", 2, 1);
            s.check("the craft stopped where they were", Math.abs(apart(s) - before) < 1,
                    format("%.1f m, then %.1f m", before, apart(s)));
            checkSeats(s);
        }
    }

    /** Check 1, second half: each in the other's craft. */
    private static final class Board extends Regions {
        private boolean aThere;
        private boolean bThere;
        private int bothAt = -1;

        Board() {
            super("Board each other's craft", 150, "By hand, one window after the other. Get up ({sneak}), fly to the "
                    + "other craft and right-click a free seat in it.");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 40) {
                s.command("spacemod craft seat PlayerA " + b(s) + " 1");
                s.command("spacemod craft seat PlayerB " + a(s) + " 1");
            }
        }

        @Override
        protected void tick(Stage s, int t) {
            aThere |= Space.isIn(s, "PlayerA", b(s));
            bThere |= Space.isIn(s, "PlayerB", a(s));
            s.text((aThere ? "PlayerA is aboard. " : "PlayerA: to B's craft. ")
                    + (bThere ? "PlayerB is aboard." : "PlayerB: to A's craft."));
            if (aThere && bThere && bothAt < 0) {
                bothAt = t;
            }
        }

        @Override
        protected int ticksLeft(int t) {
            return bothAt < 0 ? super.ticksLeft(t) : Math.min(super.ticksLeft(t), bothAt + 100 - t);
        }

        @Override
        protected void end(Stage s) {
            s.check("each boarded the other's craft", aThere && bThere, "A " + aThere + ", B " + bThere);
        }
    }

    /** Check 2: a flies away under power and comes back. */
    private static final class Away extends Regions {
        private static final int BURN = 200;
        private static final int TURN = 80;
        private static final int ON = 60;
        private static final int TURN_1 = ON + BURN;
        private static final int BACK = TURN_1 + TURN + 20;
        private static final int TURN_2 = BACK + 2 * BURN;
        private static final int BRAKE = TURN_2 + TURN + 20;
        private static final List<Integer> SWITCH = List.of(ON, TURN_1, BACK, TURN_2, BRAKE, BRAKE + BURN);
        private double start;
        private double farthest;

        Away() {
            super("Fly away and back", 62, "PlayerA's craft flies away by itself, turns, comes back and stops. Watch "
                    + "from both seats. From B's, it goes out of view at about 190 m and comes back only when it has "
                    + "almost stopped, at about 40 m: craft in other regions are not drawn before REND-06. No flash "
                    + "and no other jump, in either window.");
        }

        @Override
        protected void prepare(Stage s) {
            s.view(12, 12, false);
        }

        @Override
        protected Setup setup() {
            return CraftSetup.pair(15, 20, 0).yaw("PlayerA", 90).yaw("PlayerB", 60);
        }

        @Override
        protected void begin(Stage s) {
            start = apart(s);
            s.command("spacemod craft set " + a(s) + " infinite-fuel on");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == ON) {
                s.hands("PlayerA").key("key.spacemod.throttle_up", 1);
            }
            if (SWITCH.contains(t)) {
                s.hands("PlayerA").key("key.spacemod.engine", 1);
            }
            if (t == TURN_1 || t == TURN_2) {
                s.command("spacemod craft spin " + a(s) + " yaw 45");
            } else if (t == TURN_1 + TURN || t == TURN_2 + TURN) {
                s.command("spacemod craft stop " + a(s));
            }
            farthest = Math.max(farthest, apart(s));
            s.text(format("Now %.0f m apart.", apart(s)));
        }

        @Override
        protected void end(Stage s) {
            s.check("a came back", farthest > 150 && Math.abs(apart(s) - start) < 15, format(
                    "%.0f m apart at first, %.0f m at most, %.0f m at the end", start, farthest, apart(s)));
            checkRegions(s, "the region split and merged", 1, 2, 1);
            checkSeats(s);
        }
    }

    /** Check 3: floating beside a moving craft with no key pressed. */
    private static final class Float extends Regions {
        private Vec3 at;
        private Vec3 last;
        private String recentred;

        Float() {
            super("Float beside a moving craft", 60, "PlayerB has got up in their craft, which moves past PlayerA's at "
                    + "2 m/s. In B's window press NOTHING for this minute (the mouse is fine). B must stay at the same "
                    + "place in the craft, and the Earth must stay where it is. Once, near the end, the region is "
                    + "recentred: the craft may then be drawn up to 0.3 m further on, as drawing lags with speed.");
        }

        @Override
        protected Setup setup() {
            return CraftSetup.pair(15, 20, -2);
        }

        private static Vec3 place(Stage s) {
            return s.player("PlayerB").position().subtract(CraftSetup.craft(s, "PlayerB").position());
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 20) {
                getUp(s, "PlayerB");
            } else if (t == 60) {
                at = place(s);
            } else if (t > 60) {
                Vec3 now = CraftSetup.craft(s, "PlayerB").position();
                if (last != null && now.distanceTo(last) > 10) {
                    recentred = format("at %.2f s, with B %.2f m from their place", t / 20.0, place(s).distanceTo(at));
                }
                last = now;
            }
        }

        @Override
        protected void end(Stage s) {
            if (s.simulated("PlayerB")) {
                s.notDone("B kept beside the craft", "keeping pace is the client's work, and there is none");
                return;
            }
            // B is seen where their client was a tick before: 0.1 m at 2 m/s, besides the 0.1 m of R5.
            s.check("B kept beside the craft", place(s).distanceTo(at) < 0.2, format("%.2f m from there",
                    place(s).distanceTo(at)));
            s.check("the region was recentred meanwhile", recentred != null, recentred == null ? "it was not" : recentred);
        }
    }

    /** Both throw diamonds to each other in turn, by themselves. */
    private abstract static class Throwing extends Regions {
        private static final int EACH = 16;
        int thrown;

        Throwing(String title, int seconds, String watch) {
            super(title, seconds, watch);
        }

        static void giveItems(Stage s) {
            for (String player : s.players()) {
                s.tryCommand("clear " + player);
                s.command("item replace entity " + player + " weapon.mainhand with minecraft:diamond " + EACH);
            }
        }

        /** The server throws, so that it is the same in every window. */
        void toss(Stage s) {
            ServerPlayer from = s.player(s.players().get(thrown % 2));
            ServerPlayer to = s.player(s.players().get(1 - thrown++ % 2));
            from.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                    to.getEyePosition().subtract(0, 0.6, 0));
            from.drop(false);
        }

        @Override
        protected void end(Stage s) {
            int a = s.player("PlayerA").getInventory().countItem(Items.DIAMOND);
            int b = s.player("PlayerB").getInventory().countItem(Items.DIAMOND);
            // Not how many each has: players may throw some too, and two that meet become one stack.
            s.check("every item was caught", a + b == 2 * EACH, "of " + thrown + " thrown; A has " + a + ", B " + b
                    + ", of " + EACH + " each");
        }
    }

    /** Check 4: throwing an item while floating. */
    private static final class Throw extends Throwing {
        Throw() {
            super("Throw an item", 34, "Both players float 14 m apart and throw items to each other in turn, by "
                    + "themselves. Each must fly straight and smoothly in both windows. You can throw some too ({drop}).");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                getUp(s, "PlayerA", "PlayerB");
            } else if (t == 10) {
                Vec3 a = CraftSetup.craft(s, "PlayerA").position();
                Space.put(s, "PlayerA", a.add(-12, 0, 7), 180);
                Space.put(s, "PlayerB", a.add(-12, 0, -7), 0);
                giveItems(s);
            } else if (t >= 80 && t < 560 && (t - 80) % 60 == 0) {
                toss(s);
            }
        }
    }

    /** Check 4, second half: with the region recentred while an item flies. */
    private static final class ThrowOverJump extends Throwing {
        /**
         * From the craft that the region is centred on, away from the other: the mean of the players and both craft
         * is then under 64 m from the region's anchor, and without the other craft it is over that. This is for
         * PlayerA's craft; for B's it is the other way round.
         */
        private static final Vec3 PLACE = new Vec3(-63, 0, 84);
        private static final int REMOVE = 220;
        private String centre;
        private String other;
        private Vec3 last;
        private Vec3[] beside;
        private double slipped;
        private double jump;
        private boolean inFlight;

        ThrowOverJump() {
            super("Throw during a jump", 28, "The same far from the craft. At some moment the whole region is put "
                    + "elsewhere while an item flies; the panel says so afterwards. Nothing you see may jump, the "
                    + "item included.");
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                getUp(s, "PlayerA", "PlayerB");
            } else if (t == 10) {
                Vec3 middle = Space.anchor(s.player("PlayerA"));
                boolean onA = CraftSetup.craft(s, "PlayerA").position().distanceTo(middle)
                        < CraftSetup.craft(s, "PlayerB").position().distanceTo(middle);
                centre = onA ? "PlayerA" : "PlayerB";
                other = onA ? b(s) : a(s);
                Vec3 place = CraftSetup.craft(s, centre).position().add(onA ? PLACE : PLACE.multiply(-1, 1, -1));
                Space.put(s, "PlayerA", place.add(7, 0, 0), 90);
                Space.put(s, "PlayerB", place.add(-7, 0, 0), -90);
                giveItems(s);
            } else if (t == REMOVE) {
                s.command("spacemod craft remove " + other);
            } else if (t >= 80 && t < 480 && (t - 80) % 65 == 0) { // 210 is one of them
                toss(s);
            }
            if (t > 60) {
                watch(s);
            }
        }

        private void watch(Stage s) {
            Vec3 now = s.player("PlayerA").position();
            CraftEntity craft = CraftSetup.craft(s, centre);
            Vec3[] places = {now.subtract(craft.position()), s.player("PlayerB").position().subtract(craft.position())};
            beside = beside == null ? places : beside;
            slipped = Math.max(slipped, Math.max(places[0].distanceTo(beside[0]), places[1].distanceTo(beside[1])));
            if (last != null && now.distanceTo(last) > 20) {
                jump = now.distanceTo(last);
                inFlight = !s.level(Space.ID).getEntitiesOfClass(ItemEntity.class, AABB.ofSize(now, 60, 60, 60)).isEmpty();
                s.text(format("It has happened: everything was moved by %.0f blocks%s.", jump,
                        inFlight ? " with an item in the air" : ""));
            }
            last = now;
        }

        @Override
        protected void end(Stage s) {
            s.check("the region was recentred with an item in the air", jump > 0 && inFlight,
                    format("moved by %.1f, item %s", jump, inFlight));
            s.check("both players kept their place beside the craft", slipped < 0.1, format("at most %.3f m off", slipped));
            super.end(s);
        }
    }

    /** Check 5: a platform, a player who leaves standing on it, and a killed server. */
    private static final class Platform extends Regions {
        private static final int GOODBYE = 40;
        private BlockPos middle;
        private int blocks;
        private int builtAt = -1;
        private int leftAt = -1;

        Platform() {
            super("Build, leave, kill the server", 75, "PlayerA stands on a new platform beside the craft. By hand in "
                    + "A's window: place three blocks or more ({use}) and walk on them.");
        }

        static int count(Stage s, BlockPos middle) {
            int count = 0;
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-10, -4, -10), middle.offset(10, 8, 10))) {
                count += s.level(Space.ID).getBlockState(at).is(Blocks.STONE) ? 1 : 0;
            }
            return count;
        }

        static boolean isOn(ServerPlayer player, BlockPos middle) {
            Vec3 from = player.position().subtract(Vec3.atBottomCenterOf(middle.above()));
            return !player.isPassenger() && Math.abs(from.x) < 9 && Math.abs(from.z) < 9 && from.y > -0.1 && from.y < 4;
        }

        private static void fill(Stage s, BlockPos from, BlockPos to) {
            s.command(format("execute in %s run fill %d %d %d %d %d %d minecraft:stone", Space.ID, from.getX(),
                    from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ()));
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                getUp(s, "PlayerA");
            } else if (t == 10) {
                middle = BlockPos.containing(CraftSetup.craft(s, "PlayerA").position().add(-18, -3, 0));
                fill(s, middle.offset(-3, 0, -3), middle.offset(3, 0, 3));
            } else if (t == 20) {
                Space.put(s, "PlayerA", Vec3.atBottomCenterOf(middle.above()), -90);
                s.tryCommand("clear PlayerA");
                s.command("item replace entity PlayerA weapon.mainhand with minecraft:stone 32");
            } else if (t > 20 && leftAt < 0) {
                building(s, t);
            } else if (leftAt >= 0 && t == leftAt + 20) {
                s.command("save-all flush");
            } else if (leftAt >= 0 && t == leftAt + 22) {
                s.restart(Restart.KILL);
            }
        }

        private void building(Stage s, int t) {
            blocks = count(s, middle);
            if (blocks >= 52 && builtAt < 0) {
                builtAt = t;
            }
            int left = ticksLeft(t) - GOODBYE;
            s.text((blocks - 49) + " placed. " + (builtAt < 0 && left > 300 ? "" : "Stay on the platform: in "
                    + Math.max(0, left / 20) + " s PlayerA is sent away and the server is killed. Both games "
                    + "join again by themselves within a minute; do not click."));
            if (left > 0) {
                return;
            }
            if (!isOn(s.player("PlayerA"), middle)) {
                Space.put(s, "PlayerA", Vec3.atBottomCenterOf(middle.above()), -90);
            }
            Vec3 at = s.player("PlayerA").position();
            s.keep("at", at.x + " " + at.y + " " + at.z);
            s.keep("middle", Long.toString(middle.asLong()));
            s.keep("blocks", Integer.toString(blocks));
            s.keep("structures", s.command("spacemod structure list"));
            s.leave("PlayerA", 40);
            leftAt = t;
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 60) {
                fill(s, middle.offset(4, 0, -1), middle.offset(4, 0, 1));
            }
        }

        @Override
        protected int ticksLeft(int t) {
            return builtAt < 0 ? super.ticksLeft(t) : Math.min(super.ticksLeft(t), builtAt + 15 * 20 - t);
        }
    }

    /** Check 5 after the restart. */
    private static final class Back extends Step {
        private BlockPos middle;
        private int bothAt = -1;

        Back() {
            super("Back after the kill", 150, "PlayerA is back where they stood. By hand in B's window: get up "
                    + "({sneak}), fly to the platform, about 40 m away beside A's craft, and walk on it.");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void begin(Stage s) {
            middle = BlockPos.of(Long.parseLong(s.kept("middle")));
            s.point("PlayerB", Target.block(middle));
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 40) {
                String[] at = s.kept("at").split(" ");
                double off = s.player("PlayerA").position().distanceTo(new Vec3(Double.parseDouble(at[0]),
                        Double.parseDouble(at[1]), Double.parseDouble(at[2])));
                s.check("A is where they left", off < 1, format("%.2f m from there", off));
                int blocks = Platform.count(s, middle);
                s.check("every block is there", blocks == Integer.parseInt(s.kept("blocks")), blocks + " of "
                        + s.kept("blocks"));
                String structures = s.command("spacemod structure list");
                s.check("the same structures", structures.equals(s.kept("structures")), structures);
                String craft = s.command("spacemod craft list");
                s.check("both craft are there once", craft.split("\n").length == 2 && craft.contains(a(s))
                        && craft.contains(b(s)), craft.split("\n").length + " craft");
                s.check("B is in their seat", Space.isIn(s, "PlayerB", b(s)), "");
            }
            if (t > 80 && bothAt < 0 && Platform.isOn(s.player("PlayerB"), middle)) {
                bothAt = t;
                s.text("PlayerB is there. Walk around for a moment.");
            }
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 80) {
                getUp(s, "PlayerB");
            } else if (t == 100) {
                Space.put(s, "PlayerB", Vec3.atBottomCenterOf(middle.above()).add(1, 0, 1), 0);
            }
        }

        @Override
        protected int ticksLeft(int t) {
            return bothAt < 0 ? super.ticksLeft(t) : Math.min(super.ticksLeft(t), bothAt + 200 - t);
        }

        @Override
        protected void end(Stage s) {
            s.check("B got to the platform", bothAt >= 0, "");
        }
    }

    /** Check 6: frame rate and memory. Compare with a run of {@code --product f995435^1}, from before this node. */
    private static final class Frames extends Regions {
        private final int distance;

        Frames(int distance, int seconds) {
            super("Frame rate at " + distance + " chunks", seconds, "Nothing to do. Frame rate and memory are measured "
                    + "in both windows at render distance " + distance + ", with no limit on the frame rate. Leave the "
                    + "windows and other programs alone.");
            this.distance = distance;
        }

        @Override
        protected void prepare(Stage s) {
            s.view(distance, true);
        }

        @Override
        protected void end(Stage s) {
            double ms = s.server().getAverageTickTimeNanos() / 1e6;
            s.check("server tick", ms < 50, format("%.1f ms", ms));
        }
    }
}
