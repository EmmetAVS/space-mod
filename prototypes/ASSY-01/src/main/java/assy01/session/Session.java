package assy01.session;

import assy01.Assy01;
import assy01.Choice;
import assy01.Contents;
import assy01.Crafts;
import assy01.Fit;
import assy01.HeldCraft;
import assy01.Operation;
import assy01.census.Census;
import assy01.test.Players;
import assy01.test.SimClient;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

/**
 * The requester's session (R9). It runs by itself once the player has joined: each step brings the world
 * to what it needs, so that any step can be repeated or started from. {@code -Dassy01.session} is the
 * directory it writes to; with {@code -Dassy01.headless} the server plays the requester.
 */
@EventBusSubscriber(modid = Assy01.MOD_ID)
public final class Session {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String DIRECTORY = System.getProperty("assy01.session");
    private static final boolean HEADLESS = Boolean.getBoolean("assy01.headless");
    private static final int FIRST = Integer.getInteger("assy01.step", 1);
    private static final String PLAYER = "Requester";
    private static final int RATING = 30 * 20;

    /** Where the main structure is: nowhere yet, standing as blocks, or held. */
    private enum Where { NONE, BLOCKS, HELD }

    private enum Needs { FRESH, BLOCKS, HELD, NOTHING }

    /** One thing a step does; true once it is done. */
    private interface Act {
        boolean tick(int ticks);
    }

    private record Step(String slug, String title, Needs needs, boolean rate, Supplier<List<Act>> acts) {}

    private static Session current;
    private static int joinedFor;

    private final MinecraftServer server;
    private final Path directory;
    private final List<Step> steps = new ArrayList<>();
    private final List<Act> queue = new ArrayList<>();
    private int index;
    private int ticks;
    private int total;
    private int left;
    private boolean started;
    private boolean finished;
    private boolean rating;
    private int rated;
    private String text = "";

    private Where where = Where.NONE;
    private int craft;
    /** The box of the standing structure. */
    private BoundingBox box = World.DECK;
    /** The marked chest, and its place in the craft while it is held. */
    private BlockPos chest = World.CHEST;
    private BlockPos chestLocal = BlockPos.ZERO;
    private String chestHeld = "";
    /** The held cabin that is walked on, and where the player stood on it when the server stopped. */
    private int cabin;
    private Vector3d seat = new Vector3d();

    /** The client of the player without a window. */
    private static SimClient sim;
    private boolean simStepped;

