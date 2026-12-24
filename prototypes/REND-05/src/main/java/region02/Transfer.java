// REND-05 prototype copy of prototypes/REGION-02/src/main/java/region02/Transfer.java. The one change,
// marked "REND-05", sends a floating player's new region frame ahead of the shift and teleport.
package region02;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import region02.math.RegionMath;
import region02.net.Payloads;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;

/**
 * Every change of where things are in Minecraft is one of these: members (and floating players) go
 * from the frame of one region to the frame of another, or of the same region with a new anchor or
 * origin. A merge, a split, one stage of a near merge and a recentring differ only in which.
 *
 * <p>No step changes an astronomical state. A native position is computed from the state and the
 * frame, so a transfer that stopped at any step can be carried to its end by computing it again.
 */
public final class Transfer {
    public enum Step { NONE, JOURNAL, LOAD, NOTIFY, MOVE, COMMIT, RELEASE }

    /** Loads a jump's destination for long enough for the players' own chunk loading to follow. */
    /** Chunks around each arriving thing that are sent ahead of it, in each direction. */
    private static final int SENT_AHEAD = 3;
    private static final Method UPDATE_CHUNK_TRACKING = updateChunkTracking();

    /** What was measured around one transfer (spec R8). */
    public record Result(String kind, String procedure, int craft, int riders, int floating, double shift,
            boolean statesIdentical, boolean seatsSame, double floatingDr, double floatingDv, boolean exclusive,
            double mappingError, double serverMillis) {}

    private final Registry.Journal entry;
    private final String cause;

    Transfer(String kind, String procedure, UUID source, UUID destination, long createdT, boolean distantSlot,
            Registry.Frame frame, Registry.Frame relabel, List<UUID> craft, String cause) {
        this.entry = new Registry.Journal(UUID.randomUUID(), kind, procedure, source, destination, createdT,
                distantSlot, frame, relabel, List.copyOf(craft), new LinkedHashMap<>());
        this.cause = cause;
    }

    /** {@code merge}, {@code split}, {@code hop} (a stage of a near merge) or {@code recentre}. */
    public String kind() {
        return entry.kind();
    }

    public String procedure() {
        return entry.procedure();
    }

    public UUID source() {
        return entry.source();
    }

    public UUID destination() {
        return entry.destination();
    }

    private record Moving(UUID id, CraftEntity craft, AstroState state, Vec3 to, Vec3 from, String orbit,
            String seats) {}

    private record Floater(ServerPlayer player, AstroState before, Vec3 to, Vec3 velocity, boolean moved) {}

