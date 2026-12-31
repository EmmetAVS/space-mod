package session;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;

/**
 * What this program writes into the recording: events, one JSON object to a line in a file that all programs of a
 * run append to, and channels, one CSV file each. All times are seconds since the zero that the launcher gave
 * every program.
 */
public final class Out {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String DIRECTORY = System.getProperty("session.out");
    private static final long BASE = Long.getLong("session.base", System.nanoTime());
    /** "server", or the player's name in a client. */
    public static final String PROGRAM = System.getProperty("session.program", "server");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Map<String, Table> TABLES = new LinkedHashMap<>();
    private static OutputStream events;
    private static long flushed;
    private static volatile int step;
    private static volatile int attempt = 1;

    public static boolean on() {
        return DIRECTORY != null;
    }

    public static Path directory() {
        return Path.of(DIRECTORY);
    }

    /** Seconds on the run's timeline. */
    public static double now() {
        return Math.round((System.nanoTime() - BASE) / 1e5) / 1e4;
    }

    static double at(long nanoTime) {
        return Math.round((nanoTime - BASE) / 1e5) / 1e4;
    }

    public static void label(int newStep, int newAttempt) {
        step = newStep;
        attempt = newAttempt;
    }

    public static int step() {
        return step;
    }

    static void start() {
        // The launcher compares the two clocks of each program with its own.
        event("program", "wall_ms", System.currentTimeMillis(), "pid", ProcessHandle.current().pid());
    }

    /** An event with the names and values given in turn. */
    public static void event(String kind, Object... namesAndValues) {
        eventAt(now(), kind, namesAndValues);
    }

    public static void eventAt(double t, String kind, Object... namesAndValues) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("t", t);
        event.put("step", step);
        event.put("attempt", attempt);
        event.put("kind", kind);
        event.put("by", PROGRAM);
        for (int i = 0; i < namesAndValues.length; i += 2) {
            Object value = namesAndValues[i + 1];
            if (value instanceof Double d && !Double.isFinite(d)) {
                value = d.toString();
            }
            if (value != null) {
                event.put((String) namesAndValues[i], value);
            }
        }
        // One write to a file opened for appending, so that lines of several programs do not mix.
        byte[] line = (GSON.toJson(event) + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (TABLES) {
            try {
                if (events == null) {
                    events = new FileOutputStream(directory().resolve("events.jsonl").toFile(), true);
                }
                events.write(line);
            } catch (IOException e) {
                LOG.error("Could not write an event", e);
            }
        }
    }

    /** A channel's file, with its columns written down beside it for the run's description. */
    static Table table(String name, List<Column> columns) {
        synchronized (TABLES) {
            return TABLES.computeIfAbsent(name, n -> new Table(n, columns));
        }
    }

    /** Rows of a channel, all with the time {@code t}. A column is a name, or a name and its unit after a space. */
    public static Row rows(String channel, List<String> columns, double t) {
        Table table;
        synchronized (TABLES) {
            table = TABLES.get(channel);
        }
        Table found = table != null ? table : table(channel, columns.stream().map(Column::of).toList());
        return values -> found.writeAt(t, values);
    }

    /** Called often; writes what there is to the disk once a second, so that a crash loses little. */
    public static void flushSometimes() {
        if (System.nanoTime() - flushed > 900_000_000L) {
            flush();
        }
    }

    public static void flush() {
        flushed = System.nanoTime();
        synchronized (TABLES) {
            TABLES.values().forEach(Table::flush);
        }
    }

    static final class Table implements Row {
        private final int width;
        private BufferedWriter file;

        private Table(String name, List<Column> columns) {
            width = columns.size();
            Path path = directory().resolve(name + ".csv");
            try {
                boolean isNew = !Files.exists(path);
                Map<String, String> units = new LinkedHashMap<>();
                units.put("t", "s");
                units.put("step", "");
                units.put("attempt", "");
                columns.forEach(c -> units.put(c.name(), c.unit()));
                file = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                if (isNew) {
                    file.write(String.join(",", units.keySet()) + "\n");
                    Files.writeString(directory().resolve(name + ".columns.json"), GSON.toJson(units));
                }
            } catch (IOException e) {
                fail(e);
            }
        }

        @Override
        public void write(Object... values) {
            writeAt(now(), values);
        }

        void writeAt(double t, Object... values) {
            if (values.length != width) {
                throw new IllegalArgumentException("a row of " + values.length + " values for " + width + " columns");
            }
            StringBuilder row = new StringBuilder(24 + 12 * width);
            number(row, t);
            row.append(',').append(step).append(',').append(attempt);
            for (Object value : values) {
                row.append(',');
                append(row, value);
            }
            row.append('\n');
            synchronized (TABLES) {
                if (file != null) {
                    try {
                        file.append(row);
                    } catch (IOException e) {
                        fail(e);
                    }
                }
            }
        }

        private void flush() {
            if (file != null) {
                try {
                    file.flush();
                } catch (IOException e) {
                    fail(e);
                }
            }
        }

        private void fail(IOException e) {
            LOG.error("Could not record", e);
            file = null;
        }
    }

    private static void append(StringBuilder out, Object value) {
        switch (value) {
            case null -> { }
            case Double d -> number(out, d);
            case Float f -> number(out, f);
            case Number n -> out.append(n);
            case Boolean b -> out.append(b ? 1 : 0);
            default -> {
                String text = value.toString();
                if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0) {
                    out.append('"').append(text.replace("\"", "\"\"").replace('\n', ' ')).append('"');
                } else {
                    out.append(text);
                }
            }
        }
    }

    /** At most six decimals, without String.format, which a frame with many things would feel. */
    private static void number(StringBuilder out, double value) {
        if (!Double.isFinite(value)) {
            return;
        }
        if (Math.abs(value) >= 1e12) {
            out.append(value);
            return;
        }
        long millionths = Math.round(value * 1e6);
        if (millionths < 0) {
            out.append('-');
            millionths = -millionths;
        }
        out.append(millionths / 1_000_000);
        long rest = millionths % 1_000_000;
        if (rest != 0) {
            out.append('.');
            for (long digit = 100_000; rest != 0; digit /= 10) {
                out.append((char) ('0' + rest / digit));
                rest %= digit;
            }
        }
    }

    private Out() {}
}
