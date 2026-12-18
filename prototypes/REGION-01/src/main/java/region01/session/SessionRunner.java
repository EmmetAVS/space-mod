package region01.session;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import region01.Refused;
import region01.Region;
import region01.RegionLog;
import region01.RegionManager;
import region01.math.Scenarios;
import region01.net.Payloads;
import spacemod.SpaceMod;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/**
 * Carries out the session's steps (spec R5): the players watch, and use keys to pause, repeat, skip,
 * mark and rate. Everything goes through the same methods as the {@code /region01} commands.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SessionRunner {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String REGION = "s";
    private static final double RATING_SECONDS = 8;
    /** Setting a step up takes at most this many ticks, or it is skipped as failed. */
    private static final int SETUP_LIMIT = 2_400;

    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("region01_session", Comparator.comparingLong(ChunkPos::toLong));

    private enum Phase { TELEPORT, SPAWN, SEAT, SETTLE, RUN, RATE, DONE }

    /**
     * @param players the two players' names
     * @param tickSeconds how much step time a server tick is, or 0 for wall time
     * @param sprintScale multiplies the steps' sprints
     * @param live whether this is the requester's session: it loads no chunks itself and stops the
     *        server at the end
     */
    public record Config(List<String> players, double tickSeconds, double sprintScale, boolean live) {}

    private static SessionRunner current;

    private final MinecraftServer server;
    private final Config config;
    private final List<SessionSteps.Step> steps = SessionSteps.all();
    private int index;
    private Phase phase;
    private int phaseTicks;
    private int attempt;
    private double elapsed;
    private long lastNanos = System.nanoTime();
    private boolean paused;
    private boolean sprintRequested;
    private final List<SessionSteps.Timed> pending = new ArrayList<>();
    private final Map<String, CraftEntity> craft = new LinkedHashMap<>();
    private final Map<String, Integer> ratings = new LinkedHashMap<>();
    private int marks;
    private long startT;
    private long startWall;
    private Vec3 anchor;
    private ChunkPos held;
    private Scenarios.Pair pair;
    private final List<String> failures = new ArrayList<>();
    private PrintWriter summary;

    private SessionRunner(MinecraftServer server, Config config) {
        this.server = server;
        this.config = config;
    }

    public static SessionRunner start(MinecraftServer server, Config config, int fromStep) {
        stop();
        SessionRunner runner = new SessionRunner(server, config);
        runner.index = Math.max(0, Math.min(fromStep - 1, runner.steps.size() - 1));
        runner.open();
        current = runner;
        return runner;
    }

    public static void stop() {
        if (current != null) {
            current.close();
            current = null;
        }
    }

    public boolean finished() {
        return phase == Phase.DONE;
    }

    /** The label of the step that is running, or "" while none is. */
    public String running() {
        return phase == Phase.RUN ? label() : "";
    }

    /** What went wrong so far, for the headless run of the step list. */
    public List<String> failures() {
        return failures;
    }

    private RegionManager regions() {
        return RegionManager.of(server);
    }

    private ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    private ServerPlayer player(String letter) {
        return server.getPlayerList().getPlayerByName(config.players().get(letter.equals("A") ? 0 : 1));
    }

    private void open() {
        RegionManager regions = regions();
        if (!regions.log().running()) {
            regions.log().start(server, "session");
        }
        try {
            Path directory = RegionLog.directory(server);
            Files.createDirectories(directory);
            summary = new PrintWriter(Files.newBufferedWriter(directory.resolve("session-summary.csv")), true);
            summary.println("step,slug,attempt,start_t_us,end_t_us,start_wall_us,end_wall_us,outcome,rating_A,"
                    + "rating_B,marks");
        } catch (IOException e) {
            LOG.error("No session summary", e);
        }
        enter(Phase.TELEPORT);
    }

    private void close() {
        if (summary != null) {
            summary.close();
        }
        server.tickRateManager().stopSprinting();
        release();
        regions().log().stop();
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void tick() {
        long nanos = System.nanoTime();
        double dt = config.tickSeconds() > 0 ? config.tickSeconds() : (nanos - lastNanos) / 1e9;
        lastNanos = nanos;
        if (phase == Phase.DONE) {
            done(dt);
            return;
        }
        if (player("A") == null || player("B") == null) {
            // Someone has gone: wait, and let the step be repeated once they are back.
            paused = true;
            return;
        }
        phaseTicks++;
        if ((phase == Phase.TELEPORT || phase == Phase.SPAWN || phase == Phase.SEAT || phase == Phase.SETTLE)
                && phaseTicks > SETUP_LIMIT) {
            fail("setting up took too long in phase " + phase);
            finishStep("failed", index + 1);
            return;
        }
        try {
            switch (phase) {
                case TELEPORT -> teleport();
                case SPAWN -> spawn();
                case SEAT -> seat();
                case SETTLE -> settle();
                case RUN -> run(dt);
                case RATE -> rate(dt);
                default -> { }
            }
        } catch (Refused refused) {
            fail(refused.getMessage());
            finishStep("failed", index + 1);
            return;
        }
        if (server.getTickCount() % 10 == 0) {
            show();
        }
    }

    private void fail(String reason) {
        String what = "step " + (index + 1) + " (" + steps.get(index).slug() + "): " + reason;
        failures.add(what);
        LOG.error("REGION-01 session: {}", what);
        regions().event(null, "session-failure", what);
    }

    private SessionSteps.Step step() {
        return steps.get(index);
    }

    private void teleport() {
        server.tickRateManager().stopSprinting();
        setDelay(0, 0);
        for (String letter : new String[] {"A", "B"}) {
            player(letter).stopRiding();
        }
        for (Region region : List.copyOf(regions().regions())) {
            regions().remove(region.name());
        }
        craft.values().forEach(CraftEntity::discard);
        craft.clear();
        attempt++;
        // A fresh patch of space each time, so that nothing left behind by an earlier step is met.
        double x = step().place() == SessionSteps.Place.FAR ? Scenarios.FAR_ANCHOR + 0.5 : 1000.5;
        double y = step().place() == SessionSteps.Place.HIGH ? 290 : 128;
        anchor = new Vec3(x, y, 1000.5 + 4000 * attempt);
        Vector3 d = separation();
        for (String letter : new String[] {"A", "B"}) {
            ServerPlayer player = player(letter);
            double side = letter.equals("A") ? -0.5 : 0.5;
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            player.teleportTo(space(), anchor.x + side * d.x(), anchor.y + side * d.y() + 6,
                    anchor.z + side * d.z(), 0, 0);
        }
        show();
        enter(Phase.SPAWN);
    }

    /**
     * For the headless run only: a test server with nothing else to do ticks faster than it loads
     * chunks, so the patch is loaded at once and held. The requester's session loads what its two
     * players load.
     */
    private void hold() {
        release();
        held = new ChunkPos(BlockPos.containing(anchor));
        space().getChunkSource().addRegionTicket(TICKET, held, 8, held);
        ChunkPos.rangeClosed(held, 8).forEach(chunk -> space().getChunk(chunk.x, chunk.z));
    }

    private void release() {
        if (held != null) {
            space().getChunkSource().removeRegionTicket(TICKET, held, 8, held);
            held = null;
        }
    }

    /** Native B − A at the start of the step's scenario. */
    private Vector3 separation() {
        pair = Scenarios.of(step().scenario(), Bodies.CATALOG, 0);
        Vector3 d = pair.b().state().position().minus(pair.a().state().position());
        return new Vector3(d.x(), d.z(), -d.y());
    }

    private void spawn() {
        if (!config.live() && phaseTicks == 1) {
            hold();
        }
        for (int dx = -48; dx <= 48; dx += 48) {
            for (int dz = -96; dz <= 96; dz += 96) {
                if (!space().isPositionEntityTicking(BlockPos.containing(anchor.add(dx, 0, dz)))) {
                    return;
                }
            }
        }
        if (phaseTicks < 20) {
            return;
        }
        Vector3 d = separation();
        for (String letter : new String[] {"A", "B"}) {
            double side = letter.equals("A") ? -0.5 : 0.5;
            Vec3 at = anchor.add(side * d.x(), side * d.y(), side * d.z());
            // Each nose towards the other craft, so that a seated player starts facing it.
            double yaw = Math.toDegrees(Math.atan2(side * d.x() * 2, -side * d.z() * 2));
            CraftEntity made = CraftEntity.create(space(),
                    new CraftPose(new Vec(at.x, at.y, at.z), Quat.ofYaw(yaw)));
            if (!space().addFreshEntity(made)) {
                throw new Refused("craft " + letter + " could not be added");
            }
            craft.put(letter, made);
        }
        enter(Phase.SEAT);
    }

    private void seat() {
        if (phaseTicks < 10 || craft.values().stream().anyMatch(c -> c.tickCount < 2)) {
            return;
        }
        Region region = regions().create(REGION, anchor);
        regions().scenario(region, step().scenario(), craft.get("A"), craft.get("B"));
        for (String letter : new String[] {"A", "B"}) {
            String refusal = craft.get(letter).board(player(letter), 0);
            if (refusal != null) {
                throw new Refused("could not seat " + letter + ": " + refusal);
            }
        }
        enter(Phase.SETTLE);
    }

    private void settle() {
        if (phaseTicks < 40) {
            return;
        }
        ratings.clear();
        marks = 0;
        elapsed = 0;
        paused = false;
        sprintRequested = false;
        pending.clear();
        pending.addAll(step().actions());
        startT = regions().now();
        startWall = RegionLog.wallMicros();
        String label = label();
        for (String letter : new String[] {"A", "B"}) {
            Payloads.send(player(letter), new Payloads.Record(true, label));
        }
        regions().event(regions().region(REGION), "step-start", "step=" + (index + 1) + ";slug=" + step().slug()
                + ";attempt=" + attempt + ";label=" + label + ";a=" + craft.get("A").craftId() + ";b="
                + craft.get("B").craftId());
        enter(Phase.RUN);
    }

    private String label() {
        return String.format(Locale.ROOT, "step%02d-%s-%d", index + 1, step().slug(), attempt);
    }

    private void run(double dt) {
        if (!paused) {
            elapsed += dt;
        }
        while (!paused && !pending.isEmpty() && pending.get(0).at() <= elapsed) {
            // A later sprint waits for the one before it.
            if (pending.get(0).action() instanceof SessionSteps.Sprint && server.tickRateManager().isSprinting()) {
                break;
            }
            perform(pending.remove(0).action());
        }
        if (!paused && elapsed >= step().seconds() && pending.isEmpty() && !server.tickRateManager().isSprinting()) {
            regions().event(regions().region(REGION), "step-time-up", "step=" + (index + 1));
            elapsed = 0;
            enter(Phase.RATE);
            show();
        }
    }

    private void perform(SessionSteps.Action action) {
        Region region = regions().region(REGION);
        regions().event(region, "action", "step=" + (index + 1) + ";action=" + action);
        if (action instanceof SessionSteps.Kick kick) {
            for (String letter : kick.who().split("")) {
                regions().kick(craft.get(letter), new Vector3(kick.x(), kick.y(), kick.z()));
            }
        } else if (action instanceof SessionSteps.Float floating) {
            ServerPlayer player = player(floating.player());
            player.stopRiding();
            CraftEntity beside = craft.get(floating.beside());
            player.teleportTo(space(), beside.getX() + 6, beside.getY() + 1, beside.getZ() + 3, 90, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
        } else if (action instanceof SessionSteps.Sit sit) {
            String refusal = craft.get(sit.player()).board(player(sit.player()), 0);
            if (refusal != null) {
                fail("could not sit down: " + refusal);
            }
        } else if (action instanceof SessionSteps.Shift shift) {
            regions().request(region, new RegionManager.Shift(new Vector3(shift.x(), shift.y(), shift.z()),
                    shift.coordinated()), "session");
        } else if (action instanceof SessionSteps.DriftBack drift) {
            regions().request(region, new RegionManager.Drift(drift.speed()), "session");
        } else if (action instanceof SessionSteps.Auto auto) {
            regions().auto(region, Region.Method.valueOf(auto.method().toUpperCase(Locale.ROOT)), 64, 32);
        } else if (action instanceof SessionSteps.Follow follow) {
            regions().request(region, new RegionManager.Follow(craft.get(follow.craft()).craftId().toString()),
                    "session");
        } else if (action instanceof SessionSteps.Sprint sprint) {
            int ticks = (int) Math.max(1, sprint.ticks() * config.sprintScale());
            sprintRequested = true;
            server.tickRateManager().requestGameToSprint(ticks);
        } else if (action instanceof SessionSteps.Delay delay) {
            setDelay(delay.delay(), delay.jitter());
        }
    }

    private void setDelay(int delay, int jitter) {
        if (!config.live()) {
            return;
        }
        String problem = ProxyControl.delay(delay, jitter);
        if (problem != null) {
            // Not fatal: the step is run without the delay, and the report has to say so.
            fail(problem);
            tell("The delay proxy did not answer: this runs without added delay.");
        } else {
            regions().event(null, "delay", "delay_ms=" + delay + ";jitter_ms=" + jitter);
        }
    }

    private void rate(double dt) {
        elapsed += dt;
        if (ratings.size() >= 2 || elapsed >= RATING_SECONDS) {
            finishStep("done", index + 1);
        }
    }

    /** Writes the step's row and goes to {@code next}. */
    private void finishStep(String outcome, int next) {
        server.tickRateManager().stopSprinting();
        for (String letter : new String[] {"A", "B"}) {
            ServerPlayer player = player(letter);
            if (player != null) {
                Payloads.send(player, new Payloads.Record(false, ""));
            }
        }
        if (summary != null) {
            summary.println((index + 1) + "," + step().slug() + "," + attempt + "," + startT + "," + regions().now()
                    + "," + startWall + "," + RegionLog.wallMicros() + "," + outcome + ","
                    + rating("A") + "," + rating("B") + "," + marks);
        }
        regions().event(null, "step-end", "step=" + (index + 1) + ";slug=" + step().slug() + ";outcome=" + outcome);
        ratings.clear();
        marks = 0;
        startT = 0;
        startWall = 0;
        paused = false;
        if (next >= steps.size()) {
            elapsed = 0;
            enter(Phase.DONE);
            show();
        } else {
            index = next;
            enter(Phase.TELEPORT);
        }
    }

    private String rating(String letter) {
        Integer value = ratings.get(config.players().get(letter.equals("A") ? 0 : 1));
        return value == null ? "" : value.toString();
    }

    private void done(double dt) {
        double before = elapsed;
        elapsed += dt;
        if (server.getTickCount() % 20 == 0) {
            show();
        }
        // The clients close themselves ten seconds after they are told; then the server stops.
        if (config.live() && before < 20 && elapsed >= 20) {
            close();
            server.halt(false);
        }
    }

    private void show() {
        Payloads.Step message;
        if (phase == Phase.DONE) {
            message = new Payloads.Step(steps.size(), steps.size(), "Session complete",
                    "Thank you. Both games close by themselves.", 0, false, false, true);
        } else {
            String text = switch (phase) {
                case RATE -> "Rate this step: press 1 (broken) to 5 (perfect).";
                case RUN -> step().watch();
                default -> "Setting up… " + step().watch();
            };
            int left = phase == Phase.RUN ? (int) Math.ceil(Math.max(0, step().seconds() - elapsed))
                    : phase == Phase.RATE ? (int) Math.ceil(RATING_SECONDS - elapsed) : 0;
            message = new Payloads.Step(index + 1, steps.size(), step().title(), text, left, paused,
                    phase == Phase.RATE, false);
        }
        for (String letter : new String[] {"A", "B"}) {
            ServerPlayer player = player(letter);
            if (player != null) {
                Payloads.send(player, message);
            }
        }
    }

    private void tell(String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(text), false);
    }

    /** A key from a player, or the same from a command. */
    public void key(String player, int action, int value) {
        if (phase == Phase.DONE) {
            return;
        }
        boolean running = phase == Phase.RUN || phase == Phase.RATE;
        switch (action) {
            case Payloads.Key.PAUSE -> paused = !paused;
            case Payloads.Key.REPEAT -> finishStep("repeated", index);
            case Payloads.Key.SKIP -> finishStep("skipped", index + 1);
            case Payloads.Key.MARK -> {
                if (running) {
                    marks++;
                }
                regions().event(null, "mark", "player=" + player + ";step=" + (index + 1) + ";elapsed=" + elapsed);
            }
            case Payloads.Key.RATE -> {
                if (running && value >= 1 && value <= 5) {
                    ratings.put(player, value);
                    regions().event(null, "rating", "player=" + player + ";step=" + (index + 1) + ";value=" + value);
                }
            }
            default -> { }
        }
        if (phase != Phase.DONE) {
            show();
        }
    }

    // Events and commands.

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        Payloads.onKey = (player, key) -> {
            if (current != null && current.server == player.server) {
                current.key(player.getScoreboardName(), key.action(), key.value());
            }
        };
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        if (current != null) {
            current = null;
        }
        arrived = 0;
    }

    private static int arrived;

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (current != null && current.server == server) {
            current.tick();
            return;
        }
        // The requester's session starts by itself, five seconds after both players have joined.
        if (Boolean.getBoolean("region01.session") && !started
                && server.getPlayerList().getPlayerByName("PlayerA") != null
                && server.getPlayerList().getPlayerByName("PlayerB") != null) {
            if (++arrived >= 100) {
                started = true;
                start(server, live(), Integer.getInteger("region01.step", 1));
            }
        }
    }

    private static boolean started;

    private static Config live() {
        return new Config(List.of("PlayerA", "PlayerB"), 0, 1, true);
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        var session = Commands.literal("session")
                .then(Commands.literal("start")
                        .executes(c -> {
                            started = true;
                            start(c.getSource().getServer(), live(), 1);
                            return 1;
                        })
                        .then(Commands.argument("step", IntegerArgumentType.integer(1)).executes(c -> {
                            started = true;
                            start(c.getSource().getServer(), live(), IntegerArgumentType.getInteger(c, "step"));
                            return 1;
                        })))
                .then(Commands.literal("stop").executes(c -> {
                    stop();
                    return 1;
                }));
        Map<String, Integer> keys = Map.of("pause", Payloads.Key.PAUSE, "repeat", Payloads.Key.REPEAT, "skip",
                Payloads.Key.SKIP, "mark", Payloads.Key.MARK);
        for (String name : Set.copyOf(keys.keySet())) {
            session.then(Commands.literal(name).executes(c -> {
                if (current != null) {
                    current.key("console", keys.get(name), 0);
                }
                return 1;
            }));
        }
        event.getDispatcher().register(Commands.literal("region01")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(session));
    }
}
