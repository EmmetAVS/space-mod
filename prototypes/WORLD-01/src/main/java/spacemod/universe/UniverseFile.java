package spacemod.universe;

import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;

/**
 * The universe file (PERSIST-01 R9). Reading is strict: it gives everything the file holds or says
 * what is wrong with it, and never puts a default in place of something unreadable.
 */
public final class UniverseFile {
    public static final int FORMAT = 1;
    private static final String REPRESENTATION = "spacemod:placeholder";
    private static final String DIMENSION = "spacemod:space";
    /** WORLD-01: the other side. */
    private static final String SURFACE = "minecraft:overworld";
    private static final String MODEL = "spacemod:kepler-coast";
    private static final int TRAJECTORY_VERSION = 1;
    private static final String[] COMPONENTS = {"X", "Y", "Z", "VX", "VY", "VZ"};
    private static final Logger LOG = LogUtils.getLogger();

    /** Why a file is not a valid universe file. */
    public static final class Invalid extends RuntimeException {
        /** Whether a later build wrote it, which is not damage. */
        public final boolean laterFormat;

        private Invalid(String reason, boolean laterFormat) {
            super(reason);
            this.laterFormat = laterFormat;
        }

        private Invalid(String reason) {
            this(reason, false);
        }
    }

    // Writing.

    static CompoundTag root(Universe universe) {
        CompoundTag root = new CompoundTag();
        root.put("data", write(universe, new CompoundTag()));
        NbtUtils.addCurrentDataVersion(root);
        return root;
    }

    public static CompoundTag write(Universe universe, CompoundTag data) {
        data.putInt("Format", FORMAT);
        data.putLong("Clock", universe.micros());
        ListTag crafts = new ListTag();
        for (CraftRecord craft : universe.crafts()) {
            crafts.add(write(craft));
        }
        data.put("Craft", crafts);
        ListTag retired = new ListTag();
        universe.retiredIds().forEach(id -> retired.add(NbtUtils.createUUID(id)));
        data.put("Retired", retired);
        return data;
    }

