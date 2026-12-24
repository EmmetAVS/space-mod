package rend05.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import region02.RegionLog;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/**
 * What the server holds, for the analysis to compute the truth from: every orbit a craft takes, its
 * creation and end, the region frames sent to floating players, and what was sent to whom.
 */
public final class ServerLog {
    private static final Logger LOG = LogUtils.getLogger();
    private final Path directory;
    private final Map<String, PrintWriter> files = new HashMap<>();

    public ServerLog(Path directory) {
        this.directory = directory;
    }

    public void row(String file, String header, Object... values) {
        PrintWriter out = files.computeIfAbsent(file, name -> open(name, header));
        if (out == null) {
            return;
        }
        StringBuilder line = new StringBuilder().append(RegionLog.wallMicros());
        for (Object value : values) {
            line.append(',').append(value);
        }
        out.println(line);
    }

    private PrintWriter open(String name, String header) {
        try {
            Files.createDirectories(directory);
            Path path = directory.resolve("server-" + name + ".csv");
            boolean fresh = !Files.exists(path);
            PrintWriter out = new PrintWriter(Files.newBufferedWriter(path, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND));
            if (fresh) {
                out.println("wall_us," + header);
            }
            return out;
        } catch (IOException e) {
            LOG.error("No server log {}", name, e);
            return null;
        }
    }

    public static String columns(AstroState state) {
        Vector3 r = state.state().position();
        Vector3 v = state.state().velocity();
        return state.body() + "," + state.t() + "," + r.x() + "," + r.y() + "," + r.z() + "," + v.x() + "," + v.y()
                + "," + v.z();
    }

    public static final String STATE_HEADER = "body,state_t_us,rx,ry,rz,vx,vy,vz";

    public void flush() {
        files.values().forEach(out -> {
            if (out != null) {
                out.flush();
            }
        });
    }

    public void close() {
        files.values().forEach(out -> {
            if (out != null) {
                out.close();
            }
        });
        files.clear();
    }
}
