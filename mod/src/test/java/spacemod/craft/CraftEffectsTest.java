package spacemod.craft;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.effects.NozzleGeometry;
import spacemod.craft.effects.Plume;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

class CraftEffectsTest {
    @Test
    void mainExhaustUsesOnlyThrusting() {
        assertTrue(CraftEffects.from(true, Vec.ZERO).mainExhaust());
        assertFalse(CraftEffects.from(false, Vec.ZERO).mainExhaust());
    }

    @Test
    void eachSteeringSignFiresItsOwnJets() {
        assertJets(new Vec(1, 0, 0), "pitch+_nose", "pitch+_tail");
        assertJets(new Vec(-1, 0, 0), "pitch-_nose", "pitch-_tail");
        assertJets(new Vec(0, 1, 0), "yaw+_nose", "yaw+_tail");
        assertJets(new Vec(0, -1, 0), "yaw-_nose", "yaw-_tail");
        assertJets(new Vec(0, 0, 1), "roll+_left", "roll+_right");
        assertJets(new Vec(0, 0, -1), "roll-_left", "roll-_right");
        assertEquals(12, CraftEffects.allJets().stream().map(CraftEffects.EffectEmitter::origin)
                .distinct().count(), "no two commands may look alike");
    }

    /** The jets shown would turn the craft as commanded without pushing it anywhere. */
    @Test
    void jetsForACommandFormACoupleAboutItsAxis() {
        for (int axis = 0; axis < 3; axis++) {
            for (int sign : new int[] {1, -1}) {
                Vec steering = new Vec(axis == 0 ? sign : 0, axis == 1 ? sign : 0, axis == 2 ? sign : 0);
                Vec force = Vec.ZERO;
                Vec torque = Vec.ZERO;
                for (CraftEffects.EffectEmitter jet : CraftEffects.from(false, steering).directional()) {
                    Vec r = jet.origin().sub(CraftDesign.CENTRE);
                    Vec f = jet.direction().scale(-1);
                    force = force.add(f);
                    torque = torque.add(new Vec(r.y() * f.z() - r.z() * f.y(),
                            r.z() * f.x() - r.x() * f.z(), r.x() * f.y() - r.y() * f.x()));
                }
                assertClose(Vec.ZERO, force);
                double turn = torque.length();
                assertTrue(turn > 1, "no torque for " + steering);
                assertClose(steering, torque.scale(1 / turn));
            }
        }
    }

    @Test
    void zeroSteeringFiresNoJets() {
        assertTrue(CraftEffects.from(false, Vec.ZERO).directional().isEmpty());
    }

    @Test
    void twoPosesTransformMainAndDirectionalEmittersTogether() {
        CraftPose identity = new CraftPose(new Vec(100, 200, -300), Quat.IDENTITY);
        CraftEffects.EffectEmitter main = CraftEffects.transform(CraftEffects.MAIN_EXHAUST, identity);
        assertClose(new Vec(100, 200.0, -307.0), main.origin());
        assertClose(new Vec(0, 0, -1), main.direction());

        CraftPose yaw = new CraftPose(new Vec(1000, -40, 500), Quat.ofYaw(90));
        CraftEffects.EffectEmitter transformed = CraftEffects.transform(CraftEffects.MAIN_EXHAUST, yaw);
        assertClose(new Vec(1007, -40.0, 500), transformed.origin());
        assertClose(new Vec(1, 0, 0), transformed.direction());

        CraftEffects.EffectEmitter jet = CraftEffects.from(false, new Vec(0, 1, 0)).directional().get(0);
        CraftEffects.EffectEmitter placed = CraftEffects.transform(jet, identity);
        assertClose(new Vec(96.28, 199, -295), placed.origin());
        assertClose(new Vec(-1, 0, 0), placed.direction());
        placed = CraftEffects.transform(jet, yaw);
        assertClose(new Vec(995, -41, 496.28), placed.origin());
        assertClose(new Vec(0, 0, -1), placed.direction());
    }

    @Test
    void plumeBoxesStartAtTheNozzleAndStayClearOfTheHull() {
        Vec half = CraftDesign.CENTRE;
        for (CraftEffects.EffectEmitter jet : CraftEffects.allJets()) {
            Plume plume = Plume.jet(jet);
            Vec low = plume.boxMin();
            Vec high = plume.boxMax();
            // Separated from the hull box along the jet's own axis.
            boolean outside = jet.direction().x() > 0 ? low.x() >= half.x()
                    : jet.direction().x() < 0 ? high.x() <= -half.x()
                    : jet.direction().y() > 0 ? low.y() >= half.y() : high.y() <= -half.y();
            assertTrue(outside, jet.name());
        }
        Plume main = Plume.main(1);
        assertClose(new Vec(0, 0, -7), main.nozzle());
        assertEquals(-7, main.boxMax().z(), 1e-9);
        assertTrue(Plume.main(0.25).length() < main.length());
        assertTrue(Plume.main(0.25).intensity() < main.intensity());
    }