    private Session(MinecraftServer server, Path directory) {
        this.server = server;
        this.directory = directory;
        define();
        load();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (DIRECTORY == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        ServerPlayer player = server.getPlayerList().getPlayerByName(PLAYER);
        if (player == null) {
            joinedFor = 0;
            if (HEADLESS && server.getTickCount() == 20) {
                // After a restart, back to where the player left, as a game would be.
                ServerPlayer joined = Files.exists(Path.of(DIRECTORY, "state.properties"))
                        ? Players.rejoin(server.overworld(), PLAYER)
                        : Players.join(server.overworld(), World.HOME.offset(17, 20, -12), PLAYER);
                sim = new SimClient(joined, 0);
            }
            return;
        }
        // Not before the client has had time to receive the world.
        if (++joinedFor < 60) {
            if (sim != null) {
                sim.follow();
            }
            return;
        }
        if (current == null || current.server != server) {
            current = new Session(server, Path.of(DIRECTORY));
            Messages.onKey = (from, key) -> {
                if (current != null) {
                    current.key(key);
                }
            };
        }
        current.simStepped = false;
        current.run(player);
        if (sim != null && !(current != null && current.simStepped)) {
            sim.follow();
        }
    }

    @SubscribeEvent
    static void chat(ServerChatEvent event) {
        if (current != null) {
            current.log("note", event.getRawText());
            event.getPlayer().sendSystemMessage(Component.literal("(noted at step " + (current.index + 1) + ")"));
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        current = null;
        joinedFor = 0;
        sim = null;
    }

    private ServerLevel level() {
        return server.overworld();
    }

    private ServerPlayer player() {
        return server.getPlayerList().getPlayerByName(PLAYER);
    }

    private Crafts crafts() {
        return Crafts.of(server);
    }

    private Step step() {
        return steps.get(index);
    }

    private void run(ServerPlayer player) {
        total++;
        boolean frozen = server.tickRateManager().isFrozen();
        try {
            if (!started) {
                started = true;
                World.load(level());
                log("check", "the panel's channel to the game "
                        + (player.connection.hasChannel(Messages.Panel.TYPE) ? "ok" : "DIFFERS it is not there"));
                begin(index);
            }
            if (!frozen && !finished) {
                if (queue.isEmpty()) {
                    finish("done", index + 1);
                } else if (queue.getFirst().tick(ticks++)) {
                    queue.removeFirst();
                    ticks = 0;
                    left = 0;
                }
            }
            if (finished && !frozen && ++ticks >= (HEADLESS ? 40 : 300)) {
                server.halt(false);
                current = null;
                return;
            }
        } catch (RuntimeException e) {
            LOG.error("ASSY-01 session, step {}", step().slug(), e);
            log("failure", String.valueOf(e));
            finish("failed", index + 1);
        }
        if (total % 10 == 0) {
            show(player);
            if (where == Where.BLOCKS && step().slug().contains("chest") || step().slug().equals("after")) {
                mark(chest);
            }
        }
    }

    private void show(ServerPlayer player) {
        boolean frozen = server.tickRateManager().isFrozen();
        Messages.send(player, finished
                ? new Messages.Panel(steps.size(), steps.size(), "Session complete",
                        "Thank you. The game closes by itself.", 0, false, false, true)
                : new Messages.Panel(index + 1, steps.size(), step().title(), text, (left + 19) / 20, frozen, rating,
                        false));
    }

    private void begin(int step) {
        index = step;
        save();
        queue.clear();
        ticks = 0;
        left = 0;
        rating = false;
        rated = 0;
        text = "Setting up…";
        log("step-start", step().slug());
        server.tickRateManager().setFrozen(false);
        ServerPlayer player = player();
        player.closeContainer();
        player.setGameMode(GameType.CREATIVE);
        player.removeAllEffects();
        queue.addAll(prepare(step().needs()));
        queue.addAll(step().acts().get());
        if (step().rate()) {
            queue.add(once(() -> {
                text = "Rate what you just saw: press 1 (broken) to 5 (as you would expect).";
                rating = true;
            }));
            queue.add(until(() -> HEADLESS || rated != 0, RATING, () -> {}));
        }
    }

    private void finish(String outcome, int next) {
        log("step-end", outcome);
        server.tickRateManager().setFrozen(false);
        if (next >= steps.size()) {
            finished = true;
            ticks = 0;
            log("session-end", "");
            show(player());
        } else {
            begin(next);
        }
    }

    private void key(Messages.Key key) {
        if (finished) {
            return;
        }
        switch (key.action()) {
            case Messages.Key.PAUSE -> {
                server.tickRateManager().setFrozen(!server.tickRateManager().isFrozen());
                log("pause", String.valueOf(server.tickRateManager().isFrozen()));
            }
            case Messages.Key.REPEAT -> finish("repeated", index);
            case Messages.Key.SKIP -> finish("skipped", index + 1);
            case Messages.Key.MARK -> log("mark", text);
            case Messages.Key.RATE -> {
                rated = key.value();
                log("rating", String.valueOf(key.value()));
            }
            default -> { }
        }
        if (current == this) {
            show(player());
        }
    }

    // What a step is made of.

    private Act once(Runnable action) {
        return ticks -> {
            action.run();
            return true;
        };
    }

    private Act say(String words) {
        return once(() -> text = words);
    }

    private Act wait(int seconds) {
        int length = HEADLESS ? 20 : seconds * 20;
        return ticks -> {
            left = length - ticks;
            return ticks >= length;
        };
    }

    /** Waits for the requester to have done something, and does {@code otherwise} if they do not. */
    private Act until(BooleanSupplier done, int timeout, Runnable otherwise) {
        return ticks -> {
            left = timeout - ticks;
            if (done.getAsBoolean()) {
                return true;
            }
            if (ticks >= timeout) {
                log("not-done", text);
                otherwise.run();
                return true;
            }
            return false;
        };
    }

    private boolean open() {
        ServerPlayer player = player();
        return player.containerMenu != player.inventoryMenu;
    }

    private void openChest() {
        var state = level().getBlockState(chest);
        player().openMenu(state.getMenuProvider(level(), chest));
    }

    private void mark(BlockPos at) {
        level().sendParticles(player(), ParticleTypes.END_ROD, true, at.getX() + 0.5, at.getY() + 1.6,
                at.getZ() + 0.5, 3, 0.05, 0.3, 0.05, 0);
    }

    private Act look(Vector3d from, Vector3d at) {
        return once(() -> {
            ServerPlayer player = player();
            Vector3d to = new Vector3d(at).sub(from);
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
            teleport(player, from, yaw, pitch);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        });
    }

    private void teleport(ServerPlayer player, Vector3d to, float yaw, float pitch) {
        player.teleportTo(level(), to.x, to.y, to.z, yaw, pitch);
        // The game measures movement from where the player was at the last tick, and a teleport does not change
        // that: their answer from the new place would be refused as moving too quickly.
        player.connection.resetPosition();
    }

    /**
     * Turns the cabin under the player. Without a window their client paces to and fro meanwhile: it is one who
     * moves while the craft turns that the server's check might put back. As slow as with the requester, or the
     * turning floor pushes the player out nearly every tick and little of their movement is checked.
     */
    private Act turn(Quaterniond attitude, int seconds) {
        Act flight = flight(this::cabin, cabinAt(), attitude, seconds * 20);
        return ticks -> {
            boolean done = flight.tick(ticks);
            if (HEADLESS) {
                step(new Vec3(0, 0, ticks / 10 % 2 == 0 ? 0.1 : -0.1));
            }
            return done;
        };
    }

    private static Vector3d point(double x, double y, double z) {
        return new Vector3d(x, World.GROUND + y, z);
    }

    /** Moves and turns the craft over some seconds, so that it is seen to move. */
    private Act fly(Supplier<HeldCraft> which, Vector3d target, Quaterniond attitude, int seconds) {
        return flight(which, target, attitude, HEADLESS ? 10 : seconds * 20);
    }

    private Act flight(Supplier<HeldCraft> which, Vector3d target, Quaterniond attitude, int length) {
        Vector3d from = new Vector3d();
        Quaterniond turned = new Quaterniond();
        return ticks -> {
            HeldCraft held = which.get();
            if (ticks == 0) {
                from.set(held.center);
                turned.set(held.attitude);
            }
            double part = Math.min(1, (ticks + 1) / (double) length);
            Vector3d now = new Vector3d(from).lerp(target, part);
            crafts().move(held, now.x - held.center.x, now.y - held.center.y, now.z - held.center.z);
            // Set, not added up, so that a quarter turn ends exactly there.
            held.attitude.set(turned).slerp(attitude, part);
            crafts().tilt(held, 0, 0, 1, 0);
            return part >= 1;
        };
    }

    private HeldCraft main() {
        return crafts().get(craft);
    }

    // Operations, each counted before and after.

    /** The census must be the same afterwards, but for plants that gave way and the items they became. */
    private void counted(String what, List<Fit.Drop> drops, Supplier<Operation.Result> operation) {
        Census before = World.census(level());
        for (Fit.Drop drop : drops) {
            before = before.plus(new Census().saved(drop.stack().save(level().registryAccess())));
        }
        long began = System.nanoTime();
        Operation.Result result = operation.get();
        double milliseconds = (System.nanoTime() - began) / 1e6;
        Census after = World.census(level());
        // By block and not by state: a craft that comes down turned has its blocks' states turned.
        List<String> differences = byBlock(before).difference(byBlock(after)).stream()
                .filter(line -> !(line.startsWith("block ") && line.matches(".*(short_grass|tall_grass|poppy|dandelion).*")))
                .toList();
        log("operation", String.format(Locale.ROOT, "%s ms=%.1f done=%s message=%s", what, milliseconds,
                result.done(), result.message()));
        log("check", what + (differences.isEmpty() ? " ok" : " DIFFERS " + String.join("; ", differences)));
        if (!result.done()) {
            throw new IllegalStateException(what + ": " + result.message());
        }
    }

    private static Census byBlock(Census census) {
        Census out = new Census().plus(census);
        out.blocks.clear();
        census.blocks.forEach((state, count) -> out.blocks.merge(state.replaceAll("\\[.*", ""), count, Long::sum));
        return out;
    }

    private void assemble() {
        var chosen = Choice.box(level(), new BlockPos(box.minX(), box.minY(), box.minZ()),
                new BlockPos(box.maxX(), box.maxY(), box.maxZ()));
        if (!chosen.refusals().isEmpty()) {
            throw new IllegalStateException(String.join("; ", chosen.refusals()));
        }
        chestHeld = contents(chest);
        BlockPos corner = new BlockPos(chosen.positions().stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                chosen.positions().stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                chosen.positions().stream().mapToInt(BlockPos::getZ).min().orElseThrow());
        chestLocal = chest.subtract(corner);
        counted("assemble " + chosen.positions().size() + " blocks", List.of(), () -> {
            Operation.Result result = Operation.assemble(level(), chosen.positions());
            craft = result.craft();
            return result;
        });
        where = Where.HELD;
        save();
    }

    private void disassemble() {
        HeldCraft held = main();
        Fit.Plan plan = Fit.plan(level(), held.contents, held.center, held.attitude, null);
        if (!plan.inTheWay().isEmpty()) {
            throw new IllegalStateException(plan.inTheWay().size() + " blocks are in the way");
        }
        counted("disassemble", plan.drops(), () -> Operation.disassemble(crafts(), craft, null));
        Contents placing = plan.placing();
        BlockPos origin = placing.origin();
        box = BoundingBox.encapsulatingPositions(placing.cells().stream().map(c -> origin.offset(c.local())).toList())
                .orElseThrow();
        chest = origin.offset(plan.turn().apply(chestLocal));
        where = Where.BLOCKS;
        save();
        String now = contents(chest);
        log("check", "the marked chest " + (now.equals(chestHeld) ? "ok" : "DIFFERS " + chestHeld + " / " + now));
    }

    private String contents(BlockPos at) {
        BlockEntity entity = level().getBlockEntity(at);
        if (!(entity instanceof Container container)) {
            return "no container";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (!container.getItem(i).isEmpty()) {
                out.append(i).append(':').append(container.getItem(i).save(level().registryAccess())).append(' ');
            }
        }
        return out.toString();
    }

    private List<Act> prepare(Needs needs) {
        List<Act> out = new ArrayList<>();
        if (needs == Needs.NOTHING) {
            return out;
        }
        if (where == Where.HELD && main() == null) {
            log("check", "the held craft " + craft + " DIFFERS it is missing");
            where = Where.NONE;
        }
        if (needs == Needs.FRESH || where == Where.NONE) {
            List<Runnable> loads = new ArrayList<>();
            out.add(once(() -> {
                World.clear(level());
                loads.addAll(World.build(level()));
                box = World.DECK;
                chest = World.CHEST;
                where = Where.BLOCKS;
                save();
            }));
            // Multi-blocks and networks form first, then they are given something to do.
            out.add(ticks -> ticks >= 60);
            out.add(once(() -> loads.forEach(Runnable::run)));
            out.add(ticks -> ticks >= 60);
        }
        out.add(once(() -> {
            if (needs == Needs.HELD && where == Where.BLOCKS) {
                assemble();
            } else if (needs != Needs.HELD && where == Where.HELD) {
                crafts().move(main(), landing().x - main().center.x, 0, landing().z - main().center.z);
                World.discardItems(level());
                disassemble();
            }
        }));
        return out;
    }

    private static Vector3d landing() {
        return point(80, 14, 14);
    }

    private static Quaterniond quarter() {
        return new Quaterniond().rotationY(Math.toRadians(-90));
    }

    private void define() {
        Vector3d overHome = point(17, 16, -14);
        Vector3d home = point(17, 2, 11);
        Vector3d overLanding = point(80, 22, -22);
        Vector3d landed = point(80, 2, 12);

        step("look", "The structure", Needs.FRESH, false, () -> List.of(
                look(overHome, home),
                say("This is the structure: a deck with filled chests, vanilla machines and one setup each of "
                        + "Mekanism, Create, Applied Energistics 2 and Immersive Engineering. Fly around and look. "
                        + "Press M whenever something looks wrong."),
                wait(60)));
        step("open-chest", "What is in the chest", Needs.BLOCKS, false, () -> List.of(
                look(point(2.5, 5, -3), point(2.5, 1, 2)),
                say("Open the chest under the white sparks (right click), look at what is in it, and close it."),
                until(() -> HEADLESS || open(), 90 * 20, () -> {}),
                once(() -> {
                    if (HEADLESS) {
                        openChest();
                    }
                }),
                once(() -> log("chest", "opened")),
                until(() -> HEADLESS || !open(), 90 * 20, () -> player().closeContainer())));
        step("assemble-open-chest", "Assembly with a chest open", Needs.BLOCKS, true, () -> List.of(
                say("Open the same chest again and leave it open. A few seconds later the whole structure is taken "
                        + "out of the world."),
                until(() -> HEADLESS || open(), 60 * 20, () -> {}),
                once(() -> {
                    if (HEADLESS) {
                        openChest();
                    }
                }),
                wait(4),
                once(this::assemble),
                once(() -> log("check", "the chest closed " + (open() ? "DIFFERS it stayed open" : "ok"))),
                say("The chest closed because its block is no longer there. What you see now is the held craft."),
                wait(10)));
        step("held", "The held craft", Needs.HELD, true, () -> List.of(
                look(point(-10, 14, -12), point(17, 3, 11)),
                say("The structure is now one object. Fly around and through it. Liquids are not drawn, and some "
                        + "parts of other mods' machines look plain or are missing: mark (M) what else looks wrong."),
                wait(45)));
        step("move", "Moving it", Needs.HELD, true, () -> List.of(
                look(point(48, 34, -36), point(48, 5, 12)),
                say("The craft rises, crosses to open ground and turns a quarter."),
                fly(this::main, point(17, 18, 11), new Quaterniond(), 4),
                fly(this::main, landing(), quarter(), 10),
                wait(3)));
        step("land", "Putting it back", Needs.HELD, true, () -> List.of(
                once(() -> {
                    if (main().center.distance(landing()) > 0.01) {
                        crafts().move(main(), landing().x - main().center.x, landing().y - main().center.y,
                                landing().z - main().center.z);
                        main().attitude.set(quarter());
                        crafts().tilt(main(), 0, 0, 1, 0);
                    }
                    grass();
                }),
                look(overLanding, landed),
                say("Grass and flowers grow under the craft. Watch them: it comes straight down, the grass goes, "
                        + "and each flower becomes an item."),
                wait(10),
                once(this::disassemble),
                wait(15)));
        step("after", "The chest and the machines afterwards", Needs.BLOCKS, true, () -> List.of(
                look(point(80, 14, -16), point(80, 2, 12)),
                say("Find the chest under the white sparks, open it and check that it holds what it held. Then look "
                        + "at the machines: the furnace, the belts and wheels, the lights. Are they as they were and "
                        + "running?"),
                wait(90)));
        step("occupied", "A place that is taken", Needs.BLOCKS, true, () -> List.of(
                once(this::assemble),
                once(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(44, World.GROUND, 45, 46, World.GROUND + 14, 47)) {
                        level().setBlock(pos, Blocks.RED_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }),
                look(point(20, 30, 20), point(48, 4, 46)),
                say("The craft moves to where a red pillar stands and is asked to come down there."),
                fly(this::main, point(48, 12, 46), new Quaterniond(), 6),
                once(this::refused),
                say("It was refused and nothing changed. Red dust marks the blocks in the way."),
                wait(20),
                say("Now it goes back to open ground and is put down."),
                fly(this::main, landing(), quarter(), 6),
                once(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(44, World.GROUND, 45, 46, World.GROUND + 14, 47)) {
                        level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    disassemble();
                }),
                wait(5)));
        fallen();
        walk();
        step("restart", "Restart while held", Needs.HELD, false, () -> List.of(
                once(() -> crafts().move(main(), 17 - main().center.x, World.GROUND + 16 - main().center.y,
                        11 - main().center.z)),
                once(() -> main().attitude.identity()),
                once(() -> crafts().tilt(main(), 0, 0, 1, 0)),
                once(this::ensureCabin),
                once(() -> stand(ROOF)),
                say("You stand on the roof of the cabin, and the structure is held beside you. The server now stops "
                        + "and starts again; your game joins it again by itself. Do nothing."),
                stroll(10, ROOF, List.of()),
                once(() -> {
                    seat = new Vector3d(player().getX(), player().getY(), player().getZ()).sub(cabin().center);
                    log("restart", "stopping with craft " + craft + " and cabin " + cabin);
                    index++;
                    save();
                    index--;
                    server.halt(false);
                }),
                // Until the server has stopped.
                ticks -> false));
        step("after-restart", "After the restart", Needs.HELD, true, () -> List.of(
                once(() -> log("check", "after the restart the craft " + craft
                        + (main() != null ? " is there ok" : " is DIFFERS missing"))),
                say("The same two crafts should be where you left them, and you still standing on the cabin."),
                stroll(15, null, List.of()),
                once(() -> {
                    ServerPlayer player = player();
                    double moved = cabin() == null ? Double.NaN : new Vector3d(player.getX(), player.getY(),
                            player.getZ()).sub(cabin().center).distance(seat);
                    // The requester may have walked off meanwhile; without a window, nobody does.
                    log("check", "after the restart the player is " + String.format(Locale.ROOT, "%.2f", moved)
                            + " from where they stood on the cabin" + (!HEADLESS || moved < 0.5 && supported()
                                    ? " ok" : " DIFFERS"));
                }),
                look(point(-10, 26, -14), point(17, 14, 11)),
                say("Now the structure is put back on the ground."),
                fly(this::main, landing(), quarter(), 5),
                once(this::disassemble),
                look(overLanding, landed),
                wait(20)));
    }

    // Walking on a held craft (R13). Points are in the cabin's own frame, from its floor's near left corner.

    private static final Vector3d PORCH = new Vector3d(4.5, 1, -1);
    private static final Vector3d ROOF = new Vector3d(4.5, 5, 7);
    /** On the inside of the wall that is underneath once the cabin lies on that side. */
    private static final Vector3d ON_WALL = new Vector3d(1, 2, 5);
    private static final double CABIN_HEIGHT = 18;

    private void walk() {
        step("walk", "Walking on a held craft", Needs.NOTHING, true, () -> List.of(
                once(this::ensureCabin),
                once(() -> stand(PORCH)),
                say("This cabin is a held craft, in mid-air, and you no longer fly. Walk in through the door, walk "
                        + "into the walls, jump, and climb the stairs to the roof. If you fall off you are put "
                        + "back."),
                wait(3),
                stroll(75, PORCH, List.of(
                        new double[] {4.5, 2, 1}, new double[] {-2, 2, 1.3}, new double[] {7.5, 2, 1},
                        new double[] {7.5, 7.5, 5}, new double[] {4.5, 7.5, 5})),
                turn(new Quaterniond().rotationX(Math.toRadians(-20)), 3),
                once(() -> stand(new Vector3d(4.5, 1.4, 4))),
                say("Now it leans 20 degrees. Walk up and down the floor, and stand still on the slope."),
                slope(45),
                turn(new Quaterniond().rotationZ(Math.toRadians(90)), 4),
                once(() -> stand(ON_WALL)),
                say("It lies on its side: what was a wall is now the floor. Walk on it."),
                slope(30),
                turn(new Quaterniond(), 3),
                once(() -> stand(ROOF)),
                say("Stand still on the roof while the cabin moves; then walk about while it goes on moving."),
                wait(3),
                ride(new Vector3d(cabinAt()).add(12, 4, -6), 8),
                ride(cabinAt(), 8),
                once(() -> log("check", "on the cabin after it has moved " + (!HEADLESS || supported()
                        ? "ok" : "DIFFERS not standing on it")))));
    }

    private static Vector3d cabinAt() {
        return point(44.5, CABIN_HEIGHT, 63);
    }

    private HeldCraft cabin() {
        return crafts().get(cabin);
    }

    /** Builds, takes and lifts the cabin if there is none, and sets it level where it is walked on. */
    private void ensureCabin() {
        if (cabin == 0 || cabin() == null || cabin == craft) {
            for (BlockPos pos : BlockPos.betweenClosed(World.CABIN.offset(0, 0, -2), World.CABIN.offset(8, 5, 10))) {
                level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            World.buildCabin(level());
            var chosen = Choice.box(level(), World.CABIN.offset(0, 0, -2), World.CABIN.offset(8, 4, 10));
            counted("assemble the cabin", List.of(), () -> {
                Operation.Result result = Operation.assemble(level(), chosen.positions());
                cabin = result.craft();
                return result;
            });
        }
        HeldCraft held = cabin();
        Vector3d to = cabinAt();
        crafts().move(held, to.x - held.center.x, to.y - held.center.y, to.z - held.center.z);
        held.attitude.identity();
        crafts().tilt(held, 0, 0, 1, 0);
        save();
    }

    /** Where a point of the cabin's frame is in the world now. */
    private Vector3d onCabin(Vector3d local) {
        HeldCraft held = cabin();
        BlockPos origin = held.contents.origin();
        Vector3d out = new Vector3d(local).add(World.CABIN.getX() - origin.getX(), World.CABIN.getY() - origin.getY(),
                World.CABIN.getZ() - origin.getZ()).sub(Fit.middle(held.contents));
        return held.attitude.transform(out).add(held.center);
    }

    /** Puts the player on the cabin, on foot: no flying, and nothing that a fall could do to them. */
    private void stand(Vector3d local) {
        ServerPlayer player = player();
        player.setGameMode(GameType.ADVENTURE);
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 4,
                false, false));
        Vector3d to = onCabin(local);
        teleport(player, new Vector3d(to).add(0, 0.4, 0), 0, 15);
    }

