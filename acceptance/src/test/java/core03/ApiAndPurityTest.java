package core03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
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

/** The public API as listed in the task spec, R1 (purity, immutability, determinism) and exact values. */
class ApiAndPurityTest {
    private static void method(Class<?> owner, boolean isStatic, Class<?> returns, String name, Class<?>... args)
            throws NoSuchMethodException {
        Method m = owner.getMethod(name, args);
        assertTrue(Modifier.isPublic(owner.getModifiers()), owner + " is public");
        assertEquals(returns, m.getReturnType(), m.toString());
        assertEquals(isStatic, Modifier.isStatic(m.getModifiers()), m.toString());
    }

    private static void record(Class<?> type, Object... nameThenType) {
        assertTrue(type.isRecord(), type + " is a record");
        assertTrue(Modifier.isPublic(type.getModifiers()), type + " is public");
        RecordComponent[] components = type.getRecordComponents();
        List<Object> actual = new ArrayList<>();
        for (RecordComponent c : components) {
            actual.add(c.getName());
            actual.add(c.getType());
        }
        assertEquals(Arrays.asList(nameThenType), actual, type.getName());
    }

    @Test
    void signatures() throws Exception {
        Class<?> d = double.class;
        Class<?> l = long.class;
        method(UniverseTime.class, true, d, "secondsBetween", l, l);
        method(UniverseTime.class, true, l, "plusSeconds", l, d);

        record(AstroState.class, "body", String.class, "t", l, "state", StateVector.class);
        record(FixedState.class, "position", Vector3.class, "velocity", Vector3.class);
        record(NativeState.class, "position", Vector3.class, "velocity", Vector3.class);
        record(ShipState.class, "position", Vector3.class, "velocity", Vector3.class);
        record(Rotation.class, "w", d, "x", d, "y", d, "z", d);
        record(ShipFrame.class, "craft", AstroState.class, "attitude", Rotation.class,
                "angularVelocity", Vector3.class, "referencePoint", Vector3.class);
        record(RegionFrame.class, "anchor", Vector3.class, "origin", AstroState.class);

        Field identity = Rotation.class.getField("IDENTITY");
        assertEquals(Rotation.class, identity.getType());
        assertTrue(Modifier.isStatic(identity.getModifiers()) && Modifier.isFinal(identity.getModifiers()));
        method(Rotation.class, false, Vector3.class, "apply", Vector3.class);
        method(Rotation.class, false, Rotation.class, "inverse");
        method(Rotation.class, false, Rotation.class, "after", Rotation.class);
        method(Rotation.class, false, Rotation.class, "advanced", Vector3.class, l, l);

        method(NativeAxes.class, true, Vector3.class, "toNative", Vector3.class);
        method(NativeAxes.class, true, Vector3.class, "toAstro", Vector3.class);
        method(NativeAxes.class, true, Rotation.class, "toNative", Rotation.class);
        method(NativeAxes.class, true, Rotation.class, "toAstro", Rotation.class);

        assertTrue(BodyTree.class.isInterface());
        method(BodyTree.class, false, String.class, "parentOf", String.class);
        method(BodyTree.class, false, StateVector.class, "stateInParent", String.class, l);
        method(BodyTree.class, true, BodyTree.class, "of", BodyCatalog.class);

        method(BodyFrames.class, true, AstroState.class, "convert", BodyTree.class, AstroState.class, String.class);

        BodyFixedFrame.class.getConstructor(String.class, Vector3.class, Vector3.class, d, d);
        method(BodyFixedFrame.class, false, FixedState.class, "toFixed", AstroState.class);
        method(BodyFixedFrame.class, false, AstroState.class, "toInertial", FixedState.class, l);

        method(ShipFrame.class, false, AstroState.class, "toAstro", ShipState.class);
        method(ShipFrame.class, false, ShipState.class, "toShip", AstroState.class);
        method(ShipFrame.class, false, ShipFrame.class, "withReferencePoint", Vector3.class);

        method(RegionFrame.class, false, NativeState.class, "toNative", AstroState.class);
        method(RegionFrame.class, false, AstroState.class, "toAstro", NativeState.class);
        method(RegionFrame.class, false, NativeState.class, "toRegion", RegionFrame.class, NativeState.class);
        method(RegionFrame.class, false, NativeState.class, "toNative", ShipFrame.class, ShipState.class);
        method(RegionFrame.class, false, ShipState.class, "toShip", ShipFrame.class, NativeState.class);
    }

