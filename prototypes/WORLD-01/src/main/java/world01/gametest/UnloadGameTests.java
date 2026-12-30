package world01.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkMap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;

@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UnloadGameTests {
    /**
     * What keeps a server from stopping, by the thread dump of one that did not: the unloading of a chunk that is
     * still being made, which queues itself again. Here it does so 100,000 times and not for ever, so that the test
     * can be seen to fail, with -Dworld01.unloadOnce=false.
     */
    @GameTest(template = "empty")
    public static void unloadingEndsWhileAChunkIsStillBeingMade(GameTestHelper helper) throws Exception {
        ChunkMap map = helper.getLevel().getChunkSource().chunkMap;
        Field field = ChunkMap.class.getDeclaredField("unloadQueue");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Queue<Runnable> queue = (Queue<Runnable>) field.get(map);
        Method tick = ChunkMap.class.getDeclaredMethod("processUnloads", BooleanSupplier.class);
        tick.setAccessible(true);
        int[] tries = {0};
        boolean[] made = {false};
        queue.add(new Runnable() {
            @Override
            public void run() {
                if (!made[0] && ++tries[0] < 100_000) {
                    queue.add(this);
                }
            }
        });
        BooleanSupplier always = () -> true;
        tick.invoke(map, always);
        int inOnePass = tries[0];
        made[0] = true;
        tick.invoke(map, always);
        helper.assertTrue(inOnePass < 10_000, "tried " + inOnePass + " times in one pass");
        helper.succeed();
    }

    private UnloadGameTests() {}
}
