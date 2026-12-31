package session;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Carries out the steps, shows them, takes the keys and goes on after a restart. */
@EventBusSubscriber(modid = SessionMod.ID)
final class Runner {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int LONGEST_ABSENCE = 1200;
    private static final int PRESSED_PAUSE = 40;

    private enum Phase { WAIT, SETUP, SETTLE, RUN, RATE, LEAVE, STAY, DONE }

    private static Runner current;

    final MinecraftServer server;
    final boolean headless = Boolean.getBoolean("session.headless");
    /** Nobody sits at the computer. */
    final boolean nobody = headless || Boolean.getBoolean("session.unattended");
    final List<String> players = names("session.players");
    private final Set<String> simulated = new HashSet<>(names("session.simulated"));
    final Map<String, String> kept = new HashMap<>();
    String text = "";
    boolean finishing;

    private final Stage stage = new Stage(this);
    private final Session session;
    private final Recording recording = new Recording();
    private final Control control;
    private final boolean makingWorld = Boolean.getBoolean("session.makeWorld");
    private final Map<String, SimulatedPlayer> fakes = new LinkedHashMap<>();
    private final Map<String, Integer> fakeReturns = new HashMap<>();
    /** Players who are away because a step sent them, with the tick by which they must be back. */
    private final Map<String, Integer> excused = new HashMap<>();
    private final Map<Integer, Integer> attempts = new HashMap<>();
    /** The numbers of the steps to play, from 1. */
    private final List<Integer> order;
    private final List<String> press = new ArrayList<>(names("session.press"));

    private int position;
    private Step step;
    private int total;
    private Phase phase = Phase.WAIT;
    private int ticks;
    private int arrived;
    private int away;
    private boolean resumed;
    private Setup setup;
    private boolean frozen;
    private boolean paused;
    private int unpauseAt = -1;
    private int serverView;
    private int renderView;
    private boolean uncapped;
    private String panelRating = "";
    private Restart restart;
    /** The step that asked for the restart has ended; one asked for in begin waits for the first tick. */
    private boolean leaving;
    private int sprint;
    private Map<String, String> restartProperties = Map.of();
    private boolean deathExpected;
    private int marks;
    private double began;
    private final Map<String, Integer> ratings = new LinkedHashMap<>();
    private final Map<String, String> aims = new HashMap<>();
    private final Map<String, Target> sparks = new HashMap<>();
    private final Map<String, Messages.Typed> typed = new HashMap<>();
    private long lastAlive;

    private static List<String> names(String property) {
        String all = System.getProperty(property, "");
        return all.isEmpty() ? List.of() : List.of(all.split(","));
    }

