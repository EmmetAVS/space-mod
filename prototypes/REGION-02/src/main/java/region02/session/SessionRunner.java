package region02.session;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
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
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import region02.HaltPoint;
import region02.Refused;
import region02.RegionLog;
import region02.RegionManager;
import region02.Registry;
import region02.ScenarioRun;
import region02.Transfer;
import region02.math.DecisionSimulator;
import region02.math.Decisions;
import region02.math.Scenarios;
import region02.math.Thresholds;
import region02.net.Payloads;
import region02.restart.FakePlayers;
import region02.restart.Invariant;
import region02.restart.RestartCase;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/**
 * Carries out the session's steps (spec R7): the players watch, fly where asked, and use keys to
 * pause, repeat, skip, mark and rate. It survives the server restarts that two of its steps make, by
 * a small file in the session's directory.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SessionRunner {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean SESSION = Boolean.getBoolean("region02.session");
    /** No clients: the server joins two players itself, and runs the whole session as a check. */
    private static final boolean FAKE = Boolean.getBoolean("region02.fake");
    private static final List<String> NAMES = List.of("PlayerA", "PlayerB");
    private static final int RATING_TICKS = 160;
    /** Seconds a scenario's script waits while the players are brought to its craft. */
    private static final double WAIT = 6;
    private static final int PLACE_TICKS = 60;
    /** How long the piloted step waits for the craft to have split before the script flies instead. */
    private static final double PILOT_LIMIT = 180;

    private enum Phase { RESET, BUILD, PLACE, RUN, CASE_SEAT, CASE_GO, HALTING, RESUME, RATE, DONE }

    private static SessionRunner current;
    private static final List<FakePlayers.Joined> fakes = new ArrayList<>();
    private static int arrived;
    private static boolean started;
    private static Registry expected;

    private final MinecraftServer server;
    private final List<SessionSteps.Step> steps = SessionSteps.all();
    private int index;
    private Phase phase = Phase.RESET;
    private int phaseTicks;
    private int attempt = 1;
    private boolean paused;
    private ScenarioRun run;
    private RestartCase restartCase;
    private int resultsBefore;
    private final Map<String, Integer> ratings = new LinkedHashMap<>();
    private int marks;
    private long startT;
    private long startWall;
    private String note = "";
    private boolean scripted;
    private PrintWriter summary;

    private SessionRunner(MinecraftServer server) {
        this.server = server;
    }

    private RegionManager regions() {
        return RegionManager.of(server);
    }

    private ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    private ServerPlayer player(int which) {
        return server.getPlayerList().getPlayerByName(NAMES.get(which));
    }

    private SessionSteps.Step step() {
        return steps.get(index);
    }

    private static Path directory(MinecraftServer server) {
        return RegionLog.directory(server);
    }

    private static Path stateFile(MinecraftServer server) {
        return directory(server).resolve("session-state.properties");
    }

    public static SessionRunner start(MinecraftServer server, int fromStep) {
        SessionRunner runner = new SessionRunner(server);
        runner.index = Math.max(0, Math.min(fromStep - 1, runner.steps.size() - 1));
        runner.open();
        current = runner;
        return runner;
    }

    private void open() {
        RegionManager regions = regions();
        if (!regions.log().running()) {
            regions.log().start(server, "session");
        }
        try {
            Path file = directory(server).resolve("session-summary.csv");
            Files.createDirectories(file.getParent());
            boolean fresh = !Files.exists(file);
            summary = new PrintWriter(Files.newBufferedWriter(file, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND), true);
            if (fresh) {
                summary.println("step,slug,attempt,start_t_us,end_t_us,start_wall_us,end_wall_us,outcome,expected,"
                        + "got,rating_A,rating_B,marks");
            }
        } catch (IOException e) {
            LOG.error("No session summary", e);
        }
    }

    private void close() {
        if (summary != null) {
            summary.close();
        }
        server.tickRateManager().stopSprinting();
        server.tickRateManager().setFrozen(false);
        regions().log().stop();
        current = null;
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
        if (player(0) == null || player(1) == null) {
            return; // Someone has gone: wait for them.
        }
        if (server.tickRateManager().isFrozen()) {
            if (server.getTickCount() % 10 == 0) {
                show();
            }
            return;
        }
        phaseTicks++;
        if (server.getTickCount() % 10 == 0) {
            // What the server holds of each player's look, to set beside what their client draws.
            for (int i = 0; i < 2; i++) {
                ServerPlayer p = player(i);
                regions().event(null, "look", "player=" + NAMES.get(i) + ";yaw=" + p.getYRot() + ";head="
                        + p.getYHeadRot() + ";pitch=" + p.getXRot() + ";riding=" + (p.isPassenger() ? 1 : 0));
            }
        }
        try {
            switch (phase) {
                case RESET -> reset();
                case BUILD -> build();
                case PLACE -> place();
                case RUN -> run();
                case CASE_SEAT -> caseSeat();
                case CASE_GO -> caseGo();
                case HALTING -> halting();
                case RESUME -> resume();
                case RATE -> rate();
                default -> { }
            }
        } catch (Refused | IllegalStateException refused) {
            LOG.error("REGION-02 session, step {}: {}", step().slug(), refused.getMessage(), refused);
            regions().event(null, "session-failure", "step=" + (index + 1) + ";slug=" + step().slug() + ";why="
                    + refused.getMessage());
            finish("failed", index + 1);
            return;
        }
        if (phase != Phase.DONE && server.getTickCount() % 10 == 0) {
            show();
        }
    }

    private void reset() {
        server.tickRateManager().stopSprinting();
        delay(0, 0);
        RegionManager regions = regions();
        for (int i = 0; i < 2; i++) {
            player(i).stopRiding();
        }
        if (phaseTicks < 5) {
            return;
        }
        regions.endScenarios();
        regions.clear();
        space().getEntities(CraftEntities.CRAFT.get(), c -> true).forEach(CraftEntity::discard);
        regions.hold(false);
        regions.haltAt(null);
        regions.auto(true);
        regions.thresholds(Thresholds.DEFAULT);
        run = null;
        note = "";
        enter(Phase.BUILD);
    }

    private void build() {
        SessionSteps.Step step = step();
        RegionManager regions = regions();
        startT = regions.now();
        startWall = RegionLog.wallMicros();
        resultsBefore = regions.results().size();
        if (step.kind() == SessionSteps.Kind.RESTART) {
            String[] parts = step.halt().split(":");
            restartCase = RestartCase.build(regions, parts[0], parts[1]);
            enter(Phase.CASE_SEAT);
            return;
        }
        regions.thresholds(Thresholds.DEFAULT.withProjected(step.projected()));
        regions.procedure(step.procedure());
        regions.mitigation(step.mitigation());
        run = ScenarioRun.start(regions, scripted ? "depart-scripted" : step.scenario(), WAIT);
        enter(Phase.PLACE);
    }

    /** Players are brought beside their craft, given time for the chunks, then seated. */
    private void place() {
        SessionSteps.Step step = step();
        for (int i = 0; i < 2; i++) {
            boolean floats = i == 1 && step.floating() >= 0;
            CraftEntity craft = craft(floats ? step.floating() : step.seats()[i]);
            ServerPlayer player = player(i);
            if (phaseTicks == 1 || player.position().distanceTo(craft.position()) > 24) {
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(space(), craft.getX() + (floats ? 6 : 0), craft.getY() + (floats ? 1 : 4),
                        craft.getZ() + (floats ? 3 : 0), floats ? 90 : 0, 0);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                // A player moved a long way is sent no chunks until its client has sent a position, and a
                // client with no chunk under it sends none (it does not tick the player, and a rider is
                // ticked only through its craft): the session's own fault found in the recordings of the
                // faulty sittings. So the chunks are sent now, as a transfer sends them ahead.
                Transfer.sendChunksTo(space(), player, craft.position());
            }
        }
        if (phaseTicks < PLACE_TICKS) {
            return;
        }
        for (int i = 0; i < 2; i++) {
            if (i == 1 && step.floating() >= 0) {
                continue;
            }
            String refusal = craft(step.seats()[i]).board(player(i), 0);
            if (refusal != null) {
                throw new Refused("could not seat " + NAMES.get(i) + ": " + refusal);
            }
        }
        record(true, "");
        delay(step.delay(), step.jitter());
        regions().event(null, "step-start", "step=" + (index + 1) + ";slug=" + step.slug() + ";attempt=" + attempt
                + ";label=" + label("") + ";craft=" + run.craft().stream().map(Object::toString)
                        .collect(Collectors.joining("+")) + ";scripted=" + scripted);
        enter(Phase.RUN);
    }

    private CraftEntity craft(int which) {
        CraftEntity craft = regions().entity(run.craft().get(which));
        if (craft == null) {
            throw new Refused("craft " + which + " of the scenario is missing");
        }
        return craft;
    }

    private void record(boolean start, String suffix) {
        for (int i = 0; i < 2; i++) {
            Payloads.send(player(i), new Payloads.Record(start, start ? label(suffix) : ""));
        }
    }

    private String label(String suffix) {
        return String.format(Locale.ROOT, "step%02d-%s-%d%s", index + 1, step().slug(), attempt, suffix);
    }

    private void run() {
        SessionSteps.Step step = step();
        if (step.kind() == SessionSteps.Kind.RESTART) {
            // After the restart: a while to look around.
            if (phaseTicks >= step.seconds() * 20) {
                enter(Phase.RATE);
            }
            return;
        }
        double elapsed = run.elapsed(regions());
        for (SessionSteps.Sprint sprint : step.sprints()) {
            if (elapsed >= sprint.from() && elapsed < sprint.to() - 0.5 && !server.tickRateManager().isSprinting()) {
                server.tickRateManager().requestGameToSprint((int) Math.round((sprint.to() - elapsed) * 20));
            }
        }
        // With nobody watching there is nothing to wait for.
        double until = !step.slug().equals("depart-piloted") ? step.seconds() : scripted ? 130 : PILOT_LIMIT + 1;
        if (FAKE && elapsed < until - 0.5 && !server.tickRateManager().isSprinting()) {
            server.tickRateManager().requestGameToSprint((int) Math.round((until - elapsed) * 20));
        }
        if (step.slug().equals("depart-piloted")) {
            pilot(elapsed);
            return;
        }
        if (elapsed >= step.seconds()) {
            enter(Phase.RATE);
        }
    }

    private String pattern() {
        List<Transfer.Result> results = regions().results();
        return results.subList(Math.min(resultsBefore, results.size()), results.size()).stream()
                .filter(t -> t.kind().equals("merge") || t.kind().equals("split"))
                .map(t -> t.kind().equals("merge") ? "M" : "S").collect(Collectors.joining());
    }

    /** The piloted departure: say where the craft are, and fly by script if nothing has split. */
    private void pilot(double elapsed) {
        String pattern = pattern();
        Decisions.Separation apart = Decisions.separation(
                craft(0).astroState(regions().now()).orElseThrow(),
                craft(1).astroState(regions().now()).orElseThrow());
        String distance = String.format(Locale.ROOT, "%.0f m apart. ", apart.horizontal());
        if (scripted) {
            note = distance + "The script flies now: " + (pattern.isEmpty() ? "watch for the split."
                    : pattern.equals("S") ? "split made, coming back to merge." : "merged again.");
        } else if (pattern.isEmpty()) {
            note = distance + "B flies: press {engine} to start the engine, then {throttle_up}. Your nose points away "
                    + "from the other craft. They split beyond 320 m.";
        } else if (pattern.equals("S")) {
            note = distance + "SPLIT made. B: turn right round with {yaw_left} (4 s), burn until you are coming back, "
                    + "and go on until you merge (within 192 m). {throttle_down} to stop.";
        } else {
            note = distance + "MERGED again. Well flown.";
        }
        if (!scripted && pattern.isEmpty() && elapsed > PILOT_LIMIT) {
            scripted = true;
            attempt++;
            record(false, "");
            enter(Phase.RESET);
        } else if (elapsed >= (scripted ? 130 : step().seconds()) || pattern.startsWith("SM") && phaseTicks % 400 == 0) {
            enter(Phase.RATE);
        }
    }

    private void caseSeat() {
        if (phaseTicks < 40) {
            return;
        }
        restartCase.seat(regions(), List.of(player(0), player(1)));
        record(true, "");
        regions().event(null, "step-start", "step=" + (index + 1) + ";slug=" + step().slug() + ";attempt=" + attempt
                + ";label=" + label(""));
        enter(Phase.CASE_GO);
    }

    /** Lets the players settle, then makes the transfer and ends the server in the middle of it. */
    private void caseGo() {
        note = "The server " + (step().halt().endsWith("orderly") ? "stops" : "dies") + " in "
                + Math.max(0, (300 - phaseTicks) / 20) + " s.";
        if (phaseTicks < 300) {
            return;
        }
        String mode = step().halt().split(":")[3];
        writeState(mode);
        if (!mode.equals("orderly")) {
            server.saveEverything(true, true, true);
        }
        regions().haltAt(HaltPoint.parse(step().halt(), (point, transfer) -> stopServer(mode)));
        restartCase.release(regions());
        enter(Phase.HALTING);
    }

    /** The server should end within a tick or two; if it does not, say so and go on. */
    private void halting() {
        if (phaseTicks > 100) {
            writeState("");
            throw new Refused("the halt point was never reached");
        }
    }

    private void stopServer(String mode) {
        try {
            Files.writeString(directory(server).resolve("restart-requested"), mode + "\n");
        } catch (IOException e) {
            LOG.error("Could not ask for the restart", e);
        }
        LOG.info("REGION-02 session: {} stop during a transfer", mode);
        if (mode.equals("orderly")) {
            server.halt(false);
        } else {
            Runtime.getRuntime().halt(17);
        }
    }

    private void writeState(String resume) {
        Properties state = new Properties();
        state.setProperty("step", Integer.toString(index + 1));
        state.setProperty("attempt", Integer.toString(attempt));
        state.setProperty("resume", resume);
        state.setProperty("startT", Long.toString(startT));
        state.setProperty("startWall", Long.toString(startWall));
        try (Writer out = Files.newBufferedWriter(stateFile(server))) {
            state.store(out, "REGION-02 session: where to go on after the restart");
        } catch (IOException e) {
            LOG.error("Could not save the session's place", e);
        }
    }

    /** After the restart: once both are back and placed, check what recovery made. */
    private void resume() {
        RegionManager regions = regions();
        if (!regions.recovery().done() || !regions.occupants().settled()) {
            phaseTicks = 0;
            return;
        }
        if (phaseTicks == 1) {
            record(true, "-after");
        }
        if (phaseTicks < 60) {
            return;
        }
        Map<String, String> result = Invariant.check(regions, expected, List.of(player(0), player(1)));
        String failed = result.entrySet().stream().filter(e -> !e.getValue().isEmpty())
                .map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining("; "));
        regions.event(null, "restart-check", "step=" + (index + 1) + ";slug=" + step().slug() + ";failed=" + failed);
        note = failed.isEmpty() ? "Recovered: every check passed." : "Recovery FAILED a check (recorded).";
        regions.thresholds(Thresholds.DEFAULT);
        regions.hold(false);
        enter(Phase.RUN);
        run = null;
        restartCase = null;
        resumed = failed.isEmpty() ? "recovered" : "recovery-failed";
    }

    private String resumed;

    private void rate() {
        if (ratings.size() >= 2 || phaseTicks >= RATING_TICKS) {
            finish(resumed != null ? resumed : scripted ? "scripted" : "done", index + 1);
        }
    }

    /** Writes the step's row and goes to {@code next}. */
    private void finish(String outcome, int next) {
        server.tickRateManager().stopSprinting();
        server.tickRateManager().setFrozen(false);
        delay(0, 0);
        paused = false;
        for (int i = 0; i < 2; i++) {
            if (player(i) != null) {
                Payloads.send(player(i), new Payloads.Record(false, ""));
            }
        }
        String expectation = "";
        if (step().kind() == SessionSteps.Kind.SCENARIO && !step().slug().equals("depart-piloted")) {
            // Only as far as the step runs.
            expectation = DecisionSimulator.run(Scenarios.of(step().scenario()),
                    Thresholds.DEFAULT.withProjected(step().projected()), 0).events().stream()
                    .filter(e -> e.seconds() <= step().seconds())
                    .map(e -> e.kind().substring(0, 1).toUpperCase(Locale.ROOT)).collect(Collectors.joining());
        }
        String got = step().kind() == SessionSteps.Kind.SCENARIO ? pattern() : "";
        if (summary != null) {
            summary.println((index + 1) + "," + step().slug() + "," + attempt + "," + startT + "," + regions().now()
                    + "," + startWall + "," + RegionLog.wallMicros() + "," + outcome + "," + expectation + "," + got
                    + "," + rating(0) + "," + rating(1) + "," + marks);
        }
        regions().event(null, "step-end", "step=" + (index + 1) + ";slug=" + step().slug() + ";outcome=" + outcome
                + ";expected=" + expectation + ";got=" + got);
        LOG.info("REGION-02 session: step {} {} {} expected={} got={}", index + 1, step().slug(), outcome,
                expectation, got);
        ratings.clear();
        marks = 0;
        resumed = null;
        note = "";
        attempt = next == index ? attempt + 1 : 1;
        if (next != index) {
            scripted = false;
        }
        if (next >= steps.size()) {
            enter(Phase.DONE);
            show();
        } else {
            index = next;
            enter(Phase.RESET);
        }
    }

    private String rating(int which) {
        Integer value = ratings.get(NAMES.get(which));
        return value == null ? "" : value.toString();
    }

    private void done() {
        phaseTicks++;
        if (phaseTicks % 20 == 1) {
            show();
        }
        // The clients close themselves ten seconds after they are told; then the server stops.
        if (phaseTicks >= (FAKE ? 20 : 400)) {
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
            SessionSteps.Step step = step();
            String text = phase == Phase.RATE ? (note + " Rate this step: press 1 (broken) to 5 (perfect).").trim()
                    : step.slug().equals("depart-piloted") ? note
                    : step.kind() == SessionSteps.Kind.RESTART ? step.watch() + " " + note
                    : (phase == Phase.RUN ? "" : "Setting up… ") + step.watch();
            int left = 0;
            if (phase == Phase.RUN && run != null) {
                left = (int) Math.ceil(Math.max(0, step.seconds() - run.elapsed(regions())));
            } else if (phase == Phase.RATE) {
                left = (RATING_TICKS - phaseTicks) / 20;
            }
            message = new Payloads.Step(index + 1, steps.size(), step.title(), text, left,
                    server.tickRateManager().isFrozen(), phase == Phase.RATE, false);
        }
        for (int i = 0; i < 2; i++) {
            if (player(i) != null) {
                Payloads.send(player(i), message);
            }
        }
    }

    private void delay(int delay, int jitter) {
        if (FAKE) {
            return;
        }
        String problem = ProxyControl.delay(delay, jitter);
        if (problem == null) {
            regions().event(null, "delay", "delay_ms=" + delay + ";jitter_ms=" + jitter);
        } else if (delay > 0) {
            // Not fatal: the step runs without the delay, and the report has to say so.
            regions().event(null, "session-failure", "step=" + (index + 1) + ";why=" + problem);
            server.getPlayerList().broadcastSystemMessage(Component.literal(
                    "The delay proxy did not answer: this step runs without added delay."), false);
        }
    }

    /** A key from a player, or the same from a command. */
    public void key(String player, int action, int value) {
        if (phase == Phase.DONE || phase == Phase.CASE_SEAT || phase == Phase.CASE_GO || phase == Phase.HALTING
                || phase == Phase.RESUME) {
            return;
        }
        switch (action) {
            case Payloads.Key.PAUSE -> {
                server.tickRateManager().stopSprinting();
                server.tickRateManager().setFrozen(!server.tickRateManager().isFrozen());
            }
            case Payloads.Key.REPEAT -> finish("repeated", index);
            case Payloads.Key.SKIP -> finish("skipped", index + 1);
            case Payloads.Key.MARK -> {
                marks++;
                regions().event(null, "mark", "player=" + player + ";step=" + (index + 1));
            }
            case Payloads.Key.RATE -> {
                if (value >= 1 && value <= 5) {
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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onStarting(ServerStartingEvent event) {
        if (!SESSION) {
            return;
        }
        Properties state = state(event.getServer());
        if (state != null && !state.getProperty("resume", "").isEmpty()) {
            // Read before recovery changes anything.
            expected = Registry.load(RegionManager.file(event.getServer())).expected();
            RegionManager.of(event.getServer()).hold(true);
        }
    }

    private static Properties state(MinecraftServer server) {
        Path file = stateFile(server);
        if (!Files.exists(file)) {
            return null;
        }
        Properties state = new Properties();
        try (Reader in = Files.newBufferedReader(file)) {
            state.load(in);
            return state;
        } catch (IOException e) {
            LOG.error("Could not read the session's place", e);
            return null;
        }
    }

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        Payloads.onKey = (player, key) -> {
            if (current != null && current.server == player.server) {
                current.key(player.getScoreboardName(), key.action(), key.value());
            }
        };
    }

    /** What a player types in the game's chat is their note on the step they are in; the message is not held back. */
    @SubscribeEvent
    static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (SESSION && current != null && current.server == player.server && current.phase != Phase.DONE) {
            current.note(player.getScoreboardName(), event.getRawText());
            player.sendSystemMessage(Component.literal("(noted at step " + (current.index + 1) + ")"));
        }
    }

    /** The text goes in the event record as one value: no semicolons (they separate values) and no line breaks. */
    void note(String player, String text) {
        regions().event(null, "note", "player=" + player + ";step=" + (index + 1) + ";text="
                + text.replace(';', ',').replace('\n', ' ').replace('\r', ' '));
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        current = null;
        started = false;
        arrived = 0;
        fakes.clear();
    }

    // After the manager's own end-of-tick work, before the clock advances.
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (FAKE && SESSION) {
            if (fakes.isEmpty() && server.getTickCount() == 40) {
                NAMES.forEach(name -> fakes.add(FakePlayers.join(server, FakePlayers.profile(name))));
            }
            fakes.forEach(FakePlayers::answer);
        }
        if (current != null && current.server == server) {
            current.tick();
            return;
        }
        // The session starts, or goes on after a restart, by itself once both players have joined.
        if (SESSION && !started && server.getPlayerList().getPlayerByName(NAMES.get(0)) != null
                && server.getPlayerList().getPlayerByName(NAMES.get(1)) != null && ++arrived >= 40) {
            started = true;
            resumeOrStart(server);
        }
    }

    private static void resumeOrStart(MinecraftServer server) {
        Properties state = state(server);
        String resume = state == null ? "" : state.getProperty("resume", "");
        if (state == null) {
            start(server, Integer.getInteger("region02.step", 1));
            return;
        }
        SessionRunner runner = start(server, Integer.parseInt(state.getProperty("step")));
        runner.attempt = Integer.parseInt(state.getProperty("attempt"));
        if (resume.isEmpty()) {
            return;
        }
        runner.startT = Long.parseLong(state.getProperty("startT"));
        runner.startWall = Long.parseLong(state.getProperty("startWall"));
        runner.enter(Phase.RESUME);
        // Only once: if the server ends again for another reason, the step is run afresh.
        runner.writeState("");
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        var session = Commands.literal("session")
                .then(Commands.literal("start")
                        .executes(c -> {
                            started = true;
                            start(c.getSource().getServer(), 1);
                            return 1;
                        })
                        .then(Commands.argument("step", IntegerArgumentType.integer(1)).executes(c -> {
                            started = true;
                            start(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "step"));
                            return 1;
                        })));
        Map<String, Integer> keys = Map.of("pause", Payloads.Key.PAUSE, "repeat", Payloads.Key.REPEAT, "skip",
                Payloads.Key.SKIP, "mark", Payloads.Key.MARK);
        keys.forEach((name, action) -> session.then(Commands.literal(name).executes(c -> {
            if (current != null) {
                current.key("console", action, 0);
            }
            return 1;
        })));
        event.getDispatcher().register(Commands.literal("region02")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(session));
    }
}
