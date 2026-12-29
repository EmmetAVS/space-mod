package spacemod.universe;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import spacemod.craft.math.Vec;

/** Things that are not in the world, at fixed places relative to each other (REGION-04 R6). */
public final class LeftGroup {
    /**
     * @param offset from the point of the group's place, in the craft's axes beside a craft and in
     *     Minecraft's otherwise
     * @param entity as Minecraft saves it, with whatever rides it. Never changed: it may be waiting
     *     to be written
     * @param saved both as the universe file has them, made once: there may be very many things, and
     *     every write needs them all
     */
    public record Thing(Vec offset, CompoundTag entity, CompoundTag saved) {
        public Thing(Vec offset, CompoundTag entity) {
            this(offset, entity, UniverseFile.write(offset, entity));
        }
    }

    /** Names the group while the server runs. Not saved. */
    private final UUID id = UUID.randomUUID();
    private Place place;
    private final List<Thing> things;

    public LeftGroup(Place place, List<Thing> things) {
        this.place = place;
        this.things = new ArrayList<>(things);
    }

    public UUID id() {
        return id;
    }

    public Place place() {
        return place;
    }

    public void setPlace(Place newPlace) {
        place = newPlace;
    }

    public List<Thing> things() {
        return things;
    }
}
