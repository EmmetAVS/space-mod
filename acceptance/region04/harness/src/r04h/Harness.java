package r04h;

import com.google.gson.Gson;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAddExperienceOrbPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import spacemod.craft.CraftEntity;
import spacemod.craft.PilotInput;
import spacemod.craft.SeatRequest;

/**
 * Test-only mod of the REGION-04 acceptance suite. It adds the console command {@code r04}, which
 * the JUnit driver uses to run commands with captured output, to connect mock players that the
 * server ticks and disconnects like real ones, and to observe craft entities. It never changes the
 * mod under test except through what a player, an operator or another mod could do.
 */
@Mod("r04harness")
public final class Harness {
    private static final Gson GSON = new Gson();
    private static final ResourceKey<Level> SPACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("spacemod", "space"));

    private final Map<String, Bot> bots = new LinkedHashMap<>();
    private final Map<String, CompoundTag> snapshots = new HashMap<>();
    private final Set<String> spaceChunkLoads = new LinkedHashSet<>();
    private final List<Waiting> waiting = new ArrayList<>();
    private final List<String[]> requests = new ArrayList<>();
    private long ticks;
    private long tickStart;
    private long maxTickNanos;

    private record Waiting(String id, long until) {}

    private static final class Bot {
        ServerPlayer player;
        EmbeddedChannel channel;
        Connection connection;
        final List<double[]> motion = new ArrayList<>();
        boolean disconnectSeen;
        final List<Integer> teleports = new ArrayList<>();
        final List<Long> keepAlives = new ArrayList<>();
        /** Entity IDs this client has been told of and not told to remove. */
        final Set<Integer> known = new LinkedHashSet<>();
        /** Every removal since the last "mark". */
        final List<Integer> removed = new ArrayList<>();
        int chunkBatches;
        double[] glide;
        int glideTicks;
        Drive drive;
        /**
         * Where each entity is by what the client was told: by Minecraft's packets, and by the place that the
         * mod's message of a transfer says they go on from. If it says none, this is off after a transfer by
         * the way everything was moved, the same for every entity.
         */
        final Map<Integer, double[]> told = new HashMap<>();
        /** The entities whose place was told since the last row of the watch. */
        final Set<Integer> sent = new LinkedHashSet<>();
        List<Integer> watched = List.of();
        final List<Map<String, Object>> rows = new ArrayList<>();
    }

    /** A packet on its way: the tick in which it arrives, and the vehicle position in it. */
    private record UnderWay(long arrives, double[] pos) {}

    /**
     * The client of a player who drives a vehicle. It alone decides where the vehicle is: each tick it
     * moves it and reports the position. It hears of another position by the server's vehicle packet.
     * Packets take {@code delay} ticks in each direction.
     */
    private static final class Drive {
        double[] pos;
        double[] step = new double[3];
        int left;
        int steps;
        int delay;
        final ArrayDeque<UnderWay> up = new ArrayDeque<>();
        final ArrayDeque<UnderWay> down = new ArrayDeque<>();
    }

    public Harness() {
        NeoForge.EVENT_BUS.addListener(this::register);
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::preTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::postTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::chunkLoad);
    }

    private static void emit(Map<String, Object> message) {
        System.out.println("@@R04 " + GSON.toJson(message));
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return m;
    }

    private void started(ServerStartedEvent event) {
        if (Boolean.getBoolean("r04.freeze")) {
            event.getServer().tickRateManager().setFrozen(true);
        }
        emit(map("event", "ready"));
    }

    private void preTick(ServerTickEvent.Pre event) {
        ticks++;
        tickStart = System.nanoTime();
        if (ticks == 1) {
            emit(map("event", "firstTick"));
        }
    }

    private void chunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == SPACE) {
            spaceChunkLoads.add(event.getChunk().getPos().x + "," + event.getChunk().getPos().z);
        }
    }

    private void postTick(ServerTickEvent.Post event) {
        maxTickNanos = Math.max(maxTickNanos, System.nanoTime() - tickStart);
        // Handled here, outside any command execution, so that a command run for the driver
        // completes, with its output, before the reply is sent.
        List<String[]> due = new ArrayList<>(requests);
        requests.clear();
        for (String[] request : due) {
            handle(event.getServer(), request[0]);
        }
        for (Bot bot : bots.values()) {
            drain(bot);
            watch(event.getServer(), bot);
            act(bot);
        }
        waiting.removeIf(w -> {
            if (ticks < w.until()) {
                return false;
            }
            emit(map("id", w.id(), "ok", true, "tick", ticks));
            return true;
        });
    }

    /** One row for each watched entity: where it is at the end of this tick, and what the client was told. */
    private void watch(MinecraftServer server, Bot bot) {
        for (int id : bot.watched) {
            Entity e = level(server, "spacemod:space").getEntity(id);
            if (e != null) {
                bot.rows.add(map("tick", ticks, "entity", id, "pos", new double[] {e.getX(), e.getY(), e.getZ()},
                        "known", bot.known.contains(id), "sent", bot.sent.contains(id),
                        "told", bot.told.getOrDefault(id, new double[3]).clone()));
            }
        }
        bot.sent.clear();
    }

    /**
     * What a client does by itself: answer keep-alives, acknowledge teleports and report the position
     * arrived at, and, while riding, report where it looks.
     */
    private void act(Bot bot) {
        for (int id : bot.teleports) {
            bot.player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id));
            // Then where it now is: this is what moves the player's chunk loading to the new place.
            if (!bot.player.isPassenger() && !bot.player.isRemoved()) {
                bot.player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(bot.player.getX(),
                        bot.player.getY(), bot.player.getZ(), bot.player.getYRot(), bot.player.getXRot(),
                        bot.player.onGround()));
            }
        }
        bot.teleports.clear();
        for (long id : bot.keepAlives) {
            bot.player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(id));
        }
        bot.keepAlives.clear();
        for (; bot.chunkBatches > 0; bot.chunkBatches--) {
            // Without this the server stops sending chunks, and with them the entities in them.
            bot.player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
        }
        if (bot.glideTicks > 0 && !bot.player.isPassenger() && !bot.player.isRemoved()) {
            bot.glideTicks--;
            bot.player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    bot.player.getX() + bot.glide[0], bot.player.getY() + bot.glide[1],
                    bot.player.getZ() + bot.glide[2], false));
        }
        // A client that stands still still reports its position every 20 ticks. The server looks again
        // at what a player can see when it hears from them; without this a mock player is never sent a
        // thing that does not move and whose chunk reached them after their last teleport.
        if (ticks % 20 == 0 && !bot.player.isPassenger() && !bot.player.isRemoved()) {
            bot.player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    bot.player.getX(), bot.player.getY(), bot.player.getZ(), bot.player.onGround()));
        }
        if (bot.drive != null && bot.player.isPassenger() && !bot.player.isRemoved()) {
            drive(bot);
        }
        if (bot.player.isPassenger() && !bot.player.isRemoved()) {
            bot.player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(
                    bot.player.getYRot(), bot.player.getXRot(), bot.player.onGround()));
        }
    }

    private void drive(Bot bot) {
        Drive d = bot.drive;
        while (!d.down.isEmpty() && d.down.peek().arrives() <= ticks) {
            d.pos = d.down.poll().pos();
        }
        if (d.left > 0) {
            d.left--;
            d.steps++;
            d.pos = new double[] {d.pos[0] + d.step[0], d.pos[1] + d.step[1], d.pos[2] + d.step[2]};
        }
        d.up.add(new UnderWay(ticks + d.delay, d.pos));
        while (!d.up.isEmpty() && d.up.peek().arrives() <= ticks) {
            double[] p = d.up.poll().pos();
            Entity vehicle = bot.player.getRootVehicle();
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            buffer.writeDouble(p[0]).writeDouble(p[1]).writeDouble(p[2]);
            buffer.writeFloat(vehicle.getYRot()).writeFloat(vehicle.getXRot());
            bot.player.connection.handleMoveVehicle(ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buffer));
        }
    }

    private void drain(Bot bot) {
        Object out;
        while ((out = bot.channel.readOutbound()) != null) {
            inspect(bot, out);
        }
    }

    private void inspect(Bot bot, Object out) {
        if (out instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> p : bundle.subPackets()) {
                inspect(bot, p);
            }
        } else if (out instanceof ClientboundAddEntityPacket add) {
            bot.known.add(add.getId());
            tell(bot, add.getId(), add.getX(), add.getY(), add.getZ());
        } else if (out instanceof ClientboundAddExperienceOrbPacket orb) {
            bot.known.add(orb.getId());
        } else if (out instanceof ClientboundRemoveEntitiesPacket remove) {
            for (int entity : remove.getEntityIds()) {
                bot.known.remove(entity);
                bot.removed.add(entity);
            }
        } else if (out instanceof ClientboundCustomPayloadPacket custom
                && custom.payload().getClass().getSimpleName().equals("ShiftMessage")) {
            shifted(bot, custom.payload());
        } else if (out instanceof ClientboundTeleportEntityPacket place) {
            tell(bot, place.getId(), place.getX(), place.getY(), place.getZ());
        } else if (out instanceof ClientboundMoveEntityPacket move) {
            Entity e = move.hasPosition() ? move.getEntity(bot.player.level()) : null;
            double[] at = e == null ? null : bot.told.get(e.getId());
            if (at != null) {
                tell(bot, e.getId(), at[0] + move.getXa() / 4096.0, at[1] + move.getYa() / 4096.0,
                        at[2] + move.getZa() / 4096.0);
            }
        } else if (out instanceof ClientboundChunkBatchFinishedPacket) {
            bot.chunkBatches++;
        } else if (out instanceof ClientboundKeepAlivePacket keepAlive) {
            bot.keepAlives.add(keepAlive.getId());
        } else if (out instanceof ClientboundMoveVehiclePacket vehicle) {
            if (bot.drive != null) {
                bot.drive.down.add(new UnderWay(ticks + bot.drive.delay,
                        new double[] {vehicle.getX(), vehicle.getY(), vehicle.getZ()}));
            }
        } else if (out instanceof ClientboundPlayerPositionPacket position) {
            bot.teleports.add(position.getId());
        } else if (out instanceof ClientboundSetEntityMotionPacket motion
                && motion.getId() == bot.player.getId()) {
            bot.motion.add(new double[] {motion.getXa(), motion.getYa(), motion.getZa()});
        } else if (out.getClass().getSimpleName().contains("Disconnect")) {
            bot.disconnectSeen = true;
        }
    }

    /**
     * The mod's client measures Minecraft's next step of each entity from the place in this message. By name,
     * as the message is no contract: a build whose message has no such place compiles and is followed too.
     */
    private static void shifted(Bot bot, Object message) {
        try {
            for (Object moved : (List<?>) message.getClass().getMethod("moved").invoke(message)) {
                Vec3 at = (Vec3) moved.getClass().getMethod("told").invoke(moved);
                int id = (Integer) moved.getClass().getMethod("entity").invoke(moved);
                if (bot.told.containsKey(id)) {
                    tell(bot, id, at.x, at.y, at.z);
                }
            }
        } catch (NoSuchMethodException none) {
            // An earlier build: Minecraft's packets say it all.
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void tell(Bot bot, int id, double x, double y, double z) {
        bot.told.put(id, new double[] {x, y, z});
        bot.sent.add(id);
    }

    private void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("r04")
                .requires(source -> source.getEntity() == null)
                .then(Commands.argument("rest", StringArgumentType.greedyString())
                        .executes(context -> {
                            requests.add(new String[] {StringArgumentType.getString(context, "rest")});
                            return 1;
                        })));
    }

    private void handle(MinecraftServer server, String line) {
        String[] head = line.split(" ", 3);
        String id = head[0];
        String op = head[1];
        String rest = head.length > 2 ? head[2] : "";
        try {
            if (op.equals("wait")) {
                waiting.add(new Waiting(id, ticks + Long.parseLong(rest)));
                return;
            }
            Map<String, Object> result = dispatch(server, op, rest);
            result.put("id", id);
            result.putIfAbsent("ok", true);
            result.put("tick", ticks);
            emit(result);
        } catch (Throwable t) {
            t.printStackTrace();
            emit(map("id", id, "ok", false, "error", t.toString(), "tick", ticks));
        }
    }

    private Map<String, Object> dispatch(MinecraftServer server, String op, String rest) {
        String[] a = rest.split(" ");
        return switch (op) {
            case "run" -> run(server, server.createCommandSourceStack(), rest);
            case "runas" -> {
                String[] p = rest.split(" ", 2);
                yield run(server, bot(p[0]).player.createCommandSourceStack(), p[1]);
            }
            // Lines for the server's console, handed over together: the server runs them all within its next tick.
            case "console" -> {
                for (String line : rest.split(" ;; ")) {
                    ((DedicatedServer) server).handleConsoleInput(line, server.createCommandSourceStack());
                }
                yield map();
            }
            case "join" -> join(server, a[0]);
            case "leave" -> {
                Bot bot = bot(a[0]);
                drain(bot);
                bots.remove(a[0]);
                bot.channel.close();
                yield map();
            }
            case "player" -> describe(server, a[0]);
            case "sneak" -> {
                Bot bot = bot(a[0]);
                boolean down = Boolean.parseBoolean(a[1]);
                bot.player.connection.handlePlayerInput(new ServerboundPlayerInputPacket(0, 0, false, down));
                yield map();
            }
            case "stopRiding" -> {
                bot(a[0]).player.stopRiding();
                yield map();
            }
            case "respawn" -> {
                Bot bot = bot(a[0]);
                bot.player.connection.handleClientCommand(new ServerboundClientCommandPacket(
                        ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                bot.player = bot.player.connection.player;
                yield map();
            }
            // A right-click on a seat: what the client sends for it.
            case "click" -> map("accepted",
                    new SeatRequest(craft(server, UUID.fromString(a[1])).getId(), Integer.parseInt(a[2]))
                            .handle(bot(a[0]).player));
            // One pilot control message.
            case "pilot" -> map("accepted",
                    new PilotInput(craft(server, UUID.fromString(a[1])).getId(), Integer.parseInt(a[2]),
                            Integer.parseInt(a[3]), Boolean.parseBoolean(a[4])).handle(bot(a[0]).player));
            case "entities" -> map("entities", entities(server));
            case "discard" -> {
                craft(server, UUID.fromString(a[0])).discard();
                yield map();
            }
            case "changeDim" -> {
                CraftEntity craft = craft(server, UUID.fromString(a[0]));
                ServerLevel target = level(server, a[1]);
                Entity moved = craft.changeDimension(new DimensionTransition(target, craft.position(), Vec3.ZERO,
                        craft.getYRot(), craft.getXRot(), DimensionTransition.DO_NOTHING));
                yield map("moved", moved != null);
            }
            case "snapshot" -> {
                CraftEntity craft = craft(server, UUID.fromString(a[0]));
                CompoundTag tag = new CompoundTag();
                craft.saveWithoutId(tag);
                tag.putString("id", EntityType.getKey(craft.getType()).toString());
                snapshots.put(a[1], tag);
                yield map();
            }
            // Adds a copy of a saved craft entity, as a clone tool or another mod would.
            case "spawnSnapshot" -> {
                ServerLevel level = level(server, a[1]);
                CompoundTag tag = snapshots.get(a[0]).copy();
                Entity copy = EntityType.loadEntityRecursive(tag, level, e -> e);
                if (!a[5].equals("same")) {
                    copy.setUUID(UUID.randomUUID());
                }
                copy.moveTo(Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]),
                        copy.getYRot(), copy.getXRot());
                boolean added = level.addFreshEntity(copy);
                yield map("added", added, "uuid", copy.getUUID().toString());
            }
            case "chunks" -> map("loads", new ArrayList<>(spaceChunkLoads));
            case "chunksReset" -> {
                spaceChunkLoads.clear();
                yield map();
            }
            case "seen" -> {
                Bot bot = bot(a[0]);
                drain(bot);
                yield map("known", new ArrayList<>(bot.known), "removed", new ArrayList<>(bot.removed));
            }
            case "mark" -> {
                for (Bot bot : bots.values()) {
                    drain(bot);
                    bot.removed.clear();
                }
                yield map();
            }
            // From now on, a row each tick for each of these entities; "watched" returns them and stops.
            case "watch" -> {
                Bot bot = bot(a[0]);
                List<Integer> ids = new ArrayList<>();
                for (int i = 1; i < a.length; i++) {
                    ids.add(Integer.parseInt(a[i]));
                }
                bot.rows.clear();
                bot.watched = ids;
                yield map();
            }
            case "watched" -> {
                Bot bot = bot(a[0]);
                bot.watched = List.of();
                List<Map<String, Object>> rows = new ArrayList<>(bot.rows);
                bot.rows.clear();
                yield map("rows", rows);
            }
            case "glide" -> {
                Bot bot = bot(a[0]);
                bot.glide = new double[] {Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3])};
                bot.glideTicks = Integer.parseInt(a[4]);
                yield map();
            }
            case "things" -> map("things", things(server));
            // A player at the front of a vehicle takes its helm; packets take a[1] ticks each way.
            case "helm" -> {
                Bot bot = bot(a[0]);
                Entity vehicle = bot.player.getRootVehicle();
                bot.drive = new Drive();
                bot.drive.delay = Integer.parseInt(a[1]);
                bot.drive.pos = new double[] {vehicle.getX(), vehicle.getY(), vehicle.getZ()};
                yield map();
            }
            // And moves it by the same step in each of the next a[4] ticks.
            case "drive" -> {
                Drive d = bot(a[0]).drive;
                d.step = new double[] {Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3])};
                d.left = Integer.parseInt(a[4]);
                d.steps = 0;
                yield map();
            }
            case "driven" -> map("left", bot(a[0]).drive.left, "steps", bot(a[0]).drive.steps,
                    "client", bot(a[0]).drive.pos);
            // A player goes somewhere and throws an item in the same tick, before anything there can load.
            case "throwAt" -> {
                Bot bot = bot(a[0]);
                run(server, server.createCommandSourceStack(), "execute in spacemod:space run tp " + a[0] + " "
                        + a[1] + " " + a[2] + " " + a[3]);
                yield made(bot.player.drop(new ItemStack(Items.DIAMOND), false, false), a[4]);
            }
            // What a dispenser, a command block or another mod does: /summon alone refuses unloaded places.
            case "create" -> {
                ServerLevel level = level(server, "spacemod:space");
                ItemEntity item = new ItemEntity(level, Double.parseDouble(a[0]), Double.parseDouble(a[1]),
                        Double.parseDouble(a[2]), new ItemStack(Items.DIAMOND), 0, 0, 0);
                yield level.addFreshEntity(item) ? made(item, a[3]) : map("ok", false, "error", "not added");
            }
            case "loaded" -> map("chunks", level(server, "spacemod:space").getChunkSource().getLoadedChunksCount());
            case "viewDistance" -> {
                server.getPlayerList().setViewDistance(Integer.parseInt(a[0]));
                server.getPlayerList().setSimulationDistance(Integer.parseInt(a[0]));
                yield map();
            }
            case "tickReset" -> {
                maxTickNanos = 0;
                yield map();
            }
            case "tickMax" -> map("millis", maxTickNanos / 1e6);
            case "ping" -> map("frozen", server.tickRateManager().isFrozen());
            default -> throw new IllegalArgumentException("unknown op " + op);
        };
    }

    private Map<String, Object> run(MinecraftServer server, CommandSourceStack base, String command) {
        List<String> messages = new ArrayList<>();
        boolean[] success = {false};
        int[] value = {0};
        boolean[] failed = {false};
        CommandSource sink = new CommandSource() {
            @Override public void sendSystemMessage(Component message) {
                messages.add(message.getString());
                // CommandSourceStack.sendFailure is what sends a message in red.
                if (TextColor.fromLegacyFormat(ChatFormatting.RED).equals(message.getStyle().getColor())) {
                    failed[0] = true;
                }
            }
            @Override public boolean acceptsSuccess() {
                return true;
            }
            @Override public boolean acceptsFailure() {
                return true;
            }
            @Override public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = base.withSource(sink).withCallback((ok, result) -> {
            success[0] = ok;
            value[0] = result;
        });
        server.getCommands().performPrefixedCommand(source, command);
        return map("success", success[0], "value", value[0], "failed", failed[0], "messages", messages);
    }

    private Bot bot(String name) {
        Bot bot = bots.get(name);
        if (bot == null) {
            throw new IllegalStateException("no connected player " + name);
        }
        return bot;
    }

    private Map<String, Object> join(MinecraftServer server, String name) {
        if (bots.containsKey(name)) {
            throw new IllegalStateException("already connected " + name);
        }
        GameProfile profile = UUIDUtil.createOfflineProfile(name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        Bot bot = new Bot();
        bot.player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        bot.connection = new Connection(PacketFlow.SERVERBOUND);
        bot.channel = new EmbeddedChannel(bot.connection);
        NetworkRegistry.configureMockConnection(bot.connection);
        // In the server's own list, so that it is ticked and, once closed, disconnected as usual.
        server.getConnection().getConnections().add(bot.connection);
        bots.put(name, bot);
        server.getPlayerList().placeNewPlayer(bot.connection, bot.player, cookie);
        // A client that asks for a long view distance, so that the server's own is the one in force.
        bot.player.updateOptions(new ClientInformation("en_us", 32, ChatVisiblity.FULL, true, 0,
                HumanoidArm.RIGHT, false, false));
        drain(bot);
        return describe(server, name);
    }

    private Map<String, Object> describe(MinecraftServer server, String name) {
        Bot bot = bot(name);
        ServerPlayer p = server.getPlayerList().getPlayer(UUIDUtil.createOfflinePlayerUUID(name));
        if (p == null) {
            return map("connected", false, "disconnectSeen", bot.disconnectSeen);
        }
        bot.player = p;
        drain(bot);
        Vec3 v = p.getDeltaMovement();
        Map<String, Object> m = map("connected", true, "uuid", p.getUUID().toString(),
                "dimension", p.level().dimension().location().toString(),
                "pos", new double[] {p.getX(), p.getY(), p.getZ()},
                "velocity", new double[] {v.x, v.y, v.z},
                "entityId", p.getId(),
                "health", p.getHealth(), "alive", p.isAlive(),
                "gameMode", p.gameMode.getGameModeForPlayer().getName(),
                "motion", new ArrayList<>(bot.motion),
                "disconnectSeen", bot.disconnectSeen,
                "passenger", p.isPassenger());
        if (p.getVehicle() instanceof CraftEntity craft) {
            m.put("craft", craft.craftId().toString());
            m.put("seat", craft.seatOf(p));
        }
        bot.motion.clear();
        return m;
    }

    private static ServerLevel level(MinecraftServer server, String id) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)));
        if (level == null) {
            throw new IllegalArgumentException("no level " + id);
        }
        return level;
    }

    private static List<CraftEntity> craftEntities(MinecraftServer server) {
        List<CraftEntity> list = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e instanceof CraftEntity craft && !craft.isRemoved()) {
                    list.add(craft);
                }
            }
        }
        return list;
    }

    private static CraftEntity craft(MinecraftServer server, UUID craftId) {
        return craftEntities(server).stream().filter(c -> craftId.equals(c.craftId())).findFirst()
                .orElseThrow(() -> new IllegalStateException("no loaded craft " + craftId));
    }

    private static Map<String, Object> made(ItemEntity item, String tag) {
        item.addTag(tag);
        item.setPickUpDelay(32767);
        Vec3 v = item.getDeltaMovement();
        return map("pos", new double[] {item.getX(), item.getY(), item.getZ()},
                "velocity", new double[] {v.x, v.y, v.z},
                "loaded", ((ServerLevel) item.level()).areEntitiesLoaded(item.chunkPosition().toLong()));
    }

    /** Every entity in the space dimension that is neither a craft nor a player. */
    private static List<Map<String, Object>> things(MinecraftServer server) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entity e : level(server, "spacemod:space").getAllEntities()) {
            if (e instanceof CraftEntity || e instanceof ServerPlayer || e.isRemoved()) {
                continue;
            }
            Vec3 v = e.getDeltaMovement();
            out.add(map("entityId", e.getId(), "uuid", e.getUUID().toString(),
                    "type", EntityType.getKey(e.getType()).toString(),
                    "pos", new double[] {e.getX(), e.getY(), e.getZ()},
                    "velocity", new double[] {v.x, v.y, v.z},
                    "tags", new ArrayList<>(e.getTags()),
                    "vehicle", e.getVehicle() == null ? "" : e.getVehicle().getUUID().toString()));
        }
        return out;
    }

    private static List<Map<String, Object>> entities(MinecraftServer server) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (CraftEntity c : craftEntities(server)) {
            Map<String, Object> riders = new LinkedHashMap<>();
            for (Entity rider : c.getPassengers()) {
                riders.put(rider.getScoreboardName(), c.seatOf(rider));
            }
            // What clients are told about the seats.
            List<String> occupants = new ArrayList<>();
            for (int seat = 0; seat < 4; seat++) {
                UUID occupant = c.occupant(seat);
                occupants.add(occupant == null ? "free" : occupant.toString());
            }
            var q = c.pose().rotation();
            CompoundTag nbt = new CompoundTag();
            c.saveWithoutId(nbt);
            out.add(map("craft", String.valueOf(c.craftId()), "uuid", c.getUUID().toString(), "entityId", c.getId(),
                    "type", EntityType.getKey(c.getType()).toString(),
                    "rotation", new double[] {q.x(), q.y(), q.z(), q.w()},
                    "fuel", c.flightTelemetry().map(t -> (Double) t.fuelKg()).orElse(null),
                    "nbt", nbt.toString(),
                    "dimension", c.level().dimension().location().toString(),
                    "pos", new double[] {c.getX(), c.getY(), c.getZ()},
                    "riders", riders, "occupants", occupants));
        }
        return out;
    }
}
