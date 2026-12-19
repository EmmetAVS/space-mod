package region02.restart;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import region02.Occupants;
import region02.Region;
import region02.RegionManager;
import region02.Registry;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.OrbitTag;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/**
 * Spec R6's recovery invariant, part by part, against what was on disk when the server stopped:
 * the registry as written, with any journalled transfer carried through.
 */
public final class Invariant {
    public static final List<String> PARTS = List.of("once", "states", "mapping", "ids", "seats", "floating",
            "count");

    /** An empty string where a part held, else what was wrong. */
    public static Map<String, String> check(RegionManager manager, Registry expected, List<ServerPlayer> players) {
        Map<String, String> out = new LinkedHashMap<>();
        PARTS.forEach(part -> out.put(part, ""));
        ServerLevel space = manager.server().getLevel(SpaceDimension.KEY);
        Registry now = manager.registry();
        long t = manager.now();
        List<UUID> members = expected.regions().values().stream().flatMap(r -> r.members().stream()).toList();
        for (UUID id : members) {
            List<? extends CraftEntity> entities = space.getEntities(CraftEntities.CRAFT.get(),
                    c -> !c.isRemoved() && c.craftId().equals(id));
            if (entities.size() != 1) {
                fail(out, "once", entities.size() + " entities carry craft " + id);
            }
            if (now.membershipCount(id) != 1) {
                fail(out, "once", "craft " + id + " is in " + now.membershipCount(id) + " regions");
            }
            if (entities.isEmpty()) {
                continue;
            }
            CraftEntity craft = entities.get(0);
            Registry.CraftRecord record = expected.craft().get(id);
            long recorded = record == null ? Long.MIN_VALUE : record.orbit().getLong("Time");
            AstroState anchor = craft.orbit().map(CoastingOrbit::anchor).orElse(null);
            // The last one persisted: the records', unless the game's own save was made later.
            if (anchor == null || anchor.t() < recorded
                    || anchor.t() == recorded && !anchor.equals(OrbitTag.decode(record.orbit()).anchor())) {
                fail(out, "states", "craft " + id + " has " + anchor + ", recorded " + record.orbit());
            }
            Region region = now.regionOf(id).orElse(null);
            if (region != null && anchor != null) {
                Vector3 d = NativeAxes.toNative(craft.astroState(t).orElseThrow().state().position()
                        .minus(region.originAt(t).orElseThrow().state().position()));
                Vector3 wanted = region.anchor().plus(d);
                double error = craft.position().distanceTo(
                        new net.minecraft.world.phys.Vec3(wanted.x(), wanted.y(), wanted.z()));
                if (!(error <= 0.001)) {
                    fail(out, "mapping", "craft " + id + " is " + error + " m out");
                }
            }
        }
        for (Region region : expected.regions().values()) {
            Region found = now.regions().get(region.id());
            if (found == null) {
                fail(out, "ids", "region " + region.id() + " is gone");
            } else if (!found.anchor().equals(region.anchor())
                    || !found.origin().anchor().equals(region.origin().anchor())) {
                fail(out, "ids", "region " + region.id() + " has another anchor or origin");
            }
        }
        for (UUID id : now.regions().keySet()) {
            if (expected.retired().containsKey(id) || !expected.regions().containsKey(id)) {
                fail(out, "ids", "region " + id + " was not expected");
            }
        }
        expected.seats().forEach((player, seat) -> {
            ServerPlayer found = players.stream().filter(p -> p.getUUID().equals(player)).findFirst().orElse(null);
            if (found == null || !(found.getVehicle() instanceof CraftEntity craft)
                    || !craft.craftId().equals(seat.craft()) || craft.seatOf(found) != seat.seat()) {
                fail(out, "seats", "player " + player + " is not in seat " + seat.seat() + " of " + seat.craft()
                        + (found == null ? ", absent" : ", riding " + found.getVehicle()));
            }
        });
        expected.floating().forEach((player, record) -> {
            ServerPlayer found = players.stream().filter(p -> p.getUUID().equals(player)).findFirst().orElse(null);
            if (found == null || found.level() != space) {
                fail(out, "floating", "player " + player + " is not back in space");
                return;
            }
            // Where and how fast they were put, at that moment: from then on it is their client that moves them.
            Occupants.Placed placed = manager.occupants().placed(player).orElse(null);
            Region region = placed == null ? null : now.regions().get(placed.region());
            if (region == null) {
                fail(out, "floating", "player " + player + " was not placed");
                return;
            }
            AstroState left = ((CoastingOrbit.At) new CoastingOrbit(record.state(), Bodies.CATALOG)
                    .stateAt(placed.t())).state();
            AstroState there = new RegionFrame(region.anchor(), region.originAt(placed.t()).orElseThrow())
                    .toAstro(placed.at());
            double error = there.state().position().minus(left.state().position()).norm();
            double speed = there.state().velocity().minus(left.state().velocity()).norm();
            if (!(error <= 0.01) || !(speed <= 0.01)) {
                fail(out, "floating", "player " + player + " was put " + error + " m and " + speed
                        + " m/s from how they left");
            }
            if (found.position().distanceTo(new net.minecraft.world.phys.Vec3(placed.at().position().x(),
                    placed.at().position().y(), placed.at().position().z())) > 0.5) {
                fail(out, "floating", "player " + player + " was moved after being placed");
            }
        });
        // Nothing beyond what was recorded: no duplicate under another region, no stray copy.
        long total = 0;
        for (CraftEntity ignored : space.getEntities(CraftEntities.CRAFT.get(), c -> !c.isRemoved())) {
            total++;
        }
        if (total != members.size()) {
            fail(out, "count", total + " craft entities for " + members.size() + " craft");
        }
        return out;
    }

    /** The chunks a copy of any craft could have been saved in, for a check to load. */
    public static List<ChunkPos> places(Registry expected) {
        return expected.craft().values().stream().flatMap(r -> r.places().stream()).distinct()
                .map(ChunkPos::new).toList();
    }

    private static void fail(Map<String, String> out, String part, String what) {
        out.merge(part, what, (a, b) -> a.isEmpty() ? b : a + "; " + b);
    }

    private Invariant() {}
}
