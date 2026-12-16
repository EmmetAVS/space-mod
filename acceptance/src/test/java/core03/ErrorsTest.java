package core03;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFixedFrame;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.frames.FixedState;
import spacemod.frames.NativeAxes;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.frames.Rotation;
import spacemod.frames.ShipFrame;
import spacemod.frames.ShipState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;

/** Acceptance criterion 6: each rule of R8 and each rejection stated in R2 to R7. */
class ErrorsTest {
    private static final String B = "test:body";
    private static final Vector3 O = Vector3.ZERO;
    private static final Vector3 X = new Vector3(1, 0, 0);
    private static final Vector3 Z = new Vector3(0, 0, 1);
    private static final double MAX = Double.MAX_VALUE;
    private static final double[] NON_FINITE = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static AstroState at(String body, long t, Vector3 r, Vector3 vel) {
        return new AstroState(body, t, new StateVector(r, vel));
    }

    private static final AstroState STATE = at(B, 7, X, Z);
    private static final Rotation I = Rotation.IDENTITY;
    private static final ShipFrame SHIP = new ShipFrame(STATE, I, Z, O);
    private static final ShipState SP = new ShipState(X, Z);
    private static final NativeState NS = new NativeState(X, Z);
    private static final RegionFrame REGION = new RegionFrame(O, STATE);
    private static final BodyFixedFrame FIXED = new BodyFixedFrame(B, Z, X, 1e-4, 0.3);
    private static final FixedState FS = new FixedState(X, Z);
    private static final BodyTree TREE = BodyTree.of(new BodyCatalog());

    private static DynamicTest throwing(List<DynamicTest> out, String name, Class<? extends Throwable> type,
                                        Executable call) {
        DynamicTest t = dynamicTest(name, () -> assertThrows(type, call));
        out.add(t);
        return t;
    }

