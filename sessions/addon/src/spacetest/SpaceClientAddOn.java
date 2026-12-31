package spacetest;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import session.Names;
import session.client.ClientAddOn;
import session.client.ClientValues;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;

/** Where this mod draws its craft, and which way a rider looks. */
public final class SpaceClientAddOn implements ClientAddOn {
    @Override
    public Vec3 drawn(Entity entity, float partialTick) {
        if (!(entity instanceof CraftEntity craft)) {
            return null;
        }
        Vec at = craft.pose(partialTick).position();
        return new Vec3(at.x(), at.y(), at.z());
    }

    /** A seated player's look is relative to their craft. */
    @Override
    public Vec3 look(LocalPlayer player, Vec3 direction, float partialTick) {
        if (!(player.getVehicle() instanceof CraftEntity craft)) {
            return direction;
        }
        Vec look = craft.pose(partialTick).rotation().conjugate().apply(
                new Vec(direction.x, direction.y, direction.z));
        return new Vec3(look.x(), look.y(), look.z());
    }

    @Override
    public void values(ClientValues v) {
        // Places in Minecraft, which change when a region is moved; where it is seen is in the channel "drawn".
        v.value("craft", 1, List.of("name", "level_x blocks", "level_y blocks", "level_z blocks", "qx", "qy", "qz", "qw", "engine",
                "thrusting", "throttle"), (partial, row) -> {
            for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
                if (entity instanceof CraftEntity craft) {
                    var pose = craft.pose(partial);
                    var flight = craft.flightTelemetry().orElse(null);
                    row.write(Names.of(craft), pose.position().x(), pose.position().y(), pose.position().z(),
                            pose.rotation().x(), pose.rotation().y(), pose.rotation().z(), pose.rotation().w(),
                            flight == null ? null : flight.engineEnabled(), flight == null ? null : flight.thrusting(),
                            flight == null ? null : flight.throttle());
                }
            }
        });
    }
}