    private static CompoundTag write(CraftRecord craft) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", craft.id());
        tag.putString("Representation", REPRESENTATION);
        // WORLD-01: either dimension, with what each side needs.
        Place place = craft.place();
        boolean surface = place.side() == world01.math.Rule.Side.SURFACE;
        tag.putString("Dimension", surface ? SURFACE : DIMENSION);
        if (surface) {
            Vec v = place.velocity();
            tag.put("Velocity", doubles(v.x(), v.y(), v.z()));
        }
        if (place.region() != null) {
            CompoundTag region = new CompoundTag();
            Vec a = place.region().anchor();
            region.put("Anchor", doubles(a.x(), a.y(), a.z()));
            region.put("Origin", trajectory(place.region().origin()));
            tag.put("Region", region);
        }
        if (craft.link() != null) {
            tag.putUUID("Link", craft.link());
        }
        Vec p = craft.position();
        tag.put("Position", doubles(p.x(), p.y(), p.z()));
        Quat q = craft.rotation();
        tag.put("Rotation", doubles(q.x(), q.y(), q.z(), q.w()));
        tag.putDouble("Fuel", craft.fuelKg());
        if (craft.infiniteFuel()) {
            tag.putBoolean("InfiniteFuel", true);
        }
        ListTag aboard = new ListTag();
        craft.aboard().forEach((player, seat) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Player", player);
            entry.putInt("Seat", seat);
            aboard.add(entry);
        });
        tag.put("Aboard", aboard);
        CoastingOrbit orbit = craft.orbit();
        if (orbit != null) {
            tag.put("Trajectory", trajectory(orbit));
        }
        return tag;
    }

    // WORLD-01: its own method, as a region's origin is written the same way.
    private static CompoundTag trajectory(CoastingOrbit orbit) {
        CompoundTag trajectory = new CompoundTag();
        trajectory.putInt("Version", TRAJECTORY_VERSION);
        trajectory.putString("Model", MODEL);
        AstroState anchor = orbit.anchor();
        trajectory.putString("Body", anchor.body());
        trajectory.putLong("Time", anchor.t());
        Vector3 r = anchor.state().position();
        Vector3 v = anchor.state().velocity();
        double[] values = {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};
        for (int i = 0; i < 6; i++) {
            trajectory.putDouble(COMPONENTS[i], values[i]);
        }
        trajectory.putBoolean("AccuracyLost", orbit.accuracyLost());
        return trajectory;
    }

    private static ListTag doubles(double... values) {
        ListTag list = new ListTag();
        for (double value : values) {
            list.add(DoubleTag.valueOf(value));
        }
        return list;
    }

    /**
     * Writes {@code root} over {@code file}, keeping the file it replaces as the previous copy. Each
     * of the two writes is atomic.
     */
    static void replace(Path file, CompoundTag root) throws IOException {
        if (Files.exists(file)) {
            try {
                copy(file, previous(file));
            } catch (IOException failure) {
                LOG.error("Could not keep a previous copy of {}", file, failure);
            }
        }
        IOUtilities.writeNbtCompressed(root, file);
    }

    static Path previous(Path file) {
        return file.resolveSibling(file.getFileName() + "_old");
    }

    static void copy(Path from, Path to) throws IOException {
        byte[] bytes = Files.readAllBytes(from);
        IOUtilities.atomicWrite(to, out -> out.write(bytes));
    }

    /** A compressed NBT file, read to its end so that gzip's checksum is verified. */
    static CompoundTag readNbt(Path file) throws IOException {
        byte[] bytes;
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            bytes = in.readAllBytes();
        }
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes)), NbtAccounter.unlimitedHeap());
    }

    // Reading.

    /** @throws Invalid if {@code file} is not a valid universe file */
    public static Universe read(Path file) {
        try {
            CompoundTag root = readNbt(file);
            require(root, "DataVersion", Tag.TAG_INT);
            require(root, "data", Tag.TAG_COMPOUND);
            return read(root.getCompound("data"));
        } catch (Invalid invalid) {
            throw invalid;
        } catch (IOException | RuntimeException | OutOfMemoryError | StackOverflowError unreadable) {
            // A damaged length field can ask for any amount of memory.
            throw new Invalid("unreadable: " + unreadable);
        }
    }

    /**
     * @param data the compound under {@code data}
     * @throws Invalid if it does not describe a universe
     */
    public static Universe read(CompoundTag data) {
        try {
            return parse(data);
        } catch (IllegalArgumentException unknownBodyOrNotFinite) {
            throw new Invalid(unknownBodyOrNotFinite.getMessage());
        }
    }

    private static Universe parse(CompoundTag data) {
        require(data, "Format", Tag.TAG_INT);
        int format = data.getInt("Format");
        if (format > FORMAT) {
            throw new Invalid("Format " + format + " was written by a later build", true);
        }
        check(format == FORMAT, "Format is " + format);
        require(data, "Clock", Tag.TAG_LONG);
        long clock = data.getLong("Clock");
        check(clock >= 0 && clock <= Universe.MAX_CLOCK_MICROS, "Clock is " + clock);
        Universe universe = new Universe(UniverseClock.ofMicros(clock));

        ListTag retired = list(data, "Retired", Tag.TAG_INT_ARRAY);
        for (Tag id : retired) {
            check(((IntArrayTag) id).getAsIntArray().length == 4, "Retired holds a non-UUID");
            universe.retiredIds().add(NbtUtils.loadUUID(id));
        }

        Set<UUID> players = new HashSet<>();
        ListTag crafts = list(data, "Craft", Tag.TAG_COMPOUND);
        for (int i = 0; i < crafts.size(); i++) {
            CraftRecord craft = readCraft(crafts.getCompound(i), clock);
            check(!universe.retired(craft.id()), "craft " + craft.id() + " is also retired");
            check(universe.craft(craft.id()).isEmpty(), "craft " + craft.id() + " appears twice");
            for (Map.Entry<UUID, Integer> entry : craft.aboard().entrySet()) {
                check(players.add(entry.getKey()), "player " + entry.getKey() + " is aboard twice");
            }
            universe.register(craft);
        }
        return universe;
    }

    private static CraftRecord readCraft(CompoundTag tag, long clock) {
        CraftRecord craft = new CraftRecord(uuid(tag, "Id"));
        value(tag, "Representation", REPRESENTATION);
        require(tag, "Dimension", Tag.TAG_STRING);
        // WORLD-01: either dimension.
        boolean surface = tag.getString("Dimension").equals(SURFACE);
        if (!surface) {
            value(tag, "Dimension", DIMENSION);
        }
        double[] p = doubles(tag, "Position", 3);
        double[] q = doubles(tag, "Rotation", 4);
        double length = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        check(Math.abs(length - 1) <= 1e-6, "Rotation is not of length 1");
        Vec position = new Vec(p[0], p[1], p[2]);
        Quat rotation = new Quat(q[0], q[1], q[2], q[3]).normalized();
        if (surface) {
            double[] v = doubles(tag, "Velocity", 3);
            check(!tag.contains("Trajectory") && !tag.contains("Region"), "an orbit on the surface");
            craft.setPlace(Place.surface(position, rotation, new Vec(v[0], v[1], v[2])));
        } else {
            Place.Region region = null;
            if (tag.contains("Region")) {
                require(tag, "Region", Tag.TAG_COMPOUND);
                CompoundTag saved = tag.getCompound("Region");
                double[] a = doubles(saved, "Anchor", 3);
                require(saved, "Origin", Tag.TAG_COMPOUND);
                region = new Place.Region(new Vec(a[0], a[1], a[2]),
                        readTrajectory(saved.getCompound("Origin"), clock));
            }
            craft.setPlace(Place.space(position, rotation, null, region));
        }
        if (tag.contains("Link")) {
            craft.setLink(uuid(tag, "Link"));
        }
        require(tag, "Fuel", Tag.TAG_DOUBLE);
        double fuel = tag.getDouble("Fuel");
        check(fuel >= 0 && fuel <= CraftRecord.FULL_TANK_KG, "Fuel is " + fuel);
        craft.setFuelKg(fuel);
        if (tag.contains("InfiniteFuel")) { // Optional: absent means off.
            craft.setInfiniteFuel(flag(tag, "InfiniteFuel"));
        }
        ListTag aboard = list(tag, "Aboard", Tag.TAG_COMPOUND);
        for (int i = 0; i < aboard.size(); i++) {
            CompoundTag entry = aboard.getCompound(i);
            require(entry, "Seat", Tag.TAG_INT);
            int seat = entry.getInt("Seat");
            check(seat >= 0 && seat < CraftRecord.SEATS, "Seat is " + seat);
            check(craft.aboard().put(uuid(entry, "Player"), seat) == null, "a player is aboard twice");
        }
        if (tag.contains("Trajectory")) {
            require(tag, "Trajectory", Tag.TAG_COMPOUND);
            craft.setOrbit(readTrajectory(tag.getCompound("Trajectory"), clock));
        }
        return craft;
    }

    private static CoastingOrbit readTrajectory(CompoundTag tag, long clock) {
        require(tag, "Version", Tag.TAG_INT);
        check(tag.getInt("Version") == TRAJECTORY_VERSION, "Version is " + tag.getInt("Version"));
        value(tag, "Model", MODEL);
        require(tag, "Body", Tag.TAG_STRING);
        require(tag, "Time", Tag.TAG_LONG);
        long time = tag.getLong("Time");
        // Up to one tick ahead of the clock. The sum cannot overflow: the clock was checked.
        check(time >= 0 && time <= clock + UniverseClock.NORMAL_TICK_MICROS, "Time is " + time);
        double[] v = new double[6];
        for (int i = 0; i < 6; i++) {
            require(tag, COMPONENTS[i], Tag.TAG_DOUBLE);
            v[i] = tag.getDouble(COMPONENTS[i]);
            check(Double.isFinite(v[i]), COMPONENTS[i] + " is not finite");
        }
        boolean accuracyLost = flag(tag, "AccuracyLost");
        // Refuses a body that is not in the catalog.
        return new CoastingOrbit(new AstroState(tag.getString("Body"), time,
                new StateVector(new Vector3(v[0], v[1], v[2]), new Vector3(v[3], v[4], v[5]))),
                Bodies.CATALOG, accuracyLost);
    }

    private static void check(boolean condition, String otherwise) {
        if (!condition) {
            throw new Invalid(otherwise);
        }
    }

    private static void require(CompoundTag tag, String key, int type) {
        check(tag.getTagType(key) == type, key + " is missing or of the wrong type");
    }

    private static boolean flag(CompoundTag tag, String key) {
        require(tag, key, Tag.TAG_BYTE);
        byte value = tag.getByte(key);
        check(value == 0 || value == 1, key + " is " + value);
        return value == 1;
    }

    private static void value(CompoundTag tag, String key, String expected) {
        require(tag, key, Tag.TAG_STRING);
        check(expected.equals(tag.getString(key)), key + " is " + tag.getString(key));
    }

    private static UUID uuid(CompoundTag tag, String key) {
        require(tag, key, Tag.TAG_INT_ARRAY);
        check(tag.getIntArray(key).length == 4, key + " is not a UUID");
        return tag.getUUID(key);
    }

    // ListTag's own typed getters give an empty list for a list of the wrong type.
    private static ListTag list(CompoundTag tag, String key, int elementType) {
        require(tag, key, Tag.TAG_LIST);
        ListTag list = (ListTag) tag.get(key);
        check(list.isEmpty() || list.getElementType() == elementType, key + " holds the wrong type");
        return list;
    }

    private static double[] doubles(CompoundTag tag, String key, int size) {
        ListTag list = list(tag, key, Tag.TAG_DOUBLE);
        check(list.size() == size, key + " does not hold " + size + " numbers");
        double[] values = new double[size];
        for (int i = 0; i < size; i++) {
            values[i] = list.getDouble(i);
            check(Double.isFinite(values[i]), key + " is not finite");
        }
        return values;
    }

    private UniverseFile() {}
}
