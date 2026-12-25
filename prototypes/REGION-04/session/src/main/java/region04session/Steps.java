package region04session;

import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import spacemod.craft.CraftEntity;
import spacemod.craft.PilotInput;
import spacemod.orbit.Vector3;
import spacemod.region.RegionManager;

/**
 * The spec's six requester checks as steps. Before a step begins, both players sit in the pilot seats of
 * two new craft, a (PlayerA) and b (PlayerB), on their orbits and with time standing still.
 */
final class Steps {
    /** The place of b from a in a step that starts with the craft parked beside each other (m). */
    private static final double[] BESIDE = {15, 20};

    abstract static class Step {
        final String title;
        final String watch;
        final int seconds;
        int viewDistance = 5;
        int renderDistance = 12;
        boolean uncapped;
        float yawA = 180;
        float yawB = 0;
        /** Of b from a: upwards from the Earth and along the second axis (m), and along that axis (m/s). */
        double up = BESIDE[0];
        double ahead = BESIDE[1];
        double speed;
        /** Whether it goes on where the step before left off, with nothing set up. */
        boolean continues;

        Step(String title, int seconds, String watch) {
            this.title = title;
            this.seconds = seconds;
            this.watch = watch;
        }

        /** While time still stands. */
        void begin(Session s) {}

        /** Every tick that passes, from 0. */
        void tick(Session s, int t) {}

        /** Ticks until the end; a step that waits for the players can be over sooner. */
        int left(int t) {
            return seconds * 20 - t;
        }

        void end(Session s) {}
    }

    static List<Step> all() {
        return List.of(new Approach(), new Board(), new Away(), new Float(), new Throw(), new ThrowOverJump(),
                new Platform(), new Back(), new Frames(12, 45), new Frames(32, 90));
    }

    /** Check 1: closing at 2 m/s from 150 m, and to a stop. */
    private static final class Approach extends Step {
        private static final int STOP = 65 * 20;
        private double before;

        Approach() {
            super("Approach", 75, "The craft close at 2 m/s from 150 m and stop 25 m apart after 65 s. The other one "
                    + "comes into view after about half a minute. Watch it: smooth all the way, and no moment at "
                    + "which something jumps, in either window.");
            ahead = 150;
            speed = -2;
        }

        @Override
        void tick(Session s, int t) {
            if (t == STOP) {
                before = s.apart();
                // The same place, with a's velocity.
                double[] a = s.state(s.a);
                double[] b = s.state(s.b);
                s.command(String.format(Locale.ROOT, "spacemod craft orbit %s earth state %s %s %s %s %s %s", s.b,
                        b[0], b[1], b[2], a[3], a[4], a[5]));
            }
        }

        @Override
        void end(Session s) {
            s.check("two regions became one", s.regionsSeen().equals("2,1"), s.regionsSeen());
            s.check("the craft stopped where they were", Math.abs(s.apart() - before) < 1,
                    String.format(Locale.ROOT, "%.1f m, then %.1f m", before, s.apart()));
            s.checkSeats();
        }
    }

    /** Check 1, second half: each in the other's craft. Done by hand. */
    private static final class Board extends Step {
        private int bothAt = -1;

        Board() {
            super("Board each other's craft", 150, "By hand, one window after the other. Get up (sneak), fly to the "
                    + "other craft and right-click a free seat in it. ");
        }

        private boolean aThere;
        private boolean bThere;

        @Override
        void begin(Session s) {
            bothAt = -1;
            aThere = false;
            bThere = false;
        }

        @Override
        void tick(Session s, int t) {
            if (s.fake() && t == 40) {
                s.command("spacemod craft seat PlayerA " + s.b + " 1");
                s.command("spacemod craft seat PlayerB " + s.a + " 1");
            }
            aThere |= s.isIn(s.playerA(), s.b);
            bThere |= s.isIn(s.playerB(), s.a);
            s.note((aThere ? "PlayerA is aboard. " : "PlayerA: to B's craft. ")
                    + (bThere ? "PlayerB is aboard." : "PlayerB: to A's craft."));
            if (aThere && bThere && bothAt < 0) {
                bothAt = t;
            }
        }

        @Override
        int left(int t) {
            return bothAt < 0 ? super.left(t) : Math.min(super.left(t), bothAt + 100 - t);
        }

        @Override
        void end(Session s) {
            s.check("each boarded the other's craft", aThere && bThere, "A " + aThere + ", B " + bThere);
        }
    }

