package spacemod.target;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.instruments.TargetText;
import spacemod.region.RegionManager;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/**
 * What a player's navigation computer can know about (UI-05 R1): every orbiting craft but the one
 * they sit in, and every other floating player. The only answer to that question; rules for
 * detection would go here.
 */
public final class Contacts {
    /** @param state now */
    public record Contact(boolean player, UUID id, String name, AstroState state) {}

    public static List<Contact> of(MinecraftServer server, RegionManager regions, ServerPlayer observer) {
        List<Contact> contacts = new ArrayList<>();
        for (CraftRecord craft : Universe.of(server).crafts()) {
            craft(server, craft, observer).ifPresent(contacts::add);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player(server, regions, player, observer).ifPresent(contacts::add);
        }
        return contacts;
    }

    /** The one of {@link #of} with this ID. */
    public static Optional<Contact> find(MinecraftServer server, RegionManager regions, ServerPlayer observer,
            boolean isPlayer, UUID id) {
        if (isPlayer) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            return player == null ? Optional.empty() : player(server, regions, player, observer);
        }
        return Universe.of(server).craft(id).flatMap(craft -> craft(server, craft, observer));
    }

    private static Optional<Contact> craft(MinecraftServer server, CraftRecord craft, ServerPlayer observer) {
        if (observer.getVehicle() instanceof CraftEntity own && own.craftId().equals(craft.id())) {
            return Optional.empty();
        }
        return craft.orbit() != null
                && craft.orbit().stateAt(Universe.of(server).micros()) instanceof CoastingOrbit.At at
                ? Optional.of(new Contact(false, craft.id(), TargetText.craftName(craft.id()), at.state()))
                : Optional.empty();
    }

    private static Optional<Contact> player(MinecraftServer server, RegionManager regions, ServerPlayer player,
            ServerPlayer observer) {
        // A seat taken or a death since the last tick has not reached the region manager yet.
        if (player.getUUID().equals(observer.getUUID()) || !player.isAlive() || player.isSpectator()
                || player.level().dimension() != SpaceDimension.KEY || player.getVehicle() instanceof CraftEntity
                || Universe.of(server).craftAboard(player.getUUID()).isPresent()) {
            return Optional.empty();
        }
        return Optional.ofNullable(regions.floatingState(player))
                .map(state -> new Contact(true, player.getUUID(), player.getScoreboardName(), state));
    }

    private Contacts() {}
}
