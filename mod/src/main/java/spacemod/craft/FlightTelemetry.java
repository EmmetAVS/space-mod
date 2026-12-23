package spacemod.craft;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import spacemod.craft.math.Vec;

/**
 * Server-observed flight readings paired with the synchronized orbit anchor.
 *
 * @param infiniteFuel whether burns leave the tank as it is
 * @param throttle fraction of maximum thrust
 * @param appliedSteering craft-local angular velocity commanded by the pilot, in radians per second
 */
public record FlightTelemetry(double fuelKg, boolean infiniteFuel, double throttle, boolean engineEnabled,
                              boolean thrusting, Vec appliedSteering) {
    public static final double CAPACITY_KG = PoweredStep.TANK_KG;
    private static final String KEY = "Flight";

    public static Optional<FlightTelemetry> fromOrbitTag(CompoundTag orbitTag) {
        if (!orbitTag.contains(KEY, Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        CompoundTag tag = orbitTag.getCompound(KEY);
        return Optional.of(new FlightTelemetry(tag.getDouble("Fuel"),
                tag.getBoolean("Infinite"), tag.getDouble("Throttle"),
                tag.getBoolean("Enabled"), tag.getBoolean("Thrusting"),
                new Vec(tag.getDouble("Pitch"), tag.getDouble("Yaw"), tag.getDouble("Roll"))));
    }

    void writeTo(CompoundTag orbitTag) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("Fuel", fuelKg);
        tag.putBoolean("Infinite", infiniteFuel);
        tag.putDouble("Throttle", throttle);
        tag.putBoolean("Enabled", engineEnabled);
        tag.putBoolean("Thrusting", thrusting);
        tag.putDouble("Pitch", appliedSteering.x());
        tag.putDouble("Yaw", appliedSteering.y());
        tag.putDouble("Roll", appliedSteering.z());
        orbitTag.put(KEY, tag);
    }
}
