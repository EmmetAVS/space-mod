package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;

/**
 * R4 as CR-3 has it: no static field of the propagator's classes (package spacemod.orbit), and no
 * field of KeplerPropagator itself, can be reassigned. {@link LongLivedStateTest} checks contents.
 */
class FinalFieldsTest {
    @Test
    void staticFieldsAndThePropagatorsOwnAreFinal() throws Exception {
        List<String> names = classNames();
        assertTrue(names.contains("KeplerPropagator") && names.contains("NearRadialClassifier"), "suite defect: " + names);
        List<String> open = new ArrayList<>();
        for (String name : names) {
            for (Field f : Class.forName("spacemod.orbit." + name).getDeclaredFields()) {
                boolean covered = Modifier.isStatic(f.getModifiers()) || name.equals("KeplerPropagator");
                if (covered && !Modifier.isFinal(f.getModifiers()) && !f.isSynthetic()) {
                    open.add(name + "." + f.getName());
                }
            }
        }
        assertTrue(open.isEmpty(), "fields that can be reassigned: " + open);
    }

    /** Where the engine's classes are. */
    static Path engine() throws java.net.URISyntaxException {
        return Path.of(KeplerPropagator.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    /** Every class of the package, nested ones included, without the package's name. */
    static List<String> classNames() throws Exception {
        Path where = engine();
        if (Files.isDirectory(where)) {
            return names(where.resolve("spacemod/orbit"));
        }
        try (var jar = FileSystems.newFileSystem(where)) {
            return names(jar.getPath("spacemod/orbit"));
        }
    }

    private static List<String> names(Path dir) throws java.io.IOException {
        try (var files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".class"))
                .map(n -> n.substring(0, n.length() - 6)).filter(n -> !n.equals("package-info")).sorted().toList();
        }
    }
}