    /** Whether something is right under the player's feet. */
    private boolean supported() {
        ServerPlayer player = player();
        return !level().noCollision(player, player.getBoundingBox().move(0, -0.05, 0));
    }

    private void rescue(Vector3d local) {
        if (local != null && player().getY() < cabin().center.y - 10) {
            log("fell", "put back on the cabin");
            stand(local);
        }
    }

    private void step(Vec3 walk) {
        sim.tick(walk);
        simStepped = true;
    }

    /**
     * The requester walks about for a while. Without a window the player walks the route instead: each entry
     * is a place in the level cabin's frame, x and z, and the height it should end at.
     */
    private Act stroll(int seconds, Vector3d back, List<double[]> route) {
        int[] leg = new int[1];
        int[] spent = new int[1];
        return ticks -> {
            if (!HEADLESS) {
                left = seconds * 20 - ticks;
                rescue(back);
                return ticks >= seconds * 20;
            }
            if (ticks < 30) {
                step(Vec3.ZERO);
                return false;
            }
            if (leg[0] >= route.size()) {
                step(Vec3.ZERO);
                if (ticks < 30 + seconds) {
                    return false;
                }
                log("check", "standing on the cabin " + (supported() && !sim.inside() ? "ok" : "DIFFERS"));
                return true;
            }
            double[] to = route.get(leg[0]);
            Vector3d goal = onCabin(new Vector3d(to[0], to[2], to[1]));
            double dx = goal.x - sim.position().x;
            double dz = goal.z - sim.position().z;
            double far = Math.hypot(dx, dz);
            // The second entry of a route ends against the wall: it is walked until it gets no further.
            boolean wall = to[0] < 0;
            if (wall ? spent[0] >= 40 : far < 0.1) {
                double x = sim.position().x - onCabin(new Vector3d(0, 0, 0)).x;
                double y = sim.position().y - onCabin(new Vector3d(0, 0, 0)).y;
                boolean good = wall ? Math.abs(x - to[2]) < 0.02 : Math.abs(y - to[2]) < 0.02;
                log("check", String.format(Locale.ROOT, "walked to %.2f up %.2f %s", x, y, good ? "ok"
                        : "DIFFERS expected " + to[2]));
                leg[0]++;
                spent[0] = 0;
                return false;
            }
            if (++spent[0] > 200) {
                log("check", "walking DIFFERS stopped " + far + " short of leg " + leg[0]);
                return true;
            }
            step(new Vec3(dx / far * Math.min(0.15, far), 0, dz / far * Math.min(0.15, far)));
            return false;
        };
    }

