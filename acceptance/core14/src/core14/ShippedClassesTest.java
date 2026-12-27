package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import spacemod.motion.HopCoast;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;

/** R9 on the compiled main classes: what is deprecated, and that nothing refers to HopCoast. */
class ShippedClassesTest {
    /** The strings of a class file's constant pool: every class and member name it refers to. */
    private static List<String> names(Path file) throws IOException {
        List<String> out = new ArrayList<>();
        try (var in = new DataInputStream(Files.newInputStream(file))) {
            in.skipNBytes(8);
            int n = in.readUnsignedShort();
            for (int i = 1; i < n; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1 -> out.add(in.readUTF());
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipNBytes(4);
                    case 5, 6 -> {
                        in.skipNBytes(8);
                        i++;
                    }
                    case 7, 8, 16, 19, 20 -> in.skipNBytes(2);
                    case 15 -> in.skipNBytes(3);
                    default -> throw new IOException("tag " + tag + " in " + file);
                }
            }
        }
        return out;
    }

    @Test
    void nothingShippedUsesHopCoast() throws IOException {
        List<String> users = new ArrayList<>();
        int seen = 0;
        for (String module : new String[] {"core", "mod"}) {
            Path classes = Path.of(System.getProperty("core14.root"), module, "build/classes/java/main");
            List<Path> files;
            try (Stream<Path> walk = Files.walk(classes)) {
                files = walk.filter(f -> f.toString().endsWith(".class")).toList();
            }
            assertTrue(files.size() > 20, "suite defect: " + files.size() + " classes in " + module);
            seen += files.size();
            for (Path f : files) {
                if (!f.getFileName().toString().startsWith("HopCoast")
                        && names(f).stream().anyMatch(x -> x.contains("motion/HopCoast"))) {
                    users.add(classes.relativize(f).toString());
                }
            }
        }
        assertEquals(List.of(), users, "of " + seen + " classes");
    }

    /** HOP_MICROS is a constant, which javac copies; so the sources are searched as well. */
    @Test
    void noMainSourceUsesTheDeprecatedNames() throws IOException {
        List<String> users = new ArrayList<>();
        for (String module : new String[] {"core", "mod"}) {
            Path sources = Path.of(System.getProperty("core14.root"), module, "src/main/java");
            try (Stream<Path> walk = Files.walk(sources)) {
                for (Path f : walk.filter(x -> x.toString().endsWith(".java")).toList()) {
                    if (f.endsWith("HopCoast.java")) {
                        continue;
                    }
                    String code = Files.readString(f).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
                    if (code.contains("HopCoast") || code.contains("KeplerCoast.HOP_MICROS")
                            || f.endsWith("KeplerCoast.java") && code.split("HOP_MICROS", -1).length > 2
                            || f.toString().contains("/trajectory/") && code.contains("Cause.REANCHOR")) {
                        users.add(sources.relativize(f).toString());
                    }
                }
            }
        }
        assertEquals(List.of(), users);
    }

    @Test
    void whatRemainsIsDeprecated() throws Exception {
        assertTrue(HopCoast.class.isAnnotationPresent(Deprecated.class), "HopCoast");
        assertTrue(KeplerCoast.class.getField("HOP_MICROS").isAnnotationPresent(Deprecated.class), "HOP_MICROS");
        assertEquals(2_592_000_000_000L, KeplerCoast.class.getField("HOP_MICROS").getLong(null));
        assertTrue(Segment.Cause.class.getField("REANCHOR").isAnnotationPresent(Deprecated.class), "REANCHOR");
    }
}
