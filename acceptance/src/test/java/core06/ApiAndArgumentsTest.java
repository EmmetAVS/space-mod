package core06;

import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;
import spacemod.flight.Burn;
import spacemod.flight.FlightFailure;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Acceptance criterion 6: R1's public API, and every row of its exception table. */
class ApiAndArgumentsTest {
    private static final double[] NOT_FINITE = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
    private final List<DynamicTest> out = new ArrayList<>();

    private void iae(String id, Executable e) {
        out.add(DynamicTest.dynamicTest("IllegalArgumentException: " + id, () -> assertThrows(IllegalArgumentException.class, e)));
    }

    private void npe(String id, Executable e) {
        out.add(DynamicTest.dynamicTest("NullPointerException: " + id, () -> assertThrows(NullPointerException.class, e)));
    }

    private void accepted(String id, Executable e) {
        out.add(DynamicTest.dynamicTest("accepted: " + id, () -> assertDoesNotThrow(e)));
    }

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static final Propulsion P = new Propulsion(1000, 1000, 3000);
    private static final FlightState A = new FlightState(100, new StateVector(v(7e6, 0, 0), v(0, 7546, 0)), 10);

    private static Burn b(long start, long end) {
        return new Burn(start, end, 1, v(1, 0, 0), v(0, 0, 0));
    }

