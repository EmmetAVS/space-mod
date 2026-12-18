package region01.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import region01.Region;
import region01.RegionManager;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.space.SpaceDimension;

/** A patch of the space level with kept-ticking chunks, and whatever a test puts in it. */
final class Scene {
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("region01_test", Comparator.comparingLong(ChunkPos::toLong));
    private static int players;

    final GameTestHelper helper;
    final MinecraftServer server;
    final ServerLevel level;
    final Vec3 anchor;
    final List<ServerPlayer> joined = new ArrayList<>();
    final List<CraftEntity> craft = new ArrayList<>();
    final List<String> regions = new ArrayList<>();
    private final int radius;
    // A level with no players and no forced chunks stops ticking entities after 300 ticks.
    private final Consumer<ServerTickEvent.Pre> keepActive;

    /** Anchors are far apart, and far from the product's tests. */
    Scene(GameTestHelper helper, int number) {
        this(helper, new Vec3(200_000.5 + 10_000 * number, 128, 300_000.5), 8);
    }

    Scene(GameTestHelper helper, Vec3 anchor, int radius) {
        this.helper = helper;
        this.server = helper.getLevel().getServer();
        this.level = server.getLevel(SpaceDimension.KEY);
        this.anchor = anchor;
        this.radius = radius;
        this.keepActive = event -> level.resetEmptyTime();
    }

    RegionManager regions() {
        return RegionManager.of(server);
    }

    /** Waits until the chunks around the anchor tick entities. */
    GameTestSequence start() {
        ChunkPos centre = new ChunkPos(BlockPos.containing(anchor));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, keepActive);
        level.getChunkSource().addRegionTicket(TICKET, centre, radius, centre);
        // Loaded now: a GameTest server with little to do ticks faster than it loads chunks.
        ChunkPos.rangeClosed(centre, radius).forEach(chunk -> level.getChunk(chunk.x, chunk.z));
        return helper.startSequence().thenWaitUntil(() -> {
            for (int dx : new int[] {-48, 0, 48}) {
                for (int dz : new int[] {-48, 0, 48}) {
                    check(level.isPositionEntityTicking(BlockPos.containing(anchor.add(dx, 0, dz))),
                            "chunks are not ticking entities yet");
                }
            }
        });
    }

    /** A new craft is not ticked until its chunk has finished loading, which takes some ticks. */
    void craftTicking() {
        check(craft.stream().allMatch(c -> c.tickCount >= 2), "new craft are not being ticked yet: " + craft.stream()
                .map(c -> c.tickCount + " removed=" + c.getRemovalReason() + " ticking="
                        + level.isPositionEntityTicking(c.blockPosition()) + " at " + c.position()).toList());
    }

    CraftEntity spawn(double dx, double dy, double dz) {
        CraftEntity made = CraftEntity.create(level, new CraftPose(
                new Vec(anchor.x + dx, anchor.y + dy, anchor.z + dz), Quat.ofYaw(0)));
        check(level.addFreshEntity(made), "craft not added");
        craft.add(made);
        return made;
    }

    Region region(String name) {
        Region region = regions().create(name, anchor);
        regions.add(name);
        return region;
    }

    /** A player logged in as a connecting client would, in creative mode, floating at the offset. */
    ServerPlayer player(double dx, double dy, double dz) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "region" + ++players);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        joined.add(player);
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, anchor.x + dx, anchor.y + dy, anchor.z + dz, 0, 0);
        // A real client acknowledges the change of dimension; until then a player cannot be hurt.
        player.hasChangedDimension();
        return player;
    }

    void command(String command) {
        try {
            int result = server.getCommands().getDispatcher()
                    .execute(command, server.createCommandSourceStack().withLevel(level));
            check(result > 0, "refused: " + command);
        } catch (CommandSyntaxException rejected) {
            helper.fail(command + ": " + rejected.getMessage());
        }
    }

    void check(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    void close() {
        NeoForge.EVENT_BUS.unregister(keepActive);
        regions.forEach(name -> regions().remove(name));
        List.copyOf(joined).forEach(server.getPlayerList()::remove);
        craft.forEach(CraftEntity::discard);
        ChunkPos centre = new ChunkPos(BlockPos.containing(anchor));
        level.getChunkSource().removeRegionTicket(TICKET, centre, radius, centre);
    }
}
