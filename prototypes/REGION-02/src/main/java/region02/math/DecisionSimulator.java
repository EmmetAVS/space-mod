package region02.math;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;

/**
 * A scenario run through {@link Decisions} tick by tick without Minecraft: what should merge and
 * split, and when. It keeps only membership; nothing here has a native position.
 */
public final class DecisionSimulator {
    public static final long TICK = 50_000;
    /** The product's engine (spacemod.craft.PoweredStep, which is not public). */
    private static final Propulsion ENGINE = new Propulsion(1000, 20_000, 3000);
    private static final double TANK = 200;

    /** {@code craft}: the craft that changed region, as indices into the scenario's craft. */
    public record Event(double seconds, long tick, String kind, List<Integer> craft) {}

    /**
     * @param regions the craft of each region at the end
     * @param extent the largest separation between two members of one region at any tick, m
     * @param closest the smallest separation between the first two craft, m, and when
     */
    public record Outcome(List<Event> events, List<List<Integer>> regions, double extent, double closest,
            double closestAt) {
        public long count(String kind) {
            return events.stream().filter(e -> e.kind.equals(kind)).count();
        }

        /** Merges and splits in order, as "MSMS". */
        public String pattern() {
            StringBuilder out = new StringBuilder();
            events.forEach(e -> out.append(e.kind.equals("merge") ? 'M' : 'S'));
            return out.toString();
        }
    }

    private static final class Sim {
        CoastingOrbit orbit;
        double yaw;
        double fuel = TANK;
        Scenarios.Burn burning;
        Scenarios.Turn turning;
    }

    private static final class Group {
        final UUID id;
        final long createdT;
        final List<Integer> craft = new ArrayList<>();

        Group(UUID id, long createdT) {
            this.id = id;
            this.createdT = createdT;
        }
    }

    public static Outcome run(Scenarios.Scenario scenario, Thresholds limits, long t0) {
        Random random = new Random(7);
        List<AstroState> start = Scenarios.states(scenario, Scenarios.reference(t0));
        List<Sim> craft = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        Map<UUID, Group> regions = new LinkedHashMap<>();
        for (int i = 0; i < start.size(); i++) {
            Sim sim = new Sim();
            sim.orbit = new CoastingOrbit(start.get(i), Bodies.CATALOG);
            sim.yaw = scenario.craft().get(i).yaw();
            craft.add(sim);
            ids.add(new UUID(0x1000L + i, i));
            // As the game places them (spec R2): into a region it is within merging distance of, else its own.
            Decisions.RegionView alone = new Decisions.RegionView(new UUID(0, 0), t0,
                    List.of(new Decisions.Member(ids.get(i), start.get(i), sim.orbit, 0)));
            Group group = views(regions, craft, ids, t0).stream()
                    .filter(view -> Decisions.withinMerge(view, alone, limits, t0))
                    .min(Decisions.survivorOrder())
                    .map(view -> regions.get(view.id()))
                    .orElse(null);
            if (group == null) {
                group = new Group(id(random), t0 + i);
                regions.put(group.id, group);
            }
            group.craft.add(i);
        }
        List<Event> events = new ArrayList<>();
        double extent = 0;
        double closest = Double.POSITIVE_INFINITY;
        double closestAt = 0;
        long ticks = Math.round(scenario.seconds() * 20);
        for (long tick = 0; tick <= ticks; tick++) {
            long t = t0 + tick * TICK;
            act(scenario, craft, tick, t);
            // Splits, then merges on the regions as they are after the splits.
            for (Decisions.Split split : Decisions.splits(views(regions, craft, ids, t), limits)) {
                Group from = regions.get(split.region());
                Group into = new Group(id(random), t);
                for (UUID member : split.members()) {
                    Integer index = ids.indexOf(member);
                    from.craft.remove(index);
                    into.craft.add(index);
                }
                regions.put(into.id, into);
                events.add(new Event(tick / 20.0, tick, "split", List.copyOf(into.craft)));
            }
            for (Decisions.Merge merge : Decisions.merges(views(regions, craft, ids, t), limits, t)) {
                Group into = regions.get(merge.survivor());
                Group from = regions.remove(merge.absorbed());
                into.craft.addAll(from.craft);
                events.add(new Event(tick / 20.0, tick, "merge", List.copyOf(from.craft)));
            }
            for (Group group : regions.values()) {
                for (int a : group.craft) {
                    for (int b : group.craft) {
                        Decisions.Separation s = Decisions.separation(state(craft.get(a), t), state(craft.get(b), t));
                        extent = Math.max(extent, Math.hypot(s.horizontal(), s.vertical()));
                    }
                }
            }
            Decisions.Separation s = Decisions.separation(state(craft.get(0), t), state(craft.get(1), t));
            double apart = Math.hypot(s.horizontal(), s.vertical());
            if (apart < closest) {
                closest = apart;
                closestAt = tick / 20.0;
            }
        }
        return new Outcome(events, regions.values().stream().map(g -> g.craft.stream().sorted().toList()).toList(),
                extent, closest, closestAt);
    }

