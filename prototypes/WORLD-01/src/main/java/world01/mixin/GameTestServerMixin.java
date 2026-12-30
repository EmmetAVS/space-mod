package world01.mixin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Runs a share of the tests, {@code -Dworld01.shard=i/n}, so that tools/gametests.py can use several servers. */
@Mixin(GameTestServer.class)
abstract class GameTestServerMixin {
    @ModifyVariable(method = "create", at = @At("HEAD"), argsOnly = true)
    private static Collection<TestFunction> world01$share(Collection<TestFunction> all) {
        String only = System.getProperty("world01.only", "");
        String[] shard = System.getProperty("world01.shard", "0/1").split("/");
        List<TestFunction> mine = new ArrayList<>();
        int i = 0;
        for (TestFunction test : all) {
            if (test.testName().contains(only) && i++ % Integer.parseInt(shard[1]) == Integer.parseInt(shard[0])) {
                mine.add(test);
            }
        }
        return mine;
    }
}