    @TestFactory
    List<DynamicTest> nulls() {
        List<DynamicTest> t = new ArrayList<>();
        Class<NullPointerException> npe = NullPointerException.class;
        throwing(t, "AstroState body", npe, () -> new AstroState(null, 0, new StateVector(O, O)));
        throwing(t, "AstroState state", npe, () -> new AstroState(B, 0, null));
        throwing(t, "AstroState state.position", npe, () -> new AstroState(B, 0, new StateVector(null, O)));
        throwing(t, "AstroState state.velocity", npe, () -> new AstroState(B, 0, new StateVector(O, null)));
        throwing(t, "FixedState position", npe, () -> new FixedState(null, O));
        throwing(t, "FixedState velocity", npe, () -> new FixedState(O, null));
        throwing(t, "NativeState position", npe, () -> new NativeState(null, O));
        throwing(t, "NativeState velocity", npe, () -> new NativeState(O, null));
        throwing(t, "ShipState position", npe, () -> new ShipState(null, O));
        throwing(t, "ShipState velocity", npe, () -> new ShipState(O, null));
        throwing(t, "Rotation.apply", npe, () -> I.apply(null));
        throwing(t, "Rotation.after", npe, () -> I.after(null));
        throwing(t, "Rotation.advanced", npe, () -> I.advanced(null, 0, 1));
        throwing(t, "NativeAxes.toNative(Vector3)", npe, () -> NativeAxes.toNative((Vector3) null));
        throwing(t, "NativeAxes.toAstro(Vector3)", npe, () -> NativeAxes.toAstro((Vector3) null));
        throwing(t, "NativeAxes.toNative(Rotation)", npe, () -> NativeAxes.toNative((Rotation) null));
        throwing(t, "NativeAxes.toAstro(Rotation)", npe, () -> NativeAxes.toAstro((Rotation) null));
        throwing(t, "BodyTree.of", npe, () -> BodyTree.of(null));
        throwing(t, "catalog tree parentOf", npe, () -> TREE.parentOf(null));
        throwing(t, "catalog tree stateInParent", npe, () -> TREE.stateInParent(null, 0));
        throwing(t, "convert tree", npe, () -> BodyFrames.convert(null, at(BodyCatalog.EARTH, 0, X, Z), BodyCatalog.SUN));
        throwing(t, "convert state", npe, () -> BodyFrames.convert(TREE, null, BodyCatalog.SUN));
        throwing(t, "convert toBody", npe, () -> BodyFrames.convert(TREE, at(BodyCatalog.EARTH, 0, X, Z), null));
        throwing(t, "BodyFixedFrame body", npe, () -> new BodyFixedFrame(null, Z, X, 1, 0));
        throwing(t, "BodyFixedFrame spinAxis", npe, () -> new BodyFixedFrame(B, null, X, 1, 0));
        throwing(t, "BodyFixedFrame referenceDirection", npe, () -> new BodyFixedFrame(B, Z, null, 1, 0));
        throwing(t, "BodyFixedFrame.toFixed", npe, () -> FIXED.toFixed(null));
        throwing(t, "BodyFixedFrame.toInertial", npe, () -> FIXED.toInertial(null, 0));
        throwing(t, "ShipFrame craft", npe, () -> new ShipFrame(null, I, O, O));
        throwing(t, "ShipFrame attitude", npe, () -> new ShipFrame(STATE, null, O, O));
        throwing(t, "ShipFrame angularVelocity", npe, () -> new ShipFrame(STATE, I, null, O));
        throwing(t, "ShipFrame referencePoint", npe, () -> new ShipFrame(STATE, I, O, null));
        throwing(t, "ShipFrame.toAstro", npe, () -> SHIP.toAstro(null));
        throwing(t, "ShipFrame.toShip", npe, () -> SHIP.toShip(null));
        throwing(t, "ShipFrame.withReferencePoint", npe, () -> SHIP.withReferencePoint(null));
        throwing(t, "RegionFrame anchor", npe, () -> new RegionFrame(null, STATE));
        throwing(t, "RegionFrame origin", npe, () -> new RegionFrame(O, null));
        throwing(t, "RegionFrame.toNative(state)", npe, () -> REGION.toNative((AstroState) null));
        throwing(t, "RegionFrame.toAstro", npe, () -> REGION.toAstro(null));
        throwing(t, "RegionFrame.toRegion target", npe, () -> REGION.toRegion(null, NS));
        throwing(t, "RegionFrame.toRegion state", npe, () -> REGION.toRegion(REGION, null));
        throwing(t, "RegionFrame.toNative ship", npe, () -> REGION.toNative(null, SP));
        throwing(t, "RegionFrame.toNative point", npe, () -> REGION.toNative(SHIP, null));
        throwing(t, "RegionFrame.toShip ship", npe, () -> REGION.toShip(null, NS));
        throwing(t, "RegionFrame.toShip state", npe, () -> REGION.toShip(SHIP, null));
        return t;
    }

    /** For each non-finite value in each component of a vector, the call must throw IllegalArgumentException. */
    private static void vectorSlot(List<DynamicTest> out, String name, Function<Vector3, Object> call) {
        for (double bad : NON_FINITE) {
            Vector3[] vs = {v(bad, 0.5, 0.25), v(0.5, bad, 0.25), v(0.5, 0.25, bad)};
            for (int i = 0; i < 3; i++) {
                Vector3 arg = vs[i];
                throwing(out, name + " " + "xyz".charAt(i) + "=" + bad, IllegalArgumentException.class,
                        () -> call.apply(arg));
            }
        }
    }

