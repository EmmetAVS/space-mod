package features;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import session.Act;
import session.Count;
import session.Recording;
import session.Restart;
import session.Session;
import session.Setup;
import session.SimulatedPlayer;
import session.Stage;
import session.Step;
import session.Target;
import session.View;
import spacetest.CraftSetup;
import spacetest.Space;

/** Uses each thing that a session can do and that needs no window, and checks that it did. */
public final class Features extends Session {
    private static final String LEVEL = "minecraft:overworld";
    private static final BlockPos PILLAR = new BlockPos(5, -60, 5);
    private static boolean jumped;

    @Override
    public List<Step> steps() {
        List<Step> out = new ArrayList<>(List.of(waiting()));
        out.addAll(Step.variants(true, new Shown("stone"), new Shown("gold_block")));
        out.addAll(Step.variants(false, new Distance(4), new Distance(6)));
        out.addAll(List.of(new Fast(), new World(), new Items(), new OtherHands(), new Leaves(), new Pressed(),
                new Skipped(), new Small(), new Stop(), new AfterStop(), new Kill(), new AfterKill(), new Arm(),
                new Merge(), new AfterMerge()));
        return out;
    }

    @Override
    public void record(Recording r) {
        r.messages(true).entities(2, "minecraft:pig", "minecraft:boat").value("own", 4, List.of("us us", "blocks"),
                (s, row) -> {
                    long from = System.nanoTime();
                    int count = s.count(LEVEL, new BoundingBox(0, -61, 0, 7, -58, 7)).blocks().size();
                    row.write((System.nanoTime() - from) / 1e3, count);
                });
    }

    @Override
    public boolean makeWorld(Stage s, int t) {
        if (t == 0) {
            s.command("forceload add 0 0");
        } else if (t == 40) {
            s.command("fill 5 -60 5 5 -57 5 minecraft:gold_block");
            s.command("setblock 6 -60 5 minecraft:chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:7}]}");
            s.command("save-all flush");
        }
        return t > 60;
    }

    /** PlayerB is a player of this session's own, who also knows the jump key. */
    @Override
    public SimulatedPlayer simulate(MinecraftServer server, String name) {
        return !name.equals("PlayerB") ? null : new SimulatedPlayer(server, name) {
            @Override
            protected boolean press(String key, boolean down) {
                jumped |= key.equals("key.jump") && down;
                return key.equals("key.jump") || super.press(key, down);
            }
        };
    }

    /** Both players on the ground of the overworld, with empty hands. */
    private static Setup ground() {
        return (s, t) -> {
            if (t == 0) {
                s.put("PlayerA", LEVEL, new Vec3(0.5, -60, 0.5), 0);
                s.put("PlayerB", LEVEL, new Vec3(3.5, -60, 0.5), 0);
                s.tryCommand("clear @a");
            }
            return t > 5;
        };
    }

    private abstract static class OnGround extends Step {
        OnGround(String title, int seconds) {
            super(title, seconds, "");
        }

        @Override
        protected Setup setup() {
            return ground();
        }
    }

    private static Step waiting() {
        BlockPos block = new BlockPos(1, -60, 4);
        return Step.sequence("A sequence with a player who does not act", "",
                Act.say("Fly to the moon."),
                Act.until("PlayerA is on the moon", 1, s -> false).otherGoOn(),
                Act.until("a stone is placed", 1, s -> s.level(LEVEL).getBlockState(block).is(Blocks.STONE))
                        .otherwise(s -> s.command("setblock 1 -60 4 minecraft:stone")),
                Act.until("PlayerA looks down", 5, s -> s.player("PlayerA").getXRot() > 80)
                        .person(s -> s.hands("PlayerA").look(0, 90)),
                Act.run(s -> s.event("own", "an event of the session's own")),
                Act.pause(0.5)).setup(ground());
    }

    private static final class Shown extends OnGround {
        private final String block;

        Shown(String block) {
            super("A block of " + block, 1);
            this.block = block;
        }

        @Override
        protected void begin(Stage s) {
            s.command("setblock 2 -60 4 minecraft:" + block);
        }
    }

    private static final class Distance extends OnGround {
        private final int distance;

        Distance(int distance) {
            super("View distance " + distance, 1);
            this.distance = distance;
        }

        @Override
        protected void prepare(Stage s) {
            s.view(distance, true);
        }

        @Override
        protected void end(Stage s) {
            int is = s.server().getPlayerList().getViewDistance();
            s.check("the view distance is the variant's", is == distance, "it is " + is);
        }
    }