    /** Check 2: a flies away under power and comes back. */
    private static final class Away extends Step {
        private static final int BURN = 200;
        private static final int TURN = 80;
        private static final int ON = 60;
        private static final int TURN_1 = ON + BURN;
        private static final int BACK = TURN_1 + TURN + 20;
        private static final int TURN_2 = BACK + 2 * BURN;
        private static final int BRAKE = TURN_2 + TURN + 20;
        private static final int STOP = BRAKE + BURN;
        private double start;
        private double farthest;

        Away() {
            super("Fly away and back", 62, "PlayerA's craft flies away by itself, turns, comes back and stops. Watch "
                    + "from both seats. From B's, it goes out of view at about 190 m and comes back only when it has "
                    + "almost stopped, at about 40 m: craft in other regions are not drawn before REND-06. No flash "
                    + "and no other jump, in either window. ");
            viewDistance = 12;
            yawA = 90; // away from b
            yawB = 60;
        }

        @Override
        void begin(Session s) {
            start = s.apart();
            farthest = 0;
            s.command("spacemod craft set " + s.a + " infinite-fuel on");
        }

        @Override
        void tick(Session s, int t) {
            CraftEntity craft = s.craft(s.a);
            if (craft == null) {
                s.check("a's craft stays loaded", false, "missing at tick " + t);
                return;
            }
            boolean toggle = t == ON || t == TURN_1 || t == BACK || t == TURN_2 || t == BRAKE || t == STOP;
            // As the pilot's own keys send it.
            new PilotInput(craft.getId(), 0, t == ON ? 1 : 0, toggle).handle(s.playerA());
            if (t == TURN_1 || t == TURN_2) {
                s.command("spacemod craft spin " + s.a + " yaw 45");
            } else if (t == TURN_1 + TURN || t == TURN_2 + TURN) {
                s.command("spacemod craft stop " + s.a);
            }
            farthest = Math.max(farthest, s.apart());
            s.note(String.format(Locale.ROOT, "Now %.0f m apart.", s.apart()));
        }

        @Override
        void end(Session s) {
            s.check("a came back", Math.abs(s.apart() - start) < 15, String.format(Locale.ROOT,
                    "%.0f m apart at first, %.0f m at most, %.0f m at the end", start, farthest, s.apart()));
            s.check("the region split and merged", s.regionsSeen().equals("1,2,1"), s.regionsSeen());
            s.checkSeats();
        }
    }

    /** Check 3: floating beside a moving craft with no key pressed. */
    private static final class Float extends Step {
        /** B is seen where their client was a tick before: 0.1 m at 2 m/s, besides the 0.1 m of R5. */
        private static final double LIMIT = 0.2;
        private Vec3 at;
        private Vec3 last;
        private String recentred;

        Float() {
            super("Float beside a moving craft", 60, "PlayerB has got up in their craft, which moves past PlayerA's at "
                    + "2 m/s. In B's window press NOTHING for this minute (the mouse is fine). B must stay at the same "
                    + "place in the craft, and the Earth must stay where it is. Once, near the end, the region is "
                    + "recentred: the craft may then be drawn up to 0.3 m further on, as drawing lags with speed.");
            speed = -2;
        }

        @Override
        void tick(Session s, int t) {
            if (t == 20) {
                s.command("spacemod craft unseat PlayerB");
            } else if (t == 60) {
                at = s.playerB().position().subtract(s.craft(s.b).position());
            }
            CraftEntity craft = s.craft(s.b);
            if (t > 60 && craft != null) {
                if (last != null && craft.position().distanceTo(last) > 10) {
                    recentred = String.format(Locale.ROOT, "at %.2f s, with B %.2f m from their place", t / 20.0,
                            s.playerB().position().subtract(craft.position()).distanceTo(at));
                }
                last = craft.position();
            }
        }

        @Override
        void end(Session s) {
            if (s.fake()) {
                return; // Keeping pace is the client's work, and there is none.
            }
            CraftEntity craft = s.craft(s.b);
            double moved = craft == null || at == null ? Double.NaN
                    : s.playerB().position().subtract(craft.position()).distanceTo(at);
            s.check("B kept beside the craft", moved < LIMIT, String.format(Locale.ROOT, "%.2f m from there", moved));
            s.check("the region was recentred meanwhile", recentred != null, recentred == null ? "it was not" : recentred);
        }
    }

    private static void giveItems(Session s, int count) {
        for (String name : Session.NAMES) {
            s.command("clear " + name);
            s.command("item replace entity " + name + " weapon.mainhand with minecraft:diamond " + count);
        }
    }

