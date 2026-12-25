package region04session;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.craft.CraftEntity;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;

/**
 * Carries out the steps once both players are in: sets each up with the mod's own commands, says what
 * to watch, and writes down what the server saw and what the players say. It goes on by itself after
 * the kill that one step makes.
 */
@EventBusSubscriber(modid = SessionMod.ID)
final class Session {
    static final List<String> NAMES = List.of("PlayerA", "PlayerB");
    private static final Logger LOG = LogUtils.getLogger();
    private static final String OUTPUT = System.getProperty("region04.output");
    /** No windows: the server plays both players, as a check of the session itself. */
    private static final boolean FAKE = Boolean.getBoolean("region04.fake");
    /** For the rehearsal: keys to press, as {@code step:attempt:tick:action} with commas between. */
    private static final List<String> KEYS = List.of(System.getProperty("region04.keys", "").split(","));
    private static final int RATING_TICKS = 160;
    private static final int SETTLE_TICKS = 80;
    private static final int SETTLE_LIMIT = 600;
    private static final Pattern CRAFT = Pattern.compile("(?m)^([0-9a-f]{8})\\b");

    private enum Phase { CLEAR, SEAT, SETTLE, RUN, RATE, KILL, DONE }

    private static Session current;
    private static int arrived;
    private static final List<FakeClient> fakes = new ArrayList<>();

    private final MinecraftServer server;
    private final List<Steps.Step> steps = Steps.all();
    private final int last;
    private int index;
    private Phase phase = Phase.CLEAR;
    private int ticks;
    private boolean paused;
    private int attempt;
    /** Short IDs of PlayerA's and PlayerB's craft. */
    String a = "";
    String b = "";
    private String note = "";
    private final StringBuilder regions = new StringBuilder();
    private final List<String> checks = new ArrayList<>();
    private boolean failed;
    private final Map<String, Integer> ratings = new LinkedHashMap<>();
    private int marks;
    private Properties carried = new Properties();
    private String sentAway = "";

    private Session(MinecraftServer server) {
        this.server = server;
        last = Math.min(Integer.getInteger("region04.last", steps.size()), steps.size());
        index = Math.clamp(Integer.getInteger("region04.first", 1) - 1, 0, last - 1);
        Path file = stateFile();
        if (Files.exists(file)) {
            try (Reader in = Files.newBufferedReader(file)) {
                carried.load(in);
            } catch (IOException e) {
                LOG.error("Could not read the session's place", e);
            }
            // Only once: if the server ends again for another reason, the step before is made again.
            file.toFile().delete();
            index = Integer.parseInt(carried.getProperty("index"));
            a = carried.getProperty("a");
            b = carried.getProperty("b");
        } else if (steps.get(index).continues) {
            index--;
        }
        phase = step().continues ? Phase.SETTLE : Phase.CLEAR;
        attempt = attempts() + 1;
    }

