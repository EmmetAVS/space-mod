package assy01;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * Where the records of held crafts are kept: one compressed NBT file each, written through a temporary
 * file, forced to disk and renamed, so that a file is always whole, old or new.
 */
public class CraftStore {
    private final Path directory;

    public CraftStore(Path directory) {
        this.directory = directory;
    }

    public Path file(String name) {
        return directory.resolve(name + ".nbt");
    }

    public void write(String name, CompoundTag tag) throws IOException {
        if (Faults.failWrite != null && name.endsWith(Faults.failWrite)) {
            throw new IOException("write failure injected for " + name);
        }
        Files.createDirectories(directory);
        Path temporary = directory.resolve(name + ".tmp");
        try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, bytes);
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes.toByteArray());
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
        Files.move(temporary, file(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        forceDirectory();
    }

    /** @return null if there is no such record */
    public CompoundTag read(String name) throws IOException {
        Path file = file(name);
        if (!Files.exists(file)) {
            return null;
        }
        try (var in = Files.newInputStream(file)) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
    }

    public void delete(String name) {
        try {
            Files.deleteIfExists(file(name));
            forceDirectory();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<String> names() {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            List<String> out = new ArrayList<>();
            files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".nbt"))
                    .forEach(f -> out.add(f.substring(0, f.length() - 4)));
            out.sort(null);
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** So that a rename or deletion is on disk too. Not every system can; then the file system decides. */
    private void forceDirectory() {
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException e) {
            Operation.LOG.debug("cannot force {}", directory, e);
        }
    }
}
