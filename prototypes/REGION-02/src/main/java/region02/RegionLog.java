package region02;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * The server's recordings: one row per member per tick, and one per event. Copied from REGION-01;
 * a log opened again under the same label (after a restart) is appended to.
 */
public final class RegionLog {
    private static final Logger LOG = LogUtils.getLogger();
    static final String HEADER = "wall_us,t_us,tick,region,member,native_x,native_y,native_z,error_m,ticking,"
            + "seats,running";
    private BufferedWriter rows;
    private BufferedWriter events;
    private long rowCount;

    /** Where recordings go: the session's directory if there is one, else under the game directory. */
    public static Path directory(MinecraftServer server) {
        String output = System.getProperty("region02.output");
        return output != null ? Path.of(output) : server.getServerDirectory().resolve("region02").toAbsolutePath();
    }

    public static long wallMicros() {
        Instant now = Instant.now();
        return now.getEpochSecond() * 1_000_000 + now.getNano() / 1000;
    }

    public void start(MinecraftServer server, String label) {
        stop();
        try {
            Path directory = directory(server);
            Files.createDirectories(directory);
            rows = open(directory.resolve("server-" + label + ".csv"), HEADER);
            events = open(directory.resolve("events-" + label + ".csv"), "wall_us,t_us,tick,region,type,details");
        } catch (IOException e) {
            fail(e);
        }
    }

    private static BufferedWriter open(Path path, String header) throws IOException {
        boolean fresh = !Files.exists(path);
        // A killed server can leave half a line: the next one starts on its own.
        boolean cut = false;
        if (!fresh) {
            try (var file = new java.io.RandomAccessFile(path.toFile(), "r")) {
                if (file.length() > 0) {
                    file.seek(file.length() - 1);
                    cut = file.read() != '\n';
                }
            }
        }
        BufferedWriter writer = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (fresh) {
            writer.write(header + "\n");
        } else if (cut) {
            writer.write("\n");
        }
        return writer;
    }

    public boolean running() {
        return rows != null;
    }

    void row(String line) {
        if (rows == null) {
            return;
        }
        try {
            rows.append(line).append('\n');
            // A session that ends badly keeps all but the last few seconds.
            if (++rowCount % 200 == 0) {
                rows.flush();
            }
        } catch (IOException e) {
            fail(e);
        }
    }

    /** {@code details} is {@code key=value} pairs joined with semicolons; it must not contain quotes. */
    public void event(long t, long tick, String region, String type, String details) {
        LOG.info("REGION-02 {} {} {}", region, type, details);
        if (events == null) {
            return;
        }
        try {
            events.append(Long.toString(wallMicros())).append(',').append(Long.toString(t)).append(',')
                    .append(Long.toString(tick)).append(',').append(region).append(',').append(type)
                    .append(",\"").append(details.replace('"', '\'')).append("\"\n");
            events.flush();
        } catch (IOException e) {
            fail(e);
        }
    }

    public void stop() {
        try {
            if (rows != null) {
                rows.close();
            }
            if (events != null) {
                events.close();
            }
        } catch (IOException e) {
            LOG.error("Could not close the region log", e);
        }
        rows = null;
        events = null;
    }

    private void fail(IOException e) {
        LOG.error("Region logging failed", e);
        rows = null;
        events = null;
    }
}
