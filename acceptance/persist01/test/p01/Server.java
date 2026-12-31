package p01;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** One dedicated-server process in its own game directory, driven through its console. */
public final class Server implements AutoCloseable {
    private static final long TIMEOUT_MS = 90_000;

    public final Path dir;
    private final Process process;
    private final Writer input;
    private final List<String> lines = new CopyOnWriteArrayList<>();
    private final Map<String, JsonObject> replies = new ConcurrentHashMap<>();
    private final Thread reader;
    private volatile boolean ready;
    private volatile boolean ticked;
    private int nextId;

    public static final class Options {
        public Path modJar = Env.candidateJar();
        public boolean freeze;

        public Options freeze() {
            freeze = true;
            return this;
        }

        public Options mod(Path jar) {
            modJar = jar;
            return this;
        }
    }

    public static Options options() {
        return new Options();
    }

    private Server(Path dir, Options options) {
        this.dir = dir;
        try {
            Path mods = dir.resolve("mods");
            Files.createDirectories(mods);
            Files.createDirectories(dir.resolve("tmp"));
            Files.copy(options.modJar, mods.resolve("spacemod.jar"), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(Env.harnessJar(), mods.resolve("p01harness.jar"), StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(dir.resolve("eula.txt"), "eula=true\n");
            Files.writeString(dir.resolve("server.properties"), String.join("\n",
                    "server-ip=127.0.0.1", "server-port=0", "online-mode=false", "view-distance=4",
                    "simulation-distance=4", "level-type=minecraft\\:flat", "spawn-protection=0",
                    "generate-structures=false", "spawn-monsters=false", "spawn-animals=false",
                    "spawn-npcs=false", "allow-flight=true", "max-tick-time=-1", "difficulty=peaceful",
                    "enable-command-block=false", "sync-chunk-writes=false") + "\n");

            List<String> command = new ArrayList<>();
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.add("-Dfile.encoding=UTF-8");
            command.add("-Duser.country=US");
            command.add("-Duser.language=en");
            command.add("-Xmx1g");
            command.add("-Djava.io.tmpdir=" + dir.resolve("tmp"));
            command.add("-Djna.tmpdir=" + dir.resolve("tmp"));
            command.add("-Dp01.freeze=" + options.freeze);
            command.add("@" + Env.vmArgs(dir));
            command.add("-cp");
            command.add(Env.serverClasspath());
            command.add("net.neoforged.devlaunch.Main");
            command.add("@" + Env.programArgs());

            process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
            input = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        reader = new Thread(this::read, "server-output");
        reader.setDaemon(true);
        reader.start();
    }

    private void read() {
        try (BufferedReader out = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
                Writer log = Files.newBufferedWriter(dir.resolve("console-" + System.nanoTime() + ".log"))) {
            for (String line = out.readLine(); line != null; line = out.readLine()) {
                lines.add(line);
                log.write(line);
                log.write('\n');
                log.flush();
                int at = line.indexOf("@@P01 ");
                if (at >= 0) {
                    JsonObject message = JsonParser.parseString(line.substring(at + 6)).getAsJsonObject();
                    if (message.has("event")) {
                        ready |= message.get("event").getAsString().equals("ready");
                        ticked |= message.get("event").getAsString().equals("firstTick");
                    } else {
                        replies.put(message.get("id").getAsString(), message);
                    }
                    synchronized (this) {
                        notifyAll();
                    }
                }
            }
        } catch (IOException e) {
            lines.add("reader: " + e);
        }
        synchronized (this) {
            notifyAll();
        }
    }

    /** Starts a server and waits until it is ready. */
    public static Server start(Path dir, Options options) {
        Server server = new Server(dir, options);
        server.awaitReady();
        return server;
    }

    public static Server start(Path dir) {
        return start(dir, options());
    }

    /** Starts a server that is expected to refuse to run; returns without waiting. */
    public static Server launch(Path dir, Options options) {
        return new Server(dir, options);
    }

    private void awaitReady() {
        long end = System.currentTimeMillis() + TIMEOUT_MS;
        synchronized (this) {
            while (!ready) {
                if (!process.isAlive() || System.currentTimeMillis() > end) {
                    process.destroyForcibly();
                    throw new AssertionError("server did not become ready in " + dir + "\n" + tail(60));
                }
                pause();
            }
        }
    }

    private void pause() {
        try {
            wait(100);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean isReady() {
        return ready;
    }

    public boolean hasTicked() {
        return ticked;
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    public boolean awaitExit(long seconds) {
        try {
            boolean done = process.waitFor(seconds, TimeUnit.SECONDS);
            if (done) {
                reader.join(5000);
            }
            return done;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<String> log() {
        return lines;
    }

    public String tail(int n) {
        List<String> copy = new ArrayList<>(lines);
        return String.join("\n", copy.subList(Math.max(0, copy.size() - n), copy.size()));
    }

    public void console(String line) {
        try {
            input.write(line + "\n");
            input.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("server gone\n" + tail(40), e);
        }
    }

    private String send(String op, String rest) {
        String id = "r" + (++nextId);
        console("p01 " + id + " " + op + (rest.isEmpty() ? "" : " " + rest));
        return id;
    }

    private JsonObject await(String id, long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        synchronized (this) {
            while (!replies.containsKey(id)) {
                if (!process.isAlive() || System.currentTimeMillis() > end) {
                    throw new AssertionError("no reply from the server (" + (process.isAlive() ? "timeout"
                            : "it exited") + ")\n" + tail(60));
                }
                pause();
            }
        }
        JsonObject reply = replies.remove(id);
        if (!reply.get("ok").getAsBoolean()) {
            throw new HarnessError(reply.get("error").getAsString());
        }
        return reply;
    }

    public static final class HarnessError extends AssertionError {
        private static final long serialVersionUID = 1L;

        HarnessError(String message) {
            super(message);
        }
    }

    public JsonObject request(String op, Object... args) {
        StringBuilder rest = new StringBuilder();
        for (Object a : args) {
            if (rest.length() > 0) {
                rest.append(' ');
            }
            rest.append(a);
        }
        return await(send(op, rest.toString()), TIMEOUT_MS);
    }

    /** Waits for n server ticks. */
    public void ticks(int n) {
        await(send("wait", Integer.toString(n)), TIMEOUT_MS + n * 100L);
    }

    /** success is false for a command that did not run, and for one that was refused. */
    public record Result(boolean success, List<String> lines) {
        public String text() {
            return String.join("\n", lines);
        }
    }

    private static Result result(String command, JsonObject reply) {
        List<String> out = new ArrayList<>();
        JsonArray messages = reply.getAsJsonArray("messages");
        for (JsonElement m : messages) {
            for (String line : m.getAsString().split("\n")) {
                out.add(line);
            }
        }
        boolean success = reply.get("success").getAsBoolean() && !reply.get("failed").getAsBoolean();
        // A refusal changes nothing, so a craft command that changes something and reports 0 was refused.
        if (command.contains("spacemod craft ") && !command.contains("spacemod craft list")) {
            success &= reply.get("value").getAsInt() > 0;
        }
        return new Result(success, out);
    }

    /** A craft's record, the clock and its craft entities' positions, all read in one server tick. */
    public record Reading(long tick, Result record, Result clock, List<double[]> entities) {}

    /** Readings of a craft at {@code count} server ticks in a row. */
    public List<Reading> trace(String craft, int count) {
        List<Reading> out = new ArrayList<>();
        for (JsonElement element : request("trace", craft, count).getAsJsonArray("readings")) {
            JsonObject o = element.getAsJsonObject();
            List<double[]> entities = new ArrayList<>();
            o.getAsJsonArray("entities").forEach(e -> entities.add(Game.doubles(e)));
            out.add(new Reading(o.get("tick").getAsLong(),
                    result("spacemod craft record " + craft, o.getAsJsonObject("record")),
                    result("spacemod clock", o.getAsJsonObject("clock")), entities));
        }
        return out;
    }

    /** Runs a command as the console. */
    public Result run(String command) {
        return result(command, request("run", command));
    }

    /** Runs a command as a connected player, with that player's permissions. */
    public Result runAs(String player, String command) {
        return result(command, request("runas", player, command));
    }

    /** Runs a command that must succeed. */
    public Result ok(String command) {
        Result r = run(command);
        if (!r.success()) {
            throw new AssertionError("command failed: /" + command + "\n" + r.text() + "\n" + tail(30));
        }
        return r;
    }

    /** Stops the server normally. */
    public void stop() {
        console("stop");
        if (!awaitExit(90)) {
            process.destroyForcibly();
            throw new AssertionError("server did not stop\n" + tail(60));
        }
    }

    /** Kills the server process with no chance to save anything. */
    public void kill() {
        process.destroyForcibly();
        if (!awaitExit(30)) {
            throw new AssertionError("server process would not die");
        }
    }

    public int exitCode() {
        return process.exitValue();
    }

    @Override
    public void close() {
        if (process.isAlive()) {
            process.destroyForcibly();
            awaitExit(30);
        }
    }
}