    /** As the drop key does it, looking at the other player. */
    private static void toss(ServerPlayer from, ServerPlayer to) {
        from.lookAt(EntityAnchorArgument.Anchor.EYES, to.getEyePosition().subtract(0, 0.6, 0));
        from.drop(false);
    }

    private static void checkCaught(Session s, int count, int thrownByA, int thrownByB) {
        int a = s.playerA().getInventory().countItem(Items.DIAMOND);
        int b = s.playerB().getInventory().countItem(Items.DIAMOND);
        s.check("every item reached the other player", a == count - thrownByA + thrownByB
                && b == count - thrownByB + thrownByA, "A threw " + thrownByA + " and has " + a + ", B threw "
                + thrownByB + " and has " + b + ", of " + count + " each");
    }

    /** Check 4: throwing an item while floating. */
    private static final class Throw extends Step {
        private int thrown;

        Throw() {
            super("Throw an item", 34, "Both players float 14 m apart and throw items to each other in turn, by "
                    + "themselves. Each must fly straight and smoothly in both windows. You can throw some too (Q).");
        }

        @Override
        void begin(Session s) {
            thrown = 0;
        }

        @Override
        void tick(Session s, int t) {
            if (t == 5) {
                s.command("spacemod craft unseat PlayerA");
                s.command("spacemod craft unseat PlayerB");
            } else if (t == 10) {
                Vec3 a = s.craft(s.a).position();
                s.put("PlayerA", a.add(-12, 0, 7), 180);
                s.put("PlayerB", a.add(-12, 0, -7), 0);
                giveItems(s, 16);
            } else if (t >= 80 && t < 560 && (t - 80) % 60 == 0) {
                boolean fromA = thrown++ % 2 == 0;
                toss(fromA ? s.playerA() : s.playerB(), fromA ? s.playerB() : s.playerA());
            }
        }

        @Override
        void end(Session s) {
            checkCaught(s, 16, (thrown + 1) / 2, thrown / 2);
        }
    }

    /** Check 4, second half: with the region recentred while an item flies. */
    private static final class ThrowOverJump extends Step {
        /**
         * From the craft that the region is centred on, away from the other: the mean of the players and
         * both craft is under 64 m from the region's anchor. Which craft that is depends on whose region
         * was there first. This is for a; for b it is the other way round.
         */
        private static final Vec3 PLACE = new Vec3(-63, 0, 84);
        private static final int REMOVE = 220;
        private int thrown;
        private int unseen;
        private String centre;
        private String other;
        private Vec3 last;
        private double jump;
        private boolean inFlight;
        private int jumpedAt;
        private Vec3 way = Vec3.ZERO;
        private Vec3[] beside;
        private double slipped;
        private StringBuilder jumps;

        ThrowOverJump() {
            super("Throw during a jump", 28, "The same far from the craft. At some moment the whole region is put "
                    + "elsewhere while an item flies; the panel says so afterwards. Nothing you see may jump, the "
                    + "item included. ");
        }

        @Override
        void begin(Session s) {
            thrown = 0;
            unseen = 0;
            centre = s.a;
            other = s.b;
            jump = 0;
            inFlight = false;
            last = null;
            beside = null;
            slipped = 0;
            jumps = new StringBuilder();
        }

