package p01;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Paths handed over by persist01.init.gradle. */
public final class Env {
    private Env() {}

    private static Path property(String name) {
        String value = System.getProperty(name, "");
        if (value.isEmpty()) {
            throw new IllegalStateException("system property " + name + " is not set");
        }
        return Path.of(value);
    }

    public static Path candidateJar() {
        return property("p01.modDir").resolve("libs/mod.jar");
    }

    /** The mod built from the revision of main at which the PERSIST-01 spec was approved. */
    public static Path earlierJar() {
        Path jar = property("p01.earlierJar");
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("no earlier build at " + jar);
        }
        return jar;
    }

    static Path harnessJar() {
        return property("p01.harnessJar");
    }

    private static boolean modOutput(String entry) {
        // The mod under test is loaded from its jar in mods/, as installed.
        return entry.contains("/mod/build/classes/") || entry.contains("/mod/build/resources/")
                || entry.contains("/core/build/");
    }

    static String serverClasspath() {
        try {
            return String.join(":", Files.readAllLines(property("p01.classpath")).stream()
                    .filter(l -> !l.isBlank() && !modOutput(l)).toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Path vmArgs(Path dir) {
        try {
            Path moddev = property("p01.modDir").resolve("moddev");
            Path legacy = dir.resolve("legacyClasspath.txt");
            Files.write(legacy, Files.readAllLines(moddev.resolve("serverLegacyClasspath.txt")).stream()
                    .filter(l -> !modOutput(l)).toList());
            List<String> args = new ArrayList<>();
            for (String line : Files.readAllLines(moddev.resolve("serverRunVmArgs.txt"))) {
                args.add(line.startsWith("-DlegacyClassPath.file=") ? "-DlegacyClassPath.file=" + legacy : line);
            }
            Path out = dir.resolve("vmArgs.txt");
            Files.write(out, args);
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Path programArgs() {
        return property("p01.modDir").resolve("moddev/serverRunProgramArgs.txt");
    }

    /** An empty game directory for one test. */
    public static Path freshDir(String name) {
        Path dir = property("p01.runs").resolve(name);
        delete(dir);
        try {
            return Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void delete(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void copyTree(Path from, Path to) {
        try (Stream<Path> paths = Files.walk(from)) {
            for (Path p : (Iterable<Path>) paths::iterator) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(p, target);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
