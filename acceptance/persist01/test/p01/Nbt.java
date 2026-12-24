package p01;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** A minimal NBT reader and writer, independent of the game, keeping every tag's type. */
public final class Nbt {
    private Nbt() {}

    /** A list tag with its element type, so that an empty or wrongly typed list can be written. */
    public static final class ListTag extends ArrayList<Object> {
        private static final long serialVersionUID = 1L;
        public byte type;

        public ListTag(int type) {
            this.type = (byte) type;
        }
    }

    public static final class Compound extends LinkedHashMap<String, Object> {
        private static final long serialVersionUID = 1L;

        public Compound with(String key, Object value) {
            put(key, value);
            return this;
        }

        public Compound compound(String key) {
            return (Compound) get(key);
        }

        public ListTag list(String key) {
            return (ListTag) get(key);
        }

        public long longValue(String key) {
            return (Long) get(key);
        }
    }

    public static ListTag doubles(double... values) {
        ListTag list = new ListTag(6);
        for (double v : values) {
            list.add(v);
        }
        return list;
    }

    public static ListTag compounds(Compound... values) {
        ListTag list = new ListTag(10);
        for (Compound c : values) {
            list.add(c);
        }
        return list;
    }

    public static int[] uuid(UUID id) {
        long hi = id.getMostSignificantBits();
        long lo = id.getLeastSignificantBits();
        return new int[] {(int) (hi >>> 32), (int) hi, (int) (lo >>> 32), (int) lo};
    }

    public static UUID uuid(Object value) {
        int[] a = (int[]) value;
        return new UUID(((long) a[0] << 32) | (a[1] & 0xffffffffL), ((long) a[2] << 32) | (a[3] & 0xffffffffL));
    }

    public static Compound read(Path file) {
        try {
            return parse(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    public static Compound parse(byte[] gzip) throws IOException {
        DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(gzip)));
        if (in.readByte() != 10) {
            throw new IOException("root is not a compound");
        }
        in.readUTF();
        Compound root = (Compound) payload(in, 10);
        // Forces the gzip trailer to be checked.
        if (in.read() != -1) {
            throw new IOException("data after the root tag");
        }
        return root;
    }

    public static byte[] bytes(Compound root) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(buffer))) {
                out.writeByte(10);
                out.writeUTF("");
                write(out, root);
            }
            return buffer.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void write(Path file, Compound root) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes(root));
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }

    public static Compound copy(Compound c) {
        try {
            return parse(bytes(c));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Object payload(DataInput in, int type) throws IOException {
        switch (type) {
            case 1:
                return in.readByte();
            case 2:
                return in.readShort();
            case 3:
                return in.readInt();
            case 4:
                return in.readLong();
            case 5:
                return in.readFloat();
            case 6:
                return in.readDouble();
            case 7: {
                byte[] a = new byte[in.readInt()];
                in.readFully(a);
                return a;
            }
            case 8:
                return in.readUTF();
            case 9: {
                ListTag list = new ListTag(in.readByte());
                int n = in.readInt();
                for (int i = 0; i < n; i++) {
                    list.add(payload(in, list.type));
                }
                return list;
            }
            case 10: {
                Compound c = new Compound();
                for (int t = in.readByte(); t != 0; t = in.readByte()) {
                    String name = in.readUTF();
                    c.put(name, payload(in, t));
                }
                return c;
            }
            case 11: {
                int[] a = new int[in.readInt()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = in.readInt();
                }
                return a;
            }
            case 12: {
                long[] a = new long[in.readInt()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = in.readLong();
                }
                return a;
            }
            default:
                throw new IOException("unknown tag " + type);
        }
    }

    private static int typeOf(Object v) {
        if (v instanceof Byte) {
            return 1;
        } else if (v instanceof Short) {
            return 2;
        } else if (v instanceof Integer) {
            return 3;
        } else if (v instanceof Long) {
            return 4;
        } else if (v instanceof Float) {
            return 5;
        } else if (v instanceof Double) {
            return 6;
        } else if (v instanceof byte[]) {
            return 7;
        } else if (v instanceof String) {
            return 8;
        } else if (v instanceof List) {
            return 9;
        } else if (v instanceof Map) {
            return 10;
        } else if (v instanceof int[]) {
            return 11;
        } else if (v instanceof long[]) {
            return 12;
        }
        throw new IllegalArgumentException("no tag for " + v);
    }

    private static void write(DataOutput out, Object v) throws IOException {
        switch (typeOf(v)) {
            case 1 -> out.writeByte((Byte) v);
            case 2 -> out.writeShort((Short) v);
            case 3 -> out.writeInt((Integer) v);
            case 4 -> out.writeLong((Long) v);
            case 5 -> out.writeFloat((Float) v);
            case 6 -> out.writeDouble((Double) v);
            case 7 -> {
                out.writeInt(((byte[]) v).length);
                out.write((byte[]) v);
            }
            case 8 -> out.writeUTF((String) v);
            case 9 -> {
                ListTag list = (ListTag) v;
                out.writeByte(list.isEmpty() ? list.type : typeOf(list.get(0)));
                out.writeInt(list.size());
                for (Object item : list) {
                    write(out, item);
                }
            }
            case 10 -> {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                    out.writeByte(typeOf(e.getValue()));
                    out.writeUTF((String) e.getKey());
                    write(out, e.getValue());
                }
                out.writeByte(0);
            }
            case 11 -> {
                out.writeInt(((int[]) v).length);
                for (int i : (int[]) v) {
                    out.writeInt(i);
                }
            }
            default -> {
                out.writeInt(((long[]) v).length);
                for (long i : (long[]) v) {
                    out.writeLong(i);
                }
            }
        }
    }
}
