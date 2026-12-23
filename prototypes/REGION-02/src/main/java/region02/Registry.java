package region02;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import region02.math.Thresholds;
import spacemod.craft.OrbitTag;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/**
 * The prototype's own records, in {@code <world>/region02/registry.dat}: which regions there are,
 * which region every member craft is in, who sits where, and any transfer in progress. Written
 * synchronously (temporary file, forced to disk, renamed over the old one), so that what a restart
 * finds is exactly what had been written when the server stopped.
 */
public final class Registry {
    /** What is needed to find a member craft again, or to make it again if its chunk never got to disk. */
    public static final class CraftRecord {
        /** The craft entity's whole save data, position and UUID included, as last noted. */
        CompoundTag snapshot = new CompoundTag();
        /** The orbit anchor last noted, as {@link OrbitTag} writes it. */
        CompoundTag orbit = new CompoundTag();
        /** Chunks the craft has been in lately, newest last. */
        final Set<Long> places = new LinkedHashSet<>();

        public CompoundTag orbit() {
            return orbit;
        }

        public Set<Long> places() {
            return places;
        }
    }

    public record Seat(UUID craft, int seat) {}

    /** A floating player: the region they are in and where that puts them astronomically. */
    public record Floating(UUID region, AstroState state) {}

    /** A frame a region is to have: its anchor and the state its reference passes through. */
    public record Frame(Vector3 anchor, AstroState origin) {}

    /**
     * A transfer under way. {@code craft} go from region {@code source} to {@code destination}, which
     * gets {@code frame}; {@code relabel}, if present, is a new frame for the source that moves nothing.
     */
    public record Journal(UUID id, String kind, String procedure, UUID source, UUID destination, long createdT,
            boolean distantSlot, Frame frame, Frame relabel, List<UUID> craft, Map<UUID, Floating> floating) {}

    private final Path file;
    final Map<UUID, Region> regions = new LinkedHashMap<>();
    /** Retired region ID to the region it was merged into, or to itself if it was simply reclaimed. */
    final Map<UUID, UUID> retired = new LinkedHashMap<>();
    final Map<UUID, CraftRecord> craft = new LinkedHashMap<>();
    final Set<UUID> destroyed = new LinkedHashSet<>();
    /** Player to seat. */
    final Map<UUID, Seat> seats = new LinkedHashMap<>();
    final Map<UUID, Floating> floating = new LinkedHashMap<>();
    final List<Journal> journal = new ArrayList<>();
    /** A staged near merge under way: absorbed region to survivor. */
    final Map<UUID, UUID> merging = new LinkedHashMap<>();
    Thresholds thresholds = Thresholds.DEFAULT;
    String procedure = "near";
    boolean mitigation = true;
    private long writes;

    private Registry(Path file) {
        this.file = file;
    }

