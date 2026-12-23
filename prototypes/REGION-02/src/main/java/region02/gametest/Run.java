package region02.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import region02.Region;
import region02.RegionManager;
import region02.Registry;
import region02.math.Thresholds;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/** One test's world: emptied first, with simulated players. Each test is a batch of its own. */
final class Run {
    private static final Map<UUID, ServerPlayer> JOINED = new LinkedHashMap<>();
    private static final Map<UUID, EmbeddedChannel> CHANNELS = new LinkedHashMap<>();
    private static int players;

    final GameTestHelper helper;
    final MinecraftServer server;
    final ServerLevel space;

    Run(GameTestHelper helper) {
        this.helper = helper;
        this.server = helper.getLevel().getServer();
        this.space = server.getLevel(SpaceDimension.KEY);
        WATCHING.set(null);
        // The test server has none set, which makes every player's view 2 chunks.
        server.getPlayerList().setViewDistance(10);
        RegionManager manager = manager();
        manager.endScenarios();
        List.copyOf(JOINED.keySet()).forEach(this::leave);
        manager.clear();
        space.getEntities(CraftEntities.CRAFT.get(), c -> true).forEach(CraftEntity::discard);
        manager.thresholds(Thresholds.DEFAULT);
        manager.procedure("near");
        manager.mitigation(true);
        manager.auto(true);
        manager.haltAt(null);
    }

    RegionManager manager() {
        return RegionManager.of(server);
    }

    ServerPlayer join() {
        return join(new GameProfile(UUID.randomUUID(), "r2p" + ++players));
    }

    /** A player logged in as a connecting client would, in creative mode. */
    ServerPlayer join(GameProfile profile) {
        // As far as a real client asks for: the default is 2 chunks, inside which any jump leaves view.
        ClientInformation basic = ClientInformation.createDefault();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile,
                new ClientInformation(basic.language(), 10, basic.chatVisibility(), basic.chatColors(),
                        basic.modelCustomisation(), basic.mainHand(), basic.textFilteringEnabled(),
                        basic.allowsListing()));
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        CHANNELS.put(profile.getId(), new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        JOINED.put(profile.getId(), player);
        player.setGameMode(GameType.CREATIVE);
        player.hasChangedDimension();
        return player;
    }

    void leave(UUID id) {
        ServerPlayer player = JOINED.remove(id);
        CHANNELS.remove(id);
        if (player != null) {
            server.getPlayerList().remove(player);
        }
    }

    ServerPlayer player(UUID id) {
        return JOINED.get(id);
    }

    /** Teleports a player beside a craft and leaves them floating there. */
    void floatBeside(ServerPlayer player, CraftEntity craft, double dx, double dy, double dz) {
        player.stopRiding();
        player.getAbilities().flying = true;
        player.teleportTo(space, craft.getX() + dx, craft.getY() + dy, craft.getZ() + dz, 0, 0);
        player.hasChangedDimension();
    }

    void sit(ServerPlayer player, CraftEntity craft, int seat) {
        player.stopRiding();
        player.teleportTo(space, craft.getX(), craft.getY() + 3, craft.getZ(), 0, 0);
        player.hasChangedDimension();
        String refusal = craft.board(player, seat);
        check(refusal == null, "could not sit: " + refusal);
    }

    /** Acts as the clients would: acknowledges chunks, so that the server goes on sending them. */
    void clients() {
        JOINED.values().forEach(p -> {
            p.connection.chunkSender.onChunkBatchReceivedByClient(64);
            // A rider's client sends movement packets, and each moves the player's chunk loading to where
            // they are.
            if (p.isPassenger()) {
                p.serverLevel().getChunkSource().move(p);
            }
        });
    }

    /** Everything sent to a player since this was last called. */
    List<Object> sent(ServerPlayer player) {
        EmbeddedChannel channel = CHANNELS.get(player.getUUID());
        channel.runPendingTasks();
        List<Object> out = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) {
            out.add(message);
        }
        return out;
    }

    private static final AtomicReference<Run> WATCHING = new AtomicReference<>();
    private static boolean listening;
    private String broken;

    /**
     * From now on, at the end of every tick (after the manager has positioned what did not tick, and
     * before the clock advances): spec R2 and R8, one region each and every member where it belongs.
     */
    void watch() {
        if (!listening) {
            NeoForge.EVENT_BUS.addListener(EventPriority.LOW, ServerTickEvent.Post.class, event -> {
                Run run = WATCHING.get();
                if (run != null && run.server == event.getServer() && run.broken == null) {
                    run.examine();
                }
            });
            listening = true;
        }
        WATCHING.set(this);
    }

    void checkInvariant() {
        check(broken == null, broken);
    }

    private void examine() {
        try {
            invariant();
        } catch (IllegalStateException e) {
            broken = e.getMessage();
        }
    }

    private void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private void invariant() {
        RegionManager manager = manager();
        if (manager.halted() || !manager.recovery().done()) {
            return;
        }
        Registry registry = manager.registry();
        long now = manager.now();
        for (UUID id : manager.memberIds()) {
            require(registry.membershipCount(id) == 1, "craft " + id + " is in "
                    + registry.membershipCount(id) + " regions");
            CraftEntity craft = manager.entity(id);
            require(craft != null, "member " + id + " has no entity");
            Region region = manager.regionOf(id).orElseThrow();
            // Computed here, independently: A + M (r − r_O).
            AstroState state = craft.astroState(now).orElseThrow();
            Vector3 d = NativeAxes.toNative(state.state().position()
                    .minus(region.originAt(now).orElseThrow().state().position()));
            Vector3 wanted = region.anchor().plus(d);
            double error = craft.position().distanceTo(new net.minecraft.world.phys.Vec3(wanted.x(), wanted.y(),
                    wanted.z()));
            require(error <= 0.001, "mapping error " + error + " m for " + craft.shortId() + " at tick "
                    + server.getTickCount());
        }
    }

    List<CraftEntity> craft(List<UUID> ids) {
        return ids.stream().map(id -> manager().entity(id)).toList();
    }

    CompoundTag saved(CraftEntity craft) {
        CompoundTag tag = new CompoundTag();
        craft.saveWithoutId(tag);
        return tag;
    }

    void check(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    /** Leaves nothing behind that would go on ticking under the next test. */
    void close() {
        WATCHING.set(null);
        manager().endScenarios();
        List.copyOf(JOINED.keySet()).forEach(this::leave);
        manager().clear();
        space.getEntities(CraftEntities.CRAFT.get(), c -> true).forEach(CraftEntity::discard);
    }
}