    @TestFactory
    List<DynamicTest> nonFiniteInputs() {
        List<DynamicTest> t = new ArrayList<>();
        vectorSlot(t, "AstroState position", a -> new AstroState(B, 0, new StateVector(a, O)));
        vectorSlot(t, "AstroState velocity", a -> new AstroState(B, 0, new StateVector(O, a)));
        vectorSlot(t, "FixedState position", a -> new FixedState(a, O));
        vectorSlot(t, "FixedState velocity", a -> new FixedState(O, a));
        vectorSlot(t, "NativeState position", a -> new NativeState(a, O));
        vectorSlot(t, "NativeState velocity", a -> new NativeState(O, a));
        vectorSlot(t, "ShipState position", a -> new ShipState(a, O));
        vectorSlot(t, "ShipState velocity", a -> new ShipState(O, a));
        vectorSlot(t, "Rotation.apply", a -> I.apply(a));
        vectorSlot(t, "Rotation.advanced", a -> I.advanced(a, 0, 1));
        vectorSlot(t, "Rotation.advanced zero interval", a -> I.advanced(a, 5, 5));
        vectorSlot(t, "NativeAxes.toNative", a -> NativeAxes.toNative(a));
        vectorSlot(t, "NativeAxes.toAstro", a -> NativeAxes.toAstro(a));
        vectorSlot(t, "BodyFixedFrame spinAxis", a -> new BodyFixedFrame(B, a, X, 1, 0));
        vectorSlot(t, "BodyFixedFrame referenceDirection", a -> new BodyFixedFrame(B, Z, a, 1, 0));
        vectorSlot(t, "ShipFrame angularVelocity", a -> new ShipFrame(STATE, I, a, O));
        vectorSlot(t, "ShipFrame referencePoint", a -> new ShipFrame(STATE, I, O, a));
        vectorSlot(t, "ShipFrame.withReferencePoint", a -> SHIP.withReferencePoint(a));
        vectorSlot(t, "RegionFrame anchor", a -> new RegionFrame(a, STATE));
        for (double bad : NON_FINITE) {
            Class<IllegalArgumentException> iae = IllegalArgumentException.class;
            throwing(t, "Rotation w=" + bad, iae, () -> new Rotation(bad, 0, 0, 0));
            throwing(t, "Rotation x=" + bad, iae, () -> new Rotation(1, bad, 0, 0));
            throwing(t, "Rotation y=" + bad, iae, () -> new Rotation(1, 0, bad, 0));
            throwing(t, "Rotation z=" + bad, iae, () -> new Rotation(1, 0, 0, bad));
            throwing(t, "BodyFixedFrame rate=" + bad, iae, () -> new BodyFixedFrame(B, Z, X, bad, 0));
            throwing(t, "BodyFixedFrame angle=" + bad, iae, () -> new BodyFixedFrame(B, Z, X, 1, bad));
            throwing(t, "plusSeconds seconds=" + bad, iae, () -> UniverseTime.plusSeconds(0, bad));
        }
        return t;
    }

    @TestFactory
    List<DynamicTest> rotationConstructor() {
        List<DynamicTest> t = new ArrayList<>();
        Gen g = new Gen(0xC0360L);
        for (int c = 0; c < 200; c++) {
            double[] u = g.unitQuaternion();
            for (double s : new double[] {1 - 0.99e-6, 1 + 0.99e-6}) {
                t.add(dynamicTest("norm " + s + " accepted #" + c,
                        () -> assertDoesNotThrow(() -> new Rotation(u[0] * s, u[1] * s, u[2] * s, u[3] * s))));
            }
            for (double s : new double[] {1 - 1.01e-6, 1 + 1.01e-6}) {
                throwing(t, "norm " + s + " rejected #" + c, IllegalArgumentException.class,
                        () -> new Rotation(u[0] * s, u[1] * s, u[2] * s, u[3] * s));
            }
        }
        throwing(t, "zero quaternion", IllegalArgumentException.class, () -> new Rotation(0, 0, 0, 0));
        throwing(t, "huge quaternion", IllegalArgumentException.class, () -> new Rotation(MAX, MAX, MAX, MAX));
        throwing(t, "tiny quaternion", IllegalArgumentException.class, () -> new Rotation(Double.MIN_VALUE, 0, 0, 0));
        throwing(t, "norm 2", IllegalArgumentException.class, () -> new Rotation(1, 1, 1, 1));
        return t;
    }

