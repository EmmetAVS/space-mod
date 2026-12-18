package spacemod.client.craft;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.Vec;

/**
 * Creates small three-dimensional vacuum particle distributions at a synchronized emitter.
 * It has no authority over thrust and never emits unless the caller supplies an active state.
 */
final class CraftEffectParticle {
    private static long seed;

    static void emit(ClientLevel level, CraftEffects.EffectState state,
                     double throttle, CraftEffects.EffectEmitter main,
                     java.util.List<CraftEffects.EffectEmitter> directional) {
        if (state.mainExhaust()) {
            emitMain(level, throttle, main);
        }
        for (CraftEffects.EffectEmitter emitter : directional) {
            emitRcs(level, emitter);
        }
    }

    private static void emitMain(ClientLevel level, double throttle,
                                 CraftEffects.EffectEmitter main) {
        double throttleLevel = Math.max(0.0, Math.min(1.0, throttle));
        double length = 3.0 + 5.0 * throttleLevel;
        double radius = 1.15 + 0.85 * throttleLevel;

        for (int i = 0; i < 18; i++) {
            double z = random01() * length;
            double radial = radius * (0.12 + 0.88 * Math.sqrt(random01()))
                    * bellWidth(z / length);
            double angle = random01() * Math.PI * 2.0;
            addAround(level, main, z, radial, angle,
                    i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.DUST_PLUME,
                    i % 4 == 0 ? 0.12 : 0.06);
        }
    }

    private static void emitRcs(ClientLevel level, CraftEffects.EffectEmitter emitter) {
        for (int i = 0; i < 5; i++) {
            double z = random01() * 1.45;
            double spread = 0.55 * z / 1.45;
            double angle = random01() * Math.PI * 2.0;
            double radial = spread * Math.sqrt(random01());
            addAround(level, emitter, z, radial, angle, ParticleTypes.END_ROD, 0.08);
        }
    }

    private static void addAround(ClientLevel level, CraftEffects.EffectEmitter emitter,
                                  double forward, double radial, double angle,
                                  net.minecraft.core.particles.ParticleOptions type,
                                  double speed) {
        Vec direction = emitter.direction();
        Vec up = perpendicular(direction, true);
        Vec right = perpendicular(direction, false);
        Vec position = emitter.origin()
                .add(direction.scale(forward))
                .add(up.scale(Math.cos(angle) * radial))
                .add(right.scale(Math.sin(angle) * radial));

        double jitter = 0.018;
        level.addParticle(type,
                position.x(), position.y(), position.z(),
                direction.x() * speed + randomSigned(jitter),
                direction.y() * speed + randomSigned(jitter),
                direction.z() * speed + randomSigned(jitter));
    }

    private static double bellWidth(double t) {
        if (t < 0.18) {
            return 0.12 + t * 3.1;
        }
        if (t < 0.48) {
            return 1.0 - 0.08 * (t - 0.18);
        }
        return Math.max(0.08, 1.0 - (t - 0.48) * 1.65);
    }

    private static Vec perpendicular(Vec direction, boolean first) {
        Vec candidate = Math.abs(direction.y()) < 0.9
                ? new Vec(0, 1, 0) : new Vec(1, 0, 0);
        Vec cross = first ? cross(candidate, direction) : cross(direction, candidate);
        double length = cross.length();
        return length == 0 ? candidate : cross.scale(1.0 / length);
    }

    private static Vec cross(Vec a, Vec b) {
        return new Vec(a.y() * b.z() - a.z() * b.y(),
                a.z() * b.x() - a.x() * b.z(),
                a.x() * b.y() - a.y() * b.x());
    }

    private static double random01() {
        seed = (seed * 6364136223846793005L + 1442695040888963407L) & Long.MAX_VALUE;
        return (seed >>> 11) * 0x1.0p-53;
    }

    private static double randomSigned(double range) {
        return (random01() * 2.0 - 1.0) * range;
    }

    private CraftEffectParticle() {}
}