    /** The rectangle the plume shader covers: never too small when the camera is close. */
    @Test
    void screenRectCoversTheBoxFromAnywhere() {
        Plume main = Plume.main(1);
        Matrix4f projection = new Matrix4f().perspective(1.2f, 1.6f, 0.05f, 1000);
        float[] far = main.screenRect(new Matrix4f(projection).lookAt(80, 0, -13, 0, 0, -13, 0, 1, 0));
        assertTrue(far[0] > -1 && far[0] < far[2] && far[2] < 1, "a part of the screen");
        float[] close = main.screenRect(new Matrix4f(projection).lookAt(10, 0, -13, 0, 0, -9, 0, 1, 0));
        assertArrayEquals(new float[] {-1, -1, 1, 1}, close, "box partly behind the camera");
        float[] away = main.screenRect(new Matrix4f(projection).lookAt(80, 0, 0, 160, 0, 40, 0, 1, 0));
        assertArrayEquals(new float[] {-1, -1, 1, 1}, away, "wholly behind: drawn, and discarded");
        float[] aside = main.screenRect(new Matrix4f(projection).lookAt(80, 0, -13, 80, 0, 100, 0, 1, 0));
        assertTrue(!(aside[0] < aside[2] && aside[1] < aside[3]) || aside[0] == -1, "off to the side");
    }

    @Test
    void nozzleGeometryIsWholeQuads() {
        assertEquals(0, NozzleGeometry.hardware().size() % 4);
        assertEquals(0, NozzleGeometry.bellLining().size() % 4);
    }

    /** REND-12: a smaller disc leaves a gap through which the hull behind the bell shows. */
    @Test
    void throatDiscRimLiesOnTheLining() {
        List<NozzleGeometry.Vertex> lining = NozzleGeometry.bellLining();
        List<Vec> disc = new ArrayList<>();
        List<Vec> firstRing = new ArrayList<>();
        for (int i = 0; i < lining.size(); i += 4) {
            List<Vec> quad = lining.subList(i, i + 4).stream().map(NozzleGeometry.Vertex::position).toList();
            // The bell points along -z from the hull's rear face. Only the disc's quads are flat across it.
            if (quad.stream().allMatch(v -> Math.abs(v.z() - quad.get(0).z()) < 1e-9)) {
                disc.addAll(quad);
            } else if (quad.stream().anyMatch(v -> Math.abs(v.z() + CraftDesign.CENTRE.z()) < 1e-9)) {
                firstRing.addAll(quad);
            }
        }
        assertFalse(disc.isEmpty(), "no throat disc");
        assertFalse(firstRing.isEmpty(), "no ring of lining starting at the hull");

        double z = disc.get(0).z();
        Vec near = firstRing.stream().max(Comparator.comparingDouble(Vec::z)).orElseThrow();
        Vec far = firstRing.stream().min(Comparator.comparingDouble(Vec::z)).orElseThrow();
        assertTrue(z <= near.z() && z >= far.z(), "disc outside the lining's first ring, at z " + z);
        double along = (near.z() - z) / (near.z() - far.z());
        double liningRadius = offAxis(near) + along * (offAxis(far) - offAxis(near));

        for (Vec v : disc) {
            assertEquals(z, v.z(), 1e-9, "disc is not flat");
            // Every other vertex of the fan is its centre, on the axis.
            if (offAxis(v) > 1e-9) {
                assertEquals(liningRadius, offAxis(v), 0.001, "disc rim against lining");
            }
        }
        assertTrue(disc.stream().anyMatch(v -> offAxis(v) > 1e-9), "disc has no rim");
    }

    private static double offAxis(Vec v) {
        return Math.hypot(v.x(), v.y());
    }

    private static void assertJets(Vec steering, String... names) {
        assertEquals(List.of(names), CraftEffects.from(false, steering).directional().stream()
                .map(CraftEffects.EffectEmitter::name).toList());
    }

    private static void assertClose(Vec expected, Vec actual) {
        assertTrue(expected.sub(actual).length() < 1e-9,
                () -> "expected " + expected + " but got " + actual);
    }
}
