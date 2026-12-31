package spacetest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import session.AddOn;
import session.Out;
import session.Recording;
import session.SimulatedPlayer;
import session.Stage;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Quat;
import spacemod.orbit.Vector3;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** This mod's channels and events: the clock, craft and regions. */
public final class SpaceAddOn implements AddOn {
    /** A change of a craft's course that neither coasting nor its engine explains is an event from here on. */
    private static final double SPEED_CHANGE = 0.001;
    private static final double PLACE_CHANGE = 0.01;
    /** Degrees in a tick, more than in the tick before. A pilot's key turns a craft by 2.25 at once. */
    private static final double TURN_CHANGE = 2.5;

    private record Seen(Vector3 anchor, Set<String> members, Map<String, Vec3> places) {}

    private static final List<Integer> COUNTS = new ArrayList<>();
    private final Map<String, Seen> regions = new HashMap<>();
    private final Map<UUID, CoastingOrbit> orbits = new HashMap<>();
    private final Set<UUID> burning = new HashSet<>();
    private final Map<UUID, Quat> rotations = new HashMap<>();
    private final Map<UUID, Double> turns = new HashMap<>();
    private long clock;

    /** The numbers of regions there have been since the step began, in order: {@code [2, 1]} after a merge. */
    public static List<Integer> regionCounts() {
        return List.copyOf(COUNTS);
    }

    @Override
    public String name(Entity entity) {
        return entity instanceof CraftEntity craft ? "craft-" + Space.brief(craft.craftId()) : null;
    }

    @Override
    public SimulatedPlayer simulate(MinecraftServer server, String name) {
        return new SpacePlayer(server, name);
    }

    @Override
    public void channels(Recording r) {
        r.value("clock", 1, List.of("universe_us us"), (s, row) -> row.write(Universe.of(s.server()).micros()));
        r.value("craft", 1, List.of("name", "body", "ox m", "oy m", "oz m", "vx m/s", "vy m/s", "vz m/s", "x blocks",
                "y blocks", "z blocks", "qx", "qy", "qz", "qw", "engine", "thrusting", "throttle", "fuel kg", "riders",
                "region"), (s, row) -> {
            long now = Universe.of(s.server()).micros();
            for (CraftRecord craft : Universe.of(s.server()).crafts()) {
                String body = null;
                Double[] at = new Double[6];
                if (craft.orbit() != null && craft.orbit().stateAt(now) instanceof CoastingOrbit.At found) {
                    body = found.state().body();
                    Vector3 p = found.state().state().position();
                    Vector3 v = found.state().state().velocity();
                    at = new Double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
                }
                CraftEntity entity = craft.entity() instanceof CraftEntity e && !e.isRemoved() ? e : null;
                var flight = entity == null ? null : entity.flightTelemetry().orElse(null);
                Quat q = craft.rotation();
                row.write("craft-" + Space.brief(craft.id()), body, at[0], at[1], at[2], at[3], at[4], at[5],
                        entity == null ? null : entity.getX(), entity == null ? null : entity.getY(),
                        entity == null ? null : entity.getZ(), q.x(), q.y(), q.z(), q.w(),
                        flight == null ? null : flight.engineEnabled(), flight == null ? null : flight.thrusting(),
                        flight == null ? null : flight.throttle(), craft.fuelKg(),
                        entity == null ? null : entity.getPassengers().stream().map(Entity::getScoreboardName)
                                .collect(Collectors.joining(" ")), regionOf(s, craft));
            }
        });
        // Not x, y, z: a region is no thing that could jump, and its moves are events.
        r.value("regions", 1, List.of("region", "anchor_x blocks", "anchor_y blocks", "anchor_z blocks", "craft",
                "players", "structure"), (s, row) -> {
            RegionManager manager = RegionManager.of(s.server());
            for (Region region : manager.regions()) {
                row.write(id(region), region.anchor().x(), region.anchor().y(), region.anchor().z(),
                        manager.craftOf(region).stream().map(c -> "craft-" + Space.brief(c))
                                .collect(Collectors.joining(" ")),
                        manager.playersOf(region).stream().map(p -> playerName(s, p)).collect(Collectors.joining(" ")),
                        region.structure() == null ? null : Space.brief(region.structure().id()));
            }
        });
    }

    private static String id(Region region) {
        return "region-" + Space.brief(region.id());
    }

    /** Null also for a product from before regions, whose craft are worth recording all the same. */
    private static String regionOf(Stage s, CraftRecord craft) {
        try {
            Region region = RegionManager.of(s.server()).regionOf(craft);
            return region == null ? null : id(region);
        } catch (LinkageError e) {
            return null;
        }
    }

    private static String playerName(Stage s, UUID player) {
        ServerPlayer found = s.server().getPlayerList().getPlayer(player);
        return found == null ? player.toString() : found.getScoreboardName();
    }

    @Override
    public void begin(Stage s) {
        COUNTS.clear();
        orbits.clear();
        rotations.clear();
        burning.clear();
        turns.clear();
        regions.clear();
        regions.putAll(look(s));
        COUNTS.add(regions.size());
    }

    @Override
    public void events(Stage s) {
        courses(s);
        regionChanges(s);
    }

    private static Map<String, Seen> look(Stage s) {
        Map<String, Seen> out = new HashMap<>();
        RegionManager manager = RegionManager.of(s.server());
        for (Region region : manager.regions()) {
            Set<String> members = new HashSet<>();
            manager.craftOf(region).forEach(c -> members.add("craft-" + Space.brief(c)));
            manager.playersOf(region).forEach(p -> members.add(playerName(s, p)));
            Map<String, Vec3> places = new HashMap<>();
            manager.craftOf(region).forEach(c -> {
                CraftEntity craft = Space.craft(s, Space.brief(c));
                if (craft != null) {
                    places.put("craft-" + Space.brief(c), craft.position());
                }
            });
            out.put(id(region), new Seen(region.anchor(), members, places));
        }
        return out;
    }

