package veh01;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.math.Transformation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Comparison only: the same hull as one block-display entity per block, all at the centre, each
 * turned by setting its own transformation. No riders, no linear motion.
 */
public final class DisplayCraft {
    private static final List<Display.BlockDisplay> DISPLAYS = new ArrayList<>();
    private static final List<Vector3f> OFFSETS = new ArrayList<>();
    private static double degreesPerSecond;
    private static double degrees;
    private static boolean listening;

    private DisplayCraft() {}

    public static int spawn(ServerLevel level, BlockPos origin, int count) {
        remove();
        int[] d = HullGenerator.dimensions(count);
        Vector3f ref = new Vector3f(d[0] / 2f, d[1] / 2f, d[2] / 2f);
        net.minecraft.world.phys.Vec3 centre = new net.minecraft.world.phys.Vec3(
                origin.getX() + ref.x, origin.getY() + ref.y, origin.getZ() + ref.z);
        for (Map.Entry<BlockPos, BlockState> block : HullGenerator.hull(count).entrySet()) {
            Display.BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level);
            display.setPos(centre);
            display.setBlockState(block.getValue());
            display.setTransformationInterpolationDuration(1);
            BlockPos p = block.getKey();
            Vector3f offset = new Vector3f(p.getX(), p.getY(), p.getZ()).sub(ref);
            display.setTransformation(new Transformation(offset, null, null, null));
            level.addFreshEntity(display);
            DISPLAYS.add(display);
            OFFSETS.add(offset);
        }
        degrees = 0;
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> turn());
        }
        return DISPLAYS.size();
    }

    public static void setSpin(double newDegreesPerSecond) {
        degreesPerSecond = newDegreesPerSecond;
    }

    public static void remove() {
        DISPLAYS.forEach(Display.BlockDisplay::discard);
        DISPLAYS.clear();
        OFFSETS.clear();
        degreesPerSecond = 0;
    }

    public static List<Display.BlockDisplay> displays() {
        return DISPLAYS;
    }

    /** One tick of turning; also run by the server tick listener. */
    public static void turn() {
        if (degreesPerSecond == 0 || DISPLAYS.isEmpty()) {
            return;
        }
        degrees += degreesPerSecond / 20;
        Quaternionf q = new Quaternionf().rotationY((float) Math.toRadians(degrees));
        for (int i = 0; i < DISPLAYS.size(); i++) {
            Vector3f offset = q.transform(new Vector3f(OFFSETS.get(i)));
            DISPLAYS.get(i).setTransformation(new Transformation(offset, q, null, null));
        }
    }
}
