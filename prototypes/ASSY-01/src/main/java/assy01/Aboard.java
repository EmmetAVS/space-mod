package assy01;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * The server's part for players on and around a held craft (R13): it carries them when the craft moves,
 * keeps them still until their client has the craft, and takes them out of anything they end up inside.
 *
 * <p>A client moves its own player, so a carried player is moved twice: here at once, and by the client when
 * it is told. Until the client says it has, the server <em>owes</em> it that distance, and adds what it owes
 * to each movement the client sends, which was counted from where the client still had the player.
 */
public final class Aboard {
    /** How far below a player's feet the craft may be for them to be on it: more than a jump's height. */
    private static final double JUMP = 1.5;
    /** Ticks after which a client that has not answered is put where the server has it. */
    private static final int PATIENCE = 100;
    /** How far beyond a craft's blocks a player is still counted as near it. */
    private static final double BEYOND = 16;
    private static final Logger LOG = LogUtils.getLogger();

    private static final class State {
        Vec3 owed = Vec3.ZERO;
        int owedFor;
        int epoch;
        int heldFor;
        int pulledBack;
        /** How many poses this player has been sent. */
        int told;
        /** By craft, the number of its last pose, while their client has not said it has it. */
        final Map<Integer, Integer> unheard = new HashMap<>();
        int unheardFor;
        /** Entity ids of the crafts the client has been sent. */
        final Set<Integer> sees = new HashSet<>();
    }

    private static final Map<UUID, State> PLAYERS = new HashMap<>();
    private static final Set<Integer> TO_SETTLE = new HashSet<>();

    private static State state(ServerPlayer player) {
        return PLAYERS.computeIfAbsent(player.getUUID(), k -> new State());
    }

    static void forget(ServerPlayer player) {
        PLAYERS.remove(player.getUUID());
    }

    static void forgetAll() {
        PLAYERS.clear();
        TO_SETTLE.clear();
    }

    static void sees(ServerPlayer player, Entity craft, boolean now) {
        if (now) {
            state(player).sees.add(craft.getId());
        } else {
            state(player).sees.remove(craft.getId());
        }
    }