    /** R3: the stored components are the normalised quaternion, each within 1e-15, sign included. */
    @Test
    void rotationStoresTheNormalisedQuaternion() {
        Gen g = new Gen(0xC0361L);
        for (int c = 0; c < 20_000; c++) {
            double[] u = g.unitQuaternion();
            double s = 1 + g.uniform(-0.99e-6, 0.99e-6);
            double[] in = {u[0] * s, u[1] * s, u[2] * s, u[3] * s};
            Rotation q = new Rotation(in[0], in[1], in[2], in[3]);
            double[] out = {q.w(), q.x(), q.y(), q.z()};
            java.math.BigDecimal n = Exact.Q.of(in[0], in[1], in[2], in[3]).norm2().sqrt(Exact.MC);
            for (int i = 0; i < 4; i++) {
                double error = Exact.d(out[i]).subtract(Exact.div(Exact.d(in[i]), n)).abs().doubleValue();
                if (!(error <= 1e-15)) {
                    fail("Rotation" + java.util.Arrays.toString(in) + " stored " + q + ": component " + i
                            + " off by " + error + ", tolerance 1e-15");
                }
            }
        }
    }

    @Test
    void identityAndSigns() {
        assertEquals(1.0, I.w());
        assertEquals(0.0, I.x());
        assertEquals(0.0, I.y());
        assertEquals(0.0, I.z());
        assertEquals(-1.0, new Rotation(-1, 0, 0, 0).w(), 1e-15);
        assertEquals(-1.0, new Rotation(0, 0, -1, 0).y(), 1e-15);
    }

    @Test
    void advancedOverflowingDifference() {
        long[][] cases = {{-1, Long.MAX_VALUE}, {Long.MIN_VALUE, 0}, {Long.MAX_VALUE, -2}, {1, Long.MIN_VALUE}};
        for (long[] c : cases) {
            assertThrows(ArithmeticException.class, () -> I.advanced(Z, c[0], c[1]), "from " + c[0] + " to " + c[1]);
        }
    }

    @TestFactory
    List<DynamicTest> bodyFixedConstructor() {
        List<DynamicTest> t = new ArrayList<>();
        Gen g = new Gen(0xC0362L);
        Class<IllegalArgumentException> iae = IllegalArgumentException.class;
        for (int c = 0; c < 150; c++) {
            Vector3 k = g.unit();
            Vector3 other;
            do {
                other = g.unit();
            } while (k.cross(other).norm() < 0.1);
            Vector3 raw = k.cross(other);
            Vector3 ref = raw.scale(1 / raw.norm());
            for (double sign : new double[] {-1, 1}) {
                Vector3 kIn = k.scale(1 + sign * 0.99e-6);
                Vector3 kOut = k.scale(1 + sign * 1.01e-6);
                Vector3 refIn = ref.scale(1 + sign * 0.99e-6);
                Vector3 refOut = ref.scale(1 + sign * 1.01e-6);
                Vector3 tiltIn = ref.plus(k.scale(sign * 0.99e-6));
                Vector3 tiltOut = ref.plus(k.scale(sign * 1.01e-6));
                String id = " sign " + sign + " #" + c;
                t.add(dynamicTest("axis norm inside" + id,
                        () -> assertDoesNotThrow(() -> new BodyFixedFrame(B, kIn, ref, 1, 0))));
                t.add(dynamicTest("reference norm inside" + id,
                        () -> assertDoesNotThrow(() -> new BodyFixedFrame(B, k, refIn, 1, 0))));
                t.add(dynamicTest("dot inside" + id,
                        () -> assertDoesNotThrow(() -> new BodyFixedFrame(B, k, tiltIn, 1, 0))));
                throwing(t, "axis norm outside" + id, iae, () -> new BodyFixedFrame(B, kOut, ref, 1, 0));
                throwing(t, "reference norm outside" + id, iae, () -> new BodyFixedFrame(B, k, refOut, 1, 0));
                throwing(t, "dot outside" + id, iae, () -> new BodyFixedFrame(B, k, tiltOut, 1, 0));
            }
        }
        throwing(t, "zero axis", iae, () -> new BodyFixedFrame(B, O, X, 1, 0));
        throwing(t, "zero reference", iae, () -> new BodyFixedFrame(B, Z, O, 1, 0));
        throwing(t, "parallel", iae, () -> new BodyFixedFrame(B, Z, Z, 1, 0));
        throwing(t, "antiparallel", iae, () -> new BodyFixedFrame(B, Z, v(0, 0, -1), 1, 0));
        t.add(dynamicTest("zero rate", () -> assertDoesNotThrow(() -> new BodyFixedFrame(B, Z, X, 0, 0))));
        t.add(dynamicTest("negative rate", () -> assertDoesNotThrow(() -> new BodyFixedFrame(B, Z, X, -3, -2))));
        return t;
    }