    /** Walking on a slope or a wall: without a window, a block each way and then standing still. */
    private Act slope(int seconds) {
        Vector3d still = new Vector3d();
        return ticks -> {
            if (!HEADLESS) {
                left = seconds * 20 - ticks;
                rescue(new Vector3d(4.5, 2.5, 4));
                return ticks >= seconds * 20;
            }
            if (ticks < 30) {
                step(Vec3.ZERO);
            } else if (ticks < 50) {
                step(new Vec3(0, 0, ticks < 40 ? 0.1 : -0.1));
            } else {
                if (ticks == 60) {
                    still.set(sim.position().x, sim.position().y, sim.position().z);
                }
                step(Vec3.ZERO);
            }
            if (ticks < 100) {
                return false;
            }
            double slid = still.distance(sim.position().x, sim.position().y, sim.position().z);
            log("check", String.format(Locale.ROOT, "standing on the slope, slid %.3f %s", slid,
                    slid < 0.01 && supported() && !sim.inside() ? "ok" : "DIFFERS"));
            return true;
        };
    }

    /** The cabin flies to {@code target} with the player on its roof. */
    private Act ride(Vector3d target, int seconds) {
        Act flight = fly(this::cabin, target, new Quaterniond(), seconds);
        int[] flown = new int[1];
        boolean[] there = new boolean[1];
        return ticks -> {
            left = seconds * 20 - ticks;
            if (!HEADLESS) {
                rescue(ROOF);
                return flight.tick(flown[0]++);
            }
            if (!there[0]) {
                there[0] = flight.tick(flown[0]++);
            }
            step(Vec3.ZERO);
            // A moment more, for the last move to have gone there and back.
            return there[0] && ticks >= flown[0] + 10;
        };
    }

