package spacemod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.region.ShiftMessage;
import spacemod.region.Transfer;

/**
 * The client's part of a transfer: moves everything at once, with previous positions and the targets
 * of blends under way, so that the next frame draws the same picture somewhere else.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class ClientShift {
    @SubscribeEvent
    static void onSetup(FMLClientSetupEvent event) {
        ShiftMessage.onReceived = ClientShift::apply;
    }

    private static void apply(ShiftMessage message) {
        ClientLevel level = Minecraft.getInstance().level;
        LocalPlayer player = Minecraft.getInstance().player;
        if (level == null || player == null) {
            return;
        }
        for (ShiftMessage.Moved moved : message.moved()) {
            Entity entity = level.getEntity(moved.entity());
            if (entity == null) {
                continue;
            }
            entity.getPositionCodec().setBase(moved.told());
            entity.setDeltaMovement(entity.getDeltaMovement().add(
                    entity == player ? ClientRegion.change(moved.faster()) : moved.faster()));
            if (entity == player.getRootVehicle() && !(entity instanceof CraftEntity)) {
                // At once with the velocity, which would otherwise be braked towards the old frame.
                ClientRegion.become(message.region());
            }
            if (entity == player) {
                // Moved by the server's relative teleport, which arrives with this message.
                entity.getPassengers().forEach(rider -> move(rider, moved.shift()));
            } else {
                move(entity, moved.shift());
            }
        }
    }

    private static void move(Entity entity, Vec3 shift) {
        if (entity instanceof BlockAttachedEntity attached) {
            // Its setPos, in which lerpTo ends too, keeps only a block: as on the server.
            Vec3 to = Transfer.onGrid(attached, shift);
            entity.setPos(to.x, to.y, to.z);
            entity.setOldPosAndRot();
            entity.getPassengers().forEach(rider -> move(rider, shift));
            return;
        }
        double x = entity.lerpTargetX() + shift.x;
        double y = entity.lerpTargetY() + shift.y;
        double z = entity.lerpTargetZ() + shift.z;
        float yRot = entity.lerpTargetYRot();
        float xRot = entity.lerpTargetXRot();
        entity.setPos(entity.position().add(shift));
        entity.xo += shift.x;
        entity.yo += shift.y;
        entity.zo += shift.z;
        entity.xOld += shift.x;
        entity.yOld += shift.y;
        entity.zOld += shift.z;
        if (entity instanceof CraftEntity craft) {
            craft.shiftBlend(shift);
        } else if (!entity.isControlledByLocalInstance()) {
            // Any blend under way was towards a place before the shift.
            entity.lerpTo(x, y, z, yRot, xRot, 3);
        }
        entity.getPassengers().forEach(rider -> move(rider, shift));
    }

    private ClientShift() {}
}
