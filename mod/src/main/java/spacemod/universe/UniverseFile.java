package spacemod.universe;

import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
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
import spacemod.region.Cells;
import spacemod.space.SpaceDimension;
import spacemod.time.UniverseClock;

/**
 * The universe file (PERSIST-01 R9, REGION-04 R10). Reading is strict: it gives everything the file holds or says
 * what is wrong with it, and never puts a default in place of something unreadable.
 */
public final class UniverseFile {
    public static final int FORMAT = 2;
    private static final String REPRESENTATION = "spacemod:placeholder";
    private static final String DIMENSION = SpaceDimension.KEY.location().toString();
    private static final Pattern DIMENSION_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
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
        ListTag structures = new ListTag();
        universe.structures().values().forEach(structure -> structures.add(write(structure)));
        data.put("Structures", structures);

        Map<UUID, Place> places = new LinkedHashMap<>(universe.players());
        List<LeftGroup> groups = new ArrayList<>(universe.left());
        if (universe.live() != null) {
            places.putAll(universe.live().players());
            groups.addAll(universe.live().things());
        }
        ListTag players = new ListTag();
        places.forEach((player, place) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Player", player);
            write(place, entry);
            if (place instanceof Place.With with) {
                entry.put("Offset", doubles(with.offset()));
            }
            players.add(entry);
        });
        data.put("Players", players);
        ListTag left = new ListTag();
        for (LeftGroup group : groups) {
            CompoundTag entry = new CompoundTag();
            write(group.place(), entry);
            ListTag things = new ListTag();
            for (LeftGroup.Thing thing : group.things()) {
                things.add(thing.saved());
            }
            entry.put("Things", things);
            left.add(entry);
        }
        data.put("Left", left);
        ListTag taken = new ListTag();
        universe.taken().forEach(id -> taken.add(NbtUtils.createUUID(id)));
        data.put("Taken", taken);
        return data;
    }

    /** An entry of {@code Things}. */
    static CompoundTag write(Vec offset, CompoundTag entity) {
        CompoundTag tag = new CompoundTag();
        tag.put("Offset", doubles(offset));
        tag.put("Entity", entity);
        return tag;
    }

    private static CompoundTag write(StructureRecord structure) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", structure.id());
        tag.put("Trajectory", write(structure.orbit()));
        Vector3 a = structure.anchor();
        tag.put("Anchor", doubles(a.x(), a.y(), a.z()));
        ListTag blocks = new ListTag();
        for (StructureRecord.Box box : structure.saved()) {
            CompoundTag entry = new CompoundTag();
            entry.putIntArray("Min", new int[] {box.minX(), box.minY(), box.minZ()});
            entry.putIntArray("Max", new int[] {box.maxX(), box.maxY(), box.maxZ()});
            blocks.add(entry);
        }
        tag.put("Blocks", blocks);
        return tag;
    }

    private static void write(Place place, CompoundTag into) {
        switch (place) {
            case Place.Coasting coasting -> into.put("Trajectory", write(coasting.orbit()));
            case Place.With with -> into.putUUID("With", with.object());
            case Place.At at -> into.put("Position", doubles(at.position()));
        }
    }

    private static ListTag doubles(Vec v) {
        return doubles(v.x(), v.y(), v.z());
    }

    private static CompoundTag write(CraftRecord craft) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", craft.id());
        tag.putString("Representation", REPRESENTATION);
        switch (craft.location()) {
            case Location.InDimension at -> {
                tag.putString("Dimension", at.dimension().location().toString());
                tag.put("Position", doubles(at.position()));
            }
            case Location.Orbiting orbiting -> tag.put("Trajectory", write(orbiting.orbit()));
        }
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
        return tag;
    }

    private static CompoundTag write(CoastingOrbit orbit) {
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
        check(format >= 1, "Format is " + format);
        ListTag crafts = list(data, "Craft", Tag.TAG_COMPOUND);
        if (format == FORMAT) {
            // Before anything else is judged, as for a later Format: what else such a build writes is unknown.
            for (int i = 0; i < crafts.size(); i++) {
                String dimension = crafts.getCompound(i).getString("Dimension");
                if (!dimension.equals(DIMENSION) && DIMENSION_ID.matcher(dimension).matches()) {
                    throw new Invalid("a craft in " + dimension + " was written by a later build", true);
                }
            }
        }
        require(data, "Clock", Tag.TAG_LONG);
        long clock = data.getLong("Clock");
        check(clock >= 0 && clock <= Universe.MAX_CLOCK_MICROS, "Clock is " + clock);
        Universe universe = new Universe(UniverseClock.ofMicros(clock));

        readIds(data, "Retired", universe.retiredIds());

        Set<UUID> players = new HashSet<>();
        for (int i = 0; i < crafts.size(); i++) {
            CraftRecord craft = readCraft(crafts.getCompound(i), clock, format);
            check(!universe.retired(craft.id()), "craft " + craft.id() + " is also retired");
            check(universe.craft(craft.id()).isEmpty(), "craft " + craft.id() + " appears twice");
            for (Map.Entry<UUID, Integer> entry : craft.aboard().entrySet()) {
                check(players.add(entry.getKey()), "player " + entry.getKey() + " is aboard twice");
            }
            universe.register(craft);
        }
        if (format == 1) {
            return universe; // It had no more than this.
        }

        ListTag structures = list(data, "Structures", Tag.TAG_COMPOUND);
        Set<Cells.Cell> cells = new HashSet<>();
        for (int i = 0; i < structures.size(); i++) {
            StructureRecord structure = readStructure(structures.getCompound(i), clock);
            UUID id = structure.id();
            check(universe.craft(id).isEmpty() && !universe.retired(id), "structure " + id + " has a craft's ID");
            check(universe.structures().put(id, structure) == null, "structure " + id + " appears twice");
            Cells.Cell cell = Cells.of(structure.anchor());
            check(!cell.equals(Cells.Cell.PARKING), "structure " + id + " is in the parking area");
            check(cells.add(cell), "structure " + id + " shares its cell");
        }
        ListTag places = list(data, "Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < places.size(); i++) {
            CompoundTag entry = places.getCompound(i);
            UUID player = uuid(entry, "Player");
            Place place = readPlace(entry, clock, universe, false);
            check(!players.contains(player), "player " + player + " is aboard a craft and has a place");
            check(universe.players().put(player, place) == null, "player " + player + " has two places");
        }
        ListTag left = list(data, "Left", Tag.TAG_COMPOUND);
        for (int i = 0; i < left.size(); i++) {
            CompoundTag entry = left.getCompound(i);
            Place place = readPlace(entry, clock, universe, true);
            ListTag things = list(entry, "Things", Tag.TAG_COMPOUND);
            check(!things.isEmpty(), "Things is empty");
            List<LeftGroup.Thing> read = new ArrayList<>();
            for (int j = 0; j < things.size(); j++) {
                CompoundTag thing = things.getCompound(j);
                require(thing, "Entity", Tag.TAG_COMPOUND);
                CompoundTag entity = thing.getCompound("Entity");
                require(entity, "id", Tag.TAG_STRING);
                read.add(new LeftGroup.Thing(vec(thing, "Offset"), entity));
            }
            universe.left().add(new LeftGroup(place, read));
        }
        readIds(data, "Taken", universe.taken());
        return universe;
    }

    private static void readIds(CompoundTag data, String key, Set<UUID> into) {
        for (Tag id : list(data, key, Tag.TAG_INT_ARRAY)) {
            check(((IntArrayTag) id).getAsIntArray().length == 4, key + " holds a non-UUID");
            into.add(NbtUtils.loadUUID(id));
        }
    }

    private static StructureRecord readStructure(CompoundTag tag, long clock) {
        double[] a = doubles(tag, "Anchor", 3);
        StructureRecord structure = new StructureRecord(
                uuid(tag, "Id"), readTrajectory(tag, clock), new Vector3(a[0], a[1], a[2]));
        ListTag blocks = list(tag, "Blocks", Tag.TAG_COMPOUND);
        check(!blocks.isEmpty(), "Blocks is empty");
        for (int i = 0; i < blocks.size(); i++) {
            int[] min = corner(blocks.getCompound(i), "Min");
            int[] max = corner(blocks.getCompound(i), "Max");
            for (int axis = 0; axis < 3; axis++) {
                check(min[axis] <= max[axis], "Min exceeds Max");
            }
            check(min[0] >> 4 == max[0] >> 4 && min[2] >> 4 == max[2] >> 4, "a box is not within one chunk");
            StructureRecord.Box box = new StructureRecord.Box(min[0], min[1], min[2], max[0], max[1], max[2]);
            long chunk = StructureRecord.chunkOf(box);
            check(!structure.blocks().containsKey(chunk), "a chunk has two boxes");
            structure.setBlocks(chunk, box);
        }
        return structure;
    }

    private static int[] corner(CompoundTag tag, String key) {
        require(tag, key, Tag.TAG_INT_ARRAY);
        int[] corner = tag.getIntArray(key);
        check(corner.length == 3, key + " does not hold 3 numbers");
        return corner;
    }

    private static Place readPlace(CompoundTag tag, long clock, Universe universe, boolean left) {
        int kinds = 0;
        for (String kind : new String[] {"Trajectory", "With", "Position"}) {
            kinds += tag.contains(kind) ? 1 : 0;
        }
        check(kinds == 1 && (left || !tag.contains("Position")), "a place is not of exactly one kind");
        if (tag.contains("Trajectory")) {
            return new Place.Coasting(readTrajectory(tag, clock));
        }
        if (tag.contains("Position")) {
            return new Place.At(vec(tag, "Position"));
        }
        UUID object = uuid(tag, "With");
        check(universe.craft(object).isPresent() || universe.structures().containsKey(object),
                "a place is with " + object + ", which is not in the file");
        return new Place.With(object, left ? Vec.ZERO : vec(tag, "Offset"));
    }

    private static Vec vec(CompoundTag tag, String key) {
        double[] v = doubles(tag, key, 3);
        return new Vec(v[0], v[1], v[2]);
    }

    private static CraftRecord readCraft(CompoundTag tag, long clock, int format) {
        CraftRecord craft = new CraftRecord(uuid(tag, "Id"));
        value(tag, "Representation", REPRESENTATION);
        boolean orbiting = tag.contains("Trajectory");
        if (format == 1 || !orbiting) {
            // Format 1 gave an orbiting craft a position too, which means nothing any more.
            value(tag, "Dimension", DIMENSION);
            craft.setLocation(new Location.InDimension(SpaceDimension.KEY, vec(tag, "Position")));
        } else {
            check(!tag.contains("Dimension") && !tag.contains("Position"), "a craft is in two places");
        }
        double[] q = doubles(tag, "Rotation", 4);
        double length = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        check(Math.abs(length - 1) <= 1e-6, "Rotation is not of length 1");
        craft.setRotation(new Quat(q[0], q[1], q[2], q[3]).normalized());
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
        if (orbiting) {
            craft.setLocation(new Location.Orbiting(readTrajectory(tag, clock)));
        }
        return craft;
    }

    /** What {@code holder} has under {@code Trajectory}. */
    private static CoastingOrbit readTrajectory(CompoundTag holder, long clock) {
        require(holder, "Trajectory", Tag.TAG_COMPOUND);
        CompoundTag tag = holder.getCompound("Trajectory");
        require(tag, "Version", Tag.TAG_INT);
        check(tag.getInt("Version") == TRAJECTORY_VERSION, "Version is " + tag.getInt("Version"));
        value(tag, "Model", MODEL);
        require(tag, "Body", Tag.TAG_STRING);
        require(tag, "Time", Tag.TAG_LONG);
        long time = tag.getLong("Time");
        // Up to one tick ahead of the clock. Much further, and computing the hops in between
        // would stall the server.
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
