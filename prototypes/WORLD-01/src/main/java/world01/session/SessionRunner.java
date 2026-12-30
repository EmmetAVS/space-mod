package world01.session;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.craft.math.Quat;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import world01.FakeClient;
import world01.ScenarioRun;
import world01.math.Ascent;
import world01.math.Rule.Side;
import world01.math.Scenarios;
import world01.math.Site;
import world01.math.SurfaceState;
import world01.net.Messages;
import world01.server.Crossing;
import world01.server.Csv;
import world01.server.Flight;

/** Carries out the session's steps (spec R7) and takes the players' keys, ratings and notes. After REND-05's. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SessionRunner {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean SESSION = Boolean.getBoolean("world01.session");
    /** No clients: the server joins both players itself, and runs the steps as a check. */
    private static final boolean FAKE = Boolean.getBoolean("world01.fake");
    private static final List<String> NAMES = List.of("PlayerA", "PlayerB");

    private enum Phase { RESET, FLY, RATE, DONE }

    private static SessionRunner current;
    private static final List<FakeClient> fakes = new ArrayList<>();
    private static int arrived;

    private final MinecraftServer server;
    private final Flight flight;
    private final Csv log = Csv.ofProperty();
    private final List<SessionSteps.Step> steps = SessionSteps.all();
    private final int last = Math.min(Integer.getInteger("world01.last", steps.size()), steps.size());
    private int index = Math.clamp(Integer.getInteger("world01.step", 1), 1, last) - 1;
    private Phase phase = Phase.RESET;
    private int phaseTicks;
    private int attempt = 1;
    private ScenarioRun run;
    private int looked;
    private long began;
    private int marks;
    private final int[] rating = new int[NAMES.size()];

    private SessionRunner(MinecraftServer server) {
        this.server = server;
        flight = Flight.of(server);
        Messages.onKey = (player, key) -> {
            if (current == this) {
                key(player, key.action(), key.value());
            }
        };
        noon();
    }

    /** Lets the clock run on to the site's next noon: at night there would be nothing to see of the Earth. */
    private void noon() {
        double before = -2;
        double now = sun();
        while (now > before || now < 0.5) {
            for (int i = 0; i < 20 * 60; i++) {
                flight.universe().advanceClock();
            }
            before = now;
            now = sun();
        }
        var rules = server.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        server.overworld().setDayTime(6000);
        server.overworld().setWeatherParameters(1_000_000, 0, false, false);
        LOG.info("WORLD-01 session: the sun is {} degrees up, clock {} s", Math.round(Math.toDegrees(Math.asin(now))),
                flight.universe().micros() / 1_000_000);
    }

    /** The sine of the sun's height at the site. */
    private double sun() {
        long t = flight.universe().micros();
        Vector3 sun = Bodies.CATALOG.state(BodyCatalog.SUN, t).position()
                .minus(Bodies.CATALOG.state(BodyCatalog.EARTH, t).position());
        return Site.at(0, 0, t).up().dot(sun) / sun.norm();
    }

    private SessionSteps.Step step() {
        return steps.get(index);
    }

    private List<UUID> players() {
        List<UUID> out = NAMES.stream().map(FakeClient::id).toList();
        return step().swapped() ? out.reversed() : out;
    }

    private void event(String type, String detail) {
        if (log != null) {
            log.row("server-events", "t_us,event,step,attempt,detail", flight.universe().micros(), type, index + 1,
                    attempt, Csv.quoted(detail));
            log.flush();
        }
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void tick() {
        if (server.getPlayerList().getPlayerCount() < NAMES.size() && phase != Phase.DONE) {
            return; // Somebody has gone: wait for them.
        }
        boolean show = server.getTickCount() % 10 == 0;
        if (phase == Phase.DONE) {
            if (show) {
                show();
            }
            // The clients close themselves ten seconds after they are told; then the server stops.
            if (++phaseTicks >= (FAKE ? 20 : 400)) {
                current = null;
                server.halt(false);
            }
            return;
        }
        if (server.tickRateManager().isFrozen()) {
            if (show) {
                show();
            }
            return;
        }
        phaseTicks++;
        try {
            switch (phase) {
                case RESET -> reset();
                case FLY -> fly();
                case RATE -> rate();
                default -> { }
            }
        } catch (IllegalStateException | IllegalArgumentException failed) {
            LOG.error("WORLD-01 session, step {}", step().slug(), failed);
            event("failure", String.valueOf(failed.getMessage()));
            finish("failed", index + 1);
            return;
        }
        if (show && phase != Phase.DONE) {
            show();
        }
    }

    private void reset() {
        SessionSteps.Step step = step();
        if (phaseTicks == 1) {
            delay(0, 0);
            flight.clear();
            if (server.getPlayerList().getViewDistance() != step.view()) {
                server.getPlayerList().setViewDistance(step.view());
            }
        }
        if (phaseTicks == 5 && Site.spot() != step.spot()) {
            Site.use(step.spot());
            noon();
        }
        if (phaseTicks < 10) {
            return;
        }
        flight.way = step.way();
        flight.lean = step.lean();
        run = new ScenarioRun(server, step.scenario(), step.speed(), players(), step.holdTicks());
        looked = 0;
        event("step-start", step.slug());
        enter(Phase.FLY);
    }

    private void fly() {
        boolean before = run.flying();
        run.tick();
        if (!before && run.flying()) {
            began = flight.universe().micros();
            delay(step().delay(), step().jitter());
            event("flight", step().slug());
        }
        if (step().pictures()) {
            looked += run.everyoneSeated() ? 1 : 0;
            if (!flight.results().isEmpty()) {
                // Held where it crossed, turning with the ground.
                Vector3 beside = flight.results().getFirst().surface().get(1).position()
                        .minus(flight.results().getFirst().surface().getFirst().position());
                Vector3 at = new Vector3(0, 3000 + Site.SEA_LEVEL, 0);
                List<CraftRecord> craft = run.craft();
                // As they were on the ground's side: a craft's own attitude is by now the one in space.
                flight.put(craft, List.of(
                        new SurfaceState(at, Vector3.ZERO, flight.results().getFirst().surface().get(0).rotation()),
                        new SurfaceState(at.plus(beside), Vector3.ZERO,
                                flight.results().getFirst().surface().get(1).rotation())), Side.SPACE);
            }
        }
        if (run.done()) {
            enter(Phase.RATE);
        }
    }

    /** Which round of pictures the clients should take now; none during the first seconds on each side. */
    private String shoot() {
        if (phase != Phase.FLY || run == null || !step().pictures()) {
            return "";
        }
        if (!run.flying()) {
            return looked < 140 ? "" : "surface-rd" + step().view();
        }
        // Space as the product draws it, then with the surface's sky over it.
        return run.elapsed() < 4 ? "" : (run.elapsed() < 11 ? "space-rd" : "veiled-rd") + step().view();
    }

    private void rate() {
        boolean rated = rating[0] > 0 || rating[1] > 0;
        int wait = step().blind() ? SessionSteps.BLIND_RATING_TICKS : SessionSteps.RATING_TICKS;
        if (FAKE || step().pictures() || rated && phaseTicks >= 40 || phaseTicks >= wait) {
            finish("done", index + 1);
        }
    }

    /** What must hold whatever the screen showed. */
    private String check() {
        List<String> wrong = new ArrayList<>();
        // While the panel waits for a rating the craft fly on, and may come down again.
        if (!run.crossings().startsWith(run.plan().crossings())) {
            wrong.add("crossings " + run.crossings() + " not " + run.plan().crossings());
        }
        if (!run.everyoneSeated()) {
            wrong.add("not everyone in their craft");
        }
        for (Crossing.Result r : flight.results()) {
            if (!r.refused().isEmpty()) {
                wrong.add("a rider stayed behind");
            }
        }
        if (run.toOrbit() && run.craft().stream().anyMatch(c -> flight.relative(c, flight.lastTick()).position().y()
                < 0.98 * Ascent.TOP)) {
            wrong.add("a craft did not reach its orbit");
        }
        if (step().pictures()) {
            for (int i = 0; i < run.craft().size(); i++) {
                Quat before = flight.results().getFirst().surface().get(i).rotation();
                Quat now = flight.relative(run.craft().get(i), flight.lastTick()).rotation();
                double same = Math.abs(before.x() * now.x() + before.y() * now.y() + before.z() * now.z()
                        + before.w() * now.w());
                if (same < 1 - 1e-6) { // 0.2 degrees.
                    wrong.add("a craft was turned while its pictures were taken");
                }
            }
        }
        for (FakeClient client : fakes) {
            int seat = run.plan().seat().get(players().indexOf(client.player.getUUID()));
            if (seat >= 0 && (client.riding() == null || client.player.getVehicle() == null
                    || client.riding().id() != client.player.getVehicle().getId())) {
                wrong.add("a client does not have its own craft");
            }
        }
        return wrong.isEmpty() ? "ok" : String.join("; ", wrong);
    }

    /** Writes the step's row and goes to {@code next}. */
    private void finish(String outcome, int next) {
        server.tickRateManager().setFrozen(false);
        delay(0, 0);
        SessionSteps.Step step = step();
        String check = run == null || !outcome.equals("done") ? "" : check();
        if (log != null) {
            log.row("server-steps", "t_us,step,slug,attempt,scenario,speed,way,lean,swapped,view,delay_ms,jitter_ms,"
                            + "flight_t_us,outcome,rating_a,rating_b,marks,craft,check",
                    flight.universe().micros(), index + 1, step.slug(), attempt, step.scenario(), step.speed(),
                    step.way(), step.lean() ? 1 : 0, step.swapped() ? 1 : 0, step.view(), step.delay(), step.jitter(),
                    began, outcome, rating[0] == 0 ? "" : rating[0], rating[1] == 0 ? "" : rating[1], marks,
                    run == null ? "" : run.craft().stream().map(c -> c.id().toString())
                            .collect(Collectors.joining(" ")), Csv.quoted(check));
            log.flush();
        }
        LOG.info("WORLD-01 session: step {} {} {} {}", index + 1, step.slug(), outcome, check);
        event("step-end", outcome);
        rating[0] = rating[1] = 0;
        marks = 0;
        attempt = next == index ? attempt + 1 : 1;
        run = null;
        if (next >= last) {
            enter(Phase.DONE);
            show();
        } else {
            index = next;
            enter(Phase.RESET);
        }
    }

    /** Which way was which, once the last of the blind steps is over. */
    private String reveal() {
        if (index == 0 || step().blind() || !steps.get(index - 1).blind()) {
            return "";
        }
        StringBuilder out = new StringBuilder(" (The three drawings were, going up: ");
        String scenario = "up";
        for (SessionSteps.Step s : steps) {
            if (s.blind()) {
                out.append(s.scenario().equals(scenario) ? "" : "; coming down: ").append(s.way().name()
                        .toLowerCase(Locale.ROOT)).append(' ');
                scenario = s.scenario();
            }
        }
        return out.append(".)").toString();
    }

    private void show() {
        Messages.Step message;
        if (phase == Phase.DONE) {
            message = new Messages.Step(steps.size(), steps.size(), "Session complete",
                    "Thank you. The games close by themselves.", 0, Messages.Step.FINISHED, 10, "");
        } else {
            SessionSteps.Step step = step();
            boolean flying = phase == Phase.FLY && run != null && run.flying();
            String text = switch (phase) {
                case RATE -> "Rate the crossing you just saw: 1 (unusable) to 5 (perfect). Type notes with T.";
                case FLY -> (flying ? "" : "Get ready. ") + step.watch() + reveal();
                default -> "Setting up. " + step.watch() + reveal();
            };
            int left = 0;
            if (phase == Phase.RATE) {
                left = ((step.blind() ? SessionSteps.BLIND_RATING_TICKS : SessionSteps.RATING_TICKS) - phaseTicks) / 20;
            } else if (run != null) {
                left = (int) Math.max(0, step.seconds() - run.elapsed());
            }
            int flags = (server.tickRateManager().isFrozen() ? Messages.Step.PAUSED : 0)
                    | (phase == Phase.RATE && !step.pictures() ? Messages.Step.RATING : 0)
                    | (flying ? Messages.Step.RUNNING : 0);
            message = new Messages.Step(index + 1, steps.size(), step.title(), text, left, flags, step.view(), shoot());
        }
        server.getPlayerList().getPlayers().forEach(player -> Messages.send(player, message));
    }

    private void delay(int delay, int jitter) {
        if (FAKE) {
            return;
        }
        String problem = ProxyControl.delay(delay, jitter);
        if (problem == null) {
            event("delay", delay + " " + jitter);
        } else if (delay > 0) {
            // Not fatal: the step runs without the delay, and the analysis says so.
            event("failure", "no delay proxy: " + problem);
        }
    }

    private void key(ServerPlayer player, int action, int value) {
        if (phase == Phase.DONE) {
            return;
        }
        String who = player.getScoreboardName();
        switch (action) {
            case Messages.Key.PAUSE -> {
                server.tickRateManager().setFrozen(!server.tickRateManager().isFrozen());
                event("pause", server.tickRateManager().isFrozen() ? "on" : "off");
            }
            case Messages.Key.REPEAT -> finish("repeated", index);
            case Messages.Key.SKIP -> finish("skipped", index + 1);
            case Messages.Key.MARK -> {
                marks++;
                event("mark", who);
            }
            case Messages.Key.RATE -> {
                if (phase == Phase.RATE && value >= 1 && value <= 5 && NAMES.contains(who)) {
                    rating[NAMES.indexOf(who)] = value;
                    event("rating", who + " " + value);
                }
            }
            default -> { }
        }
    }

    // Before the flight, so that what it decides in a tick is flown in that tick.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeTick(ServerTickEvent.Pre event) {
        MinecraftServer server = event.getServer();
        if (!SESSION) {
            return;
        }
        if (FAKE && fakes.isEmpty() && server.getTickCount() == 40) {
            NAMES.forEach(name -> fakes.add(new FakeClient(server, name)));
        }
        fakes.forEach(FakeClient::listen);
        if (current != null) {
            current.tick();
        } else if (arrived >= 0 && server.getPlayerList().getPlayerCount() == NAMES.size() && ++arrived >= 60) {
            arrived = -1; // Once.
            current = new SessionRunner(server);
        }
    }

    /** What a player types in the game's chat is their note on the step they are in. */
    @SubscribeEvent
    static void onChat(ServerChatEvent event) {
        if (current != null) {
            current.event("note", event.getPlayer().getScoreboardName() + ": " + event.getRawText());
            event.getPlayer().sendSystemMessage(Component.literal("(noted at step " + (current.index + 1) + ")"));
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        current = null;
        fakes.clear();
    }
}