    private Runner(MinecraftServer server) {
        this.server = server;
        session = Names.load(System.getProperty("session.class"), Session.class, null);
        order = names("session.steps").stream().map(Integer::parseInt).toList();
        control = new Control(Path.of(System.getProperty("session.control")));
        if (headless) {
            simulated.addAll(players);
        }
        if (session == null) {
            throw new IllegalStateException("the session's class cannot be used");
        }
        Names.addOn().channels(recording);
        session.record(recording);
        Path state = stateFile();
        if (Files.exists(state)) {
            Properties saved = new Properties();
            try (Reader in = Files.newBufferedReader(state)) {
                saved.load(in);
                Files.delete(state); // Only once: another end of the server is a failure.
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            position = Integer.parseInt(saved.getProperty("position"));
            for (String name : saved.stringPropertyNames()) {
                if (name.startsWith("kept.")) {
                    kept.put(name.substring(5), saved.getProperty(name));
                } else if (name.startsWith("attempts.")) {
                    attempts.put(Integer.parseInt(name.substring(9)), Integer.parseInt(saved.getProperty(name)));
                }
            }
            resumed = true;
        }
        server.tickRateManager().setTickRate(Float.parseFloat(System.getProperty("session.rate", "20")));
        if (!makingWorld) {
            open();
            // What a step goes on from must not move before the players are back to see it.
            server.tickRateManager().setFrozen(resumed && step != null && step.continues());
        }
    }

    private static Path stateFile() {
        return Path.of(System.getProperty("session.state"));
    }

    // The course of the session.

    /** Takes up the step at {@link #position}, or the end. */
    private void open() {
        if (position >= order.size()) {
            step = null;
            return;
        }
        List<Step> all = Plan.steps(session);
        total = all.size();
        int number = order.get(position);
        step = all.get(number - 1);
        Out.label(number, attempts.merge(number, 1, Integer::sum));
        setup = null;
        restart = null;
        leaving = false;
        sprint = 0;
        finishing = false;
        deathExpected = false;
        text = "";
        marks = 0;
        ratings.clear();
        frozen = false;
        paused = false;
        sparks.clear();
        aims.keySet().stream().toList().forEach(player -> clearAim(player));
        serverView = Integer.getInteger("session.viewDistance", 8);
        renderView = Integer.getInteger("session.renderDistance", 12);
        uncapped = false;
    }

    private void clearAim(String player) {
        aims.remove(player);
        Messages.send(server.getPlayerList().getPlayerByName(player), "aim", new Messages.Aim(-1, null, false, false));
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
        applyFreeze();
        startSprint();
    }

    private void applyFreeze() {
        var rate = server.tickRateManager();
        boolean want = paused || phase == Phase.SETTLE
                || frozen && (phase == Phase.SETUP || phase == Phase.RUN || phase == Phase.RATE);
        if (phase == Phase.WAIT) {
            return;
        }
        if (want) {
            rate.stopSprinting();
        }
        if (rate.isFrozen() != want) {
            rate.setFrozen(want);
        }
    }

    private boolean allHere() {
        for (String name : players) {
            ServerPlayer player = server.getPlayerList().getPlayerByName(name);
            if (player != null) {
                if (!excused.isEmpty() && excused.remove(name) != null) {
                    Out.event("back", "who", name);
                }
            } else if (!excused.containsKey(name)) {
                return false;
            } else if (server.getTickCount() > excused.get(name)) {
                excused.remove(name);
                error(name + "'s return", new IllegalStateException(name + " left as asked and did not come back"));
            }
        }
        return true;
    }

    private void tick() {
        alive();
        control.answer(this::asked);
        if (makingWorld) {
            makeWorld();
            return;
        }
        playSimulated();
        if (phase == Phase.DONE) {
            done(ticks++);
            return;
        }
        if (!allHere()) {
            arrived = 0;
            if (nobody && ++away > LONGEST_ABSENCE * (headless ? 1 : 3)) {
                away = 0;
                error("the players", new IllegalStateException("not all of " + players + " are in the game"));
                leaveStep("error", 1);
            }
            showSometimes();
            return;
        }
        away = 0;
        if (unpauseAt >= 0 && server.getTickCount() >= unpauseAt) {
            unpauseAt = -1;
            if (paused) {
                key("session", "pause", 0, Out.now());
            }
        }
        if (paused) {
            showSometimes();
            return;
        }
        try {
            advance();
        } catch (RuntimeException | LinkageError | AssertionError e) {
            error("step " + Out.step() + " in " + phase.name().toLowerCase(), e);
            leaveStep("error", 1);
        }
        if (phase == Phase.RUN || phase == Phase.RATE) {
            recording.write(stage, server.getTickCount());
            addOn("events", () -> Names.addOn().events(stage));
        }
        if (recording.messages() && server.getTickCount() % 20 == 0) {
            Traffic.write();
        }
        Out.flushSometimes();
        if (leaving) {
            endServer();
            return;
        }
        showSometimes();
        if (server.getTickCount() % 10 == 0) {
            sparks.forEach((name, at) -> {
                ServerPlayer player = server.getPlayerList().getPlayerByName(name);
                if (player != null) {
                    Vec3 p = at.at();
                    player.serverLevel().sendParticles(player, ParticleTypes.END_ROD, true, p.x, p.y, p.z, 6, 0.35,
                            0.35, 0.35, 0.01);
                }
            });
        }
    }

    private void addOn(String what, Runnable work) {
        try {
            work.run();
        } catch (LinkageError e) {
            once("missing", "this product has nothing for the add-on's " + what + ": " + e);
        } catch (RuntimeException e) {
            once("error", "the add-on's " + what + ": " + e + " at " + where(e));
        }
    }

    private final Set<String> told = new HashSet<>();

    private void once(String kind, String what) {
        if (told.add(what)) {
            Out.event(kind, "text", what);
        }
    }

    private void advance() {
        int t = ticks++;
        switch (phase) {
            case WAIT -> {
                // Clients that have just joined are still loading.
                if (++arrived >= (headless ? 20 : 60)) {
                    if (step == null) {
                        finishAll();
                    } else {
                        startStep();
                    }
                }
            }
            case SETUP -> {
                if (t == 0) {
                    step.prepare(stage);
                    server.getPlayerList().setViewDistance(serverView);
                    setup = step.continues() ? null : step.setup();
                    record(false);
                }
                if (setup == null || setup.ready(stage, t)) {
                    enter(Phase.SETTLE);
                } else if (t > setup.limit()) {
                    throw new IllegalStateException("the setup was not ready after " + setup.limit() / 20 + " s");
                }
            }
            case SETTLE -> {
                // So that the clients have caught up and the requester has read what to watch.
                if (t >= (headless ? 10 : 80)) {
                    began = Out.now();
                    Out.event("step-begin", "title", step.title, "seconds", step.seconds,
                            "blind", step.group != null && step.group.blind ? letter(step) : null);
                    record(true);
                    frozen = false; // The setup's freeze ends here; the step may ask for its own.
                    addOn("beginning", () -> Names.addOn().begin(stage));
                    step.begin(stage);
                    enter(Phase.RUN);
                }
            }
            case RUN -> run(t);
            case RATE -> {
                applyPressedRatings();
                boolean all = ratings.keySet().containsAll(players.stream().filter(p -> !isSimulated(p)).toList());
                if (nobody ? t >= 1 : all || t >= step.rating().seconds() * 20) {
                    leaveStep("done", 1);
                }
            }
            default -> { }
        }
    }

    private void startStep() {
        delay(Integer.getInteger("session.delay", 0), Integer.getInteger("session.jitter", 0));
        enter(Phase.SETUP);
    }

    private void run(int t) {
        rehearse(t);
        if (phase != Phase.RUN || paused) {
            ticks = phase == Phase.RUN ? t : ticks; // A tick in which it was paused has not passed.
            return;
        }
        step.tick(stage, t);
        if (nobody && phase == Phase.RUN) {
            step.act(stage, t);
        }
        if (phase != Phase.RUN) {
            return;
        }
        if (t > 40 * step.seconds + 1200) {
            throw new IllegalStateException("the step was to take " + step.seconds + " s and does not end");
        }
        if (restart != null || finishing || step.ticksLeft(t) <= 0) {
            if (deathExpected) {
                stateFile().toFile().delete();
                Out.event("restart-cancelled");
                deathExpected = false;
                check("the product ended the server", "FAILED", "it did not within the step");
            }
            step.end(stage);
            if (restart != null) {
                leaving = true;
                writeEnd("done");
            } else {
                panelRating = step.rating().question();
                enter(Phase.RATE);
                if (step.rating().seconds() <= 0) {
                    leaveStep("done", 1);
                }
            }
        }
    }

    private void writeEnd(String outcome) {
        Out.event("step-end", "title", step.title, "outcome", outcome, "marks", marks,
                "ratings", ratings.isEmpty() ? null : new LinkedHashMap<>(ratings), "began", began);
        LOG.info("Session: step {} {}: {}", Out.step(), step.title, outcome);
        Out.flush();
    }

    /** Ends the step and goes to another: 1 is the next, 0 this one again. */
    private void leaveStep(String outcome, int go) {
        if (step == null) {
            finishAll();
            return;
        }
        if (deathExpected) {
            stateFile().toFile().delete();
            Out.event("restart-cancelled");
        }
        writeEnd(outcome);
        reveal(outcome);
        record(false);
        panelRating = "";
        int next = position + go;
        if (go == 0) {
            while (next > 0 && Plan.steps(session).get(order.get(next) - 1).continues()) {
                next--;
            }
        } else if (!outcome.equals("done")) {
            // What goes on from this step has nothing to start from.
            List<Step> all = Plan.steps(session);
            while (next < order.size() && all.get(order.get(next) - 1).continues()) {
                Out.label(order.get(next), 1);
                Out.event("step-end", "title", all.get(order.get(next) - 1).title,
                        "outcome", outcome.equals("skipped") ? "skipped" : "not run");
                next++;
            }
        }
        go(next);
    }

    private void go(int next) {
        position = next;
        open();
        if (step == null) {
            finishAll();
        } else {
            startStep();
        }
    }

    private void reveal(String outcome) {
        if (step.group == null || !step.group.blind || step.place < step.group.size || outcome.equals("repeated")) {
            return;
        }
        List<Step> all = Plan.steps(session);
        Step.Group group = all.get(Out.step() - 1).group;
        String names = all.stream().filter(s -> s.group == group)
                .map(s -> letter(s) + " was \"" + s.title + "\"").collect(Collectors.joining(", "));
        Out.event("reveal", "text", names);
        say("The variants: " + names);
    }

    private static String letter(Step step) {
        return "variant " + (char) ('A' + step.place - 1);
    }

    private void say(String what) {
        server.getPlayerList().getPlayers().forEach(p -> p.sendSystemMessage(Component.literal(what)));
    }

    private void finishAll() {
        record(false);
        if (Boolean.getBoolean("session.stay") && phase != Phase.STAY) {
            step = null;
            enter(Phase.STAY);
            Out.event("staying");
            return;
        }
        Out.event("session-end");
        Out.flush();
        step = null;
        enter(Phase.DONE);
    }

    /** The clients close themselves ten seconds after they are told, and the server when they have left. */
    private void done(int t) {
        if (t % 10 == 0) {
            show();
        }
        if (t == 1) {
            fakes.values().stream().filter(fake -> !fake.gone()).forEach(fake -> fake.leave("The session is over"));
        }
        if (t > 1 && server.getPlayerList().getPlayerCount() == 0 || t >= 400) {
            server.halt(false);
        }
    }

    private void makeWorld() {
        int t = ticks++;
        try {
            if (session.makeWorld(stage, t)) {
                Out.event("session-end");
                server.halt(false);
            } else if (t > 24000) {
                throw new IllegalStateException("the world was not ready after 20 minutes of the game's time");
            }
        } catch (RuntimeException | LinkageError e) {
            error("making the world", e);
            server.halt(false);
        }
    }

    // Restarts.

    void restart(Restart how, Map<String, String> properties) {
        restart = how;
        restartProperties = properties;
    }

    void expectDeath() {
        deathExpected = true;
        saveState();
        Out.event("restart", "how", "product");
        Out.flush();
    }

    private void saveState() {
        Properties state = new Properties();
        state.setProperty("position", Integer.toString(position + 1));
        kept.forEach((key, value) -> state.setProperty("kept." + key, value));
        attempts.forEach((key, value) -> state.setProperty("attempts." + key, value.toString()));
        try (Writer out = Files.newBufferedWriter(stateFile())) {
            state.store(out, null);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void endServer() {
        saveState();
        Out.event("restart", "how", restart.name().toLowerCase(), "properties", restartProperties);
        Out.flush();
        LOG.info("Session: the server ends here on purpose ({})", restart);
        if (restart == Restart.KILL) {
            Runtime.getRuntime().halt(17);
        }
        restart = null;
        leaving = false;
        phase = Phase.LEAVE;
        server.halt(false);
    }

    /** One line that changes as long as ticks pass, for the launcher to see that the server lives. */
    private void alive() {
        if (System.nanoTime() - lastAlive > 1_000_000_000L) {
            lastAlive = System.nanoTime();
            try {
                Files.writeString(Path.of(System.getProperty("session.alive")), server.getTickCount() + "\n");
            } catch (IOException e) {
                LOG.warn("Session: {}", e.toString());
            }
        }
    }

    // Players.

    boolean isSimulated(String player) {
        return simulated.contains(player);
    }

    private void playSimulated() {
        if (server.getTickCount() < 20) {
            return;
        }
        for (String name : players) {
            if (!isSimulated(name)) {
                continue;
            }
            SimulatedPlayer fake = fakes.get(name);
            if (fake != null && !fake.gone()) {
                fake.tick();
            } else if (phase != Phase.DONE && phase != Phase.LEAVE
                    && server.getTickCount() >= fakeReturns.computeIfAbsent(name,
                            n -> fake == null ? 0 : server.getTickCount() + 100)) {
                fakeReturns.remove(name);
                SimulatedPlayer made = session.simulate(server, name);
                if (made == null) {
                    made = addOnPlayer(name);
                }
                fakes.put(name, made == null ? new SimulatedPlayer(server, name) : made);
            }
        }
    }

    private SimulatedPlayer addOnPlayer(String name) {
        try {
            return Names.addOn().simulate(server, name);
        } catch (LinkageError e) {
            once("missing", "this product has nothing for the add-on's simulated player: " + e);
            return null;
        }
    }

    Hands hands(String player) {
        ServerPlayer who = stage.player(player);
        return isSimulated(player) ? fakes.get(player) : new ClientHands(who);
    }

    void leave(String player, int after) {
        ServerPlayer who = stage.player(player);
        excused.put(player, server.getTickCount() + after + LONGEST_ABSENCE);
        if (isSimulated(player)) {
            fakeReturns.put(player, server.getTickCount() + after);
            fakes.get(player).leave("Sent away by the session");
        } else {
            Messages.send(who, "rejoin", Map.of("ticks", after));
            who.connection.disconnect(Component.literal("The session sends you away. You come back by yourself."));
        }
    }

    // What steps ask for.

    void freeze(boolean on) {
        frozen = on;
        applyFreeze();
    }

    void fast(int howMany) {
        sprint = howMany;
        startSprint();
    }

    /** Time still stands while a step begins, so what is asked for there waits until it runs. */
    private void startSprint() {
        if (sprint > 0 && phase == Phase.RUN && !server.tickRateManager().isFrozen()) {
            server.tickRateManager().requestGameToSprint(sprint);
            sprint = 0;
        }
    }

    void delay(int ms, int jitter) {
        String port = System.getProperty("session.proxy");
        if (port == null) {
            if (ms != 0 || jitter != 0) {
                Out.event("not-done", "text", "a delay of " + ms + " ms: there is no connection to delay");
            }
            return;
        }
        try (Socket proxy = new Socket(InetAddress.getByName("127.0.0.1"), Integer.parseInt(port))) {
            proxy.getOutputStream().write(("delay " + ms + " " + jitter + "\n").getBytes(StandardCharsets.UTF_8));
            // To the end of the line: closing before that would break the connection off.
            for (int c; (c = proxy.getInputStream().read()) >= 0 && c != '\n';) { }
        } catch (IOException e) {
            throw new IllegalStateException("the delay cannot be changed: " + e);
        }
    }

    void view(int forServer, int forClients, boolean noLimit) {
        serverView = forServer;
        renderView = forClients;
        uncapped = noLimit;
        server.getPlayerList().setViewDistance(forServer);
        if (phase == Phase.RUN) {
            record(true);
        }
    }

    void aim(String player, Target at, boolean arrow) {
        ServerPlayer who = stage.player(player);
        if (at == null) {
            sparks.remove(player);
            if (aims.containsKey(player)) {
                clearAim(player);
            }
            return;
        }
        Vec3 p = at.place();
        var aim = new Messages.Aim(at.entity() == null ? -1 : at.entity().getId(),
                p == null ? null : new double[] {p.x, p.y, p.z}, arrow, !arrow);
        String what = Messages.GSON.toJson(aim);
        if (!what.equals(aims.put(player, what))) {
            Messages.send(who, "aim", aim);
        }
        if (arrow && p != null) {
            sparks.put(player, at);
        }
    }

    void check(String what, String result, String detail) {
        Out.event("check", "what", what, "result", result, "detail", detail == null ? "" : detail.replace('\n', ' '));
    }

    void pictures(String label, List<View> views) {
        boolean any = false;
        for (String name : players) {
            ServerPlayer player = server.getPlayerList().getPlayerByName(name);
            if (Messages.hears(player)) {
                Messages.send(player, "pictures", new Messages.Shots(label, views.toArray(View[]::new)));
                any = true;
            }
        }
        if (!any) {
            Out.event("not-done", "text", "the picture " + label + ": there is no window");
        }
    }

    void mark(String who, String why, double t) {
        marks++;
        Out.eventAt(t, "mark", "who", who, "text", why, "phase", phase.name().toLowerCase(), "into", ticks / 20.0);
        for (String name : players) {
            Messages.send(server.getPlayerList().getPlayerByName(name), "mark", Map.of("who", who));
        }
    }

    private void note(String who, String said, double opened, double sent) {
        Out.eventAt(sent, "note", "who", who, "text", said, "opened", opened,
                "phase", phase.name().toLowerCase(), "into", ticks / 20.0);
    }

    /** Something went wrong that the session's author or the product must mend. */
    void error(String what, Throwable e) {
        LOG.error("Session: {}", what, e);
        Out.event("error", "text", what + ": " + (e instanceof RuntimeException && e.getMessage() != null
                ? e.getMessage() : e.toString()), "at", where(e));
        Out.flush();
    }

    /** The first line of the stack that is in the session's own code, or else the add-on's. */
    private static String where(Throwable e) {
        for (String property : new String[] {"session.class", "session.addon"}) {
            String name = System.getProperty(property, "");
            String its = name.substring(0, name.lastIndexOf('.') + 1);
            for (Throwable cause = e; cause != null && !its.isEmpty(); cause = cause.getCause()) {
                for (StackTraceElement line : cause.getStackTrace()) {
                    if (line.getClassName().startsWith(its)) {
                        return line.getFileName() + ":" + line.getLineNumber();
                    }
                }
            }
        }
        return e.getStackTrace().length == 0 ? "" : e.getStackTrace()[0].toString();
    }

    String command(String line, boolean strict) {
        List<String> said = new ArrayList<>();
        boolean[] refused = {false};
        CommandSource listener = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                said.add(message.getString());
                // How a command source marks a failure, in every case.
                refused[0] |= Objects.equals(message.getStyle().getColor(),
                        TextColor.fromLegacyFormat(ChatFormatting.RED));
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener), line);
        String out = String.join("\n", said);
        if (refused[0] && strict) {
            throw new IllegalStateException("\"" + line + "\" was refused: " + out.replace('\n', ' '));
        }
        return out;
    }

    // Showing and recording.

    private void record(boolean on) {
        for (String name : players) {
            Messages.send(server.getPlayerList().getPlayerByName(name), "record", new Messages.Record(Out.step(),
                    attempts.getOrDefault(Out.step(), 1), on, renderView, uncapped));
        }
    }

    private void showSometimes() {
        if (server.getTickCount() % 10 == 0) {
            show();
        }
    }

    private void show() {
        Messages.Panel panel;
        if (phase == Phase.DONE) {
            panel = new Messages.Panel(total, total, "Session complete", "Thank you. The games close by themselves.", "",
                    0, false, "", true);
        } else if (step == null) {
            panel = new Messages.Panel(total, total, "All steps are done", "The session stays until it is told to stop.",
                    "", 0, false, "", false);
        } else {
            boolean blind = step.group != null && step.group.blind;
            String title = blind ? letter(step).substring(0, 1).toUpperCase() + letter(step).substring(1) : step.title;
            String missing = players.stream().filter(p -> server.getPlayerList().getPlayerByName(p) == null)
                    .collect(Collectors.joining(", "));
            String now = switch (phase) {
                case RUN, RATE -> missing.isEmpty() ? text : "Waiting for " + missing + ".";
                default -> missing.isEmpty() ? "Setting up." : "Waiting for " + missing + ".";
            };
            int left = phase == Phase.RUN ? step.ticksLeft(ticks)
                    : phase == Phase.RATE ? step.rating().seconds() * 20 - ticks : step.seconds * 20;
            panel = new Messages.Panel(Out.step(), total, title, step.watch, now, Math.max(0, left / 20), paused,
                    phase == Phase.RATE ? panelRating : "", false);
        }
        for (String name : players) {
            Messages.send(server.getPlayerList().getPlayerByName(name), "panel", panel);
        }
    }

    // Keys.

    private String key(String who, String action, int value, double t) {
        if (phase == Phase.DONE || phase == Phase.LEAVE) {
            return "the session is over";
        }
        Out.eventAt(t, "key", "who", who, "text", action + (action.equals("rate") || action.equals("goto")
                ? " " + value : ""));
        switch (action) {
            case "pause" -> {
                paused = !paused;
                applyFreeze();
            }
            case "repeat" -> {
                if (step == null) {
                    return "there is no step to repeat";
                }
                paused = false;
                leaveStep("repeated", 0);
            }
            case "skip" -> {
                if (step == null) {
                    return "there is no step to skip";
                }
                paused = false;
                leaveStep("skipped", 1);
            }
            case "goto" -> {
                int to = order.indexOf(value);
                if (to < 0) {
                    return "this run has no step " + value + "; it has " + order;
                }
                List<Step> all = Plan.steps(session);
                while (to > 0 && all.get(order.get(to) - 1).continues()) {
                    to--;
                }
                paused = false;
                if (step != null) {
                    writeEnd("skipped");
                    record(false);
                }
                if (to > position) {
                    for (int i = position + 1; i < to; i++) {
                        Out.label(order.get(i), 1);
                        Out.event("step-end", "title", all.get(order.get(i) - 1).title, "outcome", "skipped");
                    }
                }
                go(to);
            }
            case "mark" -> mark(who, "", t);
            case "rate" -> {
                if (value < 1 || value > 5) {
                    return "a rating is from 1 to 5";
                }
                if (phase != Phase.RATE) {
                    return "no rating is asked for now";
                }
                ratings.put(who, value);
                Out.eventAt(t, "rating", "who", who, "value", value, "question", step.rating().question());
            }
            default -> {
                return "there is no key " + action;
            }
        }
        show();
        return action + (action.equals("pause") ? paused ? ": paused" : ": going on" : ": done");
    }

    private final List<Integer> pressedRatings = new ArrayList<>();

    /** Presses the keys that {@code --press} asks for: {@code step:attempt:tick:key} with commas between. */
    private void rehearse(int t) {
        String now = Out.step() + ":" + attempts.get(Out.step()) + ":" + t + ":";
        for (String one : List.copyOf(press)) {
            if (!one.startsWith(now) || phase != Phase.RUN || paused) {
                continue;
            }
            press.remove(one);
            String key = one.substring(now.length());
            String who = players.getFirst();
            if (key.startsWith("rate")) {
                pressedRatings.add(Integer.parseInt(key.substring(4)));
            } else if (key.startsWith("note=")) {
                note(who, key.substring(5), Out.now(), Out.now());
            } else {
                if (key.equals("pause")) {
                    unpauseAt = server.getTickCount() + PRESSED_PAUSE;
                }
                key(who, key, 0, Out.now());
            }
        }
    }

    private void applyPressedRatings() {
        pressedRatings.forEach(value -> key(players.getFirst(), "rate", value, Out.now()));
        pressedRatings.clear();
    }

    /** {@code session send}: "key pause", "stop", or a server command. */
    private String asked(String line) {
        if (line.equals("stop") || line.equals("/stop")) {
            if (step != null) {
                writeEnd("stopped");
            }
            Out.event("session-end", "early", step != null);
            Out.flush();
            step = null;
            enter(Phase.DONE);
            return "the session ends";
        }
        if (line.startsWith("key ")) {
            String[] words = line.substring(4).trim().split("\\s+");
            if (words[0].equals("note")) {
                note("send", line.substring(4).trim().substring(4).trim(), Out.now(), Out.now());
                return "noted";
            }
            String player = nobody ? players.getFirst() : "send";
            return key(player, words[0], words.length > 1 ? Integer.parseInt(words[1]) : 0, Out.now());
        }
        return command(line, true);
    }

    private void heard(ServerPlayer player, String kind, String json) {
        String who = player.getScoreboardName();
        switch (kind) {
            case "key" -> {
                Messages.Key key = Messages.GSON.fromJson(json, Messages.Key.class);
                key(who, key.action(), key.value(), key.t());
            }
            case "typed" -> typed.put(who, Messages.GSON.fromJson(json, Messages.Typed.class));
            case "hello" -> {
                Messages.send(player, "config", recording.config());
                if (phase == Phase.RUN || phase == Phase.RATE) {
                    record(true);
                } else {
                    record(false);
                }
                aims.remove(who);
                show();
            }
            default -> { }
        }
    }

    // What makes it run.

    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        if (!Out.on()) {
            return;
        }
        String list = System.getProperty("session.list");
        if (list != null) {
            list(Path.of(list));
            event.getServer().halt(false);
            return;
        }
        try {
            current = new Runner(event.getServer());
            Messages.onServer = (player, kind, json) -> current.heard(player, kind, json);
        } catch (RuntimeException | LinkageError e) {
            LOG.error("The session cannot start", e);
            Out.event("cannot-start", "text", String.valueOf(e.getMessage() == null ? e : e.getMessage()),
                    "at", where(e));
            event.getServer().halt(false);
        }
    }

