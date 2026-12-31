package session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * What a run records. "Every" is in ticks on the server and in frames in the clients; 0 turns a channel off.
 * Without any change every channel of the tool and of the add-on is written every tick or frame.
 */
public final class Recording {
    static final class Channel {
        final String name;
        final List<Column> columns;
        final BiConsumer<Stage, Row> writer;
        int every;

        Channel(String name, int every, List<Column> columns, BiConsumer<Stage, Row> writer) {
            this.name = name;
            this.every = every;
            this.columns = columns;
            this.writer = writer;
        }
    }

    private final Map<String, Channel> channels = new LinkedHashMap<>();
    private final List<String> broken = new ArrayList<>();
    private int frames = 1;
    private int drawn = 1;
    private boolean input = true;
    private boolean messages;
    private double before;
    private int perSecond;
    private String[] types = {};

    Recording() {
        value("ticks", 1, List.of("tick", "game_time ticks", "ms ms", "frozen", "sprinting"), (s, row) -> {
            MinecraftServer server = s.server();
            row.write(server.getTickCount(), server.overworld().getGameTime(),
                    server.getTickTimesNanos()[server.getTickCount() % 100] / 1e6,
                    server.tickRateManager().isFrozen(), server.tickRateManager().isSprinting());
        });
        value("players", 1, List.of("name", "dimension", "x blocks", "y blocks", "z blocks", "yaw degrees",
                "pitch degrees", "riding"), (s, row) -> {
            for (ServerPlayer p : s.server().getPlayerList().getPlayers()) {
                row.write(p.getScoreboardName(), p.level().dimension().location(), p.getX(), p.getY(), p.getZ(),
                        p.getYRot(), p.getXRot(), p.getVehicle() == null ? null : Names.of(p.getVehicle()));
            }
        });
        value("entities", 1, List.of("name", "dimension", "x blocks", "y blocks", "z blocks", "vx blocks/tick",
                "vy blocks/tick", "vz blocks/tick", "what"), (s, row) -> {
            for (ServerLevel level : s.server().getAllLevels()) {
                for (Entity e : level.getAllEntities()) {
                    // The add-on's things have a channel of their own.
                    if (e == null || e instanceof ServerPlayer || !Names.recorded(e, types) || Names.own(e) != null) {
                        continue;
                    }
                    Vec3 v = e.getDeltaMovement();
                    row.write(Names.of(e), level.dimension().location(), e.getX(), e.getY(), e.getZ(), v.x, v.y, v.z,
                            e instanceof ItemEntity item ? item.getItem().toString() : null);
                }
            }
        });
    }

    /** The server's ticks and how long each took. */
    public Recording ticks(int every) {
        return channel("ticks", every);
    }

    public Recording players(int every) {
        return channel("players", every);
    }

    /**
     * Items, and entities of these types, such as {@code minecraft:pig}, or {@code *} for all; the same are written
     * down in the clients as they are drawn.
     */
    public Recording entities(int every, String... newTypes) {
        types = newTypes;
        return channel("entities", every);
    }

    /** Frame time, camera and memory in every so many frames. */
    public Recording frames(int every) {
        frames = every;
        return this;
    }

    /** Where players, items, the add-on's things and the chosen entities are drawn. */
    public Recording drawn(int every) {
        drawn = every;
        return this;
    }

    /** Keys and mouse of the clients. */
    public Recording input(boolean on) {
        input = on;
        return this;
    }

    /** Counts and bytes by kind of message for each client. */
    public Recording messages(boolean on) {
        messages = on;
        return this;
    }

    /** Keeps the pictures of the last seconds, at a quarter of the size, and writes them at a mark. */
    public Recording picturesBeforeMarks(double seconds, int newPerSecond) {
        before = seconds;
        perSecond = newPerSecond;
        return this;
    }

    /** How often a channel of the tool or the add-on is written, by its name without {@code server.}. */
    public Recording channel(String name, int every) {
        Channel channel = channels.get(name);
        if (channel == null) {
            throw new IllegalArgumentException("there is no channel " + name + "; there are " + channels.keySet());
        }
        channel.every = every;
        return this;
    }

    /**
     * Adds a channel of one's own, {@code server.<name>}. A column is a name, or a name and its unit after a space.
     * {@code write} is called every so many ticks and writes any number of rows.
     */
    public Recording value(String name, int everyTicks, List<String> columns, BiConsumer<Stage, Row> write) {
        channels.put(name, new Channel(name, everyTicks, columns.stream().map(Column::of).toList(), write));
        return this;
    }

    boolean messages() {
        return messages;
    }

    Messages.Config config() {
        return new Messages.Config(frames, drawn, input, before, perSecond, types);
    }

    /** Everything of one tick has the same time, so that rows of several channels can be put together by it. */
    void write(Stage s, long tick) {
        double now = Out.now();
        for (Channel channel : channels.values()) {
            if (channel.every <= 0 || tick % channel.every != 0 || broken.contains(channel.name)) {
                continue;
            }
            try {
                Out.Table table = Out.table("server." + channel.name, channel.columns);
                channel.writer.accept(s, values -> table.writeAt(now, values));
            } catch (LinkageError e) {
                broken.add(channel.name);
                Out.event("missing", "text", "this product has nothing for the channel server." + channel.name,
                        "why", e.toString());
            } catch (RuntimeException e) {
                broken.add(channel.name);
                s.runner().error("the channel server." + channel.name, e);
            }
        }
    }
}