    private static UUID id(Random random) {
        long high = random.nextLong() & ~0xf000L | 0x4000L;
        long low = random.nextLong() & 0x3fffffffffffffffL | 0x8000000000000000L;
        return new UUID(high, low);
    }

    private static List<Decisions.RegionView> views(Map<UUID, Group> regions, List<Sim> craft, List<UUID> ids, long t) {
        return regions.values().stream().map(g -> new Decisions.RegionView(g.id, g.createdT, g.craft.stream()
                .map(i -> new Decisions.Member(ids.get(i), state(craft.get(i), t), craft.get(i).orbit, 0))
                .toList())).toList();
    }

    private static AstroState state(Sim sim, long t) {
        return ((CoastingOrbit.At) sim.orbit.stateAt(t)).state();
    }

    private static void act(Scenarios.Scenario scenario, List<Sim> craft, long tick, long t) {
        for (Scenarios.Action action : scenario.actions()) {
            if (Math.round(action.at() * 20) != tick) {
                continue;
            }
            if (action instanceof Scenarios.Kick kick) {
                Sim sim = craft.get(kick.craft());
                sim.orbit = new CoastingOrbit(kicked(state(sim, t), t - tick * TICK, kick.velocity()), Bodies.CATALOG);
            } else if (action instanceof Scenarios.Turn turn) {
                // The pilot's turn takes this long; only its end matters to the next burn.
                craft.get(turn.craft()).yaw += turn.degrees();
            } else if (action instanceof Scenarios.Burn burn) {
                craft.get(burn.craft()).burning = burn;
            }
        }
        for (Sim sim : craft) {
            Scenarios.Burn burn = sim.burning;
            if (burn == null) {
                continue;
            }
            if (tick >= Math.round((burn.at() + burn.seconds()) * 20)) {
                sim.burning = null;
                continue;
            }
            double yaw = Math.toRadians(sim.yaw);
            Vector3 nose = NativeAxes.toAstro(new Vector3(-Math.sin(yaw), 0, Math.cos(yaw)));
            AstroState from = state(sim, t);
            double mu = Bodies.CATALOG.body(from.body()).mu();
            FlightResult result = new FlightPath(mu, ENGINE, new FlightState(t, from.state(), sim.fuel),
                    List.of(new Burn(t, t + TICK, burn.throttle(), nose, Vector3.ZERO))).at(t + TICK);
            FlightState end = ((FlightResult.Success) result).state();
            sim.fuel = end.propellant();
            sim.orbit = new CoastingOrbit(new AstroState(from.body(), end.time(), end.state()), Bodies.CATALOG);
        }
    }

    /** A craft's state after a scripted kick: the same place, the given velocity in the turning frame. */
    public static AstroState kicked(AstroState state, long t0, Vector3 velocity) {
        AstroState reference = referenceAt(t0, state.t());
        return Lvlh.state(reference, Lvlh.of(reference, state).offset(), velocity);
    }

    /** The reference orbit that started at {@code t0}, evaluated at {@code t}. */
    public static AstroState referenceAt(long t0, long t) {
        return ((CoastingOrbit.At) new CoastingOrbit(Scenarios.reference(t0), Bodies.CATALOG).stateAt(t)).state();
    }
}