        @Override
        void tick(Session s, int t) {
            if (t == 5) {
                s.command("spacemod craft unseat PlayerA");
                s.command("spacemod craft unseat PlayerB");
            } else if (t == 10) {
                Vector3 anchor = RegionManager.of(s.space().getServer()).regionOf(s.playerA()).anchor();
                Vec3 middle = new Vec3(anchor.x(), anchor.y(), anchor.z());
                boolean onA = s.craft(s.a).position().distanceTo(middle) < s.craft(s.b).position().distanceTo(middle);
                centre = onA ? s.a : s.b;
                other = onA ? s.b : s.a;
                Vec3 place = s.craft(centre).position().add(onA ? PLACE : PLACE.multiply(-1, 1, -1));
                s.put("PlayerA", place.add(7, 0, 0), 90);
                s.put("PlayerB", place.add(-7, 0, 0), -90);
                giveItems(s, 16);
            } else if (t == REMOVE) {
                // Without it the mean is over 64 m from the anchor, so the region is recentred.
                s.command("spacemod craft remove " + other);
            } else if (t >= 80 && t < 480 && (t - 80) % 65 == 0) { // 210 is one of them
                boolean fromA = thrown++ % 2 == 0;
                int before = s.items(s.playerA().position()).size();
                toss(fromA ? s.playerA() : s.playerB(), fromA ? s.playerB() : s.playerA());
                if (s.items(s.playerA().position()).size() == before) {
                    unseen++;
                }
            }
            Vec3 now = s.playerA().position();
            Vec3 craft = s.craft(centre).position();
            Vec3[] places = {now.subtract(craft), s.playerB().position().subtract(craft)};
            if (t > 60) {
                if (beside != null) {
                    slipped = Math.max(slipped, Math.max(places[0].distanceTo(beside[0]),
                            places[1].distanceTo(beside[1])));
                } else {
                    beside = places;
                }
            }
            if (t > 60 && last != null && now.distanceTo(last) > 20) {
                jump = now.distanceTo(last);
                jumpedAt = t;
                way = now.subtract(last);
                jumps.append(String.format(Locale.ROOT, " [tick %d: %.2f %.2f %.2f, A %.2f %.2f %.2f and B %.2f %.2f "
                        + "%.2f from the craft, craft at %.2f %.2f %.2f, %d items]", t, way.x, way.y, way.z, places[0].x,
                        places[0].y, places[0].z, places[1].x, places[1].y, places[1].z, craft.x, craft.y, craft.z,
                        s.items(now).size()));
                inFlight = !s.items(now).isEmpty();
                s.note(String.format(Locale.ROOT, "It has happened: everything was moved by %.0f blocks%s.", jump,
                        inFlight ? " with an item in the air" : ""));
            }
            last = now;
        }

        @Override
        void end(Session s) {
            s.check("the region was recentred with an item in the air", jump > 0 && inFlight,
                    String.format(Locale.ROOT, "moved by %.1f, item %s, %d ticks after the throw", jump, inFlight,
                            jumpedAt - (REMOVE - 10)) + jumps);
            s.check("both players kept their place beside the craft", slipped < 0.1,
                    String.format(Locale.ROOT, "at most %.3f m off", slipped));
            checkCaught(s, 16, (thrown + 1) / 2, thrown / 2);
            if (unseen > 0) {
                s.check("items were thrown where no chunk was loaded yet", true, Integer.toString(unseen));
            }
        }
    }

    /** Check 5: a platform, a player who leaves standing on it, and a killed server. */
    private static final class Platform extends Step {
        private static final Vec3 FROM_A = new Vec3(-18, -3, 0);
        private static final int LEAVE = 40;
        private BlockPos middle;
        private int blocks;
        private int builtAt;
        private int goodbye;

        Platform() {
            super("Build, leave, kill the server", 75, "PlayerA stands on a new platform beside the craft. By hand in "
                    + "A's window: place three blocks or more (right-click) and walk on them. ");
        }

        @Override
        void begin(Session s) {
            builtAt = -1;
            goodbye = -1;
        }