    /** For the launcher, when the session's class needs the game to be loaded. */
    private static void list(Path file) {
        JsonObject out = new JsonObject();
        try {
            Session session = (Session) Class.forName(System.getProperty("session.class")).getConstructor().newInstance();
            out.add("steps", Messages.GSON.toJsonTree(Plan.describe(Plan.steps(session))));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            out.addProperty("error", cause + " at " + where(cause));
        }
        try {
            Files.writeString(file, out.toString());
        } catch (IOException e) {
            LOG.error("Cannot list the steps", e);
        }
    }

    // After the product's own end-of-tick work.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTick(ServerTickEvent.Post event) {
        if (current != null) {
            current.tick();
        }
    }

    @SubscribeEvent
    static void onChat(ServerChatEvent event) {
        if (current != null && current.phase != Phase.DONE) {
            String who = event.getPlayer().getScoreboardName();
            Messages.Typed when = current.typed.remove(who);
            double now = Out.now();
            current.note(who, event.getRawText(), when == null ? now : when.opened(), when == null ? now : when.sent());
            event.getPlayer().sendSystemMessage(Component.literal("(noted at step " + Out.step() + ")"));
        }
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            Out.event("join", "who", player.getScoreboardName());
            current.server.getPlayerList().op(player.getGameProfile());
            if (current.recording.messages() && !current.isSimulated(player.getScoreboardName())) {
                Traffic.watch(player);
            }
        }
    }

    private static final java.util.Set<net.minecraft.world.entity.player.Player> LEFT =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    @SubscribeEvent
    static void onPickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Post event) {
        int taken = event.getOriginalStack().getCount() - event.getCurrentStack().getCount();
        if (current != null && taken > 0) {
            Out.event("pickup", "who", event.getPlayer().getScoreboardName(), "thing", Names.of(event.getItemEntity()),
                    "text", taken + " " + event.getOriginalStack().getItem());
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (current != null) {
            String who = event.getEntity().getScoreboardName();
            if (!LEFT.add(event.getEntity())) {
                return; // The stopping server logs a simulated player out a second time.
            }
            boolean meant = current.excused.containsKey(who) || current.phase == Phase.DONE
                    || current.phase == Phase.LEAVE;
            Out.event("disconnect", "who", who, "expected", meant);
        }
    }

    @SubscribeEvent
    static void onMount(EntityMountEvent event) {
        if (current != null && event.getEntityMounting() instanceof ServerPlayer player) {
            Out.event("seat", "who", player.getScoreboardName(), "text",
                    (event.isMounting() ? "sits in " : "gets up from ") + Names.of(event.getEntityBeingMounted()));
        }
    }

    @SubscribeEvent
    static void onAppear(EntityJoinLevelEvent event) {
        entity(event.getEntity(), "appears");
    }

    @SubscribeEvent
    static void onGo(EntityLeaveLevelEvent event) {
        entity(event.getEntity(), "goes");
    }

    private static void entity(net.minecraft.world.entity.Entity entity, String what) {
        if (current != null && !entity.level().isClientSide && !(entity instanceof ServerPlayer)
                && Names.recorded(entity, current.recording.config().types())) {
            Out.event("entity", "thing", Names.of(entity), "text", what, "why",
                    entity.getRemovalReason() == null ? null : entity.getRemovalReason().name().toLowerCase());
        }
    }

    @SubscribeEvent
    static void onCommands(RegisterCommandsEvent event) {
        if (!Out.on()) {
            return;
        }
        var root = Commands.literal("session").requires(source -> source.hasPermission(2));
        for (String action : Arrays.asList("pause", "repeat", "skip", "mark")) {
            root.then(Commands.literal(action).executes(c -> pressed(c.getSource(), action, 0)));
        }
        for (String action : Arrays.asList("rate", "goto")) {
            root.then(Commands.literal(action).then(Commands.argument("number", IntegerArgumentType.integer(1))
                    .executes(c -> pressed(c.getSource(), action, IntegerArgumentType.getInteger(c, "number")))));
        }
        root.then(Commands.literal("note").then(Commands.argument("text", StringArgumentType.greedyString())
                .executes(c -> {
                    current.note(c.getSource().getTextName(), StringArgumentType.getString(c, "text"), Out.now(),
                            Out.now());
                    return 1;
                })));
        event.getDispatcher().register(root);
    }

    private static int pressed(CommandSourceStack source, String action, int value) {
        if (current == null) {
            return 0;
        }
        String said = current.key(source.getTextName(), action, value, Out.now());
        source.sendSuccess(() -> Component.literal(said), false);
        return 1;
    }
}
