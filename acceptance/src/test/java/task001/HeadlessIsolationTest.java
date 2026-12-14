package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;

/**
 * No Minecraft or mod types appear in the engine. Parses the constant pool of every class
 * in the engine's code source and lists every referenced type. The suite itself runs
 * headless through Gradle, which covers "compile, run and be tested headlessly".
 */
class HeadlessIsolationTest {

    static final List<String> FORBIDDEN = List.of("net/minecraft/", "com/mojang/", "net/neoforged/", "net/minecraftforge/",
            "cpw/mods/", "net/fabricmc/", "org/quiltmc/", "org/spongepowered/");

    @Test
    void engineReferencesNoGameOrModTypes() throws Exception {
        URI src = KeplerPropagator.class.getProtectionDomain().getCodeSource().getLocation().toURI();
        Path root = Path.of(src);
        Set<String> referenced = new TreeSet<>();
        int classes = 0;
        if (Files.isDirectory(root)) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                    try (InputStream in = Files.newInputStream(p)) {
                        referenced.addAll(types(in));
                    }
                    classes++;
                }
            }
        } else {
            try (FileSystem fs = FileSystems.newFileSystem(root, Map.of())) {
                try (Stream<Path> files = Files.walk(fs.getPath("/"))) {
                    for (Path p : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                        try (InputStream in = Files.newInputStream(p)) {
                            referenced.addAll(types(in));
                        }
                        classes++;
                    }
                }
            }
        }
        assertTrue(classes >= 5, "found only " + classes + " engine classes at " + root);
        List<String> bad = referenced.stream().filter(t -> FORBIDDEN.stream().anyMatch(t::startsWith)).toList();
        List<String> nonJdk = referenced.stream().filter(t -> !t.startsWith("java/") && !t.startsWith("spacemod/")).toList();
        Reports.write("engine-references.txt", new ArrayList<>(List.of(
                "Engine code source: " + root, "Classes scanned: " + classes,
                "Referenced types outside java/ and spacemod/: " + nonJdk)));
        assertTrue(bad.isEmpty(), "engine references game/mod types: " + bad);
    }

    static final Pattern DESC = Pattern.compile("L([A-Za-z_$][\\w$/]*);");

    /** Type names referenced from a class file's constant pool (class entries and descriptors). */
    static Set<String> types(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        if (in.readInt() != 0xCAFEBABE) {
            throw new IOException("not a class file");
        }
        in.readUnsignedShort();
        in.readUnsignedShort();
        int n = in.readUnsignedShort();
        String[] utf = new String[n];
        List<Integer> classRefs = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf[i] = in.readUTF();
                case 3, 4 -> in.readInt();
                case 5, 6 -> {
                    in.readLong();
                    i++;
                }
                case 7 -> classRefs.add(in.readUnsignedShort());
                case 8, 16, 19, 20 -> in.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> in.readInt();
                case 15 -> {
                    in.readUnsignedByte();
                    in.readUnsignedShort();
                }
                default -> throw new IOException("unknown constant pool tag " + tag);
            }
        }
        Set<String> out = new TreeSet<>();
        for (int idx : classRefs) {
            String name = utf[idx];
            if (name != null) {
                Matcher m = DESC.matcher(name);
                if (name.startsWith("[")) {
                    while (m.find()) {
                        out.add(m.group(1));
                    }
                } else {
                    out.add(name);
                }
            }
        }
        for (String s : utf) {
            if (s != null && (s.startsWith("(") || s.startsWith("L") || s.startsWith("["))) {
                Matcher m = DESC.matcher(s);
                while (m.find()) {
                    out.add(m.group(1));
                }
            }
        }
        return out;
    }
}