    /** Whether the player stands on the craft or in it, or is in mid-jump over it. */
    public static boolean aboard(HeldCraft craft, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != craft.dimension || player.isSpectator() || player.isPassenger()
                || !near(craft.place(), craft.solid().radius(), player)) {
            return false;
        }
        AABB box = player.getBoundingBox();
        // On ground of the world: they stay there, whatever of the craft is around them.
        if (!level.noBlockCollision(player,
                new AABB(box.minX, box.minY - 0.02, box.minZ, box.maxX, box.minY, box.maxZ).deflate(1e-4, 0, 1e-4))) {
            return false;
        }
        List<AABB> below = new ArrayList<>();
        craft.solid().boxes(craft.place(), craft.facing(),
                new AABB(box.minX, box.minY - JUMP, box.minZ, box.maxX, box.minY + 0.01, box.maxZ), below);
        return !below.isEmpty() || craft.solid().encloses(craft.place(), craft.facing(), box.getCenter());
    }

    /** Whether the player is within a few blocks of anywhere a craft at {@code center} may reach. */
    public static boolean near(Vec3 center, double reach, ServerPlayer player) {
        double within = reach + BEYOND;
        return player.position().distanceToSqr(center) < within * within;
    }

    static List<ServerPlayer> riders(ServerLevel level, HeldCraft craft) {
        return level.players().stream().filter(player -> aboard(craft, player)).toList();
    }

    /** The craft has moved by {@code delta} without turning, and takes {@code riders} with it. */
    static void moved(ServerLevel level, HeldCraft craft, Vec3 delta, List<ServerPlayer> riders) {
        for (ServerPlayer player : level.players()) {
            boolean rides = riders.contains(player);
            State state = state(player);
            if (rides) {
                Vec3 to = player.position().add(delta);
                if (player.connection.hasChannel(Carry.Pose.TYPE)) {
                    player.setPos(to);
                    level.getChunkSource().move(player);
                    // Or the next movement would be measured from where they were.
                    player.connection.resetPosition();
                    state.owed = state.owed.add(delta);
                } else {
                    player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot());
                }
            }
            pose(player, craft, rides, rides ? delta : Vec3.ZERO);
        }
        TO_SETTLE.add(craft.id);
    }

    static void turned(ServerLevel level, HeldCraft craft) {
        for (ServerPlayer player : level.players()) {
            pose(player, craft, false, Vec3.ZERO);
        }
        TO_SETTLE.add(craft.id);
    }

    private static void pose(ServerPlayer player, HeldCraft craft, boolean carried, Vec3 delta) {
        if (player.connection.hasChannel(Carry.Pose.TYPE)) {
            State state = state(player);
            state.unheard.put(craft.id, ++state.told);
            send(player, new Carry.Pose(craft.id, craft.place(), craft.facing(), carried, delta, state.epoch,
                    state.told));
        }
    }

    /** Whether their client may still have the craft elsewhere, or lying otherwise, than the server has it. */
    static boolean unheard(ServerPlayer player, int craft) {
        State state = PLAYERS.get(player.getUUID());
        return state != null && state.unheard.containsKey(craft);
    }

    /** Whether that is so of a craft near them. */
    static boolean unsure(ServerPlayer player) {
        State state = PLAYERS.get(player.getUUID());
        return state != null && anyNear(player, state.unheard.keySet());
    }

    private static boolean anyNear(ServerPlayer player, Collection<Integer> ids) {
        return ids.stream().map(id -> Crafts.of(player.server).get(id)).anyMatch(craft -> craft != null
                && craft.dimension == player.level().dimension() && near(craft.place(), craft.solid().radius(), player));
    }

    /** The client has its crafts as they were up to that pose: what it was let through is now settled. */
    public static void heard(ServerPlayer player, int number) {
        State state = state(player);
        state.unheardFor = 0;
        List<Integer> caughtUp = state.unheard.entrySet().stream().filter(e -> e.getValue() <= number)
                .map(Map.Entry::getKey).toList();
        state.unheard.keySet().removeAll(caughtUp);
        if (anyNear(player, caughtUp)) {
            free(player);
        }
    }

    private static void send(ServerPlayer player, CustomPacketPayload message) {
        if (player.connection.hasChannel(message.type())) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    /** What the server has moved the player by and their client has not yet. */
    public static Vec3 owed(ServerPlayer player) {
        State state = PLAYERS.get(player.getUUID());
        return state == null ? Vec3.ZERO : state.owed;
    }

    /** The server's check has refused a movement of the player's and put them back. */
    public static void pulledBack(ServerPlayer player) {
        state(player).pulledBack++;
        LOG.warn("assy01: {} pulled back", player.getScoreboardName());
    }

    /** How often that has happened, for the tests. */
    public static int timesPulledBack(ServerPlayer player) {
        return state(player).pulledBack;
    }

    /** The client has made a part of it. */
    public static void carried(ServerPlayer player, Vec3 delta, int epoch) {
        State state = state(player);
        if (epoch == state.epoch) {
            state.owed = state.owed.subtract(delta);
            state.owedFor = 0;
            if (state.owed.lengthSqr() < 1e-12) {
                state.owed = Vec3.ZERO;
            }
        }
    }

    /** The server is about to put the player somewhere, and says where in full: nothing is owed any more. */
    public static void teleported(ServerPlayer player) {
        State state = PLAYERS.get(player.getUUID());
        if (state == null) {
            return;
        }
        state.owed = Vec3.ZERO;
        state.owedFor = 0;
        state.epoch++;
        if (player.connection != null) {
            send(player, new Carry.Dropped(state.epoch));
        }
    }

    /** Before a craft is put back as blocks: those on it wait for them. Returns who is near enough to matter. */
    static List<ServerPlayer> hold(ServerLevel level, HeldCraft craft) {
        for (ServerPlayer player : riders(level, craft)) {
            send(player, new Carry.Hold(0, player.position(), 10));
        }
        return level.players().stream().filter(player -> near(craft.place(), craft.solid().radius(), player)).toList();
    }

    /** After a craft has become blocks: no one near where it was, or where they now are, is left inside one. */
    static void settle(ServerLevel level, List<ServerPlayer> near, Contents placed) {
        Set<BlockPos> blocks = new HashSet<>();
        placed.cells().forEach(cell -> blocks.add(placed.origin().offset(cell.local())));
        for (ServerPlayer player : level.players()) {
            AABB box = player.getBoundingBox();
            if (near.contains(player) || BlockPos.betweenClosedStream(box.deflate(1e-4)).anyMatch(blocks::contains)) {
                free(player);
            }
        }
    }

    static void settle(ServerLevel level, HeldCraft craft) {
        for (ServerPlayer player : level.players()) {
            if (near(craft.place(), craft.solid().radius(), player)) {
                free(player);
            }
        }
    }

    private static boolean clear(ServerPlayer player, Vec3 offset) {
        return player.serverLevel().noCollision(player, player.getBoundingBox().move(offset).deflate(1e-4));
    }

    /** Moves a player who is inside a block, of the world or of a craft, to the nearest free place. */
    public static void free(ServerPlayer player) {
        if (player.isSpectator() || player.isPassenger() || player.isDeadOrDying() || clear(player, Vec3.ZERO)) {
            return;
        }
        Vec3 by = Places.NEAR.stream().filter(offset -> clear(player, offset)).findFirst().orElse(null);
        // Buried deep: straight up.
        for (int up = 1; by == null && up < 512; up++) {
            by = clear(player, new Vec3(0, up, 0)) ? new Vec3(0, up, 0) : null;
        }
        if (by == null) {
            LOG.warn("assy01: no free place for {}", player.getScoreboardName());
            return;
        }
        Vec3 to = player.position().add(by);
        player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot());
        // Or a long way up would count as moving too quickly when their client answers from there.
        player.connection.resetPosition();
    }

    /** Offsets to try, nearest first: a way down counts twice, and of equals the higher comes first. */
    private static final class Places {
        static final List<Vec3> NEAR = near();

        private static List<Vec3> near() {
            List<Vec3> out = new ArrayList<>();
            add(out, 0.25, 12, 0);
            add(out, 1, 16, 3);
            out.sort(Comparator.<Vec3>comparingDouble(Places::cost).thenComparingDouble(v -> -v.y));
            return List.copyOf(out);
        }

        private static void add(List<Vec3> out, double step, int steps, double beyond) {
            for (int x = -steps; x <= steps; x++) {
                for (int y = -steps; y <= steps; y++) {
                    for (int z = -steps; z <= steps; z++) {
                        Vec3 one = new Vec3(x * step, y * step, z * step);
                        if (Math.max(Math.abs(one.x), Math.max(Math.abs(one.y), Math.abs(one.z))) > beyond) {
                            out.add(one);
                        }
                    }
                }
            }
        }

        private static double cost(Vec3 v) {
            return v.x * v.x + v.z * v.z + (v.y < 0 ? 4 : 1) * v.y * v.y;
        }
    }

    /** A player has arrived: held until their client has the craft under them, and not inside one. */
    static void joined(ServerPlayer player) {
        holdUnseen(player);
        if (!Walls.boxes(player.level(), player.getBoundingBox().deflate(1e-4)).isEmpty()) {
            free(player);
        }
    }

    private static void holdUnseen(ServerPlayer player) {
        State state = state(player);
        for (HeldCraft craft : Crafts.of(player.server).all()) {
            boolean sent = craft.entity != null && state.sees.contains(craft.entity.getId());
            if (!sent && !player.getAbilities().flying && aboard(craft, player)) {
                // The game asks who can see an entity when it changes section or a player moves. A player who
                // is held does not move, and a craft whose chunk was still on its way when it got there would
                // never be shown.
                player.serverLevel().getChunkSource().move(player);
                // Once is enough: the client waits for the craft by itself. Again if it takes very long.
                if (state.heldFor++ % PATIENCE == 0) {
                    send(player, new Carry.Hold(craft.id, player.position(), 2));
                }
                return;
            }
        }
        state.heldFor = 0;
    }

    static void tick(MinecraftServer server) {
        if (!TO_SETTLE.isEmpty()) {
            for (int id : TO_SETTLE) {
                HeldCraft craft = Crafts.of(server).get(id);
                if (craft != null && server.getLevel(craft.dimension) != null) {
                    settle(server.getLevel(craft.dimension), craft);
                }
            }
            TO_SETTLE.clear();
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // A craft has its entity only where entities tick, and its centre may be farther than that from
            // one who stands at its end.
            for (HeldCraft craft : Crafts.of(server).all()) {
                if (player.level().dimension() == craft.dimension && near(craft.place(), craft.solid().radius(), player)) {
                    Crafts.keepTicking(player.serverLevel(), craft, player);
                }
            }
            holdUnseen(player);
            State state = state(player);
            // A client that never answers is not let through a craft for good.
            if (!state.unheard.isEmpty() && ++state.unheardFor > PATIENCE) {
                LOG.warn("assy01: {} has not said where it has the crafts", player.getScoreboardName());
                heard(player, state.told);
            }
            if (!state.owed.equals(Vec3.ZERO) && ++state.owedFor > PATIENCE) {
                LOG.warn("assy01: {} has not said it was carried; put where the server has it", player.getScoreboardName());
                player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(),
                        player.getXRot());
            }
        }
    }

    private Aboard() {}
}