    /** The tower: tipped over onto props, which the requester breaks, then put back on its side. */
    private void fallen() {
        int[] tower = new int[1];
        List<BlockPos> props = new ArrayList<>();
        Vector3d center = point(1.5, 4.5, 61.5);
        // One block above the ground once it lies.
        Vector3d fallen = point(1.5, 2.5, 61.5);
        Quaterniond lying = new Quaterniond().rotationZ(Math.toRadians(-90));
        step("fallen", "A fallen craft", Needs.NOTHING, true, () -> List.of(
                once(() -> {
                    for (HeldCraft other : List.copyOf(crafts().all())) {
                        if (other.id != craft) {
                            crafts().discard(other);
                        }
                    }
                    for (BlockPos pos : BlockPos.betweenClosed(-8, World.GROUND, 55, 14, World.GROUND + 12, 68)) {
                        level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    World.buildTower(level());
                    props.clear();
                }),
                look(point(2, 10, 46), point(2, 3, 61)),
                say("A small tower with a chest in it. It is taken as a craft, and falls over."),
                wait(5),
                once(() -> {
                    var chosen = Choice.box(level(), World.TOWER, World.TOWER.offset(2, 8, 2));
                    counted("assemble the tower", List.of(), () -> {
                        Operation.Result result = Operation.assemble(level(), chosen.positions());
                        tower[0] = result.craft();
                        return result;
                    });
                }),
                once(() -> {
                    HeldCraft held = crafts().get(tower[0]);
                    crafts().move(held, center.x - held.center.x, center.y - held.center.y,
                            center.z - held.center.z);
                }),
                fly(() -> crafts().get(tower[0]), fallen, lying, 5),
                once(() -> props(crafts().get(tower[0]), props)),
                say("It rests on orange props, which stand where some of its blocks would go: putting it back is "
                        + "refused. Break the props marked with red dust (left click on each)."),
                once(() -> {
                    Operation.Result result = Operation.disassemble(crafts(), tower[0], null);
                    log("check", "put back onto the props "
                            + (result.done() ? "DIFFERS it was not refused" : "ok refused"));
                    Marks.set(level(), result.inTheWay(), 180 * 20);
                }),
                once(() -> {
                    if (HEADLESS) {
                        props.forEach(pos -> player().gameMode.destroyBlock(pos));
                    }
                }),
                until(() -> props.stream().allMatch(pos -> level().getBlockState(pos).isAir()), 120 * 20,
                        () -> props.forEach(pos -> level().setBlock(pos, Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_CLIENTS))),
                once(() -> Marks.set(level(), List.of(), 0)),
                say("The way is clear: it comes down lying on its side."),
                wait(3),
                once(() -> {
                    HeldCraft held = crafts().get(tower[0]);
                    Fit.Plan plan = Fit.plan(level(), held.contents, held.center, held.attitude, null);
                    counted("disassemble the tower lying", plan.drops(),
                            () -> Operation.disassemble(crafts(), tower[0], null));
                    log("check", "the tower came down " + (plan.turn().lying() ? "on its side ok" : "DIFFERS upright"));
                }),
                say("Look at it lying there. Its chest is under the hole on top: open it if you like."),
                wait(30)));
    }

    /** Four props under the corners of the lying craft, their tops where its lowest blocks would be. */
    private void props(HeldCraft held, List<BlockPos> tops) {
        Fit.Plan plan = Fit.plan(level(), held.contents, held.center, held.attitude, null);
        var turn = plan.turn();
        BlockPos start = Fit.start(held.contents, held.center, held.attitude, turn);
        List<BlockPos> targets = held.contents.cells().stream().map(c -> start.offset(turn.apply(c.local()))).toList();
        int lowest = targets.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        List<BlockPos> bottom = targets.stream().filter(p -> p.getY() == lowest).toList();
        tops.clear();
        for (Comparator<BlockPos> corner : List.<Comparator<BlockPos>>of(
                Comparator.comparingInt(p -> p.getX() + p.getZ()), Comparator.comparingInt(p -> -p.getX() - p.getZ()),
                Comparator.comparingInt(p -> p.getX() - p.getZ()), Comparator.comparingInt(p -> p.getZ() - p.getX()))) {
            BlockPos top = bottom.stream().min(corner).orElseThrow();
            if (!tops.contains(top)) {
                tops.add(top);
                for (int y = World.GROUND; y <= top.getY(); y++) {
                    level().setBlock(top.atY(y), Blocks.ORANGE_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private void refused() {
        Census before = World.census(level());
        Operation.Result result = Operation.disassemble(crafts(), craft, null);
        List<String> differences = before.difference(World.census(level()));
        log("check", "the occupied place " + (!result.done() && differences.isEmpty()
                ? "ok refused: " + result.message() : "DIFFERS " + result.message() + " " + differences));
        Marks.set(level(), result.inTheWay(), 30 * 20);
    }

    private void grass() {
        for (int x = 66; x <= 94; x++) {
            for (int z = -8; z <= 33; z++) {
                BlockPos pos = new BlockPos(x, World.GROUND, z);
                if (!level().getBlockState(pos).isAir()) {
                    continue;
                }
                var plant = (x + 2 * z) % 13 == 0 ? Blocks.POPPY : (2 * x + z) % 17 == 0 ? Blocks.DANDELION
                        : (x + z) % 2 == 0 ? Blocks.SHORT_GRASS : null;
                if (plant != null) {
                    level().setBlock(pos, plant.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    private void step(String slug, String title, Needs needs, boolean rate, Supplier<List<Act>> acts) {
        steps.add(new Step(slug, title, needs, rate, acts));
    }

    // What carries over a restart, and from one run of the script to the next.

    private void log(String event, String detail) {
        String line = System.currentTimeMillis() + "\t" + (index + 1) + "\t" + step().slug() + "\t" + event + "\t"
                + detail.replace('\t', ' ').replace('\n', ' ') + "\n";
        LOG.info("ASSY01 session: {}", line.strip());
        try {
            Files.writeString(directory.resolve("session.tsv"), line, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void save() {
        Properties out = new Properties();
        out.setProperty("step", String.valueOf(index));
        out.setProperty("where", where.name());
        out.setProperty("craft", String.valueOf(craft));
        out.setProperty("box", box.minX() + "," + box.minY() + "," + box.minZ() + "," + box.maxX() + "," + box.maxY()
                + "," + box.maxZ());
        out.setProperty("chest", String.valueOf(chest.asLong()));
        out.setProperty("chestLocal", String.valueOf(chestLocal.asLong()));
        out.setProperty("chestHeld", chestHeld);
        out.setProperty("cabin", String.valueOf(cabin));
        out.setProperty("seat", seat.x + "," + seat.y + "," + seat.z);
        try (Writer writer = Files.newBufferedWriter(directory.resolve("state.properties"))) {
            out.store(writer, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void load() {
        Path file = directory.resolve("state.properties");
        if (!Files.exists(file)) {
            index = Math.max(0, Math.min(FIRST - 1, steps.size() - 1));
            return;
        }
        Properties in = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            in.load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        index = Integer.parseInt(in.getProperty("step"));
        where = Where.valueOf(in.getProperty("where"));
        craft = Integer.parseInt(in.getProperty("craft"));
        int[] b = java.util.Arrays.stream(in.getProperty("box").split(",")).mapToInt(Integer::parseInt).toArray();
        box = new BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5]);
        chest = BlockPos.of(Long.parseLong(in.getProperty("chest")));
        chestLocal = BlockPos.of(Long.parseLong(in.getProperty("chestLocal")));
        chestHeld = in.getProperty("chestHeld");
        cabin = Integer.parseInt(in.getProperty("cabin", "0"));
        double[] at = java.util.Arrays.stream(in.getProperty("seat", "0,0,0").split(","))
                .mapToDouble(Double::parseDouble).toArray();
        seat = new Vector3d(at[0], at[1], at[2]);
    }
}
