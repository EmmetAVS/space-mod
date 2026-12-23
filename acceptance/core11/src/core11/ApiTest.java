package core11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** R1: the public API and its dependencies. */
class ApiTest {
    private static void isStatic(Method m, Class<?> returns) {
        assertTrue(Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()), m.toString());
        assertEquals(returns, m.getReturnType(), m.toString());
    }

    @Test
    void signatures() throws ReflectiveOperationException {
        for (Class<?> c : new Class<?>[] {ExactPropagation.class, HopCoast.class}) {
            assertTrue(Modifier.isPublic(c.getModifiers()) && Modifier.isFinal(c.getModifiers()), c.toString());
        }
        isStatic(ExactPropagation.class.getMethod("propagate", StateVector.class, double.class, long.class),
            PropagationResult.class);
        isStatic(HopCoast.class.getMethod("reanchor", AstroState.class, double.class, long.class), CoastResult.class);
        isStatic(HopCoast.class.getMethod("stateAt", AstroState.class, double.class, long.class), CoastResult.class);
        var hop = HopCoast.class.getField("HOP_MICROS");
        assertTrue(Modifier.isPublic(hop.getModifiers()) && Modifier.isStatic(hop.getModifiers())
            && Modifier.isFinal(hop.getModifiers()));
        assertEquals(long.class, hop.getType());
        assertEquals(2_592_000_000_000L, hop.getLong(null));
        assertTrue(CoastResult.class.isSealed() && CoastResult.class.isInterface());
        assertEquals(java.util.Set.of(CoastResult.Success.class, CoastResult.Failure.class),
            java.util.Set.of(CoastResult.class.getPermittedSubclasses()));
        components(CoastResult.Success.class, "state:AstroState", "accuracyGuaranteed:boolean");
        components(CoastResult.Failure.class, "reason:FailureReason", "message:String");
    }

    private static void components(Class<?> record, String... expected) {
        assertTrue(record.isRecord(), record.toString());
        List<String> got = Stream.of(record.getRecordComponents())
            .map(c -> c.getName() + ":" + c.getType().getSimpleName()).toList();
        assertEquals(List.of(expected), got);
    }

    @Test
    void nullsThrow() {
        var anchor = new AstroState("spacemod:earth", 0, C.state(C.a(7e6, 0, 0), C.a(0, 7546, 0)));
        assertThrows(NullPointerException.class, () -> ExactPropagation.propagate(null, C.EARTH, 1));
        assertThrows(NullPointerException.class, () -> ExactPropagation.propagate(null, C.EARTH, 0));
        assertThrows(NullPointerException.class, () -> HopCoast.reanchor(null, C.EARTH, 1));
        assertThrows(NullPointerException.class, () -> HopCoast.stateAt(null, C.EARTH, 1));
        assertThrows(NullPointerException.class, () -> HopCoast.stateAt(null, C.EARTH, 0));
        assertTrue(HopCoast.stateAt(anchor, C.EARTH, 0) instanceof CoastResult.Success);
    }

    /** R1: only the JDK and core packages, so no game class. */
    @Test
    void motionClassesDependOnlyOnTheJdkAndCore() throws IOException, URISyntaxException {
        Path where = Path.of(ExactPropagation.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Pattern reference = Pattern.compile("(?<![A-Za-z0-9_$/])L?((?:[a-z][a-z0-9_]*/){1,}[A-Z][A-Za-z0-9_$]*)");
        List<String> bad = new ArrayList<>();
        int seen = 0;
        try (var jar = new java.util.jar.JarFile(where.toFile())) {
            for (var entry : jar.stream().toList()) {
                if (!entry.getName().startsWith("spacemod/motion/") || !entry.getName().endsWith(".class")) {
                    continue;
                }
                seen++;
                String text = new String(jar.getInputStream(entry).readAllBytes(), StandardCharsets.ISO_8859_1);
                Matcher m = reference.matcher(text);
                while (m.find()) {
                    String name = m.group(1);
                    if (!name.startsWith("java/") && !name.startsWith("spacemod/")) {
                        bad.add(entry.getName() + " -> " + name);
                    }
                }
            }
        }
        assertTrue(seen >= 3, "expected the classes of spacemod.motion in " + where);
        assertTrue(bad.isEmpty(), bad.toString());
        assertTrue(Files.exists(where));
    }

    /** R7, the parts a text search can check. The rest is read by hand at evaluation. */
    @Test
    void documentationStatesTheBaseline() throws IOException {
        Path root = Path.of(System.getProperty("core11.root"));
        String engine = Files.readString(root.resolve("docs/orbit-engine.md"));
        assertTrue(engine.contains("345.9"), "R7: docs/orbit-engine.md must state B = 345.9 ns");
        assertTrue(engine.contains("518.8"), "R7: docs/orbit-engine.md must state the limit 518.8 ns");
        String flight = Files.readString(root.resolve("docs/powered-flight.md"));
        assertTrue(flight.contains("ExactPropagation") || flight.toLowerCase().contains("microsecond"),
            "R7: docs/powered-flight.md must describe the behaviour of this node");
    }

    @Test
    void reasonsAreTheExistingType() {
        var anchor = new AstroState("spacemod:earth", 0, C.state(C.a(7e6, 0, 0), C.a(0, 0, 0)));
        var f = (CoastResult.Failure) HopCoast.stateAt(anchor, C.EARTH, 1);
        assertEquals(FailureReason.UNSUPPORTED_RADIAL, f.reason());
    }
}
