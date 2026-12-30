package world01;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import world01.math.Ascent;
import world01.math.Rule.Side;
import world01.math.Scenarios;
import world01.math.Site;
import world01.math.SurfaceState;
import world01.server.Crossing;
import world01.server.Flight;

/**
 * Plays one scenario: craft are held at the start until their riders are in and have had time to look round, then
 * fly it. Tick it once a server tick, before {@link Flight}.
 */
public final class ScenarioRun {
    private enum Phase { HOLD, FLY, DONE }

    private final MinecraftServer server;
    private final Flight flight;
    private final Scenarios.Plan plan;
    private final List<UUID> players;
    private final int holdTicks;
    private final double ground;
    private final List<List<CraftRecord>> groups = new ArrayList<>();
    private Phase phase = Phase.HOLD;
    private int seatedTicks;
    private int ticks;
    private long started;
    private boolean arrived;

    /** Clears whatever flew before. @param holdTicks from everyone being in place to the start */
    public ScenarioRun(MinecraftServer server, String name, double speed, List<UUID> players, int holdTicks) {
        this.server = server;
        this.players = players;
        this.holdTicks = holdTicks;
        flight = Flight.of(server);
        flight.clear();
        flight.crossings = false; // From this tick on: the flight's turn comes before the first look at the hold.
        ground = groundHeight(server.overworld());
        plan = Scenarios.of(name, speed, ground);
        flight.targetX = 0;
        flight.targetZ = 0;
        int index = 0;
        for (List<SurfaceState> group : plan.groups()) {
            List<CraftRecord> craft = plan.side() == Side.SURFACE
                    ? flight.launch(group, null) : flight.launchInSpace(group, null);
            groups.add(craft);
            for (CraftRecord c : craft) {
                c.setFuelKg(123.25 + index); // Not the full tank, so that a craft made anew would show.
                int seat = 0;
                for (int p = 0; p < players.size(); p++) {
                    if (plan.seat().get(p) == index) {
                        c.aboard().put(players.get(p), seat++);
                    }
                }
                index++;
            }
        }
    }

    private static double groundHeight(ServerLevel level) {
        return level.getChunkSource().getGenerator().getBaseHeight(0, 0, Heightmap.Types.MOTION_BLOCKING, level,
                level.getChunkSource().randomState()) - Site.SEA_LEVEL;
    }

    public Scenarios.Plan plan() {
        return plan;
    }

    public Flight flight() {
        return flight;
    }

    public List<CraftRecord> craft() {
        return groups.stream().flatMap(List::stream).toList();
    }

    public boolean flying() {
        return phase == Phase.FLY;
    }

    public boolean done() {
        return phase == Phase.DONE;
    }

    /** Seconds since the start. */
    public double elapsed() {
        return phase == Phase.HOLD ? 0 : (flight.universe().micros() - started) / 1e6;
    }

    /** The crossings made, as letters. */
    public String crossings() {
        StringBuilder out = new StringBuilder();
        flight.results().forEach(r -> out.append(r.to() == Side.SPACE ? 'U' : 'D'));
        return out.toString();
    }

    public boolean everyoneSeated() {
        for (int p = 0; p < players.size(); p++) {
            ServerPlayer player = server.getPlayerList().getPlayer(players.get(p));
            if (player == null) {
                return false;
            }
            if (plan.seat().get(p) >= 0 && !(player.getVehicle() instanceof CraftEntity c
                    && c.craftId().equals(craft().get(plan.seat().get(p)).id()))) {
                return false;
            }
        }
        return true;
    }

    public void tick() {
        ticks++;
        if (phase == Phase.HOLD) {
            hold();
        } else if (phase == Phase.FLY && over()) {
            phase = Phase.DONE;
        } else if (phase == Phase.FLY && toOrbit() && !arrived && !flight.results().isEmpty()) {
            ascend(flight.results().getFirst());
        }
    }

    public boolean toOrbit() {
        return plan.name().startsWith("orbit");
    }

