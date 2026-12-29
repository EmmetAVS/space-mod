package r04;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.InflaterInputStream;

/** Reads the entities saved in the chunk files of the space dimension (Minecraft's region format). */
public final class ChunkFiles {
    private ChunkFiles() {}

    /** Every top-level entity saved in any entity chunk of {@code spacemod:space}. */
    public static List<Nbt.Compound> entities(Path serverDir) {
        Path dir = serverDir.resolve("world/dimensions/spacemod/space/entities");
        List<Nbt.Compound> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".mca")).toList()) {
                read(Files.readAllBytes(file), out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static void read(byte[] region, List<Nbt.Compound> out) throws IOException {
        if (region.length < 8192) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(region);
        for (int i = 0; i < 1024; i++) {
            int location = buffer.getInt(4 * i);
            int sector = location >>> 8;
            if (sector == 0) {
                continue;
            }
            int length = buffer.getInt(sector * 4096);
            int compression = region[sector * 4096 + 4];
            if (compression != 2) {
                throw new IOException("unexpected chunk compression " + compression);
            }
            byte[] data = new InflaterInputStream(
                    new ByteArrayInputStream(region, sector * 4096 + 5, length - 1)).readAllBytes();
            // Re-wrapped, so that the suite's own NBT reader takes it.
            ByteArrayOutputStream gzip = new ByteArrayOutputStream();
            try (GZIPOutputStream z = new GZIPOutputStream(gzip)) {
                z.write(data);
            }
            Nbt.ListTag entities = Nbt.parse(gzip.toByteArray()).list("Entities");
            if (entities != null) {
                entities.forEach(e -> out.add((Nbt.Compound) e));
            }
        }
    }
}