    @Test
    void finalClassesWithoutMutableFields() {
        for (Class<?> c : List.of(UniverseTime.class, NativeAxes.class, BodyFrames.class, BodyFixedFrame.class)) {
            assertTrue(Modifier.isFinal(c.getModifiers()), c + " is final");
        }
        for (Class<?> c : List.of(UniverseTime.class, NativeAxes.class, BodyFrames.class, BodyFixedFrame.class,
                AstroState.class, FixedState.class, NativeState.class, ShipState.class, Rotation.class,
                ShipFrame.class, RegionFrame.class)) {
            for (Field f : c.getDeclaredFields()) {
                if (!f.isSynthetic()) {
                    assertTrue(Modifier.isFinal(f.getModifiers()), "field must be final: " + f);
                }
            }
        }
    }

    private static void sameBits(Vector3 expected, Vector3 actual) {
        assertEquals(Double.doubleToRawLongBits(expected.x()), Double.doubleToRawLongBits(actual.x()));
        assertEquals(Double.doubleToRawLongBits(expected.y()), Double.doubleToRawLongBits(actual.y()));
        assertEquals(Double.doubleToRawLongBits(expected.z()), Double.doubleToRawLongBits(actual.z()));
    }

    /** R9: the four state records hold their constructor values bit for bit. */
    @Test
    void stateRecordsHoldTheirValues() {
        Gen g = new Gen(0xC0370L);
        for (int c = 0; c < 20_000; c++) {
            Vector3 r = c == 0 ? new Vector3(-0.0, Double.MIN_VALUE, -Double.MAX_VALUE) : g.pos();
            Vector3 v = c == 0 ? new Vector3(Double.MAX_VALUE, -0.0, -Double.MIN_NORMAL) : g.vel();
            long t = g.rnd.nextLong();
            AstroState a = Gen.astro(Gen.BODY, t, r, v);
            assertEquals(Gen.BODY, a.body());
            assertEquals(t, a.t());
            sameBits(r, a.state().position());
            sameBits(v, a.state().velocity());
            FixedState f = new FixedState(r, v);
            sameBits(r, f.position());
            sameBits(v, f.velocity());
            NativeState n = new NativeState(r, v);
            sameBits(r, n.position());
            sameBits(v, n.velocity());
            ShipState s = new ShipState(r, v);
            sameBits(r, s.position());
            sameBits(v, s.velocity());
        }
    }

    /** R4: M and M transposed are exact. Numerical equality, so the sign of a zero is not constrained. */
    @Test
    void nativeAxesVectorsAreExact() {
        Gen g = new Gen(0xC0371L);
        for (int c = 0; c < 100_000; c++) {
            Vector3 a = c == 0 ? new Vector3(Double.MAX_VALUE, Double.MIN_VALUE, -Double.MAX_VALUE) : g.pos();
            Vector3 n = NativeAxes.toNative(a);
            assertTrue(n.x() == a.x() && n.y() == a.z() && n.z() == -a.y(), () -> "toNative(" + a + ") = " + n);
            Vector3 b = NativeAxes.toAstro(a);
            assertTrue(b.x() == a.x() && b.y() == -a.z() && b.z() == a.y(), () -> "toAstro(" + a + ") = " + b);
        }
    }

    private static void mix(long[] digest, Vector3... vectors) {
        for (Vector3 v : vectors) {
            digest[0] = 31 * digest[0] + Double.doubleToRawLongBits(v.x());
            digest[0] = 31 * digest[0] + Double.doubleToRawLongBits(v.y());
            digest[0] = 31 * digest[0] + Double.doubleToRawLongBits(v.z());
        }
    }

    private static void mix(long[] digest, Rotation q) {
        mix(digest, new Vector3(q.w(), q.x(), q.y()), new Vector3(q.z(), 0, 0));
    }