    @TestFactory
    Stream<DynamicTest> propulsion() {
        out.clear();
        List<Double> bad = new ArrayList<>(List.of(0.0, -0.0, -1.0, -Double.MIN_VALUE));
        for (double x : NOT_FINITE) {
            bad.add(x);
        }
        for (double x : bad) {
            iae("dryMass " + x, () -> new Propulsion(x, 1, 1));
            iae("maxThrust " + x, () -> new Propulsion(1, x, 1));
            iae("exhaustVelocity " + x, () -> new Propulsion(1, 1, x));
        }
        accepted("smallest components", () -> new Propulsion(Double.MIN_VALUE, Double.MIN_VALUE, Double.MIN_VALUE));
        accepted("largest components", () -> new Propulsion(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE));
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> flightState() {
        out.clear();
        StateVector s = A.state();
        iae("time -1", () -> new FlightState(-1, s, 1));
        iae("time Long.MIN_VALUE", () -> new FlightState(Long.MIN_VALUE, s, 1));
        for (double x : NOT_FINITE) {
            iae("position x " + x, () -> new FlightState(0, new StateVector(v(x, 0, 0), v(0, 0, 0)), 1));
            iae("position y " + x, () -> new FlightState(0, new StateVector(v(0, x, 0), v(0, 0, 0)), 1));
            iae("position z " + x, () -> new FlightState(0, new StateVector(v(0, 0, x), v(0, 0, 0)), 1));
            iae("velocity x " + x, () -> new FlightState(0, new StateVector(v(1, 0, 0), v(x, 0, 0)), 1));
            iae("velocity y " + x, () -> new FlightState(0, new StateVector(v(1, 0, 0), v(0, x, 0)), 1));
            iae("velocity z " + x, () -> new FlightState(0, new StateVector(v(1, 0, 0), v(0, 0, x)), 1));
            iae("propellant " + x, () -> new FlightState(0, s, x));
        }
        iae("propellant -1", () -> new FlightState(0, s, -1));
        iae("propellant -MIN_VALUE", () -> new FlightState(0, s, -Double.MIN_VALUE));
        npe("state", () -> new FlightState(0, null, 1));
        accepted("zero everything", () -> new FlightState(0, new StateVector(v(0, 0, 0), v(0, 0, 0)), 0));
        accepted("largest values", () -> new FlightState(Long.MAX_VALUE, new StateVector(v(Double.MAX_VALUE, 0, 0), v(0, -Double.MAX_VALUE, 0)), Double.MAX_VALUE));
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> burns() {
        out.clear();
        Vector3 d = v(1, 0, 0);
        Vector3 w = v(0, 0, 0);
        iae("start == end", () -> new Burn(5, 5, 1, d, w));
        iae("start > end", () -> new Burn(6, 5, 1, d, w));
        for (double q : new double[] {0.0, -0.0, -0.5, Math.nextUp(1.0), 2, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            iae("throttle " + q, () -> new Burn(0, 1, q, d, w));
        }
        for (double x : NOT_FINITE) {
            iae("direction x " + x, () -> new Burn(0, 1, 1, v(x, 0, 0), w));
            iae("direction y " + x, () -> new Burn(0, 1, 1, v(1, x, 0), w));
            iae("direction z " + x, () -> new Burn(0, 1, 1, v(1, 0, x), w));
            iae("angularVelocity x " + x, () -> new Burn(0, 1, 1, d, v(x, 0, 0)));
            iae("angularVelocity y " + x, () -> new Burn(0, 1, 1, d, v(0, x, 0)));
            iae("angularVelocity z " + x, () -> new Burn(0, 1, 1, d, v(0, 0, x)));
        }
        iae("direction zero", () -> new Burn(0, 1, 1, v(0, 0, 0), w));
        iae("direction length 1 + 2e-9", () -> new Burn(0, 1, 1, v(1 + 2e-9, 0, 0), w));
        iae("direction length 1 - 2e-9", () -> new Burn(0, 1, 1, v(0, 1 - 2e-9, 0), w));
        iae("direction (1, 1, 1)", () -> new Burn(0, 1, 1, v(1, 1, 1), w));
        npe("direction", () -> new Burn(0, 1, 1, null, w));
        npe("angularVelocity", () -> new Burn(0, 1, 1, d, null));
        accepted("direction length 1 + 5e-10", () -> new Burn(0, 1, 1, v(1 + 5e-10, 0, 0), w));
        accepted("direction length 1 - 5e-10", () -> new Burn(0, 1, 1, v(0, 0, 1 - 5e-10), w));
        accepted("smallest throttle", () -> new Burn(0, 1, Double.MIN_VALUE, d, w));
        accepted("open-ended", () -> new Burn(0, Long.MAX_VALUE, 1, d, w));
        accepted("any finite turn rate", () -> new Burn(0, 1, 1, d, v(Double.MAX_VALUE, -Double.MAX_VALUE, 0)));
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> flightPath() {
        out.clear();
        for (double x : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1, -Double.MIN_VALUE}) {
            iae("mu " + x, () -> new FlightPath(x, P, A, List.of()));
        }
        FlightState centre = new FlightState(100, new StateVector(v(0, 0, 0), v(1, 0, 0)), 10);
        FlightState negativeZeroCentre = new FlightState(100, new StateVector(v(-0.0, 0, -0.0), v(1, 0, 0)), 10);
        iae("mu > 0 at the centre", () -> new FlightPath(EARTH, P, centre, List.of()));
        iae("mu > 0 at the centre, signed zeros", () -> new FlightPath(EARTH, P, negativeZeroCentre, List.of()));
        iae("burn before the anchor", () -> new FlightPath(EARTH, P, A, List.of(b(99, 200))));
        iae("burn entirely before the anchor", () -> new FlightPath(EARTH, P, A, List.of(b(10, 20))));
        iae("burns out of order", () -> new FlightPath(EARTH, P, A, List.of(b(300, 400), b(100, 200))));
        iae("burns overlapping", () -> new FlightPath(EARTH, P, A, List.of(b(100, 201), b(200, 300))));
        iae("burns identical", () -> new FlightPath(EARTH, P, A, List.of(b(100, 200), b(100, 200))));
        iae("burn after an open-ended burn", () -> new FlightPath(EARTH, P, A, List.of(b(100, Long.MAX_VALUE), b(500, 600))));
        iae("third burn overlapping", () -> new FlightPath(EARTH, P, A, List.of(b(100, 200), b(300, 400), b(399, 500))));
        npe("propulsion", () -> new FlightPath(EARTH, null, A, List.of()));
        npe("anchor", () -> new FlightPath(EARTH, P, null, List.of()));
        npe("burns", () -> new FlightPath(EARTH, P, A, null));
        npe("null element", () -> new FlightPath(EARTH, P, A, Arrays.asList((Burn) null)));
        npe("null element after a burn", () -> new FlightPath(EARTH, P, A, Arrays.asList(b(100, 200), null)));
        accepted("no gravity", () -> new FlightPath(0, P, A, List.of()));
        accepted("no gravity, at the origin", () -> new FlightPath(0, P, centre, List.of()));
        accepted("empty burn list", () -> new FlightPath(EARTH, P, A, List.of()));
        accepted("burn at the anchor time", () -> new FlightPath(EARTH, P, A, List.of(b(100, 200))));
        accepted("touching burns", () -> new FlightPath(EARTH, P, A, List.of(b(100, 200), b(200, 300))));
        accepted("open-ended last burn", () -> new FlightPath(EARTH, P, A, List.of(b(100, 200), b(300, Long.MAX_VALUE))));
        FlightPath path = new FlightPath(EARTH, P, A, List.of());
        iae("at(anchor - 1)", () -> path.at(99));
        iae("at(-1)", () -> path.at(-1));
        iae("at(Long.MIN_VALUE)", () -> path.at(Long.MIN_VALUE));
        return out.stream();
    }

    @Test
    void theBurnListIsCopied() {
        C.Spec s = spec(0, 1000, 30_000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 500, burn(0, 10 * S, 1, a(1, 0, 0), NONE));
        List<Burn> mine = new ArrayList<>(List.of(s.burns().get(0).build()));
        FlightPath path = new FlightPath(0, s.propulsion(), s.anchor(), mine);
        mine.clear();
        mine.add(new Burn(0, 10 * S, 1, v(0, 1, 0), v(0, 0, 0)));
        FlightResult.Success got = C.ok(path, 5 * S);
        C.assertSameState(C.ok(s.path(), 5 * S).state(), got.state(), "R1: changing the caller's list");
    }

    @Test
    void directionIsUsedNormalised() {
        // At a delta-v of about 46 km/s, using the length 1 + 9e-10 as it stands is off by 4e-5 m/s.
        for (double length : new double[] {1 + 9e-10, 1 - 9e-10}) {
            C.Spec s = spec(0, 1000, 200_000, 10_000, 0, a(0, 0, 0), a(0, 0, 0), 99_000,
                burn(0, Long.MAX_VALUE, 1, a(length, 0, 0), NONE));
            C.assertWithinR6(s, s.anchor(), C.ok(s.path(), 4940 * S).state(), "direction of length " + length);
        }
    }

    private static void assertRecord(Class<?> type, String expected) {
        assertTrue(type.isRecord() && Modifier.isPublic(type.getModifiers()), type + " must be a public record");
        String actual = Arrays.stream(type.getRecordComponents())
            .map((RecordComponent c) -> c.getType().getName() + " " + c.getName()).collect(Collectors.joining(", "));
        assertEquals(expected, actual, "components of " + type.getName());
    }

    @Test
    void publicApi() throws Exception {
        String vec = "spacemod.orbit.Vector3";
        assertRecord(Propulsion.class, "double dryMass, double maxThrust, double exhaustVelocity");
        assertRecord(FlightState.class, "long time, spacemod.orbit.StateVector state, double propellant");
        assertRecord(Burn.class, "long start, long end, double throttle, " + vec + " direction, " + vec + " angularVelocity");
        assertRecord(FlightResult.Success.class, "spacemod.flight.FlightState state, boolean thrusting, boolean accuracyGuaranteed");
        assertRecord(FlightResult.Failure.class, "spacemod.flight.FlightFailure reason, java.lang.String message");
        assertTrue(FlightResult.class.isInterface() && FlightResult.class.isSealed(), "FlightResult must be a sealed interface");
        assertTrue(FlightResult.class.isAssignableFrom(FlightResult.Success.class));
        assertTrue(FlightResult.class.isAssignableFrom(FlightResult.Failure.class));
        assertTrue(Modifier.isFinal(FlightPath.class.getModifiers()) && Modifier.isPublic(FlightPath.class.getModifiers()));
        FlightPath.class.getConstructor(double.class, Propulsion.class, FlightState.class, List.class);
        Method at = FlightPath.class.getMethod("at", long.class);
        assertEquals(FlightResult.class, at.getReturnType());
        assertEquals(OptionalLong.class, FlightPath.class.getMethod("propellantExhaustedAt").getReturnType());
        for (String name : List.of("COAST_FAILED", "WORK_LIMIT", "NUMERICAL_FAILURE")) {
            FlightFailure.valueOf(name);
        }
    }

    @Test
    void dependsOnlyOnTheJdkAndTheOrbitPackage() throws IOException {
        Set<String> referenced = new TreeSet<>();
        int classes = 0;
        Enumeration<URL> roots = FlightPath.class.getClassLoader().getResources("spacemod/flight");
        while (roots.hasMoreElements()) {
            URL root = roots.nextElement();
            if (root.getProtocol().equals("file")) {
                try (Stream<Path> files = Files.walk(Path.of(root.getPath()))) {
                    for (Path f : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                        try (InputStream in = Files.newInputStream(f)) {
                            classReferences(in, referenced);
                            classes++;
                        }
                    }
                }
            } else {
                URLConnection c = root.openConnection();
                JarFile jar = ((JarURLConnection) c).getJarFile();
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry e = entries.nextElement();
                    if (e.getName().startsWith("spacemod/flight/") && e.getName().endsWith(".class")) {
                        try (InputStream in = jar.getInputStream(e)) {
                            classReferences(in, referenced);
                            classes++;
                        }
                    }
                }
            }
        }
        assertTrue(classes >= 6, "found only " + classes + " classes in spacemod.flight");
        List<String> forbidden = referenced.stream()
            .map(n -> n.replaceAll("^\\[+L?", "").replaceAll(";$", ""))
            .filter(n -> n.contains("/"))
            .filter(n -> !n.startsWith("java/") && !n.startsWith("javax/") && !n.startsWith("jdk/")
                && !n.startsWith("spacemod/flight/") && !n.startsWith("spacemod/orbit/"))
            .toList();
        assertEquals(List.of(), forbidden, "R1: spacemod.flight may depend only on the JDK and spacemod.orbit");
    }

    /** Adds the names of all CONSTANT_Class entries of a class file. */
    private static void classReferences(InputStream raw, Set<String> out) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        in.readInt();
        in.readInt();
        int count = in.readUnsignedShort();
        String[] utf = new String[count];
        List<Integer> classIndexes = new ArrayList<>();
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf[i] = in.readUTF();
                case 7 -> classIndexes.add(in.readUnsignedShort());
                case 8, 16, 19, 20 -> in.skipNBytes(2);
                case 15 -> in.skipNBytes(3);
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipNBytes(4);
                case 5, 6 -> {
                    in.skipNBytes(8);
                    i++;
                }
                default -> throw new IOException("unknown constant pool tag " + tag);
            }
        }
        for (int index : classIndexes) {
            out.add(utf[index]);
        }
    }
}
