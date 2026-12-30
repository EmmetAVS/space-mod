package world01.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;

/** Comma-separated files of a recording, each row beginning with the wall time in microseconds. */
public final class Csv {
    private static final Logger LOG = LogUtils.getLogger();
    private final Path directory;
    private final Map<String, PrintWriter> files = new HashMap<>();

    public Csv(Path directory) {
        this.directory = directory;
    }

    /** The recording directory the run was given, or null. */
    public static Csv ofProperty() {
        String output = System.getProperty("world01.output");
        return output == null ? null : new Csv(Path.of(output));
    }

    /** Both clients and the server run on one machine, so this one clock serves all of them. */
    public static long wall() {
        return ChronoUnit.MICROS.between(Instant.EPOCH, Instant.now());
    }

    public void row(String file, String header, Object... values) {
        PrintWriter out = files.computeIfAbsent(file, name -> open(name, header));
        if (out == null) {
            return;
        }
        StringBuilder line = new StringBuilder().append(wall());
        for (Object value : values) {
            line.append(',').append(value);
        }
        out.println(line);
    }

    /** Any text as one field. */
    public static String quoted(String text) {
        return "\"" + text.replace("\"", "\"\"").replace('\n', ' ').replace('\r', ' ') + "\"";
    }

    private PrintWriter open(String name, String header) {
        try {
            Files.createDirectories(directory);
            Path path = directory.resolve(name + ".csv");
            boolean fresh = !Files.exists(path);
            PrintWriter out = new PrintWriter(Files.newBufferedWriter(path, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND));
            if (fresh) {
                out.println("wall_us," + header);
            }
            return out;
        } catch (IOException e) {
            LOG.error("No recording {}", name, e);
            return null;
        }
    }

    public void flush() {
        files.values().forEach(out -> {
            if (out != null) {
                out.flush();
            }
        });
    }
}
