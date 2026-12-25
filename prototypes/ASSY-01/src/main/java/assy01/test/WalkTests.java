package assy01.test;

import assy01.Assy01;
import assy01.Choice;
import assy01.Crafts;
import assy01.HeldCraft;
import assy01.Operation;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Players on a held craft (R13): a client without a window, its movement through the server's own check.
 * Survival, so that the check for moving wrongly counts, and high above the ground, so that the flying
 * check would.
 */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WalkTests {
    /** Across and along the hull. */
    private static final int WIDTH = 11;
    private static final int LENGTH = 13;

    /** One player, its craft and the sequence of what it does. */
    private static final class Scene {
        final ServerLevel level;
        final BlockPos at;
        final String name;
        SimClient client;
        HeldCraft craft;

        Scene(GameTestHelper helper, int plot, String name) {
            level = helper.getLevel();
            at = Plots.plot(level, plot).offset(24, 30, 24);
            this.name = name;
        }

        void set(int x, int y, int z, BlockState state) {
            level.setBlock(at.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        /** A deck with a wall along its north edge, and a slab to step on. */
        void build() {
            for (int x = 0; x < WIDTH; x++) {
                for (int z = 0; z < LENGTH; z++) {
                    set(x, 0, z, Blocks.STONE.defaultBlockState());
                }
                for (int y = 1; y <= 3; y++) {
                    set(x, y, 0, Blocks.IRON_BLOCK.defaultBlockState());
                }
            }
            set(5, 1, 7, Blocks.STONE_SLAB.defaultBlockState());
        }

        void join(double x, double y, double z, int delay) {
            ServerPlayer player = Players.join(level, at, name);
            player.setGameMode(GameType.SURVIVAL);
            player.connection.teleport(at.getX() + x, at.getY() + y, at.getZ() + z, 0, 0);
            client = new SimClient(player, delay);
        }

        void assemble() {
            var chosen = Choice.box(level, at, at.offset(WIDTH - 1, 3, LENGTH - 1));
            Check.that(chosen.refusals().isEmpty(), "choosing: " + chosen.refusals());
            if (client != null) {
                client.stillSees(chosen.positions());
            }
            Operation.Result result = Operation.assemble(level, chosen.positions());
            Check.that(result.done(), result.message());
            craft = Crafts.of(level.getServer()).get(result.craft());
        }

        /** Where the client's player is, from the corner the craft was built at. */
        Vec3 here() {
            return client.body.position().subtract(Vec3.atLowerCornerOf(at));
        }

        void still(int ticks) {
            for (int i = 0; i < ticks; i++) {
                client.tick(Vec3.ZERO);
            }
        }

        void end() {
            client.leave();
            if (craft != null && Crafts.of(level.getServer()).get(craft.id) != null) {
                Crafts.of(level.getServer()).discard(craft);
            }
        }
    }

    /** Runs {@code each} once a tick for {@code ticks} ticks, then {@code after}. */
    private static GameTestSequence over(GameTestSequence sequence, int ticks, IntConsumer each, Runnable after) {
        int[] tick = {0};
        return sequence.thenExecuteFor(ticks, () -> each.accept(tick[0]++)).thenExecute(after);
    }

    private static boolean near(double a, double b, double within) {
        return Math.abs(a - b) <= within;
    }

    private static void level(GameTestHelper helper, int plot, int delay) {
        Scene scene = new Scene(helper, plot, "walker" + delay);
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            scene.join(5.5, 1, 9.5, delay);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            scene.assemble();
            scene.client.settled();
        });
        // Assembled from under its feet: it is left standing.
        sequence = over(sequence, 40, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(near(scene.here().y, 1, 1e-6), "after assembly at " + scene.here());
            Check.that(scene.client.put == 0, "put somewhere " + scene.client.put + " times at assembly");
        });
        // Into the wall, over the slab on the way.
        double[] highest = {0};
        sequence = over(sequence, 90, t -> {
            scene.client.tick(new Vec3(0, 0, -0.2));
            highest[0] = Math.max(highest[0], scene.here().y);
        }, () -> {
            Check.that(near(highest[0], 1.5, 0.02), "stepped up to " + highest[0] + " over the slab");
            Check.that(near(scene.here().z, 1.3, 0.01), "stopped by the wall at " + scene.here());
            Check.that(near(scene.here().y, 1, 1e-6), "at the wall " + scene.here());
        });
        sequence = over(sequence, 25, t -> scene.client.tick(new Vec3(0.15, 0, 0.15)), () -> {
            scene.client.jump = true;
            highest[0] = 0;
        });
        sequence = over(sequence, 30, t -> {
            scene.client.tick(Vec3.ZERO);
            highest[0] = Math.max(highest[0], scene.here().y);
        }, () -> {
            Check.that(highest[0] > 2.1 && near(scene.here().y, 1, 1e-6), "jumped to " + highest[0] + ", now "
                    + scene.here());
            // From well above it.
            scene.client.server.connection.teleport(scene.at.getX() + 3, scene.at.getY() + 8, scene.at.getZ() + 6, 0, 0);
        });
        sequence = over(sequence, 50, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(near(scene.here().y, 1, 1e-6), "fell onto the deck at " + scene.here());
            scene.client.settled();
        });
        // Longer than the server lets anyone float.
        over(sequence, 130, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.connected(), "kicked while standing on the craft");
            Check.that(scene.client.put == 0, "put somewhere " + scene.client.put + " times");
            Check.that(scene.client.server.position().distanceTo(scene.client.body.position()) < 0.01,
                    "server and client apart: " + scene.client.server.position() + " " + scene.client.body.position());
            scene.end();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "walk", timeoutTicks = 900)
    public static void walksOnALevelCraft(GameTestHelper helper) {
        level(helper, 110, 0);
    }

    @GameTest(template = "empty", batch = "walklate", timeoutTicks = 900)
    public static void walksOnALevelCraftWithDelay(GameTestHelper helper) {
        level(helper, 111, 3);
    }

    /** The control: with nothing under them, the same checks do throw such a player out. */
    @GameTest(template = "empty", batch = "walk", timeoutTicks = 400)
    public static void floatingIsKicked(GameTestHelper helper) {
        Scene scene = new Scene(helper, 112, "floater");
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY)
                .thenExecute(() -> scene.join(5.5, 10, 5.5, 0));
        over(sequence, 150, t -> {
            if (scene.client.connected()) {
                scene.client.hover();
            }
        }, () -> {
            Check.that(!scene.client.connected(), "a player floating in the air was not thrown out: flying may be "
                    + "allowed here, and then the walking tests show nothing about it");
            scene.client.leave();
        }).thenSucceed();
    }

    /** Where the deck's middle is, and its up and its along, of a craft tilted about that middle. */
    private static Vec3 deck(Scene scene, double across, double along, double up) {
        Vector3d p = scene.craft.attitude.transform(new Vector3d(across - WIDTH / 2.0, 1 - 2 + up, along - LENGTH / 2.0))
                .add(scene.craft.center);
        return new Vec3(p.x, p.y, p.z);
    }

    private static void tilted(GameTestHelper helper, int plot, double degrees, String name) {
        Scene scene = new Scene(helper, plot, name);
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            // No wall here: the deck alone, about whose middle the tilt is.
            for (int x = 0; x < WIDTH; x++) {
                for (int z = 0; z < LENGTH; z++) {
                    scene.set(x, 0, z, Blocks.STONE.defaultBlockState());
                }
            }
            var chosen = Choice.box(scene.level, scene.at, scene.at.offset(WIDTH - 1, 0, LENGTH - 1));
            Operation.Result result = Operation.assemble(scene.level, chosen.positions());
            scene.craft = Crafts.of(scene.level.getServer()).get(result.craft());
            Crafts.of(scene.level.getServer()).tilt(scene.craft, degrees, 0, 0, 1);
            scene.join(5.5, 8, 6.5, 1);
        });
        Vec3[] rest = new Vec3[1];
        sequence = over(sequence, 60, t -> scene.client.tick(Vec3.ZERO), () -> {
            rest[0] = scene.client.body.position();
            Check.that(rest[0].y > scene.craft.center.y - 1, "fell through the tilted deck to " + rest[0]);
            scene.client.settled();
        });
        // It stands without sliding.
        sequence = over(sequence, 100, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.body.position().distanceTo(rest[0]) < 1e-6, "slid from " + rest[0] + " to "
                    + scene.client.body.position() + " at " + degrees + " degrees");
        });
        double[] low = {0};
        // Up the slope, which rises to the east, then down again.
        sequence = over(sequence, 20, t -> scene.client.tick(new Vec3(0.15, 0, 0)), () -> {
            low[0] = scene.client.body.position().y;
            double risen = low[0] - rest[0].y;
            double walked = scene.client.body.position().x - rest[0].x;
            Check.that(walked > 2 && near(risen / walked, Math.tan(Math.toRadians(degrees)), 0.2 + 0.2 / walked),
                    "walked " + walked + " up and rose " + risen + " at " + degrees + " degrees");
        });
        sequence = over(sequence, 40, t -> scene.client.tick(new Vec3(-0.15, 0, 0)), () ->
                Check.that(scene.client.body.position().y < rest[0].y - 0.5, "walked down to "
                        + scene.client.body.position() + " from " + rest[0]));
        sequence = over(sequence, 30, t -> scene.client.tick(new Vec3(0, 0, 0.15)), () -> {});
        over(sequence, 120, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.connected(), "kicked on the tilted craft");
            Check.that(scene.client.put == 0, "put somewhere " + scene.client.put + " times");
            Check.that(!scene.client.inside(), "inside the craft");
            scene.end();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "walk", timeoutTicks = 900)
    public static void walksOnATiltedCraft(GameTestHelper helper) {
        tilted(helper, 113, 20, "tilter");
    }

    @GameTest(template = "empty", batch = "walk", timeoutTicks = 900)
    public static void walksOnACraftAtFortyFive(GameTestHelper helper) {
        tilted(helper, 114, 45, "steep");
    }

    /**
     * What a surface steeper than 45 degrees does: R13 asks for no more than that it holds the player out,
     * and for the report to say the rest, so the rest is only recorded.
     */
    @GameTest(template = "empty", batch = "steeper", timeoutTicks = 2000)
    public static void steeperSurfaces(GameTestHelper helper) {
        Scene scene = new Scene(helper, 121, "climber");
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            for (int x = 0; x < WIDTH; x++) {
                for (int z = 0; z < LENGTH; z++) {
                    scene.set(x, 0, z, Blocks.STONE.defaultBlockState());
                }
            }
            var chosen = Choice.box(scene.level, scene.at, scene.at.offset(WIDTH - 1, 0, LENGTH - 1));
            Operation.Result result = Operation.assemble(scene.level, chosen.positions());
            scene.craft = Crafts.of(scene.level.getServer()).get(result.craft());
            scene.join(5.5, 8, 6.5, 1);
        });
        for (int degrees : new int[] {50, 60, 70, 80}) {
            Vec3[] rest = new Vec3[1];
            double[] top = new double[1];
            sequence = over(sequence, 10, t -> scene.client.tick(Vec3.ZERO), () -> {
                Crafts crafts = Crafts.of(scene.level.getServer());
                scene.craft.attitude.identity();
                crafts.tilt(scene.craft, degrees, 0, 0, 1);
                // Just above the low half of the slope: the deck's top is half a block from its middle.
                Vector3d top2 = scene.craft.attitude.transform(new Vector3d(-2, 0.5, 0)).add(scene.craft.center);
                double clear = 0.3 * Math.tan(Math.toRadians(degrees)) + 0.3;
                scene.client.server.connection.teleport(top2.x, top2.y + clear, top2.z, 0, 0);
            });
            sequence = over(sequence, 60, t -> scene.client.tick(Vec3.ZERO), () -> {
                rest[0] = scene.client.body.position();
                scene.client.settled();
            });
            sequence = over(sequence, 40, t -> scene.client.tick(Vec3.ZERO), () ->
                    top[0] = scene.client.body.position().distanceTo(rest[0]));
            sequence = over(sequence, 30, t -> scene.client.tick(new Vec3(0.2, 0, 0)), () -> {
                Vec3 now = scene.client.body.position();
                Check.LOG.info("ASSY01 steep {} degrees: slid {} standing; walking up for 30 ticks went {} east and {} up; "
                        + "put {}, inside {}", degrees, top[0], now.x - rest[0].x, now.y - rest[0].y,
                        scene.client.put, scene.client.inside());
                Check.that(!scene.client.inside() && scene.client.connected(), "not held out at " + degrees);
            });
        }
        over(sequence, 1, t -> {}, scene::end).thenSucceed();
    }

    /** On its side the wall is the floor. */
    @GameTest(template = "empty", batch = "walk", timeoutTicks = 900)
    public static void walksOnACraftOnItsSide(GameTestHelper helper) {
        Scene scene = new Scene(helper, 115, "sideways");
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            scene.assemble();
            Crafts.of(scene.level.getServer()).tilt(scene.craft, -90, 1, 0, 0);
            scene.join(5.5, 14, 6.5, 1);
            Vec3 above = scene.craft.place().add(0, 9, 0);
            scene.client.server.connection.teleport(above.x, above.y, above.z, 0, 0);
        });
        Vec3[] rest = new Vec3[1];
        sequence = over(sequence, 90, t -> scene.client.tick(Vec3.ZERO), () -> {
            rest[0] = scene.client.body.position();
            Check.that(!scene.client.inside(), "inside the craft on its side");
            scene.client.settled();
        });
        sequence = over(sequence, 30, t -> scene.client.tick(new Vec3(0.1, 0, 0)), () ->
                Check.that(scene.client.body.position().x > rest[0].x + 1, "did not walk: " + scene.client.body.position()));
        over(sequence, 110, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.connected() && scene.client.put == 0 && !scene.client.inside(),
                    "on its side: connected " + scene.client.connected() + ", put " + scene.client.put);
            scene.end();
        }).thenSucceed();
    }

    /** Moved without turning, a craft takes those on it along: however far, walking, or in mid-jump. */
    private static void carried(GameTestHelper helper, int plot, int delay) {
        Scene scene = new Scene(helper, plot, "carried" + delay);
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            scene.join(5.5, 1, 9.5, delay);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), scene::assemble);
        // Where the player is from the craft's centre: what a move must not change.
        Vec3[] offset = new Vec3[1];
        Runnable note = () -> offset[0] = scene.client.body.position().subtract(scene.craft.place());
        java.util.function.Consumer<String> same = what -> {
            Vec3 now = scene.client.body.position().subtract(scene.craft.place());
            Check.that(now.distanceTo(offset[0]) < 1e-6, what + ": was " + offset[0] + " from the centre, is " + now);
            Check.that(scene.client.server.position().distanceTo(scene.client.body.position()) < 0.01,
                    what + ": server and client apart, " + scene.client.server.position() + " "
                            + scene.client.body.position());
            Check.that(scene.client.put == 0, what + ": put somewhere " + scene.client.put + " times");
        };
        Crafts crafts = Crafts.of(scene.level.getServer());
        sequence = over(sequence, 40, t -> scene.client.tick(Vec3.ZERO), () -> {
            note.run();
            scene.client.settled();
            crafts.move(scene.craft, 3, 0, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            same.accept("moved east");
            crafts.move(scene.craft, 0, 7.3, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            same.accept("moved up");
            crafts.move(scene.craft, 0, -20, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            same.accept("moved down");
            crafts.move(scene.craft, 1600.25, 4, -900);
        });
        // The client is kept still until the far place and the craft in it have reached it: how long that
        // takes is the machine's affair.
        int[] quiet = new int[2];
        sequence = sequence.thenWaitUntil(() -> {
            scene.client.tick(Vec3.ZERO);
            quiet[0] = scene.client.held == quiet[1] && scene.client.crafts.containsKey(scene.craft.id) ? quiet[0] + 1 : 0;
            quiet[1] = scene.client.held;
            if (quiet[0] < 40) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("waiting for the craft");
            }
        }).thenExecute(() -> {
            same.accept("moved far");
            scene.client.jump = true;
        });
        sequence = over(sequence, 40, t -> {
            if (t == 3) {
                crafts.move(scene.craft, 0, 5, 2);
            }
            scene.client.tick(Vec3.ZERO);
        }, () -> same.accept("moved in mid-jump"));
        // Flying, a step every tick, while the player walks.
        Vec3[] before = new Vec3[1];
        sequence = over(sequence, 20, t -> {
            if (t == 0) {
                before[0] = scene.client.body.position().subtract(scene.craft.place());
            }
            crafts.move(scene.craft, 0.7, 0.3, -0.4);
            scene.client.tick(new Vec3(0.1, 0, 0));
        }, () -> {});
        over(sequence, 120, t -> scene.client.tick(Vec3.ZERO), () -> {
            Vec3 walked = scene.client.body.position().subtract(scene.craft.place()).subtract(before[0]);
            Check.that(near(walked.x, 2, 0.01) && near(walked.y, 0, 1e-6) && near(walked.z, 0, 1e-6),
                    "delay " + delay + ": walked " + walked + " on the flying craft, held " + scene.client.held);
            Check.that(scene.client.put == 0 && scene.client.connected(), "after the flight: put " + scene.client.put);
            Check.that(scene.client.server.position().distanceTo(scene.client.body.position()) < 0.01,
                    "after the flight server and client are apart");
            Check.that(assy01.Aboard.owed(scene.client.server).equals(Vec3.ZERO), "still owed "
                    + assy01.Aboard.owed(scene.client.server));
            scene.end();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "carry", timeoutTicks = 900)
    public static void isCarried(GameTestHelper helper) {
        carried(helper, 116, 0);
    }

    @GameTest(template = "empty", batch = "carrylate", timeoutTicks = 900)
    public static void isCarriedWithDelay(GameTestHelper helper) {
        carried(helper, 117, 3);
    }

    /** After a turn, a move and a disassembly of either kind no one is left inside a block. */
    @GameTest(template = "empty", batch = "pushed", timeoutTicks = 900)
    public static void leftInNoBlock(GameTestHelper helper) {
        Scene scene = new Scene(helper, 118, "pushed");
        Crafts crafts = Crafts.of(helper.getLevel().getServer());
        ServerPlayer[] bystander = new ServerPlayer[1];
        SimClient[] other = new SimClient[1];
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            // Something to be put back onto, right under it.
            for (int x = -4; x < WIDTH + 4; x++) {
                for (int z = -4; z < LENGTH + 4; z++) {
                    scene.set(x, -1, z, Blocks.BARRIER.defaultBlockState());
                }
            }
            scene.join(8.5, 1, 9.5, 2);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), scene::assemble);
        java.util.function.BiConsumer<SimClient, String> free = (client, what) -> {
            Check.that(!client.inside(), what + ": a client's player is inside a block at " + client.body.position());
            var server = client.server;
            Check.that(scene.level.noCollision(server, server.getBoundingBox().deflate(1e-4)), what
                    + ": the server's player is inside a block at " + server.position());
            Check.that(server.position().distanceTo(client.body.position()) < 0.05, what + ": apart, "
                    + server.position() + " " + client.body.position());
        };
        sequence = over(sequence, 20, t -> scene.client.tick(Vec3.ZERO), () ->
                crafts.tilt(scene.craft, 30, 0, 0, 1));
        sequence = over(sequence, 50, t -> scene.client.tick(Vec3.ZERO), () -> {
            free.accept(scene.client, "turned 30 degrees");
            Check.that(scene.here().y > -1, "fell off: " + scene.here());
            crafts.tilt(scene.craft, -30, 0, 0, 1);
        });
        // Another flies where a wall of the craft has been, while the craft is away.
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            free.accept(scene.client, "turned back");
            crafts.move(scene.craft, 0, 20, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            bystander[0] = Players.join(scene.level, scene.at, "bystander");
            bystander[0].getAbilities().flying = true;
            bystander[0].connection.teleport(scene.at.getX() + 3.5, scene.at.getY() + 1.5, scene.at.getZ() + 0.5, 0, 0);
            other[0] = new SimClient(bystander[0], 1);
        });
        // Creative players who fly do not fall; this client's player is kept from falling by not ticking it far.
        sequence = over(sequence, 6, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].hover();
        }, () -> crafts.move(scene.craft, 0, -20, 0));
        sequence = over(sequence, 40, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].tick(Vec3.ZERO);
        }, () -> {
            free.accept(other[0], "the craft came down onto a player");
            free.accept(scene.client, "carried down");
            crafts.move(scene.craft, 0, 20, 0);
        });
        sequence = over(sequence, 30, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].tick(Vec3.ZERO);
        }, () -> other[0].server.connection.teleport(scene.at.getX() + 3.5, scene.at.getY() + 1.5,
                scene.at.getZ() + 0.5, 0, 0));
        sequence = over(sequence, 6, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].hover();
        }, () -> {
            // It comes straight down, around the one who is there.
            Operation.Result result = Operation.disassemble(crafts, scene.craft.id, true);
            Check.that(result.done(), result.message());
            Check.that(scene.level.getBlockState(scene.at.offset(3, 1, 0)).is(Blocks.IRON_BLOCK), "not put back where "
                    + "it was built");
        });
        sequence = over(sequence, 40, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].tick(Vec3.ZERO);
        }, () -> {
            free.accept(other[0], "blocks put where a player was");
            free.accept(scene.client, "stood up with a player on it");
            scene.assemble();
            crafts.tilt(scene.craft, 80, 0, 0, 1);
        });
        sequence = over(sequence, 80, t -> {
            scene.client.tick(Vec3.ZERO);
            other[0].tick(Vec3.ZERO);
        }, () -> {
            free.accept(scene.client, "tilted over");
            // Up clear of the platform, so that it comes down onto it on its side.
            crafts.move(scene.craft, 0, 20, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            Operation.Result result = Operation.disassemble(crafts, scene.craft.id, false);
            Check.that(result.done(), "laying it: " + result.message());
        });
        over(sequence, 50, t -> scene.client.tick(Vec3.ZERO), () -> {
            free.accept(scene.client, "laid on its side");
            other[0].leave();
            scene.end();
        }).thenSucceed();
    }

    /** One who joins on a craft, or is put there, is kept still until the client has it. */
    @GameTest(template = "empty", batch = "joins", timeoutTicks = 900)
    public static void joinsOnACraft(GameTestHelper helper) {
        Scene scene = new Scene(helper, 119, "joiner");
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            scene.join(5.5, 1, 9.5, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), scene::assemble);
        sequence = over(sequence, 20, t -> scene.client.tick(Vec3.ZERO), () -> {
            scene.client.leave();
            // They left standing on it, and come back.
            scene.client = null;
        });
        sequence = over(sequence, 10, t -> {}, () -> {
            ServerPlayer back = Players.rejoin(scene.level, scene.name);
            back.setGameMode(GameType.SURVIVAL);
            scene.client = new SimClient(back, 4);
        });
        double[] lowest = {Double.MAX_VALUE};
        over(sequence, 150, t -> {
            scene.client.tick(Vec3.ZERO);
            if (t > 8) {
                lowest[0] = Math.min(lowest[0], scene.here().y);
            }
        }, () -> {
            // Whether by being sent it at once or by being held for it, they are never without it.
            Check.that(!scene.client.crafts.isEmpty(), "the client never got the craft");
            Check.that(near(lowest[0], 1, 1e-6) && near(scene.here().y, 1, 1e-6), "did not stay on the craft: lowest "
                    + lowest[0] + ", now " + scene.here());
            Check.that(scene.client.connected(), "thrown out");
            scene.end();
        }).thenSucceed();
    }

    /**
     * A craft longer than a player can see: its centre is farther from one at its end than the test server's
     * two chunks of view. It is still theirs to stand and walk on.
     */
    @GameTest(template = "empty", batch = "long", timeoutTicks = 900)
    public static void walksOnTheEndOfALongCraft(GameTestHelper helper) {
        Scene scene = new Scene(helper, 122, "far");
        var chunks = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(scene.at),
                new net.minecraft.world.level.ChunkPos(scene.at.offset(120, 0, 2))).toList();
        java.util.function.Consumer<Boolean> keep = loaded ->
                chunks.forEach(c -> scene.level.setChunkForced(c.x, c.z, loaded));
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            keep.accept(true);
            assy01.Chunks.ready(scene.level, chunks);
            for (int x = 0; x < 120; x++) {
                for (int z = 0; z < 3; z++) {
                    scene.set(x, 0, z, Blocks.STONE.defaultBlockState());
                }
            }
            scene.join(117.5, 1, 1.5, 1);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            var chosen = Choice.box(scene.level, scene.at, scene.at.offset(119, 0, 2));
            Check.that(chosen.refusals().isEmpty(), "choosing: " + chosen.refusals());
            scene.client.stillSees(chosen.positions());
            Operation.Result result = Operation.assemble(scene.level, chosen.positions());
            Check.that(result.done(), result.message());
            scene.craft = Crafts.of(scene.level.getServer()).get(result.craft());
            keep.accept(false);
        });
        int[] held = new int[1];
        sequence = over(sequence, 100, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.crafts.containsKey(scene.craft.id), "not sent the craft under their feet");
            held[0] = scene.client.held;
        });
        sequence = over(sequence, 40, t -> scene.client.tick(new Vec3(-0.15, 0, 0)), () -> {});
        over(sequence, 120, t -> scene.client.tick(Vec3.ZERO), () -> {
            Check.that(scene.client.held == held[0], "held again, " + (scene.client.held - held[0]) + " ticks");
            Check.that(near(scene.here().y, 1, 1e-6) && scene.here().x < 113, "did not walk on it: " + scene.here());
            Check.that(scene.client.connected() && !scene.client.inside(), "thrown out, or inside a block");
            scene.end();
        }).thenSucceed();
    }

    /** What a client builds from what it is sent is what the server collides with, to the bit. */
    @GameTest(template = "empty", batch = "sameboxes", timeoutTicks = 400)
    public static void clientAndServerAgree(GameTestHelper helper) {
        Scene scene = new Scene(helper, 120, "same");
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            scene.set(2, 1, 4, Blocks.OAK_FENCE.defaultBlockState());
            scene.set(3, 1, 4, Blocks.BAMBOO.defaultBlockState());
            scene.join(5.5, 1, 9.5, 0);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {
            scene.assemble();
            Crafts.of(scene.level.getServer()).tilt(scene.craft, 33, 0.3, 0.8, 0.52);
        });
        over(sequence, 20, t -> scene.client.tick(Vec3.ZERO), () -> {
            var copy = scene.client.crafts.get(scene.craft.id);
            Check.that(copy != null, "the client has no craft");
            var around = new net.minecraft.world.phys.AABB(scene.craft.place(), scene.craft.place()).inflate(20);
            var server = new java.util.ArrayList<net.minecraft.world.phys.AABB>();
            var client = new java.util.ArrayList<net.minecraft.world.phys.AABB>();
            scene.craft.solid().boxes(scene.craft.place(), scene.craft.facing(), around, server);
            copy.solid().boxes(copy.solidPlace(), copy.solidFacing(), around, client);
            Check.that(!server.isEmpty() && server.equals(client), "server has " + server.size() + " boxes, client "
                    + client.size() + ", equal " + server.equals(client));
            scene.end();
        }).thenSucceed();
    }

    /**
     * The craft leans and rolls over some seconds, as in the requester's session, under one who stands and walks
     * in it. What their client sends was counted from where it had the craft, a moment behind the server.
     */
    private static void turns(GameTestHelper helper, int plot, int delay) {
        Scene scene = new Scene(helper, plot, "turner" + delay);
        Crafts crafts = Crafts.of(helper.getLevel().getServer());
        GameTestSequence sequence = helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            scene.build();
            // Rolled onto its side the deck is a wall: whoever stood on it comes down on this.
            for (int x = -6; x < WIDTH + 6; x++) {
                for (int z = -4; z < LENGTH + 4; z++) {
                    scene.set(x, -6, z, Blocks.BARRIER.defaultBlockState());
                }
            }
            scene.join(5.5, 1, 9.5, delay);
        });
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), scene::assemble);
        sequence = over(sequence, 40, t -> scene.client.tick(Vec3.ZERO), () -> {});
        sequence = over(sequence, 60, t -> {
            crafts.tilt(scene.craft, -20.0 / 60, 1, 0, 0);
            scene.client.tick(new Vec3(0, 0, t / 10 % 2 == 0 ? 0.1 : -0.1));
        }, () -> {});
        sequence = over(sequence, 30, t -> scene.client.tick(Vec3.ZERO), () -> {});
        sequence = over(sequence, 80, t -> {
            crafts.tilt(scene.craft, 90.0 / 80, 0, 0, 1);
            scene.client.tick(Vec3.ZERO);
        }, () -> {});
        over(sequence, 60, t -> scene.client.tick(Vec3.ZERO), () -> {
            var player = scene.client.server;
            int pulled = assy01.Aboard.timesPulledBack(player);
            Check.that(scene.client.connected(), "kicked while the craft turned");
            Check.that(pulled == 0, "pulled back " + pulled + " times while the craft turned");
            Check.that(!scene.client.inside(), "inside the craft");
            Check.that(scene.level.noCollision(player, player.getBoundingBox().deflate(1e-4)), "the server has them "
                    + "inside a block");
            Check.that(player.position().distanceTo(scene.client.body.position()) < 0.05, "apart, "
                    + player.position() + " " + scene.client.body.position());
            // And the server holds them out of the craft again: into the middle of a block of the deck.
            Vec3 into = deck(scene, 5.5, 6.5, -0.5).subtract(0, player.getBbHeight() / 2, 0);
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(into.x, into.y, into.z, false));
            Check.that(assy01.Aboard.timesPulledBack(player) == 1, "let into the craft once it was still, at "
                    + player.position());
            scene.end();
        }).thenSucceed();
    }

    /** What a player sees: a block with no model, or that does not say it has one, is a hole. */
    @GameTest(template = "empty", batch = "turns")
    public static void theMachineIsDrawn(GameTestHelper helper) {
        Check.that(Assy01.MACHINE.get().defaultBlockState().getRenderShape() == RenderShape.MODEL, "not drawn");
        for (String file : List.of("blockstates/machine.json", "models/block/machine.json")) {
            Check.that(Assy01.class.getResource("/assets/assy01/" + file) != null, "no " + file);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "turns", timeoutTicks = 900)
    public static void movesWhileTheCraftTurns(GameTestHelper helper) {
        turns(helper, 130, 1);
    }

    @GameTest(template = "empty", batch = "turnslate", timeoutTicks = 900)
    public static void movesWhileTheCraftTurnsWithDelay(GameTestHelper helper) {
        turns(helper, 131, 4);
    }

    private WalkTests() {}
}
