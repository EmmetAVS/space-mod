package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import spacemod.space.PushRecorder;
import spacemod.space.Weightlessness;

@Mixin(Mob.class)
abstract class MobMixin implements PushRecorder {
    @Unique
    private Vec3 spacemod$pushed;

    // Move controls and leaps set the velocity directly, all from here (R4). The mob still
    // senses, targets, looks and attacks; only its own change of velocity is undone.
    @WrapMethod(method = "serverAiStep")
    private void spacemod$noSelfPropulsion(Operation<Void> original) {
        Mob self = (Mob) (Object) this;
        if (!Weightlessness.adrift(self)) {
            original.call();
            return;
        }
        Vec3 before = self.getDeltaMovement();
        spacemod$pushed = Vec3.ZERO;
        try {
            original.call();
            self.setDeltaMovement(before.add(spacemod$pushed));
        } finally {
            spacemod$pushed = null;
        }
    }

    @Override
    public void spacemod$recordPush(Vec3 change) {
        if (spacemod$pushed != null) {
            spacemod$pushed = spacemod$pushed.add(change);
        }
    }
}
