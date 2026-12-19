package region02;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;

/**
 * Run once after the registry is read. A transfer found in the journal is carried to its end: its
 * destination and craft are known, and every position is computed from them, so doing it again is
 * harmless. Then every member craft is found, made again from the records if its chunk never
 * reached the disk, reduced to one if two copies did, and put where it belongs.
 */
public final class Recovery {
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("region02_recovery", Comparator.comparingLong(ChunkPos::toLong), 40);
    private static final int WAIT_LIMIT = 400;

    public record Report(List<String> rolledForward, int copiesRemoved, int remade, int ticks) {}

    private enum Phase { IDLE, JOURNAL, LOADING, DONE }

    private final RegionManager manager;
    private Phase phase = Phase.IDLE;
    private final Set<Long> chunks = new LinkedHashSet<>();
    private final List<String> rolledForward = new ArrayList<>();
    private int ticks;
    private Report report;

    Recovery(RegionManager manager) {
        this.manager = manager;
    }

    void begin() {
        phase = Phase.JOURNAL;
    }

    public boolean done() {
        return phase == Phase.IDLE || phase == Phase.DONE;
    }

    public Optional<Report> report() {
        return Optional.ofNullable(report);
    }

    void tick() {
        Registry registry = manager.registry();
        ServerLevel space = manager.space();
        space.resetEmptyTime();
        if (phase == Phase.JOURNAL) {
            for (Registry.Journal entry : List.copyOf(registry.journal)) {
                registry.commit(entry);
                rolledForward.add(entry.kind() + " " + entry.source() + " -> " + entry.destination());
                manager.event(registry.regions.get(entry.destination()), "rolled-forward", "id=" + entry.id()
                        + ";kind=" + entry.kind() + ";source=" + entry.source() + ";destination="
                        + entry.destination());
            }
            long now = manager.now();
            for (Region region : registry.regions.values()) {
                for (UUID id : region.members) {
                    Registry.CraftRecord record = registry.craft.get(id);
                    if (record != null) {
                        chunks.addAll(record.places);
                    }
                    manager.mapped(id, now).ifPresent(at -> chunks.add(new ChunkPos(BlockPos.containing(at)).toLong()));
                }
            }
            phase = Phase.LOADING;
        }
        boolean loaded = true;
        for (long key : chunks) {
            ChunkPos chunk = new ChunkPos(key);
            space.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
            space.getChunk(chunk.x, chunk.z);
            loaded &= space.areEntitiesLoaded(key);
        }
        // Two extra ticks: entities join the level on the tick after their chunk's are read.
        ticks++;
        if ((!loaded || ticks < 4) && ticks < WAIT_LIMIT) {
            return;
        }
        finish(space, registry);
    }

    private void finish(ServerLevel space, Registry registry) {
        int removed = 0;
        int remade = 0;
        long now = manager.now();
        for (CraftEntity stray : new ArrayList<>(space.getEntities(CraftEntities.CRAFT.get(),
                c -> registry.destroyed.contains(c.craftId())))) {
            stray.discard();
            removed++;
        }
        for (Region region : registry.regions.values()) {
            for (UUID id : region.members) {
                List<CraftEntity> copies = new ArrayList<>(space.getEntities(CraftEntities.CRAFT.get(),
                        c -> !c.isRemoved() && c.craftId().equals(id)));
                copies.sort(Comparator.comparingLong(
                        (CraftEntity c) -> c.orbit().map(o -> o.anchor().t()).orElse(Long.MIN_VALUE)).reversed());
                for (CraftEntity extra : copies.subList(Math.min(1, copies.size()), copies.size())) {
                    extra.discard();
                    removed++;
                }
                Registry.CraftRecord record = registry.craft.get(id);
                CraftEntity craft = copies.isEmpty() ? null : copies.get(0);
                if (craft == null && record != null) {
                    craft = CraftEntities.CRAFT.get().create(space);
                    craft.load(record.snapshot.copy());
                    manager.refresh(craft);
                    Vec3 at = manager.mapped(id, now).orElse(craft.position());
                    craft.setPos(at);
                    if (space.addFreshEntity(craft)) {
                        remade++;
                        manager.event(region, "remade", "craft=" + id);
                    } else {
                        manager.event(region, "remake-refused", "craft=" + id);
                        continue;
                    }
                }
                if (craft == null) {
                    manager.event(region, "lost", "craft=" + id);
                    continue;
                }
                manager.refresh(craft);
                Vec3 at = manager.mapped(id, now).orElse(null);
                if (at != null) {
                    space.getChunk(BlockPos.containing(at));
                    craft.setPos(at);
                    manager.note(craft);
                }
            }
        }
        registry.write();
        phase = Phase.DONE;
        report = new Report(List.copyOf(rolledForward), removed, remade, ticks);
        manager.event(null, "recovered", "rolled_forward=" + rolledForward.size() + ";copies_removed=" + removed
                + ";remade=" + remade + ";ticks=" + ticks + ";chunks=" + chunks.size());
    }
}
