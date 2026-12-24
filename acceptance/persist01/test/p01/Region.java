package p01;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.InflaterInputStream;
import java.util.zip.DeflaterOutputStream;
import p01.Nbt.Compound;

/** Edits the chunks of Minecraft region files (Anvil), for saved entities of an earlier build. */
final class Region {
    private Region() {}

    /** Applies the change to every chunk of every region file in the directory; returns chunks changed. */
    static int edit(Path directory, Function<Compound, Boolean> change) {
        try (Stream<Path> files = Files.list(directory)) {
            int changed = 0;
            for (Path file : files.filter(p -> p.toString().endsWith(".mca")).toList()) {
                changed += editFile(file, change);
            }
            return changed;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int editFile(Path file, Function<Compound, Boolean> change) throws IOException {
        byte[] in = Files.readAllBytes(file);
        if (in.length == 0) {
            return 0;
        }
        ByteBuffer header = ByteBuffer.wrap(in);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        ByteBuffer out = ByteBuffer.allocate(8192);
        int sector = 2;
        int changed = 0;
        for (int i = 0; i < 1024; i++) {
            int location = header.getInt(i * 4);
            out.putInt(4096 + i * 4, header.getInt(4096 + i * 4));
            if (location == 0) {
                continue;
            }
            int offset = (location >>> 8) * 4096;
            int length = header.getInt(offset);
            int compression = in[offset + 4];
            byte[] payload = java.util.Arrays.copyOfRange(in, offset + 5, offset + 4 + length);
            Compound root = decode(payload, compression);
            if (change.apply(root)) {
                changed++;
                ByteArrayOutputStream compressed = new ByteArrayOutputStream();
                byte[] gzip = Nbt.bytes(root);
                try (DeflaterOutputStream deflate = new DeflaterOutputStream(compressed)) {
                    deflate.write(new GZIPInputStream(new ByteArrayInputStream(gzip)).readAllBytes());
                }
                payload = compressed.toByteArray();
                compression = 2;
            }
            int sectors = (payload.length + 5 + 4095) / 4096;
            ByteBuffer chunk = ByteBuffer.allocate(sectors * 4096);
            chunk.putInt(payload.length + 1).put((byte) compression).put(payload);
            body.write(chunk.array());
            out.putInt(i * 4, (sector << 8) | sectors);
            sector += sectors;
        }
        if (changed > 0) {
            ByteArrayOutputStream whole = new ByteArrayOutputStream();
            whole.write(out.array());
            whole.write(body.toByteArray());
            Files.write(file, whole.toByteArray());
        }
        return changed;
    }

    private static Compound decode(byte[] payload, int compression) throws IOException {
        byte[] raw = switch (compression) {
            case 1 -> new GZIPInputStream(new ByteArrayInputStream(payload)).readAllBytes();
            case 2 -> new InflaterInputStream(new ByteArrayInputStream(payload)).readAllBytes();
            case 3 -> payload;
            default -> throw new IOException("chunk compression " + compression);
        };
        ByteArrayOutputStream gzip = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(gzip)) {
            out.write(new DataInputStream(new ByteArrayInputStream(raw)).readAllBytes());
        }
        return Nbt.parse(gzip.toByteArray());
    }
}
