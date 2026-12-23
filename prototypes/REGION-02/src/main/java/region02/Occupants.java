package region02;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import region02.math.Decisions;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;

/**
 * Who sits where and who floats where, kept up to date as it changes, because the game records
 * neither: a player who leaves is unseated before their data is saved, and seats are not saved.
 */
public final class Occupants implements CraftEntity.SeatListener {
    /** A returning player's craft has this long to reach their client before they are seated. */
    private static final int SEAT_AFTER = 40;
    private static final int GIVE_UP = 600;

    /** Where a returning floating player was put: the region, the time, and native position and velocity. */
    public record Placed(UUID region, long t, NativeState at) {}

    private final RegionManager manager;
    private final Map<UUID, Placed> placed = new LinkedHashMap<>();
    /** Players being logged out: their seats are not given up. */
    private final Set<UUID> leaving = new HashSet<>();
    /** Returning players not yet put back, and how many ticks each has waited. */
    private final Map<UUID, Integer> arriving = new LinkedHashMap<>();

    Occupants(RegionManager manager) {
        this.manager = manager;
    }

    public Optional<Placed> placed(UUID player) {
        return Optional.ofNullable(placed.get(player));
    }

    public boolean settled() {
        return arriving.isEmpty();
    }

    @Override
    public void seatChanged(CraftEntity craft, int seat, UUID previous, UUID rider) {
        if (manager.halted()) {
            return;
        }
        Registry registry = manager.registry();
        if (rider != null) {
            registry.seats.put(rider, new Registry.Seat(craft.craftId(), seat));
            registry.floating.remove(rider);
        } else if (previous == null || manager.stopping() || leaving.contains(previous)
                || !registry.seats.remove(previous, new Registry.Seat(craft.craftId(), seat))) {
            return;
        }
        registry.write();
        manager.event(registry.regionOf(craft.craftId()).orElse(null), "seat", "craft=" + craft.craftId() + ";seat="
                + seat + ";from=" + previous + ";to=" + rider);
    }

    /** Before the product's own handler unseats them. */
    void loggingOut(ServerPlayer player) {
        UUID id = player.getUUID();
        arriving.remove(id);
        leaving.add(id);
        if (manager.halted()) {
            return;
        }
        Registry registry = manager.registry();
        if (!registry.seats.containsKey(id)) {
            Optional<Registry.Floating> floating = manager.floatingState(player);
            floating.ifPresentOrElse(f -> registry.floating.put(id, f), () -> registry.floating.remove(id));
        }
        registry.write();
    }

    void loggedIn(ServerPlayer player) {
        UUID id = player.getUUID();
        leaving.remove(id);
        if (manager.registry().seats.containsKey(id) || manager.registry().floating.containsKey(id)) {
            arriving.put(id, 0);
        }
    }

    /** Refreshes the records of the players floating now, so that an abrupt stop finds them recent. */
    void recordFloating() {
        Registry registry = manager.registry();
        for (ServerPlayer player : manager.space().players()) {
            UUID id = player.getUUID();
            if (arriving.containsKey(id) || registry.seats.containsKey(id)) {
                continue;
            }
            Optional<Registry.Floating> floating = manager.floatingState(player);
            if (floating.isPresent()) {
                registry.floating.put(id, floating.get());
                manager.markDirty();
            } else if (registry.floating.remove(id) != null) {
                manager.markDirty();
            }
        }
    }

    void tick() {
        for (UUID id : List.copyOf(arriving.keySet())) {
            ServerPlayer player = manager.server().getPlayerList().getPlayer(id);
            if (player == null) {
                arriving.remove(id);
                continue;
            }
            int waited = arriving.merge(id, 1, Integer::sum);
            Registry.Seat seat = manager.registry().seats.get(id);
            boolean done = seat != null ? reseat(player, seat, waited) : refloat(player);
            if (done || waited > GIVE_UP) {
                if (!done) {
                    manager.event(null, "arrival-failed", "player=" + id);
                }
                arriving.remove(id);
            }
        }
    }

