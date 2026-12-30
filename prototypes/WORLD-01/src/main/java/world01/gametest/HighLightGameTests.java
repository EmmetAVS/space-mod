package world01.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.LightLayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import world01.HighLight;

@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighLightGameTests {
    /** What made riders black below the crossing, and that looking it up elsewhere cures it. */
    @GameTest(template = "empty")
    public static void theSkyIsBrightAtTheHeightOfTheCrossing(GameTestHelper helper) {
        BlockPos ground = helper.absolutePos(BlockPos.ZERO);
        helper.succeedWhen(() -> { // The chunk's light may still be on its way.
            helper.assertValueEqual(sky(helper, ground.atY(2047)), 15, "Minecraft's own light at 2047");
            helper.assertValueEqual(sky(helper, ground.atY(2048)), 0, "Minecraft's own light at 2048");
            for (int y : new int[] {319, 320, 321, 2047, 2048, 3063, 4095, 4096, 10_000}) {
                helper.assertValueEqual(sky(helper, HighLight.lookup(helper.getLevel(), ground.atY(y))), 15,
                        "light at " + y);
            }
            helper.assertValueEqual(HighLight.lookup(helper.getLevel(), ground), ground, "a place in the world");
        });
    }

    private static int sky(GameTestHelper helper, BlockPos at) {
        return helper.getLevel().getBrightness(LightLayer.SKY, at);
    }

    private HighLightGameTests() {}
}