    @TestFactory
    List<DynamicTest> mismatches() {
        List<DynamicTest> t = new ArrayList<>();
        Class<IllegalArgumentException> iae = IllegalArgumentException.class;
        AstroState otherBody = at("test:other", 7, X, Z);
        AstroState later = at(B, 8, X, Z);
        AstroState earlier = at(B, 6, X, Z);
        AstroState negated = at(B, -7, X, Z);
        List<AstroState> wrong = List.of(otherBody, later, earlier, negated, at("test:other", 8, X, Z));
        for (AstroState w : wrong) {
            String id = " [" + w.body() + " t=" + w.t() + "]";
            throwing(t, "ShipFrame.toShip" + id, iae, () -> SHIP.toShip(w));
            throwing(t, "RegionFrame.toNative(state)" + id, iae, () -> REGION.toNative(w));
            throwing(t, "RegionFrame.toNative(ship)" + id, iae, () -> REGION.toNative(new ShipFrame(w, I, Z, O), SP));
            throwing(t, "RegionFrame.toShip(ship)" + id, iae, () -> REGION.toShip(new ShipFrame(w, I, Z, O), NS));
            throwing(t, "RegionFrame.toRegion" + id, iae, () -> REGION.toRegion(new RegionFrame(X, w), NS));
        }
        throwing(t, "BodyFixedFrame.toFixed other body", iae, () -> FIXED.toFixed(otherBody));
        t.add(dynamicTest("BodyFixedFrame.toFixed accepts any t", () -> assertDoesNotThrow(() -> FIXED.toFixed(later))));
        return t;
    }

    private static void overflow(List<DynamicTest> out, String name, Supplier<Object> call) {
        out.add(dynamicTest(name, () -> assertThrows(ArithmeticException.class, call::get, name)));
    }