    private boolean reseat(ServerPlayer player, Registry.Seat seat, int waited) {
        Optional<Region> region = manager.registry().regionOf(seat.craft());
        Optional<Vec3> at = manager.mapped(seat.craft(), manager.now());
        if (region.isEmpty() || at.isEmpty()) {
            manager.event(null, "arrival", "player=" + player.getUUID() + ";outcome=craft-gone");
            manager.registry().seats.remove(player.getUUID());
            return true;
        }
        BlockPos pos = BlockPos.containing(at.get());
        manager.space().getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (player.level() != manager.space() || player.position().distanceTo(at.get()) > 16) {
            player.teleportTo(manager.space(), at.get().x, at.get().y + 3, at.get().z, player.getYRot(),
                    player.getXRot());
            manager.moved(player);
        }
        CraftEntity craft = manager.entity(seat.craft());
        if (waited < SEAT_AFTER || craft == null) {
            // Held where the craft is until they can sit down.
            if (waited > 1 && player.position().distanceTo(at.get()) > 8) {
                player.connection.teleport(at.get().x, at.get().y + 3, at.get().z, player.getYRot(),
                        player.getXRot());
            }
            return false;
        }
        if (craft.seatOf(player) == seat.seat() && player.getVehicle() == craft) {
            return true;
        }
        String refusal = craft.board(player, seat.seat());
        if (refusal != null) {
            return false;
        }
        manager.event(region.get(), "arrival", "player=" + player.getUUID() + ";outcome=seated;craft=" + seat.craft()
                + ";seat=" + seat.seat() + ";ticks=" + waited);
        return true;
    }

    /** Puts a floating player where the astronomical position they left at has coasted to. */
    private boolean refloat(ServerPlayer player) {
        Registry registry = manager.registry();
        Registry.Floating record = registry.floating.get(player.getUUID());
        if (record == null) {
            return true;
        }
        long now = manager.now();
        AstroState state = RegionManager.at(record.state(), now);
        // The region of the member they are now astronomically nearest to; a merge or a split may have
        // carried their companions out of the region they left.
        Optional<Region> region = Optional.empty();
        double least = 128;
        for (Decisions.RegionView view : manager.views(now)) {
            for (Decisions.Member member : view.members()) {
                Decisions.Separation apart = Decisions.separation(state, member.state());
                double distance = Math.hypot(apart.horizontal(), apart.vertical());
                if (distance <= least) {
                    least = distance;
                    region = Optional.of(registry.regions.get(view.id()));
                }
            }
        }
        if (region.isEmpty()) {
            region = registry.survivorOf(record.region());
        }
        Optional<AstroState> origin = region.flatMap(r -> r.originAt(now));
        if (origin.isEmpty()) {
            manager.event(null, "arrival", "player=" + player.getUUID() + ";outcome=no-region");
            registry.floating.remove(player.getUUID());
            return true;
        }
        NativeState there = new RegionFrame(region.get().anchor(), origin.get()).toNative(state);
        player.teleportTo(manager.space(), there.position().x(), there.position().y(), there.position().z(),
                player.getYRot(), player.getXRot());
        player.setDeltaMovement(there.velocity().x() / 20, there.velocity().y() / 20, there.velocity().z() / 20);
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        manager.moved(player);
        registry.floating.remove(player.getUUID());
        placed.put(player.getUUID(), new Placed(region.get().id(), now, there));
        manager.event(region.get(), "arrival", "player=" + player.getUUID() + ";outcome=floating;native="
                + there.position().x() + " " + there.position().y() + " " + there.position().z());
        return true;
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Events {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                RegionManager.running(player.server).ifPresent(m -> m.occupants.loggingOut(player));
            }
        }

        @SubscribeEvent
        static void login(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                RegionManager.running(player.server).ifPresent(m -> m.occupants.loggedIn(player));
            }
        }

        private Events() {}
    }
}