    /** Puts the craft where {@link Ascent} has them now, the last time on their orbit. */
    private void ascend(Crossing.Result crossed) {
        double from = crossed.surface().getFirst().position().y() - Site.SEA_LEVEL;
        Ascent.At at = Ascent.at(from, crossed.surface().getFirst().velocity().y(),
                (flight.universe().micros() - crossed.t()) / 1e6);
        arrived = at.arrived();
        Vector3 velocity = arrived ? new Vector3(Ascent.eastward(at.height()), 0, 0) : new Vector3(0, at.climb(), 0);
        flight.put(craft(), crossed.surface().stream().map(s -> new SurfaceState(
                s.position().plus(new Vector3(0, at.height() - from, 0)), velocity, s.rotation())).toList(), Side.SPACE);
    }

    private void hold() {
        if (ticks == 1) {
            for (int p = 0; p < players.size(); p++) {
                ServerPlayer player = server.getPlayerList().getPlayer(players.get(p));
                if (player == null) {
                    continue;
                }
                player.setGameMode(GameType.CREATIVE);
                if (plan.seat().get(p) < 0) {
                    // On whatever stands there, a tree too, west of the craft and looking at it.
                    player.stopRiding();
                    ServerLevel level = server.overworld();
                    level.getChunk(-31 >> 4, 0); // The height is known only of a chunk that is there.
                    player.teleportTo(level, -30.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, -31, 0) + 0.1, 0.5,
                            -90, -30);
                }
            }
        }
        flight.crossings = false;
        place(false);
        if (everyoneSeated() && ++seatedTicks >= holdTicks) {
            place(true);
            flight.crossings = true;
            for (int g = 0; g < groups.size(); g++) {
                for (CraftRecord craft : groups.get(g)) {
                    flight.scripts.put(craft.id(), pilot(craft));
                }
            }
            started = flight.universe().micros();
            phase = Phase.FLY;
        }
        if (ticks > 1200) {
            throw new IllegalStateException("not everyone could be seated in a minute");
        }
    }

    /** Puts every craft at its start, standing still or moving. */
    private void place(boolean moving) {
        for (int g = 0; g < groups.size(); g++) {
            List<SurfaceState> states = plan.groups().get(g).stream().map(s ->
                    new SurfaceState(s.position(), moving ? s.velocity() : Vector3.ZERO, s.rotation())).toList();
            flight.put(groups.get(g), states, plan.side());
        }
    }

    private Flight.Script pilot(CraftRecord craft) {
        Map<String, Double> braking = new HashMap<>();
        return (c, dt) -> {
            Vector3 v = new Vector3(c.place().velocity().x(), c.place().velocity().y(), c.place().velocity().z());
            boolean cameDown = flight.results().stream()
                    .anyMatch(r -> r.to() == Side.SURFACE && r.craft().contains(craft.id()));
            Vector3 next;
            if (cameDown) {
                double distance = c.position().y() - ground - Site.SEA_LEVEL - Scenarios.HOVER;
                next = Scenarios.land(distance,
                        braking.computeIfAbsent("", k -> Scenarios.braking(-v.y(), distance)), v, dt);
            } else {
                next = Scenarios.next(plan.leg(), plan.speed(), v, dt);
            }
            return new Vec(next.x(), next.y(), next.z());
        };
    }

    private boolean over() {
        List<Crossing.Result> made = flight.results();
        if (made.size() >= plan.crossings().length()) {
            return flight.universe().micros() - made.getLast().t() >= plan.after() * 1e6;
        }
        if (elapsed() > 150) {
            throw new IllegalStateException("crossings " + crossings() + " and not " + plan.crossings());
        }
        return false;
    }

    /** Every craft's entity, wherever it is; for the checks. */
    public void forEachEntity(Consumer<CraftEntity> action) {
        craft().forEach(c -> {
            CraftEntity entity = CraftPresence.loaded(c);
            if (entity != null) {
                action.accept(entity);
            }
        });
    }
}