    /**
     * Runs the steps, all in the current tick.
     *
     * @return what was measured, or null if a halt point stopped it
     */
    Result run(RegionManager manager) {
        long wall = System.nanoTime();
        Registry registry = manager.registry();
        ServerLevel space = manager.space();
        long t = manager.now();
        Region source = registry.regions().get(entry.source());
        AstroState from = source.originAt(t).orElseThrow(() -> new Refused("the source region has no origin"));
        RegionFrame old = new RegionFrame(source.anchor(), from);
        Registry.Frame to = entry.frame();
        AstroState toOrigin = RegionManager.at(to.origin(), t);
        RegionFrame next = new RegionFrame(to.anchor(), toOrigin);
        AstroState relabelled = entry.relabel() == null ? from : RegionManager.at(entry.relabel().origin(), t);
        RegionFrame stays = entry.relabel() == null ? old : new RegionFrame(entry.relabel().anchor(), relabelled);
        Vector3 shift = RegionMath.mismatch(source.anchor(), from, to.anchor(), toOrigin);

        // What moves, and what it was like before.
        List<Moving> moving = new ArrayList<>();
        for (UUID id : entry.craft()) {
            AstroState state = manager.stateOf(id, t).orElseThrow(() -> new Refused("a craft has no state"));
            CraftEntity craft = manager.entity(id);
            Vector3 n = next.toNative(state).position();
            moving.add(new Moving(id, craft, state, new Vec3(n.x(), n.y(), n.z()),
                    craft == null ? null : craft.position(), craft == null ? "" : orbit(craft),
                    craft == null ? "" : seats(craft)));
        }
        List<Floater> floaters = new ArrayList<>();
        boolean everyone = !entry.kind().equals("split");
        for (ServerPlayer player : manager.floatingIn(source.id())) {
            boolean moved = everyone || manager.nearestMember(player.position())
                    .map(entry.craft()::contains).orElse(false);
            Vector3 p = new Vector3(player.getX(), player.getY(), player.getZ());
            Vector3 v = manager.floatingVelocity(player);
            AstroState before = old.toAstro(new NativeState(p, v));
            NativeState after = (moved ? next : stays).toNative(before);
            Vector3 n = after.position();
            floaters.add(new Floater(player, before, new Vec3(n.x(), n.y(), n.z()),
                    vec(after.velocity().minus(v)), moved));
        }
        for (Floater floater : floaters) {
            entry.floating().put(floater.player.getUUID(), new Registry.Floating(
                    floater.moved ? entry.destination() : entry.source(), floater.before));
        }

        // JOURNAL: the intention reaches the disk before anything moves.
        registry.journal().add(entry);
        manager.write(this, Step.JOURNAL);
        if (manager.halted(this, Step.JOURNAL)) {
            return null;
        }

        // LOAD: a craft moved into an unloaded chunk is hidden from clients and can be saved away with it.
        List<Vec3> destinations = new ArrayList<>(moving.stream().map(m -> m.to).toList());
        floaters.stream().filter(f -> f.moved).forEach(f -> destinations.add(f.to));
        if (!Chunks.ready(space, destinations)) {
            manager.event(source, "load-timeout", "id=" + entry.id());
        }
        if (manager.halted(this, Step.LOAD)) {
            return null;
        }

        // NOTIFY: sent before anything moves, so that it reaches each client ahead of the new positions.
        List<ServerPlayer> affected = new ArrayList<>();
        for (Moving m : moving) {
            if (m.craft != null) {
                m.craft.getPassengers().forEach(rider -> {
                    if (rider instanceof ServerPlayer player) {
                        affected.add(player);
                    }
                });
            }
        }
        floaters.stream().filter(f -> f.moved).forEach(f -> affected.add(f.player));
        List<Integer> craftIds = moving.stream().filter(m -> m.craft != null).map(m -> m.craft.getId()).toList();
        List<Integer> playerIds = floaters.stream().filter(f -> f.moved).map(f -> f.player.getId()).toList();
        boolean jumps = shift.norm() > 1e-6;
        Vector3 dv = RegionMath.velocityChange(from, toOrigin).scale(0.05);
        // REND-05: the frame first, so that the client has it when the player arrives in it.
        if (jumps) {
            floaters.stream().filter(f -> f.moved).forEach(f -> rend05.server.StateTable.moving(f.player,
                    entry.destination(), to.anchor(), toOrigin, f.to));
        }
        affected.forEach(player -> Payloads.send(player, new Payloads.Shift(shift.x(), shift.y(), shift.z(), dv.x(),
                dv.y(), dv.z(), jumps, craftIds, playerIds)));
        // Floating players who stay, in a region that is only relabelled, gain its velocity change.
        Vector3 stayingDv = RegionMath.velocityChange(from, relabelled).scale(0.05);
        floaters.stream().filter(f -> !f.moved).forEach(f -> Payloads.send(f.player, new Payloads.Shift(0, 0, 0,
                stayingDv.x(), stayingDv.y(), stayingDv.z(), false, List.of(), List.of())));
        if (manager.halted(this, Step.NOTIFY)) {
            return null;
        }

        // MOVE.
        for (Moving m : moving) {
            if (m.craft != null) {
                m.craft.setPos(m.to);
                m.craft.getPassengers().forEach(m.craft::positionRider);
            }
        }
        for (Floater floater : floaters) {
            ServerPlayer player = floater.player;
            if (floater.moved && jumps) {
                // Relative, so that the client keeps its own motion and interpolation through it.
                player.connection.teleport(floater.to.x, floater.to.y, floater.to.z, player.getYRot(),
                        player.getXRot(), RelativeMovement.ALL);
            }
            player.setDeltaMovement(player.getDeltaMovement().add(floater.velocity.scale(0.05)));
            manager.moved(player);
        }
        if (jumps) {
            // A short jump is meant to be invisible, so it always sends ahead: the tracker would otherwise
            // look before the chunks had gone out and remove the craft from its own rider. A long one does
            // so only as the mitigation that the session compares against.
            boolean ahead = shift.norm() <= RegionMath.INVISIBLE_JUMP || registry.mitigation;
            // Every view is brought up to date before any tracker looks: the tracker that looks for one
            // player's entity asks every other player whether the chunk under it is in their view.
            for (ServerPlayer player : affected) {
                if (ahead) {
                    sendAhead(space, player, moving.stream().map(m -> m.to).toList());
                } else {
                    updateView(space, player);
                }
            }
            for (ServerPlayer player : affected) {
                space.getChunkSource().move(player);
            }
        }
        if (manager.halted(this, Step.MOVE)) {
            return null;
        }

        // What it is like after, measured before the records change.
        double floatingDr = 0;
        double floatingDv = 0;
        for (Floater floater : floaters) {
            ServerPlayer player = floater.player;
            Vec3 at = floater.moved && jumps ? floater.to : player.position();
            Vec3 v = floater.velocity.add(vec(old.toNative(floater.before).velocity()));
            AstroState after = (floater.moved ? next : stays).toAstro(
                    new NativeState(new Vector3(at.x, at.y, at.z), new Vector3(v.x, v.y, v.z)));
            floatingDr = Math.max(floatingDr,
                    after.state().position().minus(floater.before.state().position()).norm());
            floatingDv = Math.max(floatingDv,
                    after.state().velocity().minus(floater.before.state().velocity()).norm());
        }

        // COMMIT: membership, frames and floating players in one atomic write.
        registry.commit(entry);
        Region destination = registry.regions().get(entry.destination());
        destination.lastHopT = t;
        manager.write(this, Step.COMMIT);
        if (manager.halted(this, Step.COMMIT)) {
            return null;
        }

        // RELEASE: the source's tickets lapse by themselves once nothing renews them.
        if (registry.regions().get(entry.source()) == null) {
            registry.merging.remove(entry.source());
        }
        if (manager.halted(this, Step.RELEASE)) {
            return null;
        }

        boolean states = true;
        boolean seatsSame = true;
        double error = 0;
        int riders = 0;
        for (Moving m : moving) {
            AstroState now = manager.stateOf(m.id, t).orElse(null);
            states &= m.state.equals(now);
            if (m.craft != null) {
                states &= m.orbit.equals(orbit(m.craft));
                seatsSame &= m.seats.equals(seats(m.craft));
                riders += m.craft.getPassengers().size();
                error = Math.max(error, m.craft.position().distanceTo(m.to));
            }
        }
        boolean exclusive = registry.regions().values().stream().flatMap(r -> r.members().stream())
                .allMatch(id -> registry.membershipCount(id) == 1)
                && entry.craft().stream().allMatch(id -> registry.membershipCount(id) == 1);
        Result result = new Result(entry.kind(), entry.procedure(), moving.size(), riders, floaters.size(),
                shift.norm(), states, seatsSame, floatingDr, floatingDv, exclusive, error,
                (System.nanoTime() - wall) / 1e6);
        manager.event(destination, "transfer", "id=" + entry.id() + ";kind=" + entry.kind() + ";procedure="
                + entry.procedure() + ";cause=" + cause + ";source=" + entry.source() + ";destination="
                + entry.destination() + ";craft=" + entry.craft().stream().map(UUID::toString)
                        .collect(Collectors.joining("+"))
                + ";riders=" + riders + ";floating=" + floaters.size() + ";shift=" + shift.x() + " " + shift.y() + " "
                + shift.z() + ";blocks=" + shift.norm() + ";states_identical=" + states + ";seats_same=" + seatsSame
                + ";floating_dr_m=" + floatingDr + ";floating_dv_ms=" + floatingDv + ";exclusive=" + exclusive
                + ";mapping_error_m=" + error + ";server_ms=" + result.serverMillis()
                + ";mitigation=" + registry.mitigation + ";steps=JOURNAL,LOAD,NOTIFY,MOVE,COMMIT,RELEASE");
        return result;
    }