    /** An anchor can change alone, as when a structure begins. When a region is moved, no craft stays behind. */
    private static String moved(Seen before, Seen now) {
        double least = shift(before, now);
        return Double.isNaN(least) ? "no craft to tell whether its members were moved"
                : least < 1 ? "its members stayed where they were"
                : String.format(Locale.ROOT, "its members were moved in Minecraft by %.1f blocks", least);
    }

    /** How far the craft that moved least went in this tick (blocks), or NaN without a craft. */
    private static double shift(Seen before, Seen now) {
        return now.places.entrySet().stream().filter(e -> before.places.containsKey(e.getKey()))
                .mapToDouble(e -> e.getValue().distanceTo(before.places.get(e.getKey()))).min().orElse(Double.NaN);
    }

    private void regionChanges(Stage s) {
        Map<String, Seen> now = look(s);
        Map<String, String> was = new HashMap<>();
        Map<String, String> is = new HashMap<>();
        regions.forEach((id, seen) -> seen.members.forEach(member -> was.put(member, id)));
        now.forEach((id, seen) -> seen.members.forEach(member -> is.put(member, id)));
        now.forEach((id, seen) -> {
            Seen before = regions.get(id);
            if (before == null) {
                Set<String> from = seen.members.stream().map(was::get).filter(r -> r != null && now.containsKey(r))
                        .collect(Collectors.toSet());
                Out.event("region", "thing", id, "text", (from.isEmpty() ? "is new" : "split off "
                        + String.join(" and ", from)) + ", with " + String.join(", ", seen.members));
            } else if (!before.anchor.equals(seen.anchor) || shift(before, seen) > 10) {
                Out.event("region", "thing", id, "text", String.format(Locale.ROOT,
                        "has a new anchor, %.1f %.1f %.1f before and %.1f %.1f %.1f now; %s: %s", before.anchor.x(),
                        before.anchor.y(), before.anchor.z(), seen.anchor.x(), seen.anchor.y(), seen.anchor.z(),
                        moved(before, seen), String.join(", ", seen.members)));
            }
        });
        regions.forEach((id, seen) -> {
            if (!now.containsKey(id)) {
                Set<String> to = seen.members.stream().map(is::get).filter(r -> r != null).collect(Collectors.toSet());
                Out.event("region", "thing", id, "text", to.size() == 1
                        ? "merged into " + to.iterator().next() + ", with " + String.join(", ", seen.members) : "ended");
            }
        });
        is.forEach((member, id) -> {
            String before = was.get(member);
            if (before != null && !before.equals(id) && regions.containsKey(id) && now.containsKey(before)) {
                Out.event("region", "thing", member, "text", "changed from " + before + " to " + id);
            }
        });
        regions.clear();
        regions.putAll(now);
        if (COUNTS.isEmpty() || COUNTS.getLast() != now.size()) {
            COUNTS.add(now.size());
        }
    }

    /** Coasting is foretold exactly, so any other change of a craft's state shows, however small. */
    private void courses(Stage s) {
        long now = Universe.of(s.server()).micros();
        for (CraftRecord craft : Universe.of(s.server()).crafts()) {
            String name = "craft-" + Space.brief(craft.id());
            CoastingOrbit before = orbits.get(craft.id());
            CoastingOrbit orbit = craft.orbit();
            boolean burning = craft.entity() instanceof CraftEntity entity
                    && entity.flightTelemetry().map(f -> f.thrusting() || f.engineEnabled() && f.throttle() > 0)
                            .orElse(false);
            // The tick in which the engine goes off still has some of its thrust.
            boolean burnt = burning || this.burning.contains(craft.id());
            if (burning) {
                this.burning.add(craft.id());
            } else {
                this.burning.remove(craft.id());
            }
            if (before != null && orbit != null && before != orbit && !burnt
                    && before.stateAt(now) instanceof CoastingOrbit.At foretold
                    && orbit.stateAt(now) instanceof CoastingOrbit.At found
                    && foretold.state().body().equals(found.state().body())) {
                Vector3 p = foretold.state().state().position();
                Vector3 q = found.state().state().position();
                Vector3 v = foretold.state().state().velocity();
                Vector3 w = found.state().state().velocity();
                double place = Math.hypot(Math.hypot(p.x() - q.x(), p.y() - q.y()), p.z() - q.z());
                double speed = Math.hypot(Math.hypot(v.x() - w.x(), v.y() - w.y()), v.z() - w.z());
                if (place > PLACE_CHANGE || speed > SPEED_CHANGE) {
                    Out.event("orbit", "thing", name, "text", String.format(Locale.ROOT, "changed without its engine: "
                            + "%.4f m/s and %.3f m from where coasting leads", speed, place));
                }
            }
            if (orbit == null) {
                orbits.remove(craft.id());
            } else {
                orbits.put(craft.id(), orbit);
            }
            Quat old = rotations.put(craft.id(), craft.rotation());
            if (old != null && now != clock) {
                Quat r = craft.rotation();
                double dot = Math.abs(old.x() * r.x() + old.y() * r.y() + old.z() * r.z() + old.w() * r.w());
                double turn = Math.toDegrees(2 * Math.acos(Math.min(1, dot)));
                Double last = turns.put(craft.id(), turn);
                if (last != null && turn > last + TURN_CHANGE) {
                    Out.event("attitude", "thing", name, "text", String.format(Locale.ROOT,
                            "turned by %.1f degrees in one tick, after %.1f in the tick before", turn, last));
                }
            }
        }
        clock = now;
    }
}
