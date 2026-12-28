package spacemod.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/** Helpers shared by the mod's game tests. */
final class TestSupport {
    private static int players;

    static GameProfile newProfile() {
        return new GameProfile(
                UUID.randomUUID(), "test" + Integer.toHexString(++players));
    }

    /** By player, for {@link TestClient}. */
    static final Map<UUID, EmbeddedChannel> CHANNELS = new HashMap<>();

    /** Logs a player in as a connecting client would, loading any data saved for the profile. */
    static ServerPlayer join(GameTestHelper helper, GameProfile profile) {
        return join(server(helper), helper.getLevel(), profile);
    }

    /** Minecraft's own default asks for a view distance of 2, whatever the server's is. */
    private static final ClientInformation SEES_AS_FAR_AS_THE_SERVER_SHOWS = new ClientInformation(
            "en_us", 32, ChatVisiblity.FULL, true, 0, Player.DEFAULT_MAIN_HAND, false, false);

    static ServerPlayer join(MinecraftServer server, ServerLevel level, GameProfile profile) {
        ServerPlayer player = new ServerPlayer(
                server, level, profile, SEES_AS_FAR_AS_THE_SERVER_SHOWS);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        CHANNELS.put(profile.getId(), new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(
                connection, player, CommonListenerCookie.createInitial(profile, false));
        return player;
    }

    static void remove(GameTestHelper helper, ServerPlayer player) {
        server(helper).getPlayerList().remove(player);
    }

    static MinecraftServer server(GameTestHelper helper) {
        return helper.getLevel().getServer();
    }

    static ServerLevel space(GameTestHelper helper) {
        ServerLevel space = server(helper).getLevel(SpaceDimension.KEY);
        check(helper, space != null, "space dimension is not loaded");
        return space;
    }

    static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    static boolean runs(MinecraftServer server, CommandSourceStack source, String command) {
        try {
            server.getCommands().getDispatcher().execute(command, source);
            return true;
        } catch (CommandSyntaxException rejected) {
            return false;
        }
    }

    static int run(GameTestHelper helper, CommandSourceStack source, String command) {
        try {
            return server(helper).getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException rejected) {
            helper.fail(command + ": " + rejected.getMessage());
            return -1;
        }
    }

    /** What the craft would write into a chunk; the universe file holds the same data its own way. */
    static CompoundTag entityData(CraftEntity craft) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", EntityType.getKey(craft.getType()).toString());
        craft.saveWithoutId(tag);
        return tag;
    }

    private TestSupport() {}
}
