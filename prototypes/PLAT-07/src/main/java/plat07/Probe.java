package plat07;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import spacemod.craft.CraftEntity;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.Universe;

/** Two simulated players in two craft that close at 2 m/s, with the server's state written down in every tick. */
@Mod("plat07")
@EventBusSubscriber(modid = "plat07")
public final class Probe {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String OUTPUT = System.getProperty("plat07.output");
    private static final long BASE = Long.getLong("plat07.base", 0);
    private static final int TICKS = Integer.getInteger("plat07.ticks", 1200);
    private static final List<FakeClient> PLAYERS = new ArrayList<>();
    private static final Map<String, BufferedWriter> FILES = new LinkedHashMap<>();
    private static final Map<String, String> MISSING = new LinkedHashMap<>();
    private static String a;
    private static String b;
    private static int started = -1;
    private static long spent;
    private static int recorded;

    static {
        // Process start: one line that the launcher compares with its own clock.
        if (OUTPUT != null) {
            row("start", "wall_ms,nanos", System.currentTimeMillis() + "," + System.nanoTime());
        }
    }

    interface Channel {
        void write(MinecraftServer server) throws IOException;
    }

    private static final Map<String, Channel> CHANNELS = new LinkedHashMap<>(Map.of(
            "clock", server -> row("clock", "t,tick,universe_us,tick_ms", now() + "," + server.getTickCount() + ","
                    + Universe.of(server).micros() + "," + server.getAverageTickTimeNanos() / 1e6),
            "craft", Probe::craft, "players", Probe::players, "regions", Probe::regions));

    static String now() {
        return String.format(Locale.ROOT, "%.4f", (System.nanoTime() - BASE) / 1e9);
    }

    static void row(String file, String header, String row) {
        try {
            BufferedWriter out = FILES.get(file);
            if (out == null) {
                out = Files.newBufferedWriter(Path.of(OUTPUT, "server." + file + ".csv"));
                out.write(header + "\n");
                FILES.put(file, out);
            }
            out.write(row + "\n");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void craft(MinecraftServer server) {
        for (var craft : Universe.of(server).crafts()) {
            CraftEntity entity = craft.entity() instanceof CraftEntity c ? c : null;
            StringBuilder out = new StringBuilder(now()).append(',').append(server.getTickCount()).append(',')
                    .append(craft.id().toString(), 0, 8);
            var orbit = craft.orbit();
            if (orbit != null && orbit.stateAt(Universe.of(server).micros())
                    instanceof spacemod.coast.CoastingOrbit.At at) {
                var p = at.state().state().position();
                var v = at.state().state().velocity();
                out.append(String.format(Locale.ROOT, ",%.4f,%.4f,%.4f,%.6f,%.6f,%.6f", p.x(), p.y(), p.z(), v.x(),
                        v.y(), v.z()));
            } else {
                out.append(",,,,,,");
            }
            if (entity != null) {
                out.append(String.format(Locale.ROOT, ",%.4f,%.4f,%.4f", entity.getX(), entity.getY(), entity.getZ()));
            } else {
                out.append(",,,");
            }
            row("craft", "t,tick,id,x,y,z,vx,vy,vz,mc_x,mc_y,mc_z", out.toString());
        }
    }

    private static void players(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            row("players", "t,tick,name,mc_x,mc_y,mc_z,riding", String.format(Locale.ROOT, "%s,%d,%s,%.4f,%.4f,%.4f,%s",
                    now(), server.getTickCount(), p.getScoreboardName(), p.getX(), p.getY(), p.getZ(),
                    p.getVehicle() instanceof CraftEntity c ? c.craftId().toString().substring(0, 8) : ""));
        }
    }

    private static void regions(MinecraftServer server) {
        RegionManager regions = RegionManager.of(server);
        for (Region region : regions.regions()) {
            row("regions", "t,tick,id,anchor_x,anchor_y,anchor_z,craft,players", now() + "," + server.getTickCount() + ","
                    + region.id().toString().substring(0, 8) + "," + region.anchor().x() + "," + region.anchor().y() + ","
                    + region.anchor().z() + "," + regions.craftOf(region).size() + ","
                    + regions.playersOf(region).size());
        }
    }

    private static String command(MinecraftServer server, String line) {
        List<String> said = new ArrayList<>();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(new CommandSource() {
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
        }), line);
        String out = String.join("\n", said);
        LOG.info("PLAT-07: {}: {}", line, out);
        return out;
    }

    private static String spawn(MinecraftServer server, double x) {
        String said = command(server, "execute in " + SpaceDimension.KEY.location() + " run spacemod craft spawn " + x
                + " 100 0.5 0");
        return said.substring(said.lastIndexOf(' ') + 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tick(ServerTickEvent.Post event) {
        if (OUTPUT == null) {
            return;
        }
        MinecraftServer server = event.getServer();
        int t = server.getTickCount();
        if (t == 20) {
            PLAYERS.add(FakeClient.join(server, "PlayerA"));
            PLAYERS.add(FakeClient.join(server, "PlayerB"));
            server.tickRateManager().setTickRate(Integer.getInteger("plat07.rate", 20));
        }
        PLAYERS.forEach(FakeClient::tick);
        if (t == 40) {
            for (int i = 0; i < 2; i++) {
                command(server, "execute in " + SpaceDimension.KEY.location() + " run tp Player" + "AB".charAt(i) + " "
                        + (0.5 + 4 * i) + " 101 0.5 0 0");
            }
        } else if (t == 80) {
            a = spawn(server, 8.5);
            b = spawn(server, -7.5);
        } else if (t == 140) {
            command(server, "spacemod craft seat PlayerA " + a + " 0");
            command(server, "spacemod craft seat PlayerB " + b + " 0");
        } else if (t == 200) {
            command(server, "spacemod craft orbit " + a + " earth state 6771008.8 0 0 0 0 7672.6");
            command(server, "spacemod craft orbit " + b + " earth state 6771023.8 150 0 0 -2 7672.6");
            started = t;
        }
        if (started < 0) {
            return;
        }
        long from = System.nanoTime();
        CHANNELS.forEach((name, channel) -> {
            if (!MISSING.containsKey(name)) {
                try {
                    channel.write(server);
                } catch (LinkageError e) {
                    MISSING.put(name, e.toString());
                    LOG.warn("PLAT-07: this product has no {}: {}", name, e.toString());
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        spent += System.nanoTime() - from;
        recorded++;
        if (t == started + TICKS) {
            row("end", "ticks,mean_us_per_tick,missing", recorded + "," + spent / recorded / 1000 + ","
                    + String.join(";", MISSING.keySet()));
            for (BufferedWriter file : FILES.values()) {
                try {
                    file.close();
                } catch (IOException e) {
                    LOG.error("close", e);
                }
            }
            server.halt(false);
        }
    }
}