    /** The registry in {@code file}, or an empty one if there is none. */
    public static Registry load(Path file) {
        Registry registry = new Registry(file);
        if (Files.exists(file)) {
            try {
                registry.read(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return registry;
    }

    public void write() {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            NbtIo.writeCompressed(save(), temporary);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            writes++;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public long writes() {
        return writes;
    }

    public Path file() {
        return file;
    }

    public Map<UUID, Region> regions() {
        return regions;
    }

    public Map<UUID, UUID> retired() {
        return retired;
    }

    public Map<UUID, CraftRecord> craft() {
        return craft;
    }

    public Map<UUID, Seat> seats() {
        return seats;
    }

    public Map<UUID, Floating> floating() {
        return floating;
    }

    public List<Journal> journal() {
        return journal;
    }

    public Optional<Region> regionOf(UUID craftId) {
        for (Region region : regions.values()) {
            if (region.members.contains(craftId)) {
                return Optional.of(region);
            }
        }
        return Optional.empty();
    }

    /** The region that now holds what {@code region} held, following the merges it went into. */
    public Optional<Region> survivorOf(UUID region) {
        UUID id = region;
        for (int i = 0; i <= retired.size(); i++) {
            Region live = regions.get(id);
            if (live != null) {
                return Optional.of(live);
            }
            UUID next = retired.get(id);
            if (next == null || next.equals(id)) {
                return Optional.empty();
            }
            id = next;
        }
        return Optional.empty();
    }

    /** How many regions a member craft is in; every tick boundary this must be one. */
    public int membershipCount(UUID craftId) {
        return (int) regions.values().stream().filter(r -> r.members.contains(craftId)).count();
    }

    /** What the records say is to be found after a restart: every journalled transfer carried through. */
    public Registry expected() {
        List.copyOf(journal).forEach(this::commit);
        return this;
    }

    /**
     * Carries a journalled transfer's membership through: the destination exists with its frame and
     * has the craft, the source has not, and an emptied source is retired into it.
     */
    void commit(Journal entry) {
        Region source = regions.get(entry.source);
        Region destination = regions.get(entry.destination);
        if (destination == null) {
            destination = new Region(entry.destination, entry.createdT, entry.frame.anchor, entry.frame.origin,
                    entry.distantSlot);
            regions.put(destination.id(), destination);
        } else {
            destination.frame(entry.frame.anchor, entry.frame.origin);
        }
        if (source != null && source != destination) {
            source.members.removeAll(entry.craft);
            if (entry.relabel != null) {
                source.frame(entry.relabel.anchor, entry.relabel.origin);
            }
        }
        destination.members.addAll(entry.craft);
        if (source != null && source != destination && source.members.isEmpty()) {
            regions.remove(source.id());
            retired.put(source.id(), destination.id());
        }
        floating.putAll(entry.floating);
        journal.removeIf(j -> j.id.equals(entry.id));
    }

    // Encoding.

    private CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag regionList = new ListTag();
        for (Region region : regions.values()) {
            CompoundTag r = new CompoundTag();
            r.putUUID("Id", region.id());
            r.putLong("Created", region.createdT());
            r.putBoolean("Distant", region.distantSlot());
            vector(r, "Anchor", region.anchor());
            r.put("Origin", OrbitTag.encode(region.origin()));
            r.put("Members", ids(region.members));
            regionList.add(r);
        }
        tag.put("Regions", regionList);
        ListTag retiredList = new ListTag();
        retired.forEach((id, into) -> {
            CompoundTag r = new CompoundTag();
            r.putUUID("Id", id);
            r.putUUID("Into", into);
            retiredList.add(r);
        });
        tag.put("Retired", retiredList);
        ListTag craftList = new ListTag();
        craft.forEach((id, record) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", id);
            c.put("Snapshot", record.snapshot);
            c.put("Orbit", record.orbit);
            c.putLongArray("Places", record.places.stream().mapToLong(Long::longValue).toArray());
            craftList.add(c);
        });
        tag.put("Craft", craftList);
        tag.put("Destroyed", ids(destroyed));
        ListTag seatList = new ListTag();
        seats.forEach((player, seat) -> {
            CompoundTag s = new CompoundTag();
            s.putUUID("Player", player);
            s.putUUID("Craft", seat.craft);
            s.putInt("Seat", seat.seat);
            seatList.add(s);
        });
        tag.put("Seats", seatList);
        tag.put("Floating", floatingList(floating));
        ListTag journalList = new ListTag();
        for (Journal j : journal) {
            CompoundTag e = new CompoundTag();
            e.putUUID("Id", j.id);
            e.putString("Kind", j.kind);
            e.putString("Procedure", j.procedure);
            e.putUUID("Source", j.source);
            e.putUUID("Destination", j.destination);
            e.putLong("Created", j.createdT);
            e.putBoolean("Distant", j.distantSlot);
            e.put("Frame", frame(j.frame));
            if (j.relabel != null) {
                e.put("Relabel", frame(j.relabel));
            }
            e.put("Craft", ids(j.craft));
            e.put("Floating", floatingList(j.floating));
            journalList.add(e);
        }
        tag.put("Journal", journalList);
        ListTag mergingList = new ListTag();
        merging.forEach((from, into) -> {
            CompoundTag m = new CompoundTag();
            m.putUUID("Id", from);
            m.putUUID("Into", into);
            mergingList.add(m);
        });
        tag.put("Merging", mergingList);
        CompoundTag settings = new CompoundTag();
        settings.putDouble("MergeH", thresholds.mergeHorizontal());
        settings.putDouble("MergeV", thresholds.mergeVertical());
        settings.putDouble("SplitH", thresholds.splitHorizontal());
        settings.putDouble("SplitV", thresholds.splitVertical());
        settings.putBoolean("Projected", thresholds.projected());
        settings.putDouble("MinSeconds", thresholds.minSeconds());
        settings.putString("Procedure", procedure);
        settings.putBoolean("Mitigation", mitigation);
        tag.put("Settings", settings);
        return tag;
    }

    private void read(CompoundTag tag) {
        for (CompoundTag r : list(tag, "Regions")) {
            Region region = new Region(r.getUUID("Id"), r.getLong("Created"), vector(r, "Anchor"),
                    state(r.getCompound("Origin")), r.getBoolean("Distant"));
            region.members.addAll(ids(r, "Members"));
            regions.put(region.id(), region);
        }
        list(tag, "Retired").forEach(r -> retired.put(r.getUUID("Id"), r.getUUID("Into")));
        for (CompoundTag c : list(tag, "Craft")) {
            CraftRecord record = new CraftRecord();
            record.snapshot = c.getCompound("Snapshot");
            record.orbit = c.getCompound("Orbit");
            for (long place : c.getLongArray("Places")) {
                record.places.add(place);
            }
            craft.put(c.getUUID("Id"), record);
        }
        destroyed.addAll(ids(tag, "Destroyed"));
        list(tag, "Seats").forEach(s -> seats.put(s.getUUID("Player"), new Seat(s.getUUID("Craft"),
                s.getInt("Seat"))));
        floating.putAll(floating(tag, "Floating"));
        for (CompoundTag e : list(tag, "Journal")) {
            journal.add(new Journal(e.getUUID("Id"), e.getString("Kind"), e.getString("Procedure"),
                    e.getUUID("Source"), e.getUUID("Destination"), e.getLong("Created"), e.getBoolean("Distant"),
                    frame(e.getCompound("Frame")), e.contains("Relabel") ? frame(e.getCompound("Relabel")) : null,
                    ids(e, "Craft"), floating(e, "Floating")));
        }
        list(tag, "Merging").forEach(m -> merging.put(m.getUUID("Id"), m.getUUID("Into")));
        CompoundTag s = tag.getCompound("Settings");
        thresholds = new Thresholds(s.getDouble("MergeH"), s.getDouble("MergeV"), s.getDouble("SplitH"),
                s.getDouble("SplitV"), s.getBoolean("Projected"), s.getDouble("MinSeconds"));
        procedure = s.getString("Procedure");
        mitigation = s.getBoolean("Mitigation");
    }

    private static List<CompoundTag> list(CompoundTag tag, String name) {
        ListTag list = tag.getList(name, Tag.TAG_COMPOUND);
        List<CompoundTag> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(list.getCompound(i));
        }
        return out;
    }

    private static ListTag ids(Iterable<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            list.add(tag);
        }
        return list;
    }

