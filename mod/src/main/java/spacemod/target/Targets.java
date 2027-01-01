package spacemod.target;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.SpaceMod;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.instruments.TrackedSet;
import spacemod.region.Member;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/**
 * What each pilot tracks and what their client is told of it (UI-06 R1, R2). Held in memory only and
 * changes nothing in the world. Server thread only.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class Targets {
    /** How often an open computer is told its contacts (ticks). */
    private static final int LIST_TICKS = 5;

    public record Target(boolean player, UUID id, String name) {}

    /** Told of each loss as it is reported to a pilot, for tests: a test player's connection takes no message. */
    public static volatile BiConsumer<UUID, ContactLost> onLost = (pilot, lost) -> {};

    /** A contact is its ID and whether it is a player; its name is for the message about its loss. */
    private static final Map<UUID, TrackedSet<Target>> TRACKED = new HashMap<>();
    /** Pilots whose computer screen is open. */
    private static final Set<UUID> OPEN = new HashSet<>();
    /** Pilots whose client shows tracked contacts. */
    private static final Set<UUID> SHOWING = new HashSet<>();

    /** By channel, 0 to 7. */
    public static NavigableMap<Integer, Target> tracked(ServerPlayer pilot) {
        TrackedSet<Target> set = TRACKED.get(pilot.getUUID());
        return set == null ? Collections.emptyNavigableMap() : set.entries();
    }

    public static Optional<Target> primary(ServerPlayer pilot) {
        return Optional.ofNullable(TRACKED.get(pilot.getUUID())).flatMap(TrackedSet::primary);
    }

    /** The orbiting craft that the player pilots, or null. */
    private static CraftEntity piloted(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.level().dimension() == SpaceDimension.KEY
                && player.getVehicle() instanceof CraftEntity craft && craft.isAlive() && craft.seatOf(player) == 0
                && craft.orbit().isPresent() ? craft : null;
    }

    static boolean handle(ServerPlayer player, ComputerRequest request) {
        if (request.action() == ComputerRequest.Action.CLOSE) {
            OPEN.remove(player.getUUID());
            return true;
        }
        CraftEntity craft = piloted(player);
        RegionManager regions = RegionManager.of(player.server);
        if (craft == null || craft.getId() != request.entityId() || regions == null) {
            return false;
        }
        TrackedSet<Target> set = TRACKED.computeIfAbsent(player.getUUID(), id -> new TrackedSet<>());
        switch (request.action()) {
            case OPEN -> OPEN.add(player.getUUID());
            case MARK, PRIMARY -> {
                Optional<Target> found = Contacts.of(player.server, regions, player).stream()
                        .filter(contact -> request.target().filter(contact.id()::equals).isPresent()).findFirst()
                        .map(contact -> new Target(contact.player(), contact.id(), contact.name()));
                if (found.isEmpty() || !(request.action() == ComputerRequest.Action.MARK
                        ? set.mark(found.get()) : set.makePrimary(found.get()))) {
                    return false;
                }
            }
            case UNMARK -> set.entries().values().stream()
                    .filter(target -> request.target().filter(target.id()::equals).isPresent()).findFirst()
                    .ifPresent(set::unmark);
            case CLEAR -> set.clear();
            case CLOSE -> throw new IllegalStateException();
        }
        show(player, regions);
        if (request.action() == ComputerRequest.Action.OPEN) {
            send(player, new ContactList(list(player.server, regions, player)));
        }
        return true;
    }

    /** What an open computer is told: nothing for anyone but a pilot of an orbiting craft. */
    public static List<TargetUpdate.Content> list(MinecraftServer server, RegionManager regions,
            ServerPlayer pilot) {
        AstroState own = own(server, pilot);
        if (own == null) {
            return List.of();
        }
        long now = Universe.of(server).micros();
        return Contacts.of(server, regions, pilot).stream().map(contact -> content(own, now, contact)).toList();
    }

    /** What the pilot's client is shown of their tracked contacts now. */
    public static TargetUpdate update(MinecraftServer server, RegionManager regions, ServerPlayer pilot) {
        TrackedSet<Target> set = TRACKED.get(pilot.getUUID());
        AstroState own = set == null || set.isEmpty() ? null : own(server, pilot);
        List<TargetUpdate.Tracked> shown = new ArrayList<>();
        if (own != null) {
            long now = Universe.of(server).micros();
            set.entries().forEach((channel, target) -> Contacts
                    .find(server, regions, pilot, target.player(), target.id())
                    .ifPresent(contact -> shown.add(new TargetUpdate.Tracked(channel, content(own, now, contact)))));
        }
        return new TargetUpdate(shown, shown.isEmpty() ? -1 : set.primaryChannel());
    }

    /** The state of the piloted craft, or null. */
    private static AstroState own(MinecraftServer server, ServerPlayer pilot) {
        CraftEntity craft = piloted(pilot);
        Universe universe = Universe.of(server);
        CraftRecord record = craft == null ? null : universe.craft(craft.craftId()).orElse(null);
        return record != null && record.orbit() != null
                && record.orbit().stateAt(universe.micros()) instanceof CoastingOrbit.At at ? at.state() : null;
    }

    private static TargetUpdate.Content content(AstroState own, long now, Contacts.Contact contact) {
        AstroState there = Member.in(own.body(), contact.state());
        return new TargetUpdate.Content(contact.player(), contact.id(), contact.name(), now,
                NativeAxes.toNative(there.state().position().minus(own.state().position())),
                NativeAxes.toNative(there.state().velocity().minus(own.state().velocity())));
    }

    /** Once a tick, after the region manager has moved everything. */
    public static void tick(MinecraftServer server, RegionManager regions) {
        Set<UUID> pilots = new LinkedHashSet<>(TRACKED.keySet());
        pilots.addAll(OPEN);
        pilots.addAll(SHOWING);
        for (UUID id : pilots) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                forget(id);
                continue;
            }
            if (!player.isAlive() || player.level().dimension() != SpaceDimension.KEY) {
                TRACKED.remove(id);
            }
            TrackedSet<Target> set = TRACKED.get(id);
            if (set != null) {
                for (Target target : List.copyOf(set.entries().values())) {
                    if (Contacts.find(server, regions, player, target.player(), target.id()).isEmpty()) {
                        ContactLost lost = new ContactLost(set.channelOf(target), target.name());
                        set.unmark(target);
                        onLost.accept(id, lost);
                        send(player, lost);
                    }
                }
                if (set.isEmpty()) {
                    TRACKED.remove(id);
                }
            }
            show(player, regions);
            if (OPEN.contains(id)) {
                if (piloted(player) == null) {
                    OPEN.remove(id);
                } else if (server.getTickCount() % LIST_TICKS == 0) {
                    send(player, new ContactList(list(server, regions, player)));
                }
            }
        }
    }

    private static void show(ServerPlayer player, RegionManager regions) {
        TargetUpdate update = update(player.server, regions, player);
        boolean any = !update.tracked().isEmpty();
        boolean changed = any ? SHOWING.add(player.getUUID()) : SHOWING.remove(player.getUUID());
        if (any || changed) {
            send(player, update);
        }
    }

    private static void send(ServerPlayer player, CustomPacketPayload message) {
        // Not every connection has the channel; game tests log players in without one.
        if (player.connection.hasChannel(message.type())) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    private static void forget(UUID pilot) {
        TRACKED.remove(pilot);
        OPEN.remove(pilot);
        SHOWING.remove(pilot);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        TRACKED.clear();
        OPEN.clear();
        SHOWING.clear();
    }

    private Targets() {}
}