    private record Inputs(Rotation q, Rotation p, Vector3 omega, long t, long t2, AstroState a, AstroState b,
                          ShipFrame ship, RegionFrame region, RegionFrame target, BodyFixedFrame fixed,
                          FixedState fs, ShipState sp, NativeState ns) {
        long run() {
            long[] h = {17};
            mix(h, q.apply(a.state().position()));
            mix(h, q.inverse());
            mix(h, q.after(p));
            mix(h, q.advanced(omega, t, t2));
            mix(h, NativeAxes.toNative(q));
            mix(h, NativeAxes.toAstro(q));
            FixedState f = fixed.toFixed(a);
            mix(h, f.position(), f.velocity());
            AstroState in = fixed.toInertial(fs, t);
            mix(h, in.state().position(), in.state().velocity());
            AstroState sa = ship.toAstro(sp);
            mix(h, sa.state().position(), sa.state().velocity());
            ShipState ss = ship.toShip(b);
            mix(h, ss.position(), ss.velocity());
            ShipFrame moved = ship.withReferencePoint(sp.position());
            mix(h, moved.craft().state().position(), moved.craft().state().velocity());
            NativeState n = region.toNative(b);
            mix(h, n.position(), n.velocity());
            AstroState ra = region.toAstro(ns);
            mix(h, ra.state().position(), ra.state().velocity());
            NativeState rr = region.toRegion(target, ns);
            mix(h, rr.position(), rr.velocity());
            NativeState sn = region.toNative(ship, sp);
            mix(h, sn.position(), sn.velocity());
            ShipState ns2 = region.toShip(ship, ns);
            mix(h, ns2.position(), ns2.velocity());
            h[0] = 31 * h[0] + Double.doubleToRawLongBits(UniverseTime.secondsBetween(t, t2));
            h[0] = 31 * h[0] + UniverseTime.plusSeconds(t, omega.x());
            return h[0];
        }
    }

    private static List<Inputs> inputs() {
        Gen g = new Gen(0xC0372L);
        List<Inputs> out = new ArrayList<>();
        for (int c = 0; c < 1500; c++) {
            long t = g.instant();
            AstroState a = Gen.astro(Gen.BODY, t, g.pos(), g.vel());
            AstroState b = Gen.astro(Gen.BODY, t, g.pos(), g.vel());
            Vector3 k = g.unit();
            Vector3 other;
            do {
                other = g.unit();
            } while (k.cross(other).norm() < 0.1);
            Vector3 ref = k.cross(other);
            out.add(new Inputs(g.rotation(), g.rotation(), g.omega(), t, g.instant(), a, b,
                    new ShipFrame(b, g.rotation(), g.omega(), g.pos()),
                    new RegionFrame(g.pos(), b), new RegionFrame(g.pos(), a),
                    new BodyFixedFrame(Gen.BODY, k, ref.scale(1 / ref.norm()), g.rate(), g.angle()),
                    new FixedState(g.pos(), g.vel()), new ShipState(g.pos(), g.vel()), new NativeState(g.pos(), g.vel())));
        }
        return out;
    }

    /** R1: bit-identical results when repeated, including after the JIT has compiled the code. */
    @Test
    void repeatedCallsAreBitIdentical() {
        List<Inputs> in = inputs();
        List<String> before = in.stream().map(Inputs::toString).limit(50).toList();
        long[] first = in.stream().mapToLong(Inputs::run).toArray();
        for (int pass = 0; pass < 60; pass++) {
            long[] again = in.stream().mapToLong(Inputs::run).toArray();
            for (int i = 0; i < first.length; i++) {
                assertEquals(first[i], again[i], "pass " + pass + ", inputs " + in.get(i));
            }
        }
        List<Inputs> fresh = inputs();
        for (int i = 0; i < before.size(); i++) {
            assertEquals(fresh.get(i).a(), in.get(i).a(), "arguments are unchanged");
            assertEquals(fresh.get(i).ship(), in.get(i).ship(), "arguments are unchanged");
            assertEquals(fresh.get(i).region(), in.get(i).region(), "arguments are unchanged");
        }
    }

    /** R1: the same shared values used from several threads give the single-threaded results. */
    @Test
    void sharedAcrossThreads() throws Exception {
        List<Inputs> in = inputs();
        long[] expected = in.stream().mapToLong(Inputs::run).toArray();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<long[]>> jobs = new ArrayList<>();
            for (int j = 0; j < 32; j++) {
                jobs.add(() -> in.stream().mapToLong(Inputs::run).toArray());
            }
            for (Future<long[]> f : pool.invokeAll(jobs)) {
                long[] got = f.get();
                for (int i = 0; i < expected.length; i++) {
                    assertEquals(expected[i], got[i], "inputs " + in.get(i));
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** R1 for convert: a pure function of its arguments and of what the tree returns. */
    @Test
    void convertIsRepeatable() {
        BodyTree tree = BodyTree.of(new BodyCatalog());
        Gen g = new Gen(0xC0373L);
        for (int c = 0; c < 2000; c++) {
            AstroState s = Gen.astro(BodyCatalog.MOON, (long) g.uniform(-2e12, 2e12), g.within(1e7), g.within(1e4));
            AstroState one = BodyFrames.convert(tree, s, BodyCatalog.SUN);
            AstroState two = BodyFrames.convert(tree, s, BodyCatalog.SUN);
            sameBits(one.state().position(), two.state().position());
            sameBits(one.state().velocity(), two.state().velocity());
        }
    }
}
