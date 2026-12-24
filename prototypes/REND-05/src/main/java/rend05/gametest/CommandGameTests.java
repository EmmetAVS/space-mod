package rend05.gametest;

import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import region02.RegionManager;
import region02.restart.FakePlayers;
import rend05.server.StateTable;
import rend05.session.ScenarioPlay;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/** A scenario is set up by one command, and the same command sets it up again (spec R4). */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CommandGameTests {
    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(
                player.createCommandSourceStack().withPermission(2), command);
    }

    private static List<? extends CraftEntity> craft(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        return space.getEntities(CraftEntities.CRAFT.get(), c -> !c.isRemoved());
    }

    /** The craft the player sits in, after checking that the scenario's two craft are there and no others. */
    private static UUID seated(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(player.getVehicle() instanceof CraftEntity, "the player was not seated");
        helper.assertTrue(craft(player.server).size() == 2, "craft in the level: " + craft(player.server).size());
        helper.assertTrue(StateTable.of(player.server).table().ids().size() == 2,
                "craft in the table: " + StateTable.of(player.server).table().ids().size());
        return ((CraftEntity) player.getVehicle()).craftId();
    }

    @GameTest(template = "empty", batch = "rend05_command", timeoutTicks = 600)
    public static void aScenarioIsSetUpByOneCommandAndAgain(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        server.getPlayerList().setViewDistance(10);
        FakePlayers.Joined joined = FakePlayers.join(server, FakePlayers.profile("rend05-command"));
        ServerPlayer player = joined.player();
        Runnable answer = () -> FakePlayers.answer(joined);
        UUID[] first = new UUID[1];
        run(player, "rend05 scenario pass-50");
        helper.startSequence()
                .thenExecuteFor(90, answer)
                .thenExecute(() -> {
                    first[0] = seated(helper, player);
                    run(player, "rend05 scenario pass-50");
                })
                .thenExecuteFor(90, answer)
                .thenExecute(() -> {
                    helper.assertTrue(!seated(helper, player).equals(first[0]), "the craft are not new ones");
                    run(player, "rend05 session skip");
                })
                .thenExecuteFor(5, answer)
                .thenExecute(() -> {
                    player.stopRiding();
                    RegionManager.of(server).clear();
                    ScenarioPlay.destroyAllCraft(server);
                    StateTable.of(server).clear();
                    server.getPlayerList().remove(player);
                })
                .thenSucceed();
    }
}