    private static final class Fast extends OnGround {
        private static final int TICKS = 1100;
        private double began;
        private double took;

        Fast() {
            super("Fast through a quiet minute", 60);
        }

        @Override
        protected void begin(Stage s) {
            began = s.now();
            s.fast(TICKS);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == TICKS) {
                took = s.now() - began;
            }
        }

        @Override
        protected void end(Stage s) {
            double usual = TICKS / s.server().tickRateManager().tickrate();
            s.check("the quiet part went fast", took < 0.7 * usual, String.format("%.1f s instead of %.1f", took, usual));
            s.check("the rest does not", !s.server().tickRateManager().isSprinting(), "");
        }
    }

    private static final class World extends OnGround {
        World() {
            super("The kept world and a second mod", 1);
        }

        @Override
        protected void begin(Stage s) {
            s.command("function secondmod:hello");
        }

        @Override
        protected void end(Stage s) {
            Count there = s.count(LEVEL, BoundingBox.fromCorners(PILLAR, PILLAR.offset(2, 3, 2)));
            s.check("the pillar that makeWorld built", there.blocks().getOrDefault("Block{minecraft:gold_block}", 0L) == 4,
                    there.blocks().toString());
            s.check("the diamonds in its chest", there.items().getOrDefault("minecraft:diamond", 0L) == 7,
                    there.items().toString());
            s.check("the second mod's function ran", s.level(LEVEL).getBlockState(new BlockPos(8, -58, 8))
                    .is(Blocks.DIAMOND_BLOCK), "");
        }
    }

    private static final class Items extends OnGround {
        private static final BoundingBox BOX = new BoundingBox(-4, -61, -4, 4, -56, 8);
        private Count before;
        private boolean inTheAir;

        Items() {
            super("An item is dropped and picked up", 6);
        }

        private static Count now(Stage s) {
            return s.count(LEVEL, BOX).with(s.player("PlayerA")).with(s.player("PlayerB"));
        }

        @Override
        protected void begin(Stage s) {
            s.command("item replace entity PlayerA hotbar.3 with minecraft:emerald 5");
            before = now(s);
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 2) {
                s.hands("PlayerA").slot(3);
            } else if (t == 5) {
                s.hands("PlayerA").look(0, 20);
                s.hands("PlayerA").drop(false);
            } else if (t == 60) {
                var items = s.level(LEVEL).getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        AABB.of(BOX));
                inTheAir = items.size() == 1 && now(s).since(before).isEmpty();
                s.hands("PlayerB").move(Target.entity(items.getFirst()));
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("nothing was lost or doubled on the way", inTheAir, "");
            s.check("nothing was lost or doubled", now(s).since(before).isEmpty(), now(s).since(before).toString());
            int has = s.player("PlayerB").getInventory().countItem(net.minecraft.world.item.Items.EMERALD);
            s.check("PlayerB has it", has == 1, "has " + has);
        }
    }

    private static final class OtherHands extends OnGround {
        private static final BlockPos STONE = new BlockPos(0, -60, 2);

        OtherHands() {
            super("Keys, blocks and things", 5);
        }

        private static Entity find(Stage s, String type) {
            for (Entity entity : s.level(LEVEL).getAllEntities()) {
                // The step's own: animals also come by themselves, farther away.
                if (entity.getType().toString().endsWith(type) && Math.abs(entity.getX()) < 10
                        && Math.abs(entity.getZ()) < 10) {
                    return entity;
                }
            }
            throw new IllegalStateException("no " + type);
        }

        @Override
        protected void begin(Stage s) {
            jumped = false;
            s.command("setblock 0 -60 2 minecraft:stone");
            s.command("summon minecraft:boat 2 -60 2");
            s.command("summon minecraft:pig 5 -60 2 {NoAI:1b}");
        }

        @Override
        protected void act(Stage s, int t) {
            if (t == 5) {
                s.hands("PlayerA").sneak(true);
            } else if (t == 10) {
                s.check("PlayerA sneaks", s.player("PlayerA").isShiftKeyDown(), "");
                s.hands("PlayerA").sneak(false);
                s.hands("PlayerA").attack(STONE);
            } else if (t == 20) {
                s.hands("PlayerA").use(find(s, "boat"));
                s.hands("PlayerB").attack(find(s, "pig"));
                s.hands("PlayerB").key("key.jump", 3);
                s.hands("PlayerB").key("key.playerlist", 3); // recorded as not done
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("PlayerA broke the stone", s.level(LEVEL).getBlockState(STONE).isAir(), "");
            s.check("PlayerA sits in the boat", s.player("PlayerA").isPassenger(), "");
            LivingEntity pig = (LivingEntity) find(s, "pig");
            s.check("PlayerB hit the pig", pig.getHealth() < pig.getMaxHealth(), pig.getHealth() + " left");
            s.check("the session's own player pressed jump", jumped, "");
            find(s, "boat").discard();
            pig.discard();
        }
    }

    private static final class Leaves extends OnGround {
        Leaves() {
            super("A player leaves and comes back", 4);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 10) {
                s.leave("PlayerB", 30);
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("PlayerB is back", !s.player("PlayerB").hasDisconnected(), "");
        }
    }

    /** The keys in session.json mark, pause, note, repeat and rate this one. */
    private static final class Pressed extends OnGround {
        Pressed() {
            super("Keys pressed by themselves", 2);
        }
    }

    private static final class Skipped extends OnGround {
        Skipped() {
            super("Skipped by a key", 3);
        }

        @Override
        protected void end(Stage s) {
            s.check("this step is skipped by the key in session.json", false, "it ran to its end");
        }
    }

    private static final class Small extends OnGround {
        private int last;

        Small() {
            super("Small things, and an early end", 20);
        }

        @Override
        protected void begin(Stage s) {
            s.delay(100, 10);
            s.mark("the session itself marks this");
            s.label("pig", "a name that says more");
            s.point("PlayerA", Target.block(PILLAR));
            s.follow("PlayerB", Target.entity(s.player("PlayerA")));
            s.picture("as-seen");
            s.pictures("round", List.of(new View("east", new Vec3(0, -50, 0), -90, 20)));
            s.notDone("a delay without a connection", "this run has no windows");
        }

        @Override
        protected void tick(Stage s, int t) {
            last = t;
            if (t == 20) {
                s.finish();
            }
        }

        @Override
        protected void end(Stage s) {
            s.check("the step ended early", last == 20, "at " + last);
        }
    }

    private static final class Stop extends OnGround {
        Stop() {
            super("A normal stop", 2);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 10) {
                s.command("setblock 3 -60 4 minecraft:emerald_block");
                s.keep("said", "kept over a restart");
                s.restart(Restart.STOP);
            }
        }
    }

    private static final class AfterStop extends Step {
        AfterStop() {
            super("After the stop", 1, "");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void end(Stage s) {
            s.check("a value was kept", s.kept("said").equals("kept over a restart"), "");
            s.check("the stop saved the world", s.level(LEVEL).getBlockState(new BlockPos(3, -60, 4))
                    .is(Blocks.EMERALD_BLOCK), "");
        }
    }

    private static final class Kill extends OnGround {
        Kill() {
            super("A kill at a chosen moment", 2);
        }

        @Override
        protected void tick(Stage s, int t) {
            if (t == 5) {
                s.command("setblock 4 -60 4 minecraft:emerald_block");
                s.command("save-all flush");
            } else if (t == 10) {
                s.command("setblock 4 -59 4 minecraft:emerald_block");
                s.restart(Restart.KILL);
            }
        }
    }

    private static final class AfterKill extends Step {
        AfterKill() {
            super("After the kill", 1, "");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void end(Stage s) {
            s.check("what was saved is there", s.level(LEVEL).getBlockState(new BlockPos(4, -60, 4))
                    .is(Blocks.EMERALD_BLOCK), "");
            s.check("what came after is not", s.level(LEVEL).getBlockState(new BlockPos(4, -59, 4)).isAir(), "");
        }
    }

    private static final class Arm extends Step {
        Arm() {
            super("A server that will end inside the product", 1, "");
        }

        @Override
        protected Setup setup() {
            return CraftSetup.pair(15, 160, -6);
        }

        @Override
        protected void begin(Stage s) {
            s.command("save-all flush");
            s.restart(Restart.STOP, Map.of("spacemod.region.haltAt", "merge:moving"));
        }
    }

    private static final class Merge extends Step {
        Merge() {
            super("Two regions merge, and the server dies in it", 30, "");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void begin(Stage s) {
            s.expectDeath();
        }
    }

    private static final class AfterMerge extends Step {
        AfterMerge() {
            super("After that", 2, "");
        }

        @Override
        protected boolean continues() {
            return true;
        }

        @Override
        protected void end(Stage s) {
            String craft = s.command("spacemod craft list").strip();
            s.check("both craft are there once", craft.lines().count() == 2, craft.replace('\n', ';'));
            for (String player : s.players()) {
                s.check(player + " is in their seat", Space.isIn(s, player, CraftSetup.id(s, player)), "");
            }
        }
    }
}