    /** How often the step has been written down already, also by a server that was killed since. */
    private int attempts() {
        Path file = directory().resolve("session.csv");
        if (!Files.exists(file)) {
            return 0;
        }
        try {
            return (int) Files.readAllLines(file).stream().filter(row -> row.startsWith("step," + (index + 1) + ","))
                    .count();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // For the steps.

    boolean fake() {
        return FAKE;
    }

    ServerLevel space() {
        return server.getLevel(SpaceDimension.KEY);
    }

    ServerPlayer playerA() {
        return server.getPlayerList().getPlayerByName("PlayerA");
    }

    ServerPlayer playerB() {
        return server.getPlayerList().getPlayerByName("PlayerB");
    }

    void note(String text) {
        note = text;
    }

    void check(String what, boolean fine, String detail) {
        checks.add((fine ? "ok: " : "FAILED: ") + what + (detail.isEmpty() ? "" : " (" + detail.replace('\n', ' ') + ")"));
        failed |= !fine;
    }

    void checkSeats() {
        check("both are still in their seats", isIn(playerA(), a) && isIn(playerB(), b), "");
    }

    boolean isIn(ServerPlayer player, String craft) {
        return player.getVehicle() instanceof CraftEntity in && in.craftId().toString().startsWith(craft);
    }

    /** The craft's entity, or null. */
    CraftEntity craft(String id) {
        for (var entity : space().getAllEntities()) {
            if (entity instanceof CraftEntity craft && !craft.isRemoved() && craft.craftId().toString().startsWith(id)) {
                return craft;
            }
        }
        return null;
    }

    List<ItemEntity> items(Vec3 around) {
        return space().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(around, 60, 60, 60));
    }

    double[] state(String craft) {
        for (String line : command("spacemod craft record " + craft).split("\n")) {
            if (line.startsWith("state=")) {
                return Arrays.stream(line.substring(6).split(" ")).mapToDouble(Double::parseDouble).toArray();
            }
        }
        throw new IllegalStateException("craft " + craft + " has no state");
    }

    /** Between the two craft's centres (m). */
    double apart() {
        double[] p = state(a);
        double[] q = state(b);
        return Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
    }

    /** The numbers of regions there were during the step, in order. */
    String regionsSeen() {
        return regions.toString();
    }

    double tickMillis() {
        return server.getAverageTickTimeNanos() / 1e6;
    }

    void put(String player, Vec3 at, float yaw) {
        command("execute in spacemod:space run tp " + player + " " + at.x + " " + at.y + " " + at.z + " " + yaw + " 0");
        ServerPlayer moved = server.getPlayerList().getPlayerByName(player);
        moved.getAbilities().flying = true;
        moved.onUpdateAbilities();
    }

    String carried(String key) {
        return carried.getProperty(key);
    }

    void killAfterSendingAway(String player, Properties state) {
        carried = state;
        carried.setProperty("index", Integer.toString(index + 1));
        sentAway = player;
        enter(Phase.KILL);
    }

    /** Runs a command as the server's console and returns what it says. */
    String command(String line) {
        List<String> said = new ArrayList<>();
        CommandSource listener = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                said.add(message.getString());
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
        if (out.startsWith("Refused") || out.contains("<--[HERE]")) {
            throw new IllegalStateException(line + ": " + out);
        }
        return out;
    }

    // The session itself.

    private Path directory() {
        return Path.of(OUTPUT);
    }

    private Path stateFile() {
        return directory().resolve("session-state.properties");
    }

    private Steps.Step step() {
        return steps.get(index);
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }

    private void tick() {
        if (phase == Phase.KILL) {
            kill();
            return;
        }
        if (playerA() == null || playerB() == null || paused) {
            if (server.getTickCount() % 10 == 0) {
                show();
            }
            return;
        }
        int t = ticks++;
        try {
            switch (phase) {
                case CLEAR -> clear(t);
                case SEAT -> seat(t);
                case SETTLE -> settle(t);
                case RUN -> run(t);
                case RATE -> {
                    if (ratings.size() == 2 || t >= (FAKE ? 1 : RATING_TICKS)) {
                        finish("done", index + 1);
                    }
                }
                case DONE -> {
                    // The clients close themselves ten seconds after they are told.
                    if (t >= (FAKE ? 1 : 300)) {
                        server.halt(false);
                    }
                }
                default -> { }
            }
        } catch (RuntimeException e) {
            LOG.error("REGION-04 session, step {}", index + 1, e);
            check("the step ran", false, String.valueOf(e.getMessage()));
            finish("error", index + 1);
        }
        if (server.getTickCount() % 10 == 0 || phase == Phase.DONE) {
            show();
        }
    }

    private void clear(int t) {
        if (t == 0) {
            server.tickRateManager().setFrozen(false);
            server.getPlayerList().setViewDistance(step().viewDistance);
            regions.setLength(0);
            checks.clear();
            failed = false;
            ratings.clear();
            marks = 0;
            note = "";
            record("");
            playerA().stopRiding();
            playerB().stopRiding();
        } else if (t == 5) {
            Matcher ids = CRAFT.matcher(command("spacemod craft list"));
            while (ids.find()) {
                command("spacemod craft remove " + ids.group(1));
            }
            command("gamemode creative @a");
            // Near where the craft are made, out of any region.
            put("PlayerA", new Vec3(0.5, 101, 0.5), 0);
            put("PlayerB", new Vec3(4.5, 101, 0.5), 0);
            command("execute in spacemod:space run kill @e[type=item]");
        } else if (t >= 40) {
            a = spawn(8.5, 28.5, step().yawA);
            b = spawn(23.5, 8.5, step().yawB);
            enter(Phase.SEAT);
        }
    }

    private String spawn(double x, double z, float yaw) {
        String said = command("execute in spacemod:space run spacemod craft spawn " + x + " 100 " + z + " " + yaw);
        return said.substring(said.lastIndexOf(' ') + 1);
    }

    private void seat(int t) {
        if (craft(a) == null || craft(b) == null) {
            if (t > SETTLE_LIMIT) {
                throw new IllegalStateException("the craft did not appear");
            }
        } else if (t >= 20) {
            command("spacemod craft seat PlayerA " + a + " 0");
            command("spacemod craft seat PlayerB " + b + " 0");
            server.tickRateManager().setFrozen(true);
            Steps.Step step = step();
            command("spacemod craft orbit " + a + " earth state 6771008.8 0 0 0 0 7672.6");
            command("spacemod craft orbit " + b + " earth state " + (6771008.8 + step.up) + " " + step.ahead + " 0 0 "
                    + step.speed + " 7672.6");
            enter(Phase.SETTLE);
        }
    }

    /** Once its chunks are loaded. */
    private boolean isInRegion(ServerPlayer player) {
        return RegionManager.of(server).regionOf(player) != null;
    }

    private void settle(int t) {
        boolean ready = step().continues ? playerA() != null
                : isIn(playerA(), a) && isIn(playerB(), b) && isInRegion(playerA()) && isInRegion(playerB());
        if (!ready && t < SETTLE_LIMIT || t < SETTLE_TICKS) {
            return;
        }
        if (!ready) {
            throw new IllegalStateException("the players are not in their seats");
        }
        step().begin(this);
        record(label());
        server.tickRateManager().setFrozen(false);
        enter(Phase.RUN);
    }

    private void run(int t) {
        if (step().viewDistance < 32 && index < 6) {
            String all = command("spacemod region list");
            String now = all.startsWith("There are no") ? "0" : Integer.toString(all.split("\n").length);
            if (!regions.toString().endsWith(now)) {
                regions.append(regions.isEmpty() ? "" : ",").append(now);
            }
        }
        step().tick(this, t);
        if (phase == Phase.RUN && step().left(t) <= 0) {
            step().end(this);
            enter(Phase.RATE);
        }
    }

    private void kill() {
        int t = ticks++;
        if (t == 0) {
            write("killed");
            try (Writer out = Files.newBufferedWriter(stateFile())) {
                carried.store(out, "REGION-04 session: where to go on after the kill");
                Files.writeString(directory().resolve("restart-requested"), "\n");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            command("kick " + sentAway + " The session sends you away here. You come back by yourself.");
        } else if (t == 20) {
            command("save-all flush");
        } else if (t == 22) {
            LOG.info("REGION-04 session: the server ends here on purpose, as if killed");
            Runtime.getRuntime().halt(17);
        }
    }

    private String label() {
        return String.format("step%02d-%d", index + 1, attempt);
    }

    private void record(String label) {
        for (ServerPlayer player : new ServerPlayer[] {playerA(), playerB()}) {
            Messages.send(player, new Messages.Record(label, step().renderDistance, step().uncapped));
        }
    }

    private void write(String outcome) {
        row("step", outcome, failed ? "FAILED" : "ok", String.join("; ", checks), rating(0), rating(1),
                Integer.toString(marks));
        LOG.info("REGION-04 session: step {} {}: {} {}", index + 1, step().title, outcome, checks);
    }

    /** One line of session.csv: what kind it is, the step, the attempt, and the rest. */
    private void row(String kind, String... values) {
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(directory().resolve("session.csv"),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND))) {
            out.print(kind + "," + (index + 1) + ",\"" + step().title + "\"," + attempt);
            for (String value : values) {
                out.print(",\"" + value.replace("\"", "\"\"") + "\"");
            }
            out.println();
        } catch (IOException e) {
            LOG.error("Could not write the session's results", e);
        }
    }

