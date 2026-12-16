package spacemod.craft;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * How a craft's orbit anchor is written, both into the save and into the entity data clients get.
 * An empty tag means the craft is not orbiting.
 */
public final class OrbitTag {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String[] COMPONENTS = {"X", "Y", "Z", "VX", "VY", "VZ"};

    public static CompoundTag encode(CoastingOrbit orbit) {
        CompoundTag tag = new CompoundTag();
        if (orbit == null) {
            return tag;
        }
        AstroState anchor = orbit.anchor();
        Vector3 r = anchor.state().position();
        Vector3 v = anchor.state().velocity();
        tag.putString("Body", anchor.body());
        tag.putLong("Time", anchor.t());
        double[] values = {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};
        for (int i = 0; i < 6; i++) {
            tag.putDouble(COMPONENTS[i], values[i]);
        }
        return tag;
    }

    /** The orbit in {@code tag}, or null if it is empty or (which is logged) unreadable. */
    public static CoastingOrbit decode(CompoundTag tag) {
        if (tag.isEmpty()) {
            return null;
        }
        boolean complete = tag.contains("Body", Tag.TAG_STRING) && tag.contains("Time", Tag.TAG_LONG);
        double[] values = new double[6];
        for (int i = 0; i < 6; i++) {
            complete &= tag.contains(COMPONENTS[i], Tag.TAG_DOUBLE);
            values[i] = tag.getDouble(COMPONENTS[i]);
        }
        if (complete) {
            try {
                return new CoastingOrbit(new AstroState(tag.getString("Body"), tag.getLong("Time"),
                        new StateVector(new Vector3(values[0], values[1], values[2]),
                                new Vector3(values[3], values[4], values[5]))), Bodies.CATALOG);
            } catch (IllegalArgumentException unknownBodyOrNotFinite) {
                // Logged below.
            }
        }
        LOG.warn("Ignoring an unreadable craft orbit: {}", tag);
        return null;
    }

    private OrbitTag() {}
}