    /** R8: a result component that is not finite gives ArithmeticException. Each exact result here is beyond MAX. */
    @TestFactory
    List<DynamicTest> nonFiniteResults() {
        List<DynamicTest> t = new ArrayList<>();
        Vector3 big = v(MAX, 0, 0);
        Vector3 neg = v(-MAX, 0, 0);
        double h = Math.sqrt(0.5);
        Rotation eighth = new Rotation(Math.cos(Math.PI / 8), 0, 0, Math.sin(Math.PI / 8));
        overflow(t, "Rotation.apply", () -> eighth.apply(v(MAX, MAX, 0)));

        BodyTree two = new BodyTree() {
            @Override
            public String parentOf(String body) {
                return body.equals("root") ? null : "root";
            }

            @Override
            public StateVector stateInParent(String body, long time) {
                return body.equals("pos") ? new StateVector(big, O) : new StateVector(O, big);
            }
        };
        overflow(t, "convert up, position", () -> BodyFrames.convert(two, at("pos", 0, big, O), "root"));
        overflow(t, "convert up, velocity", () -> BodyFrames.convert(two, at("vel", 0, O, big), "root"));
        overflow(t, "convert down, position", () -> BodyFrames.convert(two, at("root", 0, neg, O), "pos"));
        overflow(t, "convert down, velocity", () -> BodyFrames.convert(two, at("root", 0, O, neg), "vel"));

        BodyFixedFrame diag = new BodyFixedFrame(B, Z, v(h, h, 0), 0, 0);
        overflow(t, "toFixed position", () -> diag.toFixed(at(B, 0, v(MAX, MAX, 0), O)));
        overflow(t, "toFixed velocity", () -> diag.toFixed(at(B, 0, O, v(MAX, MAX, 0))));
        overflow(t, "toFixed spin term", () -> new BodyFixedFrame(B, Z, X, 10, 0).toFixed(at(B, 0, v(MAX / 2, 0, 0), O)));
        overflow(t, "toInertial position", () -> diag.toInertial(new FixedState(v(MAX, -MAX, 0), O), 0));
        overflow(t, "toInertial velocity", () -> diag.toInertial(new FixedState(O, v(MAX, -MAX, 0)), 0));
        overflow(t, "toInertial spin term",
                () -> new BodyFixedFrame(B, Z, X, 10, 0).toInertial(new FixedState(v(MAX / 2, 0, 0), O), 0));

        overflow(t, "ShipFrame.toAstro position",
                () -> new ShipFrame(at(B, 7, big, O), I, O, O).toAstro(new ShipState(big, O)));
        overflow(t, "ShipFrame.toAstro velocity",
                () -> new ShipFrame(at(B, 7, O, big), I, O, O).toAstro(new ShipState(O, big)));
        overflow(t, "ShipFrame.toAstro angular term",
                () -> new ShipFrame(at(B, 7, O, O), I, v(0, 0, 10), O).toAstro(new ShipState(v(MAX / 2, 0, 0), O)));
        overflow(t, "withReferencePoint position",
                () -> new ShipFrame(at(B, 7, big, O), I, O, O).withReferencePoint(big));
        overflow(t, "withReferencePoint velocity",
                () -> new ShipFrame(at(B, 7, O, O), I, v(0, 0, 10), O).withReferencePoint(v(MAX / 2, 0, 0)));
        overflow(t, "ShipFrame.toShip position",
                () -> new ShipFrame(at(B, 7, neg, O), I, O, O).toShip(at(B, 7, big, O)));
        overflow(t, "ShipFrame.toShip velocity",
                () -> new ShipFrame(at(B, 7, O, neg), I, O, O).toShip(at(B, 7, O, big)));

        overflow(t, "RegionFrame.toNative position", () -> new RegionFrame(O, at(B, 7, neg, O)).toNative(at(B, 7, big, O)));
        overflow(t, "RegionFrame.toNative velocity", () -> new RegionFrame(O, at(B, 7, O, neg)).toNative(at(B, 7, O, big)));
        overflow(t, "RegionFrame.toAstro position",
                () -> new RegionFrame(neg, at(B, 7, O, O)).toAstro(new NativeState(big, O)));
        overflow(t, "RegionFrame.toAstro velocity",
                () -> new RegionFrame(O, at(B, 7, O, big)).toAstro(new NativeState(O, big)));
        overflow(t, "RegionFrame.toRegion position",
                () -> new RegionFrame(O, at(B, 7, O, O)).toRegion(new RegionFrame(big, at(B, 7, O, O)), new NativeState(big, O)));
        overflow(t, "RegionFrame.toRegion velocity",
                () -> new RegionFrame(O, at(B, 7, O, big)).toRegion(new RegionFrame(O, at(B, 7, O, neg)), new NativeState(O, O)));
        overflow(t, "RegionFrame.toNative(ship) position",
                () -> new RegionFrame(O, at(B, 7, neg, O)).toNative(new ShipFrame(at(B, 7, big, O), I, O, O), new ShipState(O, O)));
        overflow(t, "RegionFrame.toNative(ship) velocity",
                () -> new RegionFrame(O, at(B, 7, O, neg)).toNative(new ShipFrame(at(B, 7, O, big), I, O, O), new ShipState(O, O)));
        overflow(t, "RegionFrame.toShip(ship) position",
                () -> new RegionFrame(neg, at(B, 7, O, O)).toShip(new ShipFrame(at(B, 7, O, O), I, O, O), new NativeState(big, O)));
        overflow(t, "RegionFrame.toShip(ship) velocity",
                () -> new RegionFrame(O, at(B, 7, O, big)).toShip(new ShipFrame(at(B, 7, O, neg), I, O, O), new NativeState(O, O)));
        return t;
    }