        static int count(Session s, BlockPos middle) {
            int count = 0;
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-10, -4, -10), middle.offset(10, 8, 10))) {
                count += s.space().getBlockState(at).is(Blocks.STONE) ? 1 : 0;
            }
            return count;
        }

        static boolean isOn(ServerPlayer player, BlockPos middle) {
            Vec3 from = player.position().subtract(Vec3.atBottomCenterOf(middle.above()));
            return !player.isPassenger() && Math.abs(from.x) < 9 && Math.abs(from.z) < 9 && from.y > -0.1 && from.y < 4;
        }

        @Override
        void tick(Session s, int t) {
            if (t == 5) {
                s.command("spacemod craft unseat PlayerA");
            } else if (t == 10) {
                middle = BlockPos.containing(s.craft(s.a).position().add(FROM_A));
                String y = " " + middle.getY() + " ";
                s.command("execute in spacemod:space run fill " + (middle.getX() - 3) + y + (middle.getZ() - 3) + " "
                        + (middle.getX() + 3) + y + (middle.getZ() + 3) + " minecraft:stone");
            } else if (t == 20) {
                s.put("PlayerA", Vec3.atBottomCenterOf(middle.above()), -90);
                s.command("clear PlayerA");
                s.command("item replace entity PlayerA weapon.mainhand with minecraft:stone 32");
            }
            if (t <= 20) {
                return;
            }
            if (s.fake() && t == 60) {
                s.command("execute in spacemod:space run fill " + (middle.getX() + 4) + " " + middle.getY() + " "
                        + (middle.getZ() - 1) + " " + (middle.getX() + 4) + " " + middle.getY() + " "
                        + (middle.getZ() + 1) + " minecraft:stone");
            }
            blocks = count(s, middle);
            if (blocks >= 52 && builtAt < 0) {
                builtAt = t;
            }
            int untilKill = left(t) - LEAVE;
            s.note((blocks - 49) + " placed. " + (builtAt < 0 && untilKill > 300 ? "" : "Stay on the platform: in "
                    + Math.max(0, untilKill / 20) + " s PlayerA is sent away and the server is killed. Both games "
                    + "join again by themselves within a minute; do not click."));
            if (untilKill == 0) {
                if (!isOn(s.playerA(), middle)) {
                    s.put("PlayerA", Vec3.atBottomCenterOf(middle.above()), -90);
                }
                goodbye = t;
            }
            if (goodbye >= 0 && t == goodbye + 5) {
                Properties state = new Properties();
                Vec3 at = s.playerA().position();
                state.setProperty("x", Double.toString(at.x));
                state.setProperty("y", Double.toString(at.y));
                state.setProperty("z", Double.toString(at.z));
                state.setProperty("middle", Long.toString(middle.asLong()));
                state.setProperty("blocks", Integer.toString(blocks));
                state.setProperty("structures", s.command("spacemod structure list"));
                state.setProperty("a", s.a);
                state.setProperty("b", s.b);
                s.killAfterSendingAway("PlayerA", state);
            }
        }

        @Override
        int left(int t) {
            return builtAt < 0 ? super.left(t) : Math.min(super.left(t), builtAt + 15 * 20 - t);
        }
    }

    /** Check 5 after the restart. */
    private static final class Back extends Step {
        private BlockPos middle;
        private int bothAt;
        private boolean fine;

        Back() {
            super("Back after the kill", 150, "PlayerA is back where they stood. By hand in B's window: get up "
                    + "(sneak), fly to the platform, about 40 m away beside A's craft, and walk on it. ");
            continues = true;
        }

        @Override
        void begin(Session s) {
            bothAt = -1;
            fine = false;
            middle = BlockPos.of(Long.parseLong(s.carried("middle")));
        }

        @Override
        void tick(Session s, int t) {
            if (t == 40) {
                Vec3 was = new Vec3(Double.parseDouble(s.carried("x")), Double.parseDouble(s.carried("y")),
                        Double.parseDouble(s.carried("z")));
                double off = s.playerA().position().distanceTo(was);
                s.check("A is where they left", off < 1, String.format(Locale.ROOT, "%.2f m from there", off));
                int blocks = Platform.count(s, middle);
                s.check("every block is there", blocks == Integer.parseInt(s.carried("blocks")),
                        blocks + " of " + s.carried("blocks"));
                String structures = s.command("spacemod structure list");
                s.check("the same structures", structures.equals(s.carried("structures")), structures);
                String craft = s.command("spacemod craft list");
                s.check("both craft are there once", craft.split("\n").length == 2 && craft.contains(s.a)
                        && craft.contains(s.b), craft.split("\n").length + " craft");
                s.check("B is in their seat", s.isIn(s.playerB(), s.b), "");
            }
            if (s.fake() && t == 80) {
                s.command("spacemod craft unseat PlayerB");
            } else if (s.fake() && t == 100) {
                s.put("PlayerB", Vec3.atBottomCenterOf(middle.above()).add(1, 0, 1), 0);
            }
            if (t > 80 && bothAt < 0 && Platform.isOn(s.playerB(), middle)) {
                bothAt = t;
                fine = true;
                s.note("PlayerB is there. Walk around for a moment.");
            }
        }

        @Override
        int left(int t) {
            return bothAt < 0 ? super.left(t) : Math.min(super.left(t), bothAt + 200 - t);
        }

        @Override
        void end(Session s) {
            s.check("B got to the platform", fine, "");
        }
    }

    /** Check 6: frame rate and memory; the same step runs on the build from before this node. */
    private static final class Frames extends Step {
        Frames(int distance, int seconds) {
            super("Frame rate at " + distance + " chunks", seconds, "Nothing to do. Frame rate and memory are measured "
                    + "in both windows at render distance " + distance + ", with no limit on the frame rate. Leave the "
                    + "windows and other programs alone.");
            viewDistance = distance;
            renderDistance = distance;
            uncapped = true;
        }

        @Override
        void end(Session s) {
            s.check("server tick", s.tickMillis() < 50, String.format(Locale.ROOT, "%.1f ms", s.tickMillis()));
        }
    }

    private Steps() {}
}