    private String rating(int which) {
        Integer value = ratings.get(NAMES.get(which));
        return value == null ? "" : value.toString();
    }

    private void finish(String outcome, int next) {
        record("");
        write(outcome);
        server.tickRateManager().setFrozen(false);
        checks.clear();
        failed = false;
        ratings.clear();
        marks = 0;
        note = "";
        if (next >= last) {
            enter(Phase.DONE);
            return;
        }
        // The step after the kill has nothing to start from without it.
        while (steps.get(next).continues) {
            next += next > index ? 1 : -1;
        }
        if (next >= last) {
            enter(Phase.DONE);
            return;
        }
        index = next;
        attempt = attempts() + 1;
        enter(Phase.CLEAR);
    }

    private void show() {
        Messages.Panel panel;
        if (phase == Phase.DONE) {
            panel = new Messages.Panel(steps.size(), steps.size(), "Session complete",
                    "Thank you. Both games close by themselves.", 0, false, false, true);
        } else {
            Steps.Step step = step();
            boolean running = phase == Phase.RUN;
            String text = switch (phase) {
                case RATE -> "Rate this step in either window: 1 (broken) to 5 (perfect).";
                case RUN -> step.watch + note;
                default -> "Setting up. " + step.watch;
            };
            int left = running ? step.left(ticks) : phase == Phase.RATE ? RATING_TICKS - ticks : step.seconds * 20;
            panel = new Messages.Panel(index + 1, steps.size(), step.title, text, Math.max(0, left / 20), paused,
                    phase == Phase.RATE, false);
        }
        Messages.send(playerA(), panel);
        Messages.send(playerB(), panel);
    }