    /**
     * For a player placed beside or on something far from where its client is looking: readies the chunks
     * there and sends them, as a transfer does. Without it the client never gets them (see the session).
     */
    public static void sendChunksTo(ServerLevel space, ServerPlayer player, Vec3 at) {
        Chunks.ready(space, List.of(at));
        sendAhead(space, player, List.of(at));
    }

    /**
     * The mitigation for a long jump. A client keeps an entity only while the server holds the chunk
     * under it to have been sent, and a jump makes every chunk at the destination unsent; so the
     * player is told the new view centre and given the chunks around each arriving thing at once,
     * before the tracker looks again. Without this the craft is removed and added again.
     */
    static void sendAhead(ServerLevel space, ServerPlayer player, List<Vec3> arriving) {
        updateView(space, player);
        List<Vec3> around = new ArrayList<>(arriving);
        around.add(player.position());
        Set<Long> sent = new java.util.LinkedHashSet<>();
        int view = space.getServer().getPlayerList().getViewDistance();
        for (Vec3 at : around) {
            ChunkPos centre = new ChunkPos(BlockPos.containing(at));
            for (int dx = -SENT_AHEAD; dx <= SENT_AHEAD; dx++) {
                for (int dz = -SENT_AHEAD; dz <= SENT_AHEAD; dz++) {
                    ChunkPos chunk = new ChunkPos(centre.x + dx, centre.z + dz);
                    if (player.getChunkTrackingView().contains(chunk) && sent.add(chunk.toLong())
                            && player.chunkPosition().getChessboardDistance(chunk) <= view) {
                        Chunks.send(space, player, chunk);
                    }
                }
            }
        }
    }

