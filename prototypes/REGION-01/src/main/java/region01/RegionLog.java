package region01;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/** The server's recordings: one row per member per tick, and one per event. */
public final class RegionLog {
    private static final Logger LOG = LogUtils.getLogger();
    static final String HEADER = "wall_us,t_us,tick,region,rule,body,origin_x,origin_y,origin_z,origin_vx,origin_vy,"
            + "origin_vz,anchor_x,anchor_y,anchor_z,member,x,y,z,vx,vy,vz,native_x,native_y,native_z,error_m,"
            + "ticking,seats,running";
    private BufferedWriter rows;
    private BufferedWriter events;
    private long rowCount;

    /** Where recordings go: the session's directory if there is one, else under the game directory. */
    public static Path directory(MinecraftServer server) {
        String output = System.getProperty("region01.output");
        return output != null ? Path.of(output) : server.getServerDirectory().resolve("region01").toAbsolutePath();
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
            rows = Files.newBufferedWriter(directory.resolve("server-" + label + ".csv"));
            events = Files.newBufferedWriter(directory.resolve("events-" + label + ".csv"));
            rows.write(HEADER + "\n");
            events.write("wall_us,t_us,tick,region,type,details\n");
        } catch (IOException e) {
            fail(e);
        }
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
        LOG.info("REGION-01 {} {} {}", region, type, details);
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