    private void key(String player, Messages.Key key) {
        if (phase == Phase.DONE || phase == Phase.KILL) {
            return;
        }
        switch (key.action()) {
            case Messages.Key.PAUSE -> {
                paused = !paused;
                // Setting up has stopped time already, and the step itself starts it.
                server.tickRateManager().setFrozen(paused || phase == Phase.SETTLE);
            }
            case Messages.Key.REPEAT -> leave("repeated", index);
            case Messages.Key.SKIP -> leave("skipped", index + 1);
            case Messages.Key.MARK -> {
                marks++;
                row("mark", player, phase + " " + ticks / 20 + " s");
            }
            case Messages.Key.RATE -> {
                if (phase == Phase.RATE && key.value() >= 1 && key.value() <= 5) {
                    ratings.put(player, key.value());
                }
            }
            default -> { }
        }
        show();
    }

    private void rehearseKeys() {
        if (!FAKE) {
            return;
        }
        // A pause ends 40 ticks later, although the step's own time stands still.
        if (paused && server.getTickCount() - pausedAt == 40) {
            key("PlayerA", new Messages.Key(Messages.Key.PAUSE, 0));
        }
        String now = (index + 1) + ":" + attempt + ":" + ticks + ":";
        for (String key : KEYS) {
            if (phase == Phase.RUN && !paused && key.startsWith(now) && !key.equals(lastKey)) {
                lastKey = key;
                pausedAt = server.getTickCount();
                LOG.info("REGION-04 session: rehearsing key {}", key);
                key("PlayerA", new Messages.Key(Integer.parseInt(key.substring(now.length())), 0));
                return;
            }
        }
    }

    private String lastKey = "";
    private int pausedAt;

    private void leave(String outcome, int next) {
        paused = false;
        finish(outcome, next);
    }

    // What makes it run.

    @SubscribeEvent
    static void onChat(ServerChatEvent event) {
        if (current != null && current.phase != Phase.DONE) {
            current.row("note", event.getPlayer().getScoreboardName(), current.phase + " " + current.ticks / 20 + " s",
                    event.getRawText());
            event.getPlayer().sendSystemMessage(Component.literal("(noted at step " + (current.index + 1) + ")"));
        }
    }

    // After the product's own end-of-tick work.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTick(ServerTickEvent.Post event) {
        if (OUTPUT == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (FAKE) {
            if (fakes.isEmpty() && server.getTickCount() >= 20) {
                NAMES.forEach(name -> fakes.add(FakeClient.join(server, name)));
                server.tickRateManager().setTickRate(Integer.getInteger("region04.rate", 20));
            }
            fakes.forEach(FakeClient::tick);
        }
        if (current != null) {
            current.rehearseKeys();
            current.tick();
            return;
        }
        boolean both = NAMES.stream().allMatch(name -> server.getPlayerList().getPlayerByName(name) != null);
        arrived = both ? arrived + 1 : 0;
        if (arrived >= 40) {
            Messages.onKey = (player, key) -> current.key(player.getScoreboardName(), key);
            current = new Session(server);
        }
    }
}
