package spacemod.target;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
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
import spacemod.region.Member;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/**
 * Each pilot's chosen target and what their client is told of it (UI-05). Held in memory only and
 * changes nothing in the world. Server thread only.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class Targets {
    /** How often an open computer is told its contacts (ticks). */
    private static final int LIST_TICKS = 5;

    public record Target(boolean player, UUID id, String name) {}

    private static final Map<UUID, Target> SELECTED = new HashMap<>();
    /** Pilots whose computer screen is open. */
    private static final Set<UUID> OPEN = new HashSet<>();
    /** Pilots whose client shows a target. */
    private static final Set<UUID> SHOWING = new HashSet<>();

    public static Optional<Target> selected(ServerPlayer pilot) {
        return Optional.ofNullable(SELECTED.get(pilot.getUUID()));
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
        switch (request.action()) {
            case OPEN -> OPEN.add(player.getUUID());
            case SELECT -> {
                Optional<Contacts.Contact> found = Contacts.of(player.server, regions, player).stream()
                        .filter(contact -> request.target().filter(contact.id()::equals).isPresent()).findFirst();
                if (found.isEmpty()) {
                    return false;
                }
                Contacts.Contact contact = found.get();
                SELECTED.put(player.getUUID(), new Target(contact.player(), contact.id(), contact.name()));
            }
            case CLEAR -> SELECTED.remove(player.getUUID());
            case CLOSE -> throw new IllegalStateException();
        }
        show(player, regions);
        if (request.action() != ComputerRequest.Action.CLEAR && OPEN.contains(player.getUUID())) {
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

    /** What the pilot's client is shown of their target now. */
    public static Optional<TargetUpdate.Content> content(MinecraftServer server, RegionManager regions,
            ServerPlayer pilot) {
        Target target = SELECTED.get(pilot.getUUID());
        AstroState own = target == null ? null : own(server, pilot);
        if (own == null) {
            return Optional.empty();
        }
        long now = Universe.of(server).micros();
        return Contacts.find(server, regions, pilot, target.player(), target.id())
                .map(contact -> content(own, now, contact));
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
        Set<UUID> pilots = new LinkedHashSet<>(SELECTED.keySet());
        pilots.addAll(OPEN);
        pilots.addAll(SHOWING);
        for (UUID id : pilots) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                forget(id);
                continue;
            }
            if (!player.isAlive() || player.level().dimension() != SpaceDimension.KEY) {
                SELECTED.remove(id);
            }
            Target target = SELECTED.get(id);
            if (target != null
                    && Contacts.find(server, regions, player, target.player(), target.id()).isEmpty()) {
                SELECTED.remove(id);
                player.sendSystemMessage(Component.literal(
                        "Target lost: " + target.name() + " is no longer available"));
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
        Optional<TargetUpdate.Content> content = content(player.server, regions, player);
        boolean shown = content.isPresent() ? SHOWING.add(player.getUUID()) : SHOWING.remove(player.getUUID());
        if (content.isPresent() || shown) {
            send(player, new TargetUpdate(content));
        }
    }

    private static void send(ServerPlayer player, CustomPacketPayload message) {
        // Not every connection has the channel; game tests log players in without one.
        if (player.connection.hasChannel(message.type())) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    private static void forget(UUID pilot) {
        SELECTED.remove(pilot);
        OPEN.remove(pilot);
        SHOWING.remove(pilot);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        SELECTED.clear();
        OPEN.clear();
        SHOWING.clear();
    }

    private Targets() {}
}