    /**
     * Tells the player's view of the world where they now are. {@code ChunkMap.move} does this only after
     * it has asked every other player whether they still see the moved player, so a player moved first
     * would be judged against the views of the others as they were before the transfer.
     */
    private static void updateView(ServerLevel space, ServerPlayer player) {
        try {
            UPDATE_CHUNK_TRACKING.invoke(space.getChunkSource().chunkMap, player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Sets a craft down at {@code to}, however far, so that every client that can see it is told where it
     * went. A craft not yet added to the level is only placed: whoever adds it next adds it there, and no
     * client has been told anything else. One already added needs this only if it has riders. A tracker
     * tells a client that starts to track an entity where it last <em>sent</em> it, which can be where it
     * was before a move nothing has sent, and the game corrects that within a tick or two, except for the
     * craft a player rides: its rider's client controls it and ignores the correction, and the craft is
     * then not ticked there if its chunk is not (found in the recordings: the craft of every faulty
     * sitting was drawn where it had been made, 100000 blocks from where the server had put it). So with
     * riders the transfer's own procedure is used: their clients are sent a {@link Payloads.Shift} first,
     * which moves the craft and its riders on the client in one go, and the chunks there ahead of the move.
     */
    public static void relocate(ServerLevel space, CraftEntity craft, Vec3 to) {
        List<ServerPlayer> riders = craft.isAddedToLevel() ? craft.getPassengers().stream()
                .filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList() : List.of();
        if (riders.isEmpty()) {
            craft.setPos(to);
            craft.getPassengers().forEach(craft::positionRider);
            return;
        }
        Vec3 shift = to.subtract(craft.position());
        riders.forEach(player -> Payloads.send(player, new Payloads.Shift(shift.x, shift.y, shift.z, 0, 0, 0,
                true, List.of(craft.getId()), List.of())));
        craft.setPos(to);
        craft.getPassengers().forEach(craft::positionRider);
        riders.forEach(player -> sendAhead(space, player, List.of(to)));
        riders.forEach(player -> space.getChunkSource().move(player));
    }

    private static Method updateChunkTracking() {
        try {
            Method method = ChunkMap.class.getDeclaredMethod("updateChunkTracking", ServerPlayer.class);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String orbit(CraftEntity craft) {
        return craft.orbit().map(o -> o.anchor().toString()).orElse("");
    }

    /** Who is in each seat and actually riding. */
    static String seats(CraftEntity craft) {
        StringBuilder out = new StringBuilder();
        for (int seat = 0; seat < CraftDesign.SEATS.size(); seat++) {
            UUID occupant = craft.occupant(seat);
            if (occupant != null) {
                boolean riding = craft.getPassengers().stream().anyMatch(p -> p.getUUID().equals(occupant));
                out.append(String.format(Locale.ROOT, "%d:%s%s/", seat, occupant, riding ? "" : "(not riding)"));
            }
        }
        return out.toString();
    }

    private static Vec3 vec(Vector3 v) {
        return new Vec3(v.x(), v.y(), v.z());
    }
}
