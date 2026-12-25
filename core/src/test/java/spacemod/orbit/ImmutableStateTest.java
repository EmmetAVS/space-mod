package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * CORE-13 R4, last paragraph: no static field of the propagator's classes, and no field of
 * {@link KeplerPropagator}, can be reassigned, and nothing that outlives a call can be changed in a
 * way that changes a result. So a static field may not hold an array or anything else whose contents
 * can be written, private or not.
 */
class ImmutableStateTest {

    /** Work counters that the propagator only increments and never reads, so no result depends on them. */
    private static final Set<String> COUNTERS = Set.of("spacemod.orbit.NearRadialClassifier.EXACT_STAGE1",
            "spacemod.orbit.NearRadialClassifier.BIG_STAGE2", "spacemod.orbit.NearRadialClassifier.STAGE2");

    @Test
    void noStaticFieldCanBeReassignedOrHoldsSomethingWritable() throws Exception {
        List<String> offenders = new ArrayList<>();
        List<Class<?>> classes = propagatorClasses();
        for (Class<?> type : classes) {
            for (Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                // Synthetic fields are the compiler's own, such as the table behind a switch.
                if (field.isSynthetic() || !Modifier.isStatic(modifiers)) {
                    continue;
                }
                String name = type.getName() + "." + field.getName();
                field.setAccessible(true);
                if (!Modifier.isFinal(modifiers)
                        || !COUNTERS.contains(name) && !unwritable(field.get(null))) {
                    offenders.add(name);
                }
            }
        }
        assertTrue(classes.contains(KeplerPropagator.class), "classes scanned: " + classes);
        assertEquals(List.of(), offenders);
    }

    /**
     * True for the kinds of value known to be unchangeable. Any other kind, arrays among them, is
     * reported, so that a new one has to be looked at.
     */
    private static boolean unwritable(Object value) throws ReflectiveOperationException {
        if (value == null || value instanceof String || value instanceof Boolean
                || value instanceof Enum<?>) {
            return true;
        }
        if (value instanceof Number number) {
            return number instanceof Double || number instanceof Integer || number instanceof Long
                    || number instanceof BigDecimal || number instanceof BigInteger;
        }
        if (value instanceof List<?> list) {
            for (Object element : list) {
                if (!unwritable(element)) {
                    return false;
                }
            }
            return rejectsWrites(list);
        }
        if (value.getClass().isRecord() || value instanceof KeplerPropagator) {
            for (Field field : value.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                if (!Modifier.isFinal(field.getModifiers()) || !unwritable(field.get(value))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    /** Writes the first element back over itself, which changes nothing if it is allowed. */
    private static <T> boolean rejectsWrites(List<T> list) {
        try {
            list.set(0, list.get(0));
            return false;
        } catch (UnsupportedOperationException e) {
            return true;
        }
    }

    @Test
    void noFieldOfThePropagatorCanBeReassigned() {
        for (Field field : KeplerPropagator.class.getDeclaredFields()) {
            assertTrue(Modifier.isFinal(field.getModifiers()), field.getName());
        }
    }

    /** Every class compiled from the main sources of this package and those below it. */
    private static List<Class<?>> propagatorClasses()
            throws IOException, URISyntaxException, ClassNotFoundException {
        Path root = Path.of(KeplerPropagator.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI());
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root.resolve("spacemod/orbit"))) {
            files = walk.filter(path -> path.toString().endsWith(".class")).sorted().toList();
        }
        List<Class<?>> classes = new ArrayList<>();
        for (Path file : files) {
            String name = root.relativize(file).toString();
            classes.add(Class.forName(name.substring(0, name.length() - ".class".length())
                    .replace(file.getFileSystem().getSeparator(), ".")));
        }
        return classes;
    }
}