    private static List<UUID> ids(CompoundTag tag, String name) {
        return list(tag, name).stream().map(c -> c.getUUID("Id")).toList();
    }

    private static void vector(CompoundTag tag, String name, Vector3 v) {
        tag.putDouble(name + "X", v.x());
        tag.putDouble(name + "Y", v.y());
        tag.putDouble(name + "Z", v.z());
    }

    private static Vector3 vector(CompoundTag tag, String name) {
        return new Vector3(tag.getDouble(name + "X"), tag.getDouble(name + "Y"), tag.getDouble(name + "Z"));
    }

    private static AstroState state(CompoundTag tag) {
        return OrbitTag.decode(tag).anchor();
    }

    private static CompoundTag encode(AstroState state) {
        return OrbitTag.encode(new spacemod.coast.CoastingOrbit(state, spacemod.coast.Bodies.CATALOG));
    }

    private static CompoundTag frame(Frame frame) {
        CompoundTag tag = new CompoundTag();
        vector(tag, "Anchor", frame.anchor);
        tag.put("Origin", encode(frame.origin));
        return tag;
    }

    private static Frame frame(CompoundTag tag) {
        return new Frame(vector(tag, "Anchor"), state(tag.getCompound("Origin")));
    }

    private static ListTag floatingList(Map<UUID, Floating> floating) {
        ListTag list = new ListTag();
        floating.forEach((player, f) -> {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Player", player);
            tag.putUUID("Region", f.region);
            tag.put("State", encode(f.state));
            list.add(tag);
        });
        return list;
    }

    private static Map<UUID, Floating> floating(CompoundTag tag, String name) {
        Map<UUID, Floating> out = new LinkedHashMap<>();
        list(tag, name).forEach(f -> out.put(f.getUUID("Player"),
                new Floating(f.getUUID("Region"), state(f.getCompound("State")))));
        return out;
    }
}
