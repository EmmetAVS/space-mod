package rend05.session;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import region02.RegionLog;
import region02.RegionManager;
import region02.Transfer;
import region02.math.Thresholds;
import region02.net.Payloads;
import region02.restart.FakePlayers;
import region02.session.ProxyControl;
import rend05.net.Messages;
import rend05.server.ServerLog;
import rend05.server.StateTable;
import rend05.view.Chooser;
import rend05.view.Coast;
import rend05.view.CraftRecord;
import rend05.view.Scenarios;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/**
 * Carries out the session's steps (spec R6), or one scenario set up by command (R4): places the craft,
 * seats or floats the viewer, tells their client how to draw, and takes their keys, ratings and notes.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SessionRunner {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean SESSION = Boolean.getBoolean("rend05.session");
    /** No client: the server joins the viewer itself, and runs the whole session as a check. */
    private static final boolean FAKE = Boolean.getBoolean("rend05.fake");
    private static final String VIEWER = "Viewer";
    private static final int PLACE_TICKS = 50;
    private static final String STEP_HEADER = "t_us,step,slug,attempt,scenario,policy,projected,floating,delay_ms,"
            + "jitter_ms,picture,pair,start_t_us,end_t_us,start_wall_us,outcome,rating,marks,craft,watched,"
            + "closest_m,thrust_ticks,expected,got,check";

    private enum Phase { RESET, BUILD, PLACE, RUN, RATE, DONE }

    private static SessionRunner current;
    private static FakePlayers.Joined fake;
    private static boolean started;
    private static int arrived;
    /** What the commands set for the next scenario set up by command. */
    private static Chooser.Policy commandPolicy = Chooser.Policy.SINGLE;
    private static boolean commandProjected = true;

    private final MinecraftServer server;
    private final List<SessionSteps.Step> steps;
    /** Whether this is the whole session, which ends the client and the server. */
    private final boolean session;
    private final String viewer;
    private int index;
    private Phase phase = Phase.RESET;
    private int phaseTicks;
    private int attempt = 1;
    private ScenarioPlay play;
    private long startT;
    private long startWall;
    private int resultsBefore;
    private int rating;
    private int marks;
    private double closest;
    private int thrustTicks;
    private String reveal = "";

    private SessionRunner(MinecraftServer server, List<SessionSteps.Step> steps, boolean session, String viewer) {
        this.server = server;
        this.steps = steps;
        this.session = session;
        this.viewer = viewer;
    }

    private static void start(MinecraftServer server, List<SessionSteps.Step> steps, boolean session, String viewer,
            int fromStep) {
        SessionRunner runner = new SessionRunner(server, steps, session, viewer);
        runner.index = Math.max(0, Math.min(fromStep - 1, steps.size() - 1));
        Payloads.onKey = (player, key) -> {
            if (current != null && current.server == player.server) {
                current.key(key.action(), key.value());
            }
        };
        RegionManager regions = RegionManager.of(server);
        if (!regions.log().running()) {
            regions.log().start(server, "rend05");
        }
        current = runner;
    }

    private SessionSteps.Step step() {
        return steps.get(index);
    }

    private RegionManager regions() {
        return RegionManager.of(server);
    }

    private ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    private ServerPlayer player() {
        return server.getPlayerList().getPlayerByName(viewer);
    }

    private ServerLog log() {
        return StateTable.of(server).log();
    }

    private void event(String type, String detail) {
        if (log() != null) {
            log().row("events", "t_us,event,step,attempt,detail", regions().now(), type, index + 1, attempt,
                    "\"" + detail.replace("\"", "\"\"").replace('\n', ' ').replace('\r', ' ') + "\"");
        }
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void tick() {
        if (phase == Phase.DONE) {
            done();
            return;
        }
        ServerPlayer player = player();
        if (player == null) {
            return; // The viewer has gone: wait for them.
        }
        if (server.tickRateManager().isFrozen()) {
            if (server.getTickCount() % 10 == 0) {
                show();
            }
            return;
        }
        phaseTicks++;
        try {
            switch (phase) {
                case RESET -> reset(player);
                case BUILD -> build(player);
                case PLACE -> place(player);
                case RUN -> run();
                case RATE -> rate();
                default -> { }
            }
        } catch (IllegalStateException | IllegalArgumentException failed) {
            LOG.error("REND-05 session, step {}", step().slug(), failed);
            event("failure", String.valueOf(failed.getMessage()));
            finish("failed", index + 1);
            return;
        }
        if (current == this && phase != Phase.DONE && server.getTickCount() % 10 == 0) {
            show();
        }
    }

    private void reset(ServerPlayer player) {
        server.tickRateManager().stopSprinting();
        if (phaseTicks == 1) {
            delay(0, 0);
        }
        player.stopRiding();
        if (phaseTicks < 5) {
            return;
        }
        RegionManager regions = regions();
        play = null;
        regions.endScenarios();
        regions.clear();
        space().getEntities(CraftEntities.CRAFT.get(), c -> true).forEach(CraftEntity::discard);
        StateTable.of(server).clear();
        regions.hold(false);
        regions.haltAt(null);
        regions.auto(true);
        regions.mitigation(true);
        regions.procedure("near");
        enter(Phase.BUILD);
    }

    private void build(ServerPlayer player) {
        SessionSteps.Step step = step();
        RegionManager regions = regions();
        regions.thresholds(Thresholds.DEFAULT.withProjected(step.projected()));
        resultsBefore = regions.results().size();
        play = ScenarioPlay.start(server, step.scenario(), SessionSteps.WAIT);
        startT = regions.now();
        startWall = RegionLog.wallMicros();
        closest = Double.MAX_VALUE;
        thrustTicks = 0;
        control(player);
        event("step-start", step.slug());
        enter(Phase.PLACE);
    }

    private void control(ServerPlayer player) {
        SessionSteps.Step step = step();
        if (play != null) {
            Messages.send(player, new Messages.Control(step.policy().ordinal(), step.picture(), step.follow(), true,
                    Optional.of(play.craft().get(play.scenario().watched()))));
        }
    }

    /** The viewer is brought beside their craft, given time for the chunks, then seated unless floating. */
    private void place(ServerPlayer player) {
        play.tick(server);
        CraftEntity craft = regions().entity(play.craft().get(0));
        if (craft == null) {
            throw new IllegalStateException("the viewer's craft is missing");
        }
        boolean floating = step().floating();
        double x = craft.getX() + (floating ? 10 : 0);
        double y = craft.getY() + (floating ? 1 : 4);
        if (phaseTicks == 1 || player.position().distanceTo(craft.position()) > 24) {
            player.setGameMode(GameType.CREATIVE);
            // A floating viewer looks along the track, which is native −z.
            player.teleportTo(space(), x, y, craft.getZ(), floating ? 180 : 0, 0);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            // A player moved a long way is sent no chunks until their client has sent a position, which it
            // does not while it has none under it (REGION-02).
            Transfer.sendChunksTo(space(), player, craft.position());
        }
        if (phaseTicks < PLACE_TICKS) {
            return;
        }
        if (!floating) {
            String refusal = craft.board(player, 0);
            if (refusal != null) {
                throw new IllegalStateException("could not seat the viewer: " + refusal);
            }
        }
        control(player);
        delay(step().delay(), step().jitter());
        event("placed", floating ? "floating" : "seated");
        enter(Phase.RUN);
    }

    private void run() {
        play.tick(server);
        measure();
        double elapsed = play.elapsed(regions().now());
        double seconds = step().seconds();
        // With nobody watching there is nothing to wait for.
        if (FAKE && elapsed < seconds - 0.5 && !server.tickRateManager().isSprinting()) {
            server.tickRateManager().requestGameToSprint((int) Math.round((seconds - elapsed) * 20));
        }
        if (elapsed >= seconds) {
            if (step().rate() && !FAKE) {
                enter(Phase.RATE);
            } else {
                finish("done", index + 1);
            }
        }
    }

    /** How near the watched craft comes, and how long it thrusts: the headless run's checks. */
    private void measure() {
        StateTable table = StateTable.of(server);
        long now = regions().now();
        Optional<CraftRecord> own = table.table().current(play.craft().get(0));
        Optional<CraftRecord> other = table.table().current(play.craft().get(play.scenario().watched()));
        if (own.isEmpty() || other.isEmpty()) {
            return;
        }
        Coast.at(own.get().anchor(), now).ifPresent(a -> Coast.at(other.get().anchor(), now).ifPresent(b ->
                closest = Math.min(closest, b.state().position().minus(a.state().position()).norm())));
        if (other.get().thrusting()) {
            thrustTicks++;
        }
    }

    private void rate() {
        play.tick(server);
        if (rating != 0 || phaseTicks >= SessionSteps.RATING_TICKS) {
            finish("done", index + 1);
        }
    }

    /** The merges and splits since the step began, as letters. */
    private String pattern() {
        List<Transfer.Result> results = regions().results();
        return results.subList(Math.min(resultsBefore, results.size()), results.size()).stream()
                .filter(t -> t.kind().equals("merge") || t.kind().equals("split"))
                .map(t -> t.kind().equals("merge") ? "M" : "S").collect(Collectors.joining());
    }

    /** A pass in reach of the merge distance, without the projected-motion criterion, merges and splits. */
    private static String expected(SessionSteps.Step step) {
        return !step.projected() && (step.scenario().equals("pass-50") || step.scenario().equals("pass-300"))
                ? "MS" : "";
    }

    private static String policyName(SessionSteps.Step step) {
        return step.policy() == Chooser.Policy.SWITCH ? "switch" : "single";
    }

    /** Writes the step's row and goes to {@code next}. */
    private void finish(String outcome, int next) {
        server.tickRateManager().stopSprinting();
        server.tickRateManager().setFrozen(false);
        delay(0, 0);
        SessionSteps.Step step = step();
        if (play != null) {
            String expected = expected(step);
            String got = pattern();
            String check = !outcome.equals("done") ? "" : got.equals(expected) ? "ok" : "MISMATCH";
            if (log() != null) {
                log().row("steps", STEP_HEADER, regions().now(), index + 1, step.slug(), attempt, step.scenario(),
                        policyName(step), step.projected() ? 1 : 0, step.floating() ? 1 : 0, step.delay(),
                        step.jitter(), step.picture() ? 1 : 0, step.pair(), startT, regions().now(), startWall,
                        outcome, rating == 0 ? "" : rating, marks,
                        play.craft().stream().map(UUID::toString).collect(Collectors.joining(" ")),
                        play.craft().get(play.scenario().watched()),
                        closest == Double.MAX_VALUE ? "" : String.format(Locale.ROOT, "%.1f", closest), thrustTicks,
                        expected, got, check);
                log().flush();
            }
            LOG.info("REND-05 session: step {} {} {} {} closest={} thrustTicks={} expected={} got={} {}", index + 1,
                    step.slug(), policyName(step), outcome,
                    closest == Double.MAX_VALUE ? "-" : Math.round(closest), thrustTicks, expected, got, check);
        }
        event("step-end", outcome);
        // Which drawing was which is said once both have been seen and rated.
        if (step.pair() == 2 && index > 0 && !outcome.equals("repeated")) {
            reveal = "(Last pair: drawing 1 was \"" + policyName(steps.get(index - 1)) + "\", drawing 2 \""
                    + policyName(step) + "\".)";
        } else if (step.pair() == 1) {
            reveal = "";
        }
        rating = 0;
        marks = 0;
        attempt = next == index ? attempt + 1 : 1;
        play = null;
        if (next >= steps.size()) {
            enter(Phase.DONE);
            show();
        } else {
            index = next;
            enter(Phase.RESET);
        }
    }

    private void done() {
        phaseTicks++;
        if (!session) {
            current = null;
            return;
        }
        if (phaseTicks % 20 == 1) {
            show();
        }
        // The client closes itself ten seconds after it is told; then the server stops.
        if (phaseTicks >= (FAKE ? 20 : 400)) {
            current = null;
            server.halt(false);
        }
    }

    private void show() {
        ServerPlayer player = player();
        if (player == null) {
            return;
        }
        Payloads.Step message;
        if (phase == Phase.DONE) {
            message = session
                    ? new Payloads.Step(steps.size(), steps.size(), "Session complete",
                            "Thank you. The game closes by itself. " + reveal, 0, false, false, true)
                    : new Payloads.Step(1, 1, step().title(), "Scenario over.", 0, false, false, false);
        } else {
            SessionSteps.Step step = step();
            String text = switch (phase) {
                case RATE -> "Rate what you just saw: press 1 (broken) to 5 (perfect).";
                case RUN -> step.watch() + " " + (step.pair() == 1 ? "" : reveal);
                default -> "Setting up… " + step.watch() + " " + reveal;
            };
            int left = 0;
            if (phase == Phase.RUN && play != null) {
                left = (int) Math.ceil(Math.max(0, step.seconds() - play.elapsed(regions().now())));
            } else if (phase == Phase.RATE) {
                left = (SessionSteps.RATING_TICKS - phaseTicks) / 20;
            }
            message = new Payloads.Step(index + 1, steps.size(), step.title(), text, left,
                    server.tickRateManager().isFrozen(), phase == Phase.RATE, false);
        }
        Payloads.send(player, message);
    }

    private void delay(int delay, int jitter) {
        if (FAKE || !session) {
            return;
        }
        String problem = ProxyControl.delay(delay, jitter);
        if (problem == null) {
            event("delay", delay + " " + jitter);
        } else if (delay > 0) {
            // Not fatal: the step runs without the delay, and the report has to say so.
            event("failure", "no delay proxy: " + problem);
            server.getPlayerList().broadcastSystemMessage(Component.literal(
                    "The delay proxy did not answer: this step runs without added delay."), false);
        }
    }

    /** A key from the viewer, or the same from a command. */
    private void key(int action, int value) {
        if (phase == Phase.DONE) {
            return;
        }
        switch (action) {
            case Payloads.Key.PAUSE -> {
                server.tickRateManager().stopSprinting();
                server.tickRateManager().setFrozen(!server.tickRateManager().isFrozen());
                event("pause", server.tickRateManager().isFrozen() ? "on" : "off");
            }
            case Payloads.Key.REPEAT -> finish("repeated", index);
            case Payloads.Key.SKIP -> finish("skipped", index + 1);
            case Payloads.Key.MARK -> {
                marks++;
                event("mark", "");
            }
            case Payloads.Key.RATE -> {
                if (value >= 1 && value <= 5) {
                    rating = value;
                    event("rating", Integer.toString(value));
                }
            }
            default -> { }
        }
        if (current == this && phase != Phase.DONE) {
            show();
        }
    }

    // Events and commands.

    // Before the regions decide, so that what a script does in a tick is decided on in that tick.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onTick(ServerTickEvent.Pre event) {
        MinecraftServer server = event.getServer();
        if (FAKE && SESSION) {
            if (fake == null && server.getTickCount() == 40) {
                fake = FakePlayers.join(server, FakePlayers.profile(VIEWER));
            }
            if (fake != null) {
                FakePlayers.answer(fake);
            }
        }
        if (current != null && current.server == server) {
            current.tick();
            return;
        }
        // The session starts by itself once the viewer has joined.
        if (SESSION && !started && server.getPlayerList().getPlayerByName(VIEWER) != null && ++arrived >= 40) {
            started = true;
            start(server, SessionSteps.all(), true, VIEWER, Integer.getInteger("rend05.step", 1));
        }
    }

    /** What the viewer types in the game's chat is their note on the step they are in. */
    @SubscribeEvent
    static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (current != null && current.server == player.server && current.phase != Phase.DONE) {
            current.event("note", event.getRawText());
            player.sendSystemMessage(Component.literal("(noted at step " + (current.index + 1) + ")"));
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        current = null;
        started = false;
        arrived = 0;
        fake = null;
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("rend05").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
        root.then(Commands.literal("scenario").then(Commands.argument("name", StringArgumentType.word())
                .suggests((c, builder) -> {
                    Scenarios.NAMES.forEach(builder::suggest);
                    return builder.buildFuture();
                })
                .executes(c -> {
                    String name = StringArgumentType.getString(c, "name");
                    if (!Scenarios.NAMES.contains(name)) {
                        c.getSource().sendFailure(Component.literal("Scenarios: " + String.join(", ",
                                Scenarios.NAMES)));
                        return 0;
                    }
                    started = true;
                    var entity = c.getSource().getPlayer();
                    start(c.getSource().getServer(),
                            List.of(SessionSteps.single(name, commandPolicy, commandProjected)), false,
                            entity == null ? VIEWER : entity.getScoreboardName(), 1);
                    return 1;
                })));
        var policy = Commands.literal("policy");
        for (Chooser.Policy value : Chooser.Policy.values()) {
            policy.then(Commands.literal(value.name().toLowerCase(Locale.ROOT)).executes(c -> {
                commandPolicy = value;
                ServerPlayer player = c.getSource().getPlayer();
                if (player != null) {
                    Messages.send(player, new Messages.Control(value.ordinal(), false, false, true,
                            Optional.empty()));
                }
                return 1;
            }));
        }
        root.then(policy);
        root.then(Commands.literal("projected")
                .then(Commands.literal("on").executes(c -> {
                    commandProjected = true;
                    return 1;
                }))
                .then(Commands.literal("off").executes(c -> {
                    commandProjected = false;
                    return 1;
                })));
        var session = Commands.literal("session")
                .then(Commands.literal("start")
                        .executes(c -> command(c.getSource().getServer(), 1))
                        .then(Commands.argument("step", IntegerArgumentType.integer(1)).executes(c ->
                                command(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "step")))));
        java.util.Map.of("pause", Payloads.Key.PAUSE, "repeat", Payloads.Key.REPEAT, "skip", Payloads.Key.SKIP,
                "mark", Payloads.Key.MARK).forEach((name, action) -> session.then(Commands.literal(name)
                        .executes(c -> {
                            if (current != null) {
                                current.key(action, 0);
                            }
                            return 1;
                        })));
        root.then(session);
        event.getDispatcher().register(root);
    }

    private static int command(MinecraftServer server, int step) {
        started = true;
        start(server, SessionSteps.all(), true, VIEWER, step);
        return 1;
    }
}
