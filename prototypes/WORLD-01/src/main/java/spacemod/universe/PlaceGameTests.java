package spacemod.universe;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.time.UniverseClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import world01.math.Mapping;
import world01.math.Rule.Side;
import world01.math.SpaceState;
import world01.math.SurfaceState;

/** What the prototype adds to the universe file. The crossings themselves are flown by tools/scenarios.py. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlaceGameTests {
    @GameTest(template = "empty")
    public static void bothSidesSurviveTheFile(GameTestHelper helper) {
        long t = 5_000_000;
        UUID link = UUID.randomUUID();
        CraftRecord ground = new CraftRecord(UUID.randomUUID());
        ground.setPlace(Place.surface(new Vec(1.1, 2000.3, -7.7), Quat.ofYaw(33), new Vec(3, -249.5, 1e-3)));
        ground.setLink(link);
        SpaceState state = Mapping.up(List.of(new SurfaceState(new Vector3(0, 3063, 0), new Vector3(0, 250, 0),
                Quat.IDENTITY)), t).getFirst();
        AstroState origin = state.state();
        CraftRecord space = new CraftRecord(UUID.randomUUID());
        space.setPlace(Place.space(new Vec(100000.5, 128, 0.5), state.rotation(),
                new CoastingOrbit(state.state(), Bodies.CATALOG),
                new Place.Region(new Vec(100000.5, 128, 0.5), new CoastingOrbit(origin, Bodies.CATALOG))));
        Universe universe = new Universe(UniverseClock.ofMicros(t));
        universe.register(ground);
        universe.register(space);
        CompoundTag data = UniverseFile.write(universe, new CompoundTag());
        Universe read = UniverseFile.read(data);
        CraftRecord ground2 = read.craft(ground.id()).orElseThrow();
        CraftRecord space2 = read.craft(space.id()).orElseThrow();
        helper.assertTrue(ground2.place().equals(ground.place()), "surface: " + ground2.place());
        helper.assertTrue(link.equals(ground2.link()) && space2.link() == null, "links");
        helper.assertTrue(space2.place().side() == Side.SPACE
                && space2.place().region().anchor().equals(space.place().region().anchor())
                && space2.place().region().origin().anchor().equals(origin)
                && space2.orbit().anchor().equals(state.state()), "space: " + space2.place());
        helper.assertTrue(UniverseFile.write(read, new CompoundTag()).equals(data), "written differently again");

        List<Consumer<CompoundTag>> damages = List.of(t2 -> craft(t2, 0).remove("Velocity"),
                t2 -> craft(t2, 0).putString("Dimension", "minecraft:the_nether"),
                t2 -> craft(t2, 0).put("Trajectory", craft(t2, 1).getCompound("Trajectory").copy()),
                t2 -> craft(t2, 1).getCompound("Region").remove("Origin"),
                t2 -> craft(t2, 1).getCompound("Region").remove("Anchor"),
                t2 -> craft(t2, 0).putInt("Link", 3));
        for (int i = 0; i < damages.size(); i++) {
            CompoundTag damaged = data.copy();
            damages.get(i).accept(damaged);
            boolean refused = false;
            try {
                UniverseFile.read(damaged);
            } catch (RuntimeException e) {
                refused = true;
            }
            helper.assertTrue(refused, "damage " + i + " was read");
        }
        helper.succeed();
    }

    private static CompoundTag craft(CompoundTag data, int wanted) {
        for (Tag tag : data.getList("Craft", Tag.TAG_COMPOUND)) {
            CompoundTag craft = (CompoundTag) tag;
            if (craft.getString("Dimension").equals(wanted == 0 ? "minecraft:overworld" : "spacemod:space")) {
                return craft;
            }
        }
        throw new IllegalStateException("no such craft");
    }

    private PlaceGameTests() {}
}
