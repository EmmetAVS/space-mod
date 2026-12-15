package spacemod.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;
import spacemod.space.SpaceEnvironment;

/** Game tests for SPACE-01; requirement numbers refer to its task spec. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpaceGameTests {
    private static int players;

    // R1, and the server-side half of R3.
    @GameTest(template = "empty")
    public static void spaceDimensionIsLoaded(GameTestHelper helper) {
        ServerLevel space = space(helper);
        long ours = 0;
        for (ServerLevel level : server(helper).getAllLevels()) {
            if (level.dimension().location().getNamespace().equals(SpaceMod.MOD_ID)) {
                ours++;
            }
        }
        check(helper, ours == 1, "expected one mod dimension, found " + ours);
        check(helper, space.dimensionTypeRegistration().is(SpaceDimension.KEY.location()),
                "wrong dimension type");
        check(helper, !space.dimensionType().hasSkyLight(), "space has skylight");
        check(helper, space.dimensionType().fixedTime().orElse(-1) == 18000,
                "space is not fixed at midnight, which the black sky needs");
        check(helper,
                space.getBiome(BlockPos.containing(SpaceDimension.ENTRY)).value()
                        .getPrecipitationAt(BlockPos.containing(SpaceDimension.ENTRY))
                        == Biome.Precipitation.NONE,
                "space biome has precipitation");
        helper.succeed();
    }

    // R2: every block of the sampled chunks, at full generation.
    @GameTest(template = "empty")
    public static void spaceIsAllAir(GameTestHelper helper) {
        ServerLevel space = space(helper);
        for (int x = -256; x <= 256; x += 128) {
            for (int z = -256; z <= 256; z += 128) {
                LevelChunk chunk = space.getChunk(x >> 4, z >> 4);
                for (LevelChunkSection section : chunk.getSections()) {
                    check(helper, section.hasOnlyAir(), "blocks in chunk " + chunk.getPos());
                }
                check(helper, chunk.getAllStarts().isEmpty(), "structure in " + chunk.getPos());
            }
        }
        helper.succeed();
    }

    // R4: nothing keeps even the spawn chunk loaded once it has been used.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void spaceKeepsNoChunks(GameTestHelper helper) {
        ServerLevel space = space(helper);
        ChunkPos spawn = new ChunkPos(space.getSharedSpawnPos());
        space.getChunk(spawn.x, spawn.z);
        helper.succeedWhen(() -> {
            check(helper, space.getForcedChunks().isEmpty(), "space has forced chunks");
            check(helper, !space.getChunkSource().hasChunk(spawn.x, spawn.z),
                    "the spawn chunk of space stays loaded");
        });
    }

    // R3. A server that starts in overworld rain is checked separately; see the candidate.
    @GameTest(template = "empty")
    public static void spaceHasNoWeather(GameTestHelper helper) {
        ServerLevel space = space(helper);
        check(helper, !space.isRaining() && !space.isThundering(), "weather in space");
        space.setRainLevel(1.0F);
        space.setThunderLevel(1.0F);
        SpaceEnvironment.clearWeather(space);
        check(helper, space.getRainLevel(1.0F) == 0.0F && space.getThunderLevel(1.0F) == 0.0F,
                "weather was not cleared");
        helper.succeed();
    }

    // R5, R6 and the permission level.
    @GameTest(template = "empty")
    public static void commandsMovePlayers(GameTestHelper helper) {
        ServerPlayer player = join(helper, newProfile());
        try {
            MinecraftServer server = server(helper);
            CommandSourceStack operator =
                    server.createCommandSourceStack().withSuppressedOutput();
            String enter = "spacemod space enter " + player.getScoreboardName();
            String leave = "spacemod space leave " + player.getScoreboardName();

            for (String command : new String[] {enter, leave}) {
                check(helper, !runs(server, operator.withPermission(1), command),
                        "level 1 may run " + command);
            }

            check(helper, run(helper, operator.withPermission(2), enter) == 1, "enter count");
            checkAt(helper, player, space(helper), SpaceDimension.ENTRY);

            player.teleportTo(space(helper), 40.0, 90.0, -7.0, 0.0F, 0.0F);
            check(helper, run(helper, operator, enter) == 1, "re-enter count");
            checkAt(helper, player, space(helper), SpaceDimension.ENTRY);

            Vec3 spawn = Vec3.atBottomCenterOf(server.overworld().getSharedSpawnPos());
            check(helper, run(helper, operator, leave) == 1, "leave count");
            checkAt(helper, player, server.overworld(), spawn);

            player.teleportTo(server.overworld(), spawn.x + 5, spawn.y, spawn.z, 0.0F, 0.0F);
            check(helper, run(helper, operator, leave) == 0, "leave outside space moved someone");
            checkAt(helper, player, server.overworld(), spawn.add(5, 0, 0));
            helper.succeed();
        } finally {
            remove(helper, player);
        }
    }

    // R7, including travel that does not go through the debug command.
    @GameTest(template = "empty")
    public static void weightlessOnlyInSpace(GameTestHelper helper) {
        ServerPlayer player = join(helper, newProfile());
        try {
            double normal = player.getGravity();
            check(helper, normal > 0.0, "no gravity to begin with");
            player.teleportTo(space(helper), 0.5, 64.0, 0.5, 0.0F, 0.0F);
            check(helper, player.getGravity() == 0.0, "gravity in space: " + player.getGravity());
            player.teleportTo(helper.getLevel(), 0.5, 64.0, 0.5, 0.0F, 0.0F);
            check(helper, player.getGravity() == normal, "gravity after leaving");
            helper.succeed();
        } finally {
            remove(helper, player);
        }
    }

    // R8 and the login half of R7: log out in space, then log in again from saved data.
    @GameTest(template = "empty")
    public static void loginInSpaceStaysThere(GameTestHelper helper) {
        GameProfile profile = newProfile();
        ServerPlayer first = join(helper, profile);
        check(helper, SpaceDimension.enter(first), "did not enter");
        check(helper,
                !first.saveWithoutId(new CompoundTag()).toString()
                        .contains(SpaceEnvironment.WEIGHTLESS.toString()),
                "weightlessness is written to player data");
        remove(helper, first);

        ServerPlayer again = join(helper, profile);
        try {
            checkAt(helper, again, space(helper), SpaceDimension.ENTRY);
            check(helper, again.getGravity() == 0.0, "gravity after logging in: "
                    + again.getGravity());
            helper.succeed();
        } finally {
            remove(helper, again);
        }
    }

    private static GameProfile newProfile() {
        return new GameProfile(
                UUID.randomUUID(), "test" + Integer.toHexString(++players));
    }

    /** Logs a player in as a connecting client would, loading any data saved for the profile. */
    private static ServerPlayer join(GameTestHelper helper, GameProfile profile) {
        MinecraftServer server = server(helper);
        ServerPlayer player = new ServerPlayer(
                server, helper.getLevel(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(
                connection, player, CommonListenerCookie.createInitial(profile, false));
        return player;
    }

    private static MinecraftServer server(GameTestHelper helper) {
        return helper.getLevel().getServer();
    }

    private static ServerLevel space(GameTestHelper helper) {
        ServerLevel space = server(helper).getLevel(SpaceDimension.KEY);
        check(helper, space != null, "space dimension is not loaded");
        return space;
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static void checkAt(
            GameTestHelper helper, ServerPlayer player, ServerLevel level, Vec3 position) {
        check(helper, player.level() == level,
                "player is in " + player.level().dimension().location());
        check(helper, player.position().distanceTo(position) < 1.0e-6,
                "player is at " + player.position() + ", not " + position);
    }

    private static boolean runs(
            MinecraftServer server, CommandSourceStack source, String command) {
        try {
            server.getCommands().getDispatcher().execute(command, source);
            return true;
        } catch (CommandSyntaxException rejected) {
            return false;
        }
    }

    private static int run(GameTestHelper helper, CommandSourceStack source, String command) {
        try {
            return server(helper).getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException rejected) {
            helper.fail(command + ": " + rejected.getMessage());
            return -1;
        }
    }

    private static void remove(GameTestHelper helper, ServerPlayer player) {
        server(helper).getPlayerList().remove(player);
    }

    private SpaceGameTests() {}
}