    private static double wild(Gen g) {
        return switch (g.rnd.nextInt(8)) {
            case 0 -> 0.0;
            case 1 -> -0.0;
            case 2 -> Double.MIN_VALUE * (g.rnd.nextBoolean() ? 1 : -1);
            case 3 -> g.rnd.nextBoolean() ? MAX : -MAX;
            case 4 -> g.uniform(-10, 10);
            default -> (g.rnd.nextBoolean() ? 1 : -1) * g.logUniform(-307, 308);
        };
    }

    private static Vector3 wildVector(Gen g) {
        return v(wild(g), wild(g), wild(g));
    }

    /**
     * R8 outside the supported range: whatever finite inputs are given, a call either returns finite
     * numbers or throws. Result records are inspected component by component.
     */
    @Test
    void noOperationReturnsANonFiniteNumber() {
        Gen g = new Gen(0xC0363L);
        List<String> failures = new ArrayList<>();
        int returned = 0;
        for (int c = 0; c < 200_000 && failures.size() < 5; c++) {
            AstroState a = at(B, 7, wildVector(g), wildVector(g));
            AstroState b = at(B, 7, wildVector(g), wildVector(g));
            Rotation q = g.rotation();
            Vector3 p = wildVector(g);
            Vector3 w = wildVector(g);
            Vector3 u = wildVector(g);
            ShipFrame ship = new ShipFrame(a, q, w, p);
            RegionFrame region = new RegionFrame(wildVector(g), b);
            double rate = wild(g);
            double angle = wild(g);
            long t = g.rnd.nextLong() >> g.rnd.nextInt(64);
            BodyFixedFrame fixed = new BodyFixedFrame(B, Z, X, rate, angle);
            List<Supplier<Object>> calls = List.of(
                    () -> q.apply(u),
                    () -> q.advanced(w, 7, t),
                    () -> fixed.toFixed(at(B, t, p, u)),
                    () -> fixed.toInertial(new FixedState(p, u), t),
                    () -> ship.toAstro(new ShipState(u, w)),
                    () -> ship.toShip(b),
                    () -> ship.withReferencePoint(u),
                    () -> region.toNative(a),
                    () -> region.toAstro(new NativeState(p, u)),
                    () -> region.toRegion(new RegionFrame(u, a), new NativeState(p, w)),
                    () -> region.toNative(ship, new ShipState(u, w)),
                    () -> region.toShip(ship, new NativeState(u, w)));
            for (int i = 0; i < calls.size(); i++) {
                String where = "call " + i + " case " + c + " ship=" + ship + " region=" + region + " b=" + b
                        + " u=" + u + " rate=" + rate + " angle=" + angle + " t=" + t;
                try {
                    Object result = calls.get(i).get();
                    returned++;
                    if (!finite(result)) {
                        failures.add("non-finite result " + result + " from " + where);
                    }
                } catch (ArithmeticException expected) {
                    // the specified outcome when a result is not finite
                } catch (IllegalArgumentException tolerated) {
                    // far outside the supported range an intermediate value may overflow; R8 only
                    // forbids returning it
                } catch (RuntimeException e) {
                    failures.add(e + " from " + where);
                }
            }
        }
        if (!failures.isEmpty()) {
            fail(String.join("\n", failures));
        }
        if (returned < 100_000) {
            fail("only " + returned + " calls returned a value; the sweep is not exercising results");
        }
    }

    private static boolean finite(Object o) {
        return switch (o) {
            case Vector3 x -> x.isFinite();
            case Rotation r -> Double.isFinite(r.w()) && Double.isFinite(r.x()) && Double.isFinite(r.y())
                    && Double.isFinite(r.z());
            case StateVector s -> s.position().isFinite() && s.velocity().isFinite();
            case AstroState s -> finite(s.state());
            case FixedState s -> s.position().isFinite() && s.velocity().isFinite();
            case NativeState s -> s.position().isFinite() && s.velocity().isFinite();
            case ShipState s -> s.position().isFinite() && s.velocity().isFinite();
            case ShipFrame s -> finite(s.craft()) && finite(s.attitude()) && s.angularVelocity().isFinite()
                    && s.referencePoint().isFinite();
            default -> throw new IllegalStateException("unexpected result type " + o.getClass());
        };
    }
}
