package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.space.Weightlessness;

@Mixin(Boat.class)
abstract class BoatMixin {
    @Shadow
    private Boat.Status status;

    @Shadow
    public abstract void setPaddleState(boolean left, boolean right);

    // Air drag only: water and ground keep their friction.
    @WrapOperation(method = "floatBoat", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/vehicle/Boat;setDeltaMovement(DDD)V"))
    private void spacemod$noDrag(Boat boat, double x, double y, double z,
            Operation<Void> original) {
        if (status == Boat.Status.IN_AIR && Weightlessness.applies(boat)) {
            Vec3 velocity = boat.getDeltaMovement();
            original.call(boat, velocity.x, y, velocity.z);
        } else {
            original.call(boat, x, y, z);
        }
    }

    // Paddles have nothing to push against (R5).
    @Inject(method = "controlBoat", at = @At("HEAD"), cancellable = true)
    private void spacemod$noPaddling(CallbackInfo info) {
        if (status == Boat.Status.IN_AIR && Weightlessness.applies((Entity) (Object) this)) {
            setPaddleState(false, false);
            info.cancel();
        }
    }
}
