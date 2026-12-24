package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * CORE-13 R4, last paragraph: no static field of the propagator's classes, and no field of
 * {@link KeplerPropagator}, can be reassigned. An array stays writable behind {@code final}, so a
 * static one must also be private. That no method hands one out is not checked here.
 */
class ImmutableStateTest {

    @Test
    void noStaticFieldCanBeReassignedOrExposesAnArray() throws Exception {
        List<String> offenders = new ArrayList<>();
        List<Class<?>> classes = propagatorClasses();
        for (Class<?> type : classes) {
            for (Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                // Synthetic fields are the compiler's own, such as the table behind a switch.
                if (field.isSynthetic() || !Modifier.isStatic(modifiers)) {
                    continue;
                }
                if (!Modifier.isFinal(modifiers)
                        || field.getType().isArray() && !Modifier.isPrivate(modifiers)) {
                    offenders.add(type.getName() + "." + field.getName());
                }
            }
        }
        assertTrue(classes.contains(KeplerPropagator.class), "classes scanned: " + classes);
        assertEquals(List.of(), offenders);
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
