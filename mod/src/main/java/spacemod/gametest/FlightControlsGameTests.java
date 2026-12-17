package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** CTRL-01 development tests through the production craft and input paths. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightControlsGameTests {
    @GameTest(template = "empty")
    public static void flightFuelSaveCompatibility(GameTestHelper helper) {
        Level level = helper.getLevel();
        CraftEntity craft = CraftEntity.create(level, new CraftPose(Vec.ZERO, Quat.IDENTITY));
        CompoundTag tag = save(helper, craft);
        check(helper, tag.getDouble("CraftFuel") == 200, "a new tank is not full");
        tag.putDouble("CraftFuel", 0);
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 0, "empty tank was refilled");
        tag.remove("CraftFuel");
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 200, "legacy tank is not full");
        tag.putString("CraftFuel", "invalid");
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 0, "malformed tank was refilled");
        helper.succeed();
    }

    private static CompoundTag save(GameTestHelper helper, CraftEntity craft) {
        CompoundTag tag = new CompoundTag();
        check(helper, craft.save(tag), "craft did not save");
        return tag;
    }

    private static CraftEntity load(CompoundTag tag, Level level) {
        return (CraftEntity) EntityType.create(tag, level).orElseThrow();
    }

    private FlightControlsGameTests() {}
}
